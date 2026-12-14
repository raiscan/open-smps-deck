"""Drawing primitives in 1920 by 1080 design coordinates."""

from functools import lru_cache

import cairo


@lru_cache(maxsize=256)
def rgb(colour):
    return tuple(v / 255 for v in bytes.fromhex(colour))


def pen(ctx, colour, alpha=1):
    if isinstance(colour, str):
        ctx.set_source_rgba(*rgb(colour), alpha)
    else:
        ctx.set_source(colour)


def rect(ctx, x, y, w, h, colour, alpha=1):
    pen(ctx, colour, alpha)
    ctx.rectangle(x, y, w, h)
    ctx.fill()


def line(ctx, points, colour, width=1, alpha=1):
    pen(ctx, colour, alpha)
    ctx.set_line_width(width)
    ctx.move_to(*points[0])
    for p in points[1:]:
        ctx.line_to(*p)
    ctx.stroke()


def polygon(ctx, points, colour, alpha=1):
    pen(ctx, colour, alpha)
    ctx.move_to(*points[0])
    for p in points[1:]:
        ctx.line_to(*p)
    ctx.close_path()
    ctx.fill()


def gradient(y, h, stops):
    fill = cairo.LinearGradient(0, y, 0, y + h)
    for pos, colour in stops:
        fill.add_color_stop_rgb(pos, *rgb(colour))
    return fill


def glow(ctx, x, y, radius, colour, alpha):
    fill = cairo.RadialGradient(x, y, 0, x, y, radius)
    fill.add_color_stop_rgba(0, *rgb(colour), alpha)
    fill.add_color_stop_rgba(.55, *rgb(colour), alpha * .22)
    fill.add_color_stop_rgba(1, *rgb(colour), 0)
    rect(ctx, x - radius, y - radius, 2 * radius, 2 * radius, fill)


def text(ctx, x, y, value, size, colour, align=0, font='Fira Sans', tracking=0,
         limit=None, weight=cairo.FONT_WEIGHT_BOLD):
    if not value:
        return
    ctx.save()
    ctx.select_font_face(font, cairo.FONT_SLANT_NORMAL, weight)
    ctx.set_font_size(size)
    pen(ctx, colour)
    letters = list(value) if tracking else [value]
    steps = [ctx.text_extents(s).x_advance + tracking for s in letters]
    width = sum(steps) - tracking
    ctx.translate(x, y)
    if limit and width > limit:
        ctx.scale(limit / width, 1)
    offset = -width * align
    for s, step in zip(letters, steps):
        ctx.move_to(offset, 0)
        ctx.show_text(s)
        offset += step
    ctx.restore()


def paste(ctx, image, x, y, scale=1, alpha=1):
    ctx.save()
    ctx.translate(x, y)
    ctx.scale(scale, scale)
    ctx.set_source_surface(image)
    ctx.get_source().set_filter(cairo.FILTER_NEAREST)
    ctx.rectangle(0, 0, image.get_width(), image.get_height())
    ctx.clip()
    ctx.paint_with_alpha(alpha)
    ctx.restore()
