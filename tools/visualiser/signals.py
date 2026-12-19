"""Time-domain scopes for OpenSMPS-Deck stem exports. The stereo master is never rebuilt from stems."""

from array import array
from bisect import bisect_right
from collections import Counter
from dataclasses import dataclass
from itertools import pairwise
import json
import math
from statistics import median
import subprocess
import sys
import wave

CHANNELS = ('FM1', 'FM2', 'FM3', 'FM4', 'FM5', 'PSG1', 'PSG2', 'PSG3', 'Noise', 'DAC')
RATE = 48000
BLOCK = RATE // 240


def duration(path):
    with wave.open(str(path), 'rb') as audio:
        if audio.getnchannels() not in (1, 2) or not audio.getnframes():
            raise ValueError(f'Expected nonempty mono or stereo PCM in {path}')
        return audio.getnframes() / audio.getframerate()


@dataclass(frozen=True)
class Event:
    start: float
    end: float
    label: str
    pitch: int | None


class Part:
    def __init__(self, events):
        self.events = sorted(events, key=lambda e: e.start)
        self.starts = [e.start for e in self.events]

    def at(self, t):
        i = bisect_right(self.starts, t) - 1
        return self.events[i] if i >= 0 and t < self.events[i].end else None

    def label(self, t):
        if not self.events:
            return ''
        return self.events[max(0, bisect_right(self.starts, t) - 1)].label


def read_events(path):
    parts = {name: [] for name in CHANNELS}
    if path:
        rows = json.loads(path.read_text(encoding='utf-8'))
        if not isinstance(rows, list) or not all(isinstance(e, dict) for e in rows):
            raise ValueError('Expected a JSON list of timed events')
        for event in rows:
            lane = event['lane']
            start, end = float(event['start']), float(event['end'])
            pitch = event.get('pitch')
            if lane not in parts or not 0 <= start < end < math.inf:
                raise ValueError(f'Invalid lane or time in {event}')
            if pitch is not None and (type(pitch) is not int or not 0 <= pitch < 128):
                raise ValueError(f'Expected MIDI pitch in {event}')
            parts[lane].append(Event(start, end, str(event.get('label', '')), pitch))
    return {lane: Part(events) for lane, events in parts.items()}


def closing_pulses(events):
    """Find a repeated harmony slowing into a final attack, on the recording clock."""
    chords = {}
    for e in events:
        if e.pitch is not None:
            chords.setdefault(e.start, set()).add(e.pitch)
    starts = sorted(chords)
    if len(starts) < 7:
        return []

    # The last chord can change. Allow the lead and bass to move or drop
    # out as long as two pitches keep marking the same pulse underneath.
    first = len(starts) - 2
    common = chords[starts[first]]
    while first > 0:
        common = common & chords[starts[first-1]]
        if len(common) < 2:
            break
        first -= 1
    pulses = starts[first:]
    gaps = [b-a for a, b in pairwise(pulses)]
    # Allow one PAL or NTSC frame of jitter. A single rest or a change to
    # half-time isn't a gradual slowdown.
    if (len(gaps) < 6 or median(gaps[-3:]) < 1.6 * median(gaps[:3])
            or any(a-b > .021 or b > 1.5*a for a, b in pairwise(gaps))):
        return []
    return pulses


class TrainMotion:
    """Distance in seconds of full-speed travel, independent of seek order and fps."""

    def __init__(self, pulses):
        self.times = pulses
        if not pulses:
            return
        # Smooth the measured pace across adjacent intervals and integrate
        # linear speed ramps. The last attack brings the wheels to rest.
        period = median(b-a for a, b in pairwise(pulses[:4]))
        self.speeds = [1.0]
        for left, right in zip(pulses, pulses[2:]):
            self.speeds.append(min(self.speeds[-1], 2*period/(right-left)))
        self.speeds.append(0.0)
        self.distance = [pulses[0]]
        for i, (a, b) in enumerate(pairwise(pulses)):
            self.distance.append(self.distance[-1] + (b-a)*(self.speeds[i]+self.speeds[i+1])/2)

    def __call__(self, t):
        i = bisect_right(self.times, t) - 1
        if i < 0:
            return t
        if i == len(self.times)-1:
            return self.distance[-1]
        dt = t - self.times[i]
        ramp = (self.speeds[i+1] - self.speeds[i]) / (self.times[i+1] - self.times[i])
        return self.distance[i] + dt*(self.speeds[i] + ramp*dt/2)


def decode(path):
    # One downmix per solo lane. Never apply this to the audio muxed into the movie.
    pcm = subprocess.check_output([
        'ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-i', str(path),
        '-ac', '1', '-ar', str(RATE), '-f', 's16le', '-',
    ])
    samples = array('h', pcm)
    if sys.byteorder != 'little':
        samples.byteswap()
    return samples


