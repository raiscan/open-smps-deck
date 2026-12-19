"""A side-scrolling night train drawn on a 640-pixel grid."""

import math
import random

import cairo

from ink import glow, gradient, line, paste, pen, polygon, rect

INK = '080d20'
STEEL = '3c5780'
BLUE = '203460'
BRASS = 'd08848'
GOLD = 'ffd68b'
LAMP = 'fff8c8'
HEIGHT = 108
RAIL = 94


def layer(w, h):
    image = cairo.ImageSurface(cairo.FORMAT_ARGB32, w, h)
    ctx = cairo.Context(image)
    ctx.set_antialias(cairo.ANTIALIAS_NONE)
    return image, ctx


def disc(ctx, x, y, radius, colour, alpha=1):
    pen(ctx, colour, alpha)
    ctx.arc(x + .5, y + .5, radius + .25, 0, 2 * math.pi)
    ctx.fill()


def sky():
    surface, c = layer(640, HEIGHT)
    rng = random.Random(16)
    ramp = gradient(0, 88, [(0, '0b112c'), (.19, '262258'), (.42, '563b88'),
                             (.64, 'a35992'), (.84, 'fe886e'), (1, 'ffcb8b')])
    rect(c, 0, 0, 640, HEIGHT, ramp)
    for _ in range(225):
        x, y = rng.randrange(640), rng.randrange(15, 61)
        rect(c, x, y, 1, 1, LAMP, rng.uniform(.18, .95))
    glow(c, 552, 47, 78, 'ff9f6c', .75)
    for r, col, a in [(36, 'ffcca3', .08), (28, 'ffcb87', .2), (22, 'ffe398', .4),
                      (20, 'fff5bf', 1)]:
        disc(c, 552, 47, r, col, a)
    for x, y, r in [(540, 41, 4), (543, 47, 2), (547, 36, 2), (564, 53, 5), (559, 59, 2)]:
        disc(c, x, y, r, 'ffd797', .38)
    # Slivers of pink cloud across the moon.
    for _ in range(45):
        x, y = rng.randrange(640), rng.randrange(39, 68)
        length = rng.randrange(8, 58)
        rect(c, x, y, length, 1, 'ffb293', .4)
        rect(c, x + length // 2, y - 1, length // 4, 1, 'ffbd98', .35)
    return surface


def mountains():
    rng = random.Random(622)
    image, c = layer(1280, HEIGHT)
    for j in range(-1, 22):
        x = j * 60 + rng.randrange(4, 42)
        y = rng.randrange(32, 60)
        # Repeat peaks beyond both ends of the strip to tile the ridge.
        for a in (x, x - 1280, x + 1280):
            points = [(a-74, 91), (a-25, y+16), (a-21, y+17), (a-7, y+4),
                      (a-4, y+5), (a, y), (a+18, y+14), (a+24, y+13), (a+79, 91)]
            polygon(c, points, '58427c')
            polygon(c, [(a, y), (a+18, y+14), (a+24, y+13), (a+79, 91),
                        (a+23, y+26), (a+9, y+17)], 'bd6696')
            polygon(c, [(a-15, y+12), (a-7, y+4), (a-4, y+5), (a, y),
                        (a+13, y+10), (a+5, y+7), (a+8, y+12), (a, y+5),
                        (a-3, y+10), (a-6, y+8)], 'ffa592')
    return image


def village():
    image, c = layer(1280, HEIGHT)
    rng = random.Random(872)
    for x in range(0, 1280, 2):
        y = round(66 - 6*math.sin(x*math.pi/128) - 4*math.sin(x*math.pi/40))
        rect(c, x, y, 2, 39, '302958')
        if rng.random() < .65:
            h = rng.randrange(3, 14)
            polygon(c, [(x-3, y+4), (x, y-h), (x+3, y+4)], '302958')
    for x in range(0, 1280, 8):
        y = rng.randrange(62, 76)
        rect(c, x, y, 8, 31, '221c43')
        polygon(c, [(x-1, y), (x+4, y-4), (x+9, y)], '221c43')
        if rng.randrange(15) == 1:
            rect(c, x, y-13, 5, 14, '221c43')
            polygon(c, [(x-1, y-13), (x+2, y-25), (x+6, y-13)], '221c43')
            rect(c, x+2, y-11, 1, 3, GOLD)
        for j in range(4):
            if rng.random() < .6:
                rect(c, x+1+3*(j % 2), y+2+j//2*4, 2, 2, rng.choice([GOLD, 'f88264', 'db6370']))
    for _ in range(110):
        x, h = rng.randrange(1280), rng.randrange(9, 38)
        for y in range(3):
            top = 87-h+y*h//5
            w = h//9+y
            polygon(c, [(x-w, top+h//2), (x, top), (x+w, top+h//2)], '141632')
        rect(c, x-1, 87-h//2, 2, h, '141632')
    return image


def carriage():
    surface, c = layer(128, 43)
    for x in (15, 26, 100, 111):
        disc(c, x, 38, 4, INK)
        disc(c, x, 38, 2, STEEL)
    rect(c, 0, 31, 128, 4, INK)
    rect(c, 4, 2, 120, 36, INK)
    rect(c, 7, 0, 114, 2, STEEL)
    rect(c, 4, 2, 120, 3, BLUE)
    rect(c, 5, 6, 118, 27, '1e3561')
    rect(c, 5, 7, 118, 17, '793645')
    for y in (6, 8, 23, 25, 32):
        rect(c, 5, y, 118, 1, GOLD if y == 6 else BRASS)
    for x in (7, 112):
        rect(c, x, 9, 9, 23, INK)
        rect(c, x+1, 10, 7, 21, BLUE)
        rect(c, x+2, 11, 5, 9, 'ff9c51')
        rect(c, x+3, 12, 3, 6, LAMP)
        rect(c, x+6, 23, 1, 2, GOLD)
    for i, x in enumerate(range(18, 112, 12)):
        rect(c, x, 10, 10, 12, INK)
        rect(c, x+1, 11, 8, 10, 'ff863d')
        rect(c, x+2, 11, 6, 9, 'ffdc72')
        rect(c, x+2, 12, 6, 4, LAMP)
        if i in (1, 4, 5, 7):
            disc(c, x+4, 16, 1.4, '814145')
            rect(c, x+2, 18, 5, 3, '622e40')
        rect(c, x+1, 13, 8, 1, 'bb6036')
        glow(c, x+5, 15, 9, GOLD, .23)
    for x in range(20, 111, 6):
        rect(c, x, 28, 3, 1, BRASS)
    polygon(c, [(59, 28), (64, 26), (69, 28), (64, 31)], GOLD)
    rect(c, 5, 34, 118, 1, 'b04135')
    return surface


def undercarriage(c):
    # A continuous frame blocks the passing skyline above the axles. Step
    # the lower edge inwards so there is still daylight below the machinery.
    polygon(c, [(2, 42), (187, 42), (182, 51), (156, 51), (153, 53),
                (74, 53), (70, 50), (7, 50), (2, 46)], INK)
    rect(c, 5, 43, 177, 3, BLUE)
    rect(c, 7, 43, 173, 1, STEEL)
    # Tender bogies, leaf springs and the tank between them.
    for x in (6, 37):
        rect(c, x, 44, 24, 5, INK)
        rect(c, x+1, 45, 22, 2, STEEL)
        rect(c, x+7, 47, 10, 1, BLUE)
        rect(c, x+9, 48, 6, 1, BRASS)
    rect(c, 29, 45, 9, 8, INK)
    rect(c, 30, 46, 7, 5, BLUE)
    rect(c, 30, 46, 7, 1, STEEL)
    for x in (31, 35):
        rect(c, x, 46, 1, 5, '617797')
    # Cab steps and the trailing truck below the firebox.
    rect(c, 63, 43, 10, 11, INK)
    for y in (44, 48, 52):
        rect(c, 64, y, 8, 1, BRASS)
        rect(c, 64, y+1, 8, 1, BLUE)
    rect(c, 74, 45, 16, 4, STEEL)
    rect(c, 85, 46, 6, 4, BLUE)
    for x in (12, 24, 43, 54, 80, 165, 177):
        disc(c, x, 50, 5, INK)
        disc(c, x, 50, 4, STEEL)
        disc(c, x, 50, 3, BLUE)
        disc(c, x, 50, 1, GOLD)
    # Crosshead guides and the banded steam cylinder over the leading truck.
    for y in (43, 48):
        rect(c, 153, y, 15, 1, STEEL)
    rect(c, 166, 42, 15, 7, INK)
    rect(c, 167, 43, 13, 5, BLUE)
    rect(c, 167, 43, 13, 2, STEEL)
    rect(c, 169, 44, 9, 1, '8196aa')
    for x in (168, 178):
        rect(c, x, 43, 1, 5, BRASS)
        rect(c, x, 43, 1, 2, GOLD)


def locomotive():
    surface, c = layer(204, 56)
    # Tender, coal and deep red running board.
    rect(c, 0, 39, 198, 4, INK)
    rect(c, 3, 22, 59, 21, INK)
    rng = random.Random(21)
    for x in range(8, 58, 3):
        disc(c, x, rng.randrange(18, 23), 3, INK)
        rect(c, x, 19, 1, 1, STEEL)
    rect(c, 4, 23, 57, 16, BLUE)
    for y in (23, 38):
        rect(c, 5, y, 55, 1, BRASS)
    for y, w in ((27, 14), (29, 11), (31, 8)):
        rect(c, 32-w, y, 2*w, 1, GOLD)
    disc(c, 32, 30, 5, BRASS)
    disc(c, 32, 30, 4, '641f31')
    disc(c, 32, 30, 2, GOLD)
    undercarriage(c)
    # Cab.
    rect(c, 66, 8, 33, 36, INK)
    rect(c, 68, 10, 29, 30, '8c3036')
    rect(c, 69, 11, 27, 27, BLUE)
    rect(c, 66, 7, 33, 1, STEEL)
    rect(c, 63, 8, 38, 2, INK)
    rect(c, 64, 10, 36, 1, GOLD)
    for x in (71, 84):
        rect(c, x, 13, 11, 14, INK)
        rect(c, x+1, 14, 9, 12, 'ff9239')
        rect(c, x+2, 14, 7, 9, 'ffdf75')
        rect(c, x+2, 14, 7, 3, LAMP)
        rect(c, x+5, 14, 1, 12, '7b3e39')
    disc(c, 90, 20, 2, INK)
    rect(c, 87, 22, 5, 4, INK)
    rect(c, 88, 18, 6, 1, INK)
    rect(c, 70, 28, 25, 1, BRASS)
    rect(c, 77, 31, 11, 5, BRASS)
    rect(c, 78, 32, 9, 3, 'b53b39')
    # Brass domes, stack, boiler and pipework.
    for x in (111, 132):
        disc(c, x, 15, 6, INK)
        rect(c, x-6, 14, 13, 7, INK)
        rect(c, x-4, 12, 8, 5, BRASS)
        rect(c, x-3, 12, 3, 5, GOLD)
    rect(c, 154, 7, 12, 11, INK)
    rect(c, 155, 8, 4, 9, STEEL)
    rect(c, 152, 4, 16, 5, INK)
    rect(c, 152, 5, 16, 1, GOLD)
    rect(c, 153, 9, 14, 1, BRASS)
    rect(c, 98, 17, 81, 25, INK)
    for y, h, col in ((18, 3, STEEL), (21, 1, '8196aa'), (22, 3, '365277'),
                      (25, 6, BLUE), (32, 1, BRASS), (36, 3, BLUE)):
        rect(c, 99, y, 76, h, col)
    for x in (100, 117, 138, 157, 172):
        rect(c, x, 18, 3, 20, INK)
        rect(c, x+1, 18, 2, 15, BRASS)
        rect(c, x+1, 19, 2, 5, GOLD)
    rect(c, 95, 29, 83, 1, GOLD)
    rect(c, 178, 20, 4, 18, STEEL)
    rect(c, 178, 26, 8, 8, INK)
    rect(c, 181, 27, 5, 6, GOLD)
    rect(c, 184, 28, 3, 4, LAMP)
    rect(c, 2, 40, 184, 2, 'c84536')
    rect(c, 2, 40, 184, 1, 'ff9150')
    polygon(c, [(185, 42), (200, 54), (182, 54)], INK)
    for x in range(185, 198, 4):
        line(c, [(183, 44), (x, 53)], 'a83a37')
    rect(c, 181, 53, 19, 1, BRASS)
    return surface


def driving_wheels(c, x, y, angle):
    crank_x, crank_y = 5*math.cos(angle), 5*math.sin(angle)
    dx, dy = round(crank_x), round(crank_y)
    for i in range(3):
        a = x + i*22
        for r, col in ((10, INK), (9, 'ad5a42'), (8, 'e79d57'), (7, '141729')):
            disc(c, a, y, r, col)
        for j in range(5):
            theta = angle + j*math.pi/5
            u, v = 7*math.cos(theta), 7*math.sin(theta)
            line(c, [(a+.5-u, y+.5-v), (a+.5+u, y+.5+v)], 'b75138', 1.5)
        disc(c, a, y, 2, GOLD)
    # Project the 37-pixel connecting rod onto the cylinder axis before
    # snapping either end to the pixel grid.
    reach = math.sqrt(37**2 - crank_y**2)
    slider = x + 22 + round(crank_x + reach)
    rod = [(x+22+dx+.5, y+dy+.5), (slider+.5, y)]
    rect(c, slider, y-1, x+67-slider, 2, 'acb4c6')
    line(c, rod, INK, 4)
    line(c, rod, 'acb4c6', 2)
    rect(c, slider-1, y-2, 3, 4, BRASS)
    rect(c, slider-1, y-2, 3, 1, GOLD)
    rect(c, x+dx, y+dy-1, 45, 3, '72443c')
    rect(c, x+dx, y+dy-1, 45, 1, LAMP)
    for i in range(3):
        disc(c, x+dx+i*22, y+dy, 1, GOLD)


def smoke(c, x, y, t, motion=None):
    # Puffs age in real time. Each trails by the distance travelled since
    # emission, leaving a little wind and more vertical lift at a standstill.
    now = motion(t) if motion else t
    for i in range(21, -1, -1):
        age = i + (t*7.5) % 1
        lost = age - 7.5*(now - motion(t - age/7.5)) if now < t else 0
        a = round(x - 7*age + 6*lost)
        b = round(y - 2.19*age + .068*age**2 - .65*lost + 2*math.sin(1.6*age-t*4))
        r = round(4+age*.5)
        alpha = .90 * (1-age/22)**1.45
        disc(c, a, b, r, 'b9a1cb', alpha)
        disc(c, a-1, b-3, r-1, 'f1c6b9', alpha)
        disc(c, a+2, b-4, r*.64, 'ffe9cf', alpha*.82)


class Railway:
    def __init__(self, duration, motion):
        self.duration = duration
        self.motion = motion
        self.sky = sky()
        self.ridges = mountains()
        self.town = village()
        self.coach = carriage()
        self.engine = locomotive()
        self.image, self.ctx = layer(640, HEIGHT)

    def frame(self, t, beat):
        c = self.ctx
        travel_time = self.motion(t)
        paste(c, self.sky, 0, 0)
        for i in range(17):
            x, y = (i*209+62) % 640, 19 + (i*71) % 25
            a = math.sin(t*2.4+i*5.2)**8
            rect(c, x, y-2, 1, 5, LAMP, a)
            rect(c, x-1, y, 3, 1, LAMP, a)
        for image, speed in ((self.ridges, 3.5), (self.town, 15)):
            x = -(round(travel_time*speed) % image.get_width())
            paste(c, image, x, 0)
            if x + image.get_width() < 640:
                paste(c, image, x + image.get_width(), 0)
        engine_x = round(188 + 105*(travel_time/self.duration) + 8*math.sin(travel_time*.36))
        travel = travel_time * 92
        for x in range(engine_x-128, -129, -128):
            paste(c, self.coach, x, RAIL-43)
        head_x, head_y = engine_x+186, RAIL-26
        polygon(c, [(head_x, head_y), (head_x+119, head_y-17),
                    (head_x+119, head_y+19)], 'ffe484', .14 + beat*.055)
        smoke(c, engine_x+160, RAIL-53, t, self.motion)
        paste(c, self.engine, engine_x, RAIL-56)
        driving_wheels(c, engine_x+100, RAIL-10, (travel+engine_x)/10)
        glow(c, head_x, head_y, 22+beat*8, 'ffd56d', .7)
        rect(c, head_x-3, head_y-1, 5, 2, 'ffffe7')
        rect(c, 0, RAIL, 640, HEIGHT-RAIL, INK)
        rect(c, 0, RAIL, 640, 1, 'ffc276')
        rect(c, 0, RAIL+2, 640, 2, STEEL)
        for x in range(-(round(travel) % 16), 640, 16):
            rect(c, x, RAIL+4, 11, 2, '4b3049')
        rect(c, 0, RAIL+7, 640, 1, '392745')
        return self.image
