"""Signal tests have no optional dependencies. Rendering tests use local synthetic media."""

from array import array
import importlib.util
import json
import math
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
import wave

TOOL = Path(__file__).resolve().parents[1] / 'visualiser'
sys.path.insert(0, str(TOOL))
from signals import (CHANNELS, RATE, Event, Part, Scope, TrainMotion, closing_pulses,  # noqa: E402
                     load_stems, read_events)


class SignalTest(unittest.TestCase):
    def test_dc_bias_is_not_a_playing_drum(self):
        samples = array('h', [271, 296] + [288] * RATE)
        scope = Scope(samples, 'DAC', Part([]))
        self.assertEqual(scope.level(.1), 0)
        self.assertEqual(scope.maximum, 0)
        self.assertEqual(scope.history(.7, 94), [0] * 94)
        self.assertEqual(scope.waveform(.5, None), [])

    def test_impulse_survives_scope_decimation_and_moves_into_history(self):
        samples = array('h', [0]) * RATE
        samples[RATE // 2] = -1234
        drums = Scope(samples, 'DAC', Part([]))
        silent = Scope(array('h', [0]) * RATE, 'FM1', Part([]))
        self.assertLess(min(y for _, y in drums.waveform(.5, None, 60)), -.999)
        self.assertEqual(silent.waveform(.5, 70), [])
        self.assertEqual(drums.history(.49, 20), [0]*20)
        self.assertEqual(drums.history(.75, 20).index(1), 15)
        self.assertEqual(drums.level(.75), 0)

    def test_tone_holds_phase_when_its_second_harmonic_has_two_edges(self):
        def value(i):
            t = 2 * math.pi * 440 * i / RATE
            return round(288 + 1400 * math.sin(t) + 1900 * math.sin(2*t+.4))

        samples = array('h', map(value, range(RATE)))
        lane = Scope(samples, 'FM1', Part([Event(.05, .9, 'Reed', 69)]))
        ref = lane.waveform(.1, 69)
        for frame in range(7, 36):
            wave = lane.waveform(frame / 60, 69)
            self.assertEqual(len(wave), len(ref))
            self.assertLess(sum(abs(a[1]-b[1]) for a, b in zip(wave, ref))/len(ref), .09)
        self.assertEqual(ref, lane.waveform(.1, 69))

    def test_cues_use_half_open_intervals_and_keep_the_patch_label(self):
        part = Part([Event(.3, .4, 'Pulse', 34), Event(.1, .3, 'Reed', 28)])
        self.assertIsNone(part.at(0))
        self.assertEqual(part.at(.1).pitch, 28)
        self.assertEqual(part.at(.3).pitch, 34)
        self.assertIsNone(part.at(.4))
        self.assertEqual(part.label(.5), 'Pulse')

    def test_bad_cue_and_missing_lane(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / 'events.json'
            base = dict(start=0, end=1, pitch=60, lane='FM1')
            for change in [dict(lane='FM6'), dict(pitch=128), dict(start=1), dict(start=-1)]:
                path.write_text(json.dumps([base | change]), encoding='utf-8')
                with self.assertRaises(ValueError):
                    read_events(path)
            with self.assertRaisesRegex(ValueError, 'Missing isolated'):
                load_stems(Path(tmp), 1.0, read_events(None))


class TrainMotionTest(unittest.TestCase):
    def test_repeated_chord_slows_into_a_different_final_note(self):
        # The bass moves, the lead falls away and the drums end early.
        starts = [2, 2.217, 2.417, 2.64, 2.92, 3.27, 3.69, 4.16, 4.71]
        events = [Event(1, 1.1, '', 63), Event(2.31, 2.34, 'Hat', None)]
        for i, t in enumerate(starts[:-1]):
            for pitch in (52, 55, 31+i):
                events.append(Event(t, t+.1, '', pitch))
            if i < 5:
                events.append(Event(t, t+.1, '', 76))
        events.append(Event(starts[-1], 6, '', 28))
        pulses = closing_pulses(reversed(events))
        self.assertEqual(pulses, starts)
        travel = TrainMotion(pulses)
        self.assertEqual(travel(1.5), 1.5)
        self.assertEqual(travel(6), travel(starts[-1]))
        # Sample the curve, including both sides of each join. Motion must
        # never jump, reverse or gain speed again, even with frame jitter.
        positions = [travel(i/120) for i in range(720)]
        steps = [b-a for a, b in zip(positions, positions[1:])]
        self.assertGreaterEqual(min(steps), 0)
        self.assertTrue(all(b <= a + 1e-12 for a, b in zip(steps, steps[1:])))
        self.assertAlmostEqual((travel(3.27+.001)-travel(3.27))/.001, 2*.217/(3.69-2.92), places=3)
        self.assertEqual(travel(3.5), positions[420])

    def test_keep_cruising_without_a_clear_closing_slowdown(self):
        self.assertEqual(closing_pulses([]), [])
        self.assertEqual(TrainMotion([])(23.5), 23.5)
        for times in ([0, .2, .4, .6, .8, 1, 1.2, 1.4],  # steady
                      [0, .2, .4, .6, .8, 1, 1.2, 3],    # rest
                      [0, .2, .4, .6, 1, 1.4, 1.8],      # sudden half-time
                      [0, .2, .45, .8, 1.2, 1.7, 2.3, 2.5]):  # resumes
            with self.subTest(times=times):
                self.assertEqual(closing_pulses(Event(t, t+.1, '', p)
                                                for t in times for p in (52, 59)), [])
        single = [Event(t, t+.1, '', 61) for t in [0, .2, .42, .66, .98, 1.38, 1.9]]
        self.assertEqual(closing_pulses(single), [])


@unittest.skipUnless(importlib.util.find_spec('cairo'), 'requires Pycairo')
class RailwayTest(unittest.TestCase):
    def test_stop_holds_landscape_wheels_and_track_while_steam_keeps_rising(self):
        from railway import Railway
        train = Railway(12, TrainMotion([3, 3.2, 3.4, 3.65, 3.95, 4.35, 4.85, 5.45]))

        def frame(t):
            return bytes(train.frame(t, 0).get_data())

        stopped = frame(5.45)
        after = frame(7)
        stride = train.image.get_stride()
        self.assertEqual(stopped[48*stride:], after[48*stride:])
        self.assertNotEqual(stopped[80*stride:], frame(4.8)[80*stride:])
        # Sky and steam still use the recording clock. Check the stack
        # region alone, away from the twinkling stars.
        def plume(image):
            return b''.join(image[y*stride+310*4:y*stride+408*4] for y in range(22, 40))

        self.assertNotEqual(plume(stopped), plume(after))
        self.assertEqual(frame(5.45), stopped)

    def test_frame_blocks_scenery_down_to_the_axles(self):
        from railway import locomotive
        engine = locomotive()
        engine.flush()
        pixels = engine.get_data().cast('I')
        stride = engine.get_stride() // 4
        # Check opacity independently of the paint colours and wheel angle.
        for y in range(42, 50):
            self.assertTrue(all(pixels[y*stride+x] >> 24 == 255 for x in range(8, 182)),
                            f'gap in the engine frame at row {y}')
        # Leave clearance under the tender tank and cab steps.
        for x in (33, 68):
            self.assertEqual(pixels[55*stride+x] >> 24, 0)


@unittest.skipUnless(importlib.util.find_spec('cairo') and shutil.which('ffmpeg')
                     and shutil.which('ffprobe'), 'requires Pycairo and FFmpeg')
class RenderTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder = Path(temp.name)
        self.master = self.folder / 'mix.wav'
        self.cues = self.folder / 'events.json'
        self.cues.write_text(json.dumps([dict(start=0, end=.2, label='Pulse', pitch=69, lane='FM1')]))
        for lane in [*CHANNELS, 'mix']:
            with wave.open(str(self.folder / (lane + '.wav')), 'wb') as f:
                f.setparams((2, 2, RATE, 0, 'NONE', 'NONE'))
                # A silent stereo master catches accidental mixing of the solo signals.
                amplitude = 2600 if lane == 'FM1' else 0
                tone = array('h', [round(math.sin(i*.06)*amplitude) for i in range(RATE//5) for _ in range(2)])
                f.writeframes(tone.tobytes())

    def run_tool(self, name, *args, success=True):
        result = self.folder / name
        proc = subprocess.run([sys.executable, str(TOOL/'render.py'), str(result), '--mix',
                               str(self.master), '--stems', str(self.folder), '--title', 'Test', *args],
                              capture_output=True, text=True, timeout=45)
        self.assertEqual(proc.returncode == 0, success, proc.stderr)
        return result

    def test_dac_keeps_a_trace_and_history_with_all_psg_tones_active(self):
        from panel import board, plot_height
        for third_tone in (False, True):
            _, cells = board(1, 'Test', third_tone)
            self.assertEqual(len(cells), 10 if third_tone else 9)
            self.assertEqual(cells[-1][0], 'DAC')
            for lane, _, _, height in cells:
                self.assertGreaterEqual(plot_height(lane, height), 56)

    def test_movie_and_screen_still(self):
        movie = self.run_tool('out.mp4', '--events', str(self.cues))
        info = json.loads(subprocess.check_output([
            'ffprobe', '-v', 'error', '-show_streams', '-of', 'json', str(movie)]))
        video, audio = info['streams']
        self.assertEqual((video['width'], video['height'], video['r_frame_rate'], video['nb_frames']),
                         (1920, 1080, '60/1', '12'))
        self.assertEqual(video['color_space'], 'bt709')
        self.assertEqual((audio['channels'], audio['sample_rate']), (2, '48000'))
        pcm = subprocess.check_output(['ffmpeg', '-v', 'error', '-i', str(movie), '-vn', '-f', 's16le', '-'])
        self.assertTrue(pcm)
        self.assertFalse(any(pcm))
        png = self.run_tool('still.png', '--screen', str(movie), '--height', '2160', '--start', '.1')
        self.assertEqual(struct.unpack('>II', png.read_bytes()[16:24]), (3840, 2160))
        self.run_tool('still.png', '--screen', str(movie), success=False)
        self.assertTrue(png.exists())

    def test_short_screen_does_not_publish_incomplete_output(self):
        short = self.run_tool('short.mp4', '--events', str(self.cues), '--seconds', '.05')
        result = self.run_tool('out.mp4', '--screen', str(short), success=False)
        self.assertFalse(result.exists())


if __name__ == '__main__':
    unittest.main()