def envelope(samples):
    # The physical YM output can sit above digital zero even with all voices
    # muted. Only accept a repeated, flat level as the resting voltage. A
    # single held square-wave plateau is not evidence of silence.
    extrema = []
    flat = Counter()
    for pos in range(0, len(samples), BLOCK):
        block = samples[pos:pos+BLOCK]
        lo, hi = min(block), max(block)
        extrema.append((lo, hi))
        if hi - lo <= 2:
            flat[(lo + hi) // 2] += 1
    mode, count = flat.most_common(1)[0] if flat else (0, 0)
    bias = mode if abs(mode) > 12 and count >= max(3, len(extrema)*.02) else 0
    # Ignore the tiny resampler transient at power-on on otherwise muted lanes.
    gate = 24 if bias else 12
    levels = [max(abs(hi-bias), abs(lo-bias)) for lo, hi in extrema]
    # Only suppress a whole muted channel. Keep low-level details in the
    # history of a playing channel, including quiet DAC release tails.
    return bias, levels if max(levels, default=0) > gate else [0] * len(levels)


class Scope:
    def __init__(self, samples, channel, part):
        self.samples = samples
        self.channel = channel
        self.part = part
        self.drums = channel in ('DAC', 'Noise')
        self.bias, self.envelope = envelope(samples)
        self.maximum = max(self.envelope, default=0)
        # Display the dynamic range of each voice independently, with headroom for accents.
        audible = sorted(v for v in self.envelope if v > max(12, self.maximum * .015))
        self.reference = audible[int(.9 * len(audible))] if audible else 1

    def level(self, t):
        """Peak with a short release, determined solely by the last 125 ms of this stem."""
        i = int(t * RATE / BLOCK)
        values = self.envelope[max(0, i - 29):i + 1]
        value = max((v * (1 - n / 30) for n, v in enumerate(reversed(values))), default=0)
        return min(1, value / self.reference) if value > 12 else 0

    def history(self, t, count):
        """A trailing one-second peak ribbon for percussive channels."""
        i = round(t * RATE / BLOCK)
        points = [max(0, i - round(k * RATE / BLOCK / count)) for k in range(count, -1, -1)]
        return [min(1, max(self.envelope[a:b], default=0) / self.reference)
                for a, b in pairwise(points)]

    def _trigger(self, centre, period, reference=None):
        # A reed or brass patch can cross zero several times per period. Compare
        # one cycle around each edge with the same note's first settled cycle.
        # The result is independent of seek position and output frame rate.
        samples = self.samples
        radius = max(1, round(min(RATE * .018, period * .85)))
        lo = max(1, centre - radius)
        hi = min(len(samples) - 1, centre + radius)
        reach = max(2, round(.15 * period))
        if reference:
            offsets, target = reference
            lo = max(lo, -offsets[0])
            hi = min(hi, len(samples)-offsets[-1])
            if hi <= lo:
                return centre

            def similarity(i):
                window = [samples[i+d] - self.bias for d in offsets]
                dot = sum(a*b for a, b in zip(window, target))
                return dot / math.sqrt(1 + sum(a*a for a in window))

            # A quiet harmonic may briefly dip below zero and lose its rising
            # crossing. Search coarse-to-fine if none of the edges fit.
            edges = [i for i in range(lo, hi) if samples[i-1] <= self.bias < samples[i]]
            at = max(edges, key=similarity, default=None)
            step = max(1, round(period/32))
            if at is None or similarity(at) < .91 * math.sqrt(sum(a*a for a in target)):
                at = max(range(lo, hi, step), key=similarity)
            return max(range(max(lo, at-step), min(hi, at+step+1)), key=similarity)

        best, at = 0, centre
        for i in range(lo, hi):
            if samples[i - 1] <= self.bias < samples[i]:
                strength = max(samples[i:i + reach]) - min(samples[max(0, i - reach):i])
                score = strength * (1 - .06 * abs(i - centre) / radius)
                if score > best:
                    best, at = score, i
        return at

    def _anchor(self, event, period):
        if not event or event.pitch is None:
            return None
        t = min(event.start + .027, (event.start + event.end) / 2)
        at = self._trigger(round(t*RATE), period)
        offsets = [round(i*period/32) for i in range(-16, 16)]
        if at+offsets[0] < 0 or at+offsets[-1] >= len(self.samples):
            return None
        return offsets, [self.samples[at+d] - self.bias for d in offsets]

    def waveform(self, t, pitch, width=400):
        """Read a centred window of PCM. Drums scroll past without pitch triggering."""
        centre = round(t * RATE)
        if self.drums:
            span = round(RATE * (.062 if self.channel == 'DAC' else .035))
            centre -= round(span * .31)
        else:
            period = RATE / (440 * 2 ** ((pitch - 69) / 12)) if pitch is not None else RATE * .006
            span = round(min(RATE * .056, max(RATE * .006, period * 3.6)))
            centre = self._trigger(centre, period, self._anchor(self.part.at(t), period))
        begin = centre - span // 2
        s = self.samples[max(0, begin):max(0, begin + span)]
        if not s or not self.maximum or max(abs(max(s)-self.bias), abs(min(s)-self.bias)) <= 12:
            return []
        # Keep near-silent releases small. A loud note should not pin the trace to the bezel.
        baseline = sum(s) / len(s)
        magnitude = max(max(s) - baseline, baseline - min(s))
        gain = 1 / max(magnitude, math.sqrt(self.reference * magnitude) * .86, 1)
        if begin < 0:
            s = array('h', [self.bias]) * -begin + s
        if len(s) < span:
            s.extend([self.bias] * (span - len(s)))
        # Use both extrema in temporal order at each pixel, retaining very narrow hits.
        if span <= width * 2:
            return [(i / (span - 1), (v - baseline) * gain) for i, v in enumerate(s)]
        points = []
        for x in range(width):
            pos = x * span // width
            part = s[pos:(x + 1) * span // width]
            low, high = min(part), max(part)
            a, b = part.index(low), part.index(high)
            for idx, v in ((a, low), (b, high)) if a <= b else ((b, high), (a, low)):
                points.append(((pos + idx) / (span - 1), (v - baseline) * gain))
        return points


def load_stems(folder, seconds, parts):
    channels = {}
    for lane in CHANNELS:
        path = folder / (lane + '.wav')
        if not path.is_file():
            raise ValueError(f'Missing isolated output {path}')
        if abs(duration(path) - seconds) > .001:
            raise ValueError(f'{path.name} does not match master duration')
        channels[lane] = Scope(decode(path), lane, parts[lane])
    return channels
