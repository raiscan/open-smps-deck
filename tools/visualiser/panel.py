"""The instrument panel. All fixed artwork is rendered once, at the output resolution."""

from bisect import bisect_left
import random

import cairo

from ink import glow, gradient, line, paste, pen, polygon, rect, text
from railway import Railway
from signals import TrainMotion, closing_pulses

GOLD = 'efbf74'
IVORY = 'fff0c3'
EDGE = '865332'
NIGHT = '090e20'
TRACE = dict(FM1='ff616d', FM2='ffa44d', FM3='ffdf59', FM4='ff78c2', FM5='58ebad',
             PSG1='5dbaff', PSG2='bd97ff', PSG3='8dded4', Noise='78ede6', DAC='ff955b')
FIRST = 145
HEIGHT = 640
PITCHES = 'C C♯ D D♯ E F F♯ G G♯ A A♯ B'.split()


def note(p):
    return PITCHES[p % 12] + str(p // 12 - 1)


def diamond(c, x, y, w, h, colour):
    polygon(c, [(x-w, y), (x, y-h), (x+w, y), (x, y+h)], colour)


def star(c, x, y, r, colour):
    polygon(c, [(x, y-r), (x+1, y-1), (x+r*.72, y), (x+1, y+1),
                (x, y+r), (x-1, y+1), (x-r*.72, y), (x-1, y-1)], colour)


def title_art(c, title):
    # Fluted brass wings and a two-tone letterpress shadow.
    for sign in (-1, 1):
        c.save()
        c.translate(960, 79)
        c.scale(sign, 1)
        for i, length in enumerate((148, 123, 98, 73, 48)):
            x, y = 473 + 5*i, -20+9*i
            polygon(c, [(x, y), (x+length, y), (x+length-9, y+4), (x+3, y+4)],
                    IVORY if i == 0 else GOLD)
        diamond(c, 466, 0, 13, 28, EDGE)
        diamond(c, 466, -2, 12, 26, GOLD)
        diamond(c, 466, -2, 8, 18, '782e39')
        star(c, 466, -2, 8, IVORY)
        star(c, 348, -52, 6, GOLD)
        line(c, [(193, -52), (330, -52)], '94623e', 1.4)
        c.restore()
    text(c, 960, 34, 'MEGA DRIVE  •  SMPS', 22, GOLD, .5, tracking=5.3)
    fill = gradient(47, 70, [(0, 'fff8dc'), (.42, 'ffebb0'), (.57, 'efb460'),
                            (.66, 'ffd489'), (1, 'ffc274')])
    for offset, col in ((6, '050916'), (4, '713724'), (2, 'ba6b32'), (0, fill)):
        text(c, 960, 111+offset, title.upper(), 85, col, .5,
             'Fira Sans Condensed ExtraBold', 2.3, 880)


def bezel(c, x, y, w, h, width=2):
    # The stepped corners echo the locomotive's brass lining.
    for inset, cut, col, stroke in ((0, 16, EDGE, width+2), (0, 16, GOLD, width),
                                    (5, 13, '76503c', 1.4)):
        l, r, a, b = x+inset, x+w-inset, y+inset, y+h-inset
        line(c, [(l+cut, a), (r-cut, a), (r, a+cut), (r, b-cut), (r-cut, b),
                 (l+cut, b), (l, b-cut), (l, a+cut), (l+cut, a)], col, stroke)
    for xx, sx in ((x, 1), (x+w, -1)):
        for yy, sy in ((y, 1), (y+h, -1)):
            c.save()
            c.translate(xx, yy)
            c.scale(sx, sy)
            line(c, [(5, 39), (5, 22), (22, 5), (39, 5)], GOLD, 2)
            diamond(c, 12, 12, 4, 4, IVORY)
            c.restore()


def plot_height(lane, height):
    return height - 56 - (73 if lane == 'DAC' else 0)


def tower(c, x, name, lanes):
    text(c, x+188, 99, name, 30, IVORY, .5, 'Fira Sans', 2.6)
    sign = -1 if x < 960 else 1
    diamond(c, x+188+sign*103, 88, 6, 8, GOLD)
    line(c, [(x+188+sign*118, 88), (x+188+sign*181, 88)], GOLD, 1.5)
    cells = []
    top = FIRST
    # With three active PSG tones, keep enough room for both the DAC trace
    # and its separate history underneath.
    row = 112 if 'PSG3' in lanes else 128
    for lane in lanes:
        height = HEIGHT - (top-FIRST) if lane == 'DAC' else row
        cells.append((lane, x, top, height))
        if top > FIRST:
            rect(c, x-1, top, 378, 1, '393c55')
        if lane == 'DAC':
            rect(c, x, top+height-73, 376, 1, '413446')
        plot = plot_height(lane, height)
        mid = top+44+plot/2
        for n in range(1, 12):
            rect(c, x+round(n*376/12), top+44, 1, plot, '1a2239')
        for dy in (-.3, .3):
            rect(c, x, int(mid+dy*plot), 376, 1, '1a2239')
        rect(c, x, int(mid), 376, 1, '324054')
        top += height
    return cells


def board(scale, title, psg3):
    image = cairo.ImageSurface(cairo.FORMAT_RGB24, 1920*scale, 1080*scale)
    c = cairo.Context(image)
    c.scale(scale, scale)
    rect(c, 0, 0, 1920, 1080, gradient(0, 770, [(0, '171738'), (.2, '0d1327'),
                                                 (.7, '0a1020'), (1, '141834')]))
    glow(c, 960, 25, 825, '73538a', .19)
    rng = random.Random(9)
    for _ in range(210):
        rect(c, rng.randrange(22, 1897), rng.randrange(4, 139), 2, 2, IVORY, rng.uniform(.1, .56))
    for x, y, r in [(50, 34, 8), (319, 116, 6), (421, 29, 5), (1610, 32, 6), (1851, 116, 8)]:
        star(c, x, y, r, IVORY)
    title_art(c, title)
    for x, width in ((39, 410), (464, 992), (1471, 410)):
        rect(c, x+2, FIRST, width-4, HEIGHT, NIGHT)
        bezel(c, x, FIRST, width, HEIGHT)
    cells = tower(c, 56, 'YM2612', ['FM1', 'FM2', 'FM3', 'FM4', 'FM5'])
    right = ['PSG1', 'PSG2', *(['PSG3'] if psg3 else []), 'Noise', 'DAC']
    cells += tower(c, 1488, 'SN76489', right)
    return image, cells


def scopes(c, cells, channels, t):
    for lane, x, y, height in cells:
        scope = channels[lane]
        colour = TRACE[lane]
        ev = scope.part.at(t)
        pitch = ev.pitch if ev else None
        level = scope.level(t)
        if lane == 'DAC':
            # FM6 is wired to the YM2612's DAC on these arrangements.
            label = 'YM2612  /  FM6'
            status = ev.label.upper() if ev else ''
        else:
            label = scope.part.label(t)
            status = note(pitch) if pitch is not None else ''
        name = lane.upper()
        label_pos = 99 if name.startswith('PSG') or lane == 'Noise' else 83
        text(c, x+5, y+36, name, 26, colour, font='Fira Sans', tracking=.45, limit=label_pos-11)
        text(c, x+label_pos, y+35, label, 22, 'cdd6e6', font='Fira Sans',
             limit=148 if lane == 'DAC' else 181, weight=cairo.FONT_WEIGHT_NORMAL)
        text(c, x+370, y+36, status, 25, colour, 1, 'DejaVu Sans Mono',
             limit=122 if lane == 'DAC' else 60)
        if lane != 'DAC':
            for k in range(6):
                rect(c, x+279+k*5, y+25, 3, 9, colour, 1 if k < level*6 else .16)
        else:
            bars = scope.history(t, 94)
            for k, v in enumerate(bars):
                rect(c, x+4*k, y+height-20-max(2, v*47), 3, max(2, v*47),
                     colour, .19+.81*min(1, v*5))
        wave = scope.waveform(t, pitch)
        plot = plot_height(lane, height)
        mid = y+44+plot/2
        if not wave:
            rect(c, x+1, mid-1, 374, 2, colour, .36)
            continue
        c.save()
        c.set_line_join(cairo.LINE_JOIN_ROUND)
        c.set_line_cap(cairo.LINE_CAP_ROUND)
        for u, v in wave:
            c.line_to(x+2+372*u, mid-.47*plot*v)
        for weight, alpha in ((11, .066), (6, .14), (2.9, 1)):
            pen(c, colour, alpha)
            c.set_line_width(weight)
            c.stroke_preserve()
        c.new_path()
        c.restore()


def keyboard(c, channels, t, low, high):
    now = {}
    for lane, s in channels.items():
        ev = s.part.at(t)
        if ev and ev.pitch is not None:
            now.setdefault(ev.pitch, []).append(TRACE[lane])
    # Expand beyond the six central octaves for very low bass or high PSG notes.
    width = 960 / ((high-low)//12*7)
    y = 679
    for black in (False, True):
        n = 0
        for midi in range(low, high):
            sharp = midi % 12 in (1, 3, 6, 8, 10)
            x = 480 + n*width
            if not sharp:
                n += 1
            if sharp != black:
                continue
            w, h = (width*.64, 57) if sharp else (width-2, 90)
            if sharp:
                x -= w/2
                rect(c, x-1, y, w+2, h+3, '040916', .8)
                rect(c, x, y, w, h, '141827')
                rect(c, x+2, y+2, w-4, h-9, '282d46')
            else:
                rect(c, x, y, w, h, '747c99')
                rect(c, x, y, w, h-5, 'd7d9df')
                rect(c, x, y, w, 5, '909ab2')
            if midi % 12 == 0 and midi not in now:
                text(c, x+w/2, y+h-12, note(midi), 13, '68728a', .5, limit=w-2)
            colours = now.get(midi, [])
            for i, colour in enumerate(colours):
                rect(c, x+w*i/len(colours), y, w/len(colours), h-2, colour)
                rect(c, x, y+h-9, w, 3, IVORY, .68)
                glow(c, x+w/2, y+h-6, 22, colour, .4)


def score_roll(c, channels, t, low, high):
    """Draw timed events in the centre when no emulator movie is available."""
    c.save()
    c.translate(480, 161)
    c.rectangle(0, 0, 960, 504)
    c.clip()
    rect(c, 0, 0, 960, 504, '10132c')
    spacing = 416 / (high-low)
    for pitch in range(low, high, 12):
        y = 437 - (pitch-low)*spacing
        rect(c, 0, int(y), 960, 1, '2b3959')
        text(c, 6, int(y)-5, note(pitch), 14, '7486ae')
    # The playhead sits one second into a five-second window.
    for lane, scope in channels.items():
        part = scope.part
        first = max(0, bisect_left(part.starts, t-1) - 1)
        stop = bisect_left(part.starts, t+4)
        for event in part.events[first:stop]:
            if event.end < t-1:
                continue
            x = 192 + (event.start - t)*192
            if event.pitch is None:
                y = 484 if lane == 'DAC' else 463
            else:
                y = 437 - (event.pitch-low)*spacing
            colour = TRACE[lane]
            length = max(4, (event.end-event.start)*192-2)
            rect(c, x, round(y)-3, length, 6, colour, .5 if event.end < t else .95)
            diamond(c, x, round(y), 5, 6, colour)
    rect(c, 190, 0, 4, 504, 'ffe58b')
    c.restore()


class Display:
    def __init__(self, scale, title, channels, duration):
        self.scale = scale
        self.channels = channels
        pitches = [e.pitch for s in channels.values() for e in s.part.events if e.pitch is not None]
        self.has_pitches = bool(pitches)
        self.low = min(24, min(pitches, default=24)//12*12)
        self.high = max(96, (max(pitches, default=95)//12+1)*12)
        self.background, self.cells = board(scale, title, channels['PSG3'].maximum > 12)
        notes = (e for s in channels.values() if not s.drums for e in s.part.events if e.start < duration)
        self.railway = Railway(duration, TrainMotion(closing_pulses(notes)))
        self.image = cairo.ImageSurface(cairo.FORMAT_RGB24, 1920*scale, 1080*scale)

    def frame(self, t, screen):
        c = cairo.Context(self.image)
        paste(c, self.background, 0, 0)
        c.scale(self.scale, self.scale)
        beat = self.channels['DAC'].level(t)
        panorama = self.railway.frame(t, beat)
        c.save()
        c.rectangle(0, 793, 1920, 287)
        c.clip()
        paste(c, panorama, 0, 756, 3)
        c.restore()
        if screen is None:
            score_roll(c, self.channels, t, self.low, self.high)
        else:
            paste(c, screen, 480, 161, 960 / screen.get_width())
        scopes(c, self.cells, self.channels, t)
        if self.has_pitches:
            keyboard(c, self.channels, t, self.low, self.high)
        elif screen is None:
            for lane, y in (('Noise', 696), ('DAC', 742)):
                text(c, 480, y+16, lane.upper(), 24, TRACE[lane])
                for i, value in enumerate(self.channels[lane].history(t, 144)):
                    bar = max(1, 17*value)
                    rect(c, 566+i*6, y+8-bar, 4, 2*bar, TRACE[lane])
        return self.image
