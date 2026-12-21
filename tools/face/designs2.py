"""20 neon-on-black faces: 10 digital (D) and 10 analog (A), simple to busy, all with AM/PM.
python -X utf8 designs2.py <out dir>   (run from tools/face)

Colours: neon orange, pink, yellow, green and white only, on pure black. The watch draws hours in 12-hour form
when it is set to 12-hour time (app: Watch face tab -> "12-hour AM/PM", AT+SHM:12); AM/PM is show code 6
(image 0 = AM, 1 = PM, checked on a market face).
"""
import math, os, random, sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter
from facelib import *
from designs import Canvas, battery_set, week, S

BLACK = (0, 0, 0)
ORANGE = (255, 140, 0)
PINK = (255, 45, 170)
YELLOW = (235, 255, 0)
GREEN = (57, 255, 20)
WHITE = (255, 255, 255)


def dim(c, k):
    return tuple(int(v * k) for v in c)


# ---------------------------------------------------------------- glyph helpers

def glow_glyphs(chars, fnt, color, radius=4, strength=1.6, pad=None, core=WHITE, core_mix=0.35):
    """Neon tube look: a blurred halo plus a slightly whitened core, all inside the (black) cell."""
    pad = radius + 1 if pad is None else pad
    plain = text_glyphs(chars, fnt, color, BLACK, pad=(pad, pad))
    out = []
    for im in plain.images:
        halo = im.filter(ImageFilter.GaussianBlur(radius))
        halo = halo.point(lambda v: min(255, int(v * strength)))
        hot = Image.blend(im, Image.new('RGB', im.size, core), core_mix)
        mask = im.convert('L').point(lambda v: 255 if v > 60 else int(v * 4))
        lit = Image.composite(hot, im, mask)
        out.append(ImageChops.lighter(halo, lit))
    return Glyphs(out)


SEG = {'0': 'abcdef', '1': 'bc', '2': 'abged', '3': 'abgcd', '4': 'fgbc', '5': 'afgcd', '6': 'afgedc',
       '7': 'abc', '8': 'abcdefg', '9': 'abcdfg', '-': 'g', '.': '', '/': '', ':': ''}


def seg_glyphs(chars, w, h, color, t=None, ghost=0.10, glow=2):
    """Seven-segment LCD digits with faint unlit segments (the 'ghost 8')."""
    t = t or max(3, w // 6)
    out = []
    for ch in chars:
        im = Image.new('RGB', (w * S, h * S), BLACK)
        d = ImageDraw.Draw(im)
        T = t * S; Wd = w * S; Hd = h * S; m = T // 2 + S
        segs = {'a': (m + T // 2, m, Wd - m - T // 2, m + T), 'd': (m + T // 2, Hd - m - T, Wd - m - T // 2, Hd - m),
                'g': (m + T // 2, Hd // 2 - T // 2, Wd - m - T // 2, Hd // 2 + T // 2),
                'f': (m, m + T // 2, m + T, Hd // 2 - T // 2), 'b': (Wd - m - T, m + T // 2, Wd - m, Hd // 2 - T // 2),
                'e': (m, Hd // 2 + T // 2, m + T, Hd - m - T // 2), 'c': (Wd - m - T, Hd // 2 + T // 2, Wd - m, Hd - m - T // 2)}
        for k, box in (segs.items() if ch != ':' else []):
            lit = k in SEG.get(ch, '')
            d.rounded_rectangle(box, radius=T // 2, fill=color if lit else dim(color, ghost))
        if ch in '.:':
            r = T * 0.7
            for cy in ((Hd - m - r,) if ch == '.' else (Hd * 0.33, Hd * 0.67)):
                d.ellipse((Wd / 2 - r, cy - r, Wd / 2 + r, cy + r), fill=color)
        if ch == '/':
            d.line((Wd - m, m, m, Hd - m), fill=color, width=T)
        im = im.resize((w, h), Image.LANCZOS)
        if glow:
            im = ImageChops.lighter(im, im.filter(ImageFilter.GaussianBlur(glow)).point(lambda v: min(255, int(v * 1.4))))
        out.append(im)
    return Glyphs(out)


def plain(chars, name, size, color):
    return text_glyphs(chars, font(name, size), color, BLACK, pad=(0, 0))


def ampm(name, size, color, glow=0):
    if glow:
        return glow_glyphs(['AM', 'PM'], font(name, size), color, radius=glow)
    return text_glyphs(['AM', 'PM'], font(name, size), color, BLACK, pad=(1, 0))


def wk(name, size, color):
    return week(font(name, size), color, BLACK)


def batt(color, w=30, h=13, segments=None):
    return battery_set(w, h, dim(WHITE, 0.85), color, BLACK, low=PINK if color != PINK else ORANGE, segments=segments)


def bt():
    ims = []
    for on in (0, 1):
        im = Image.new('RGB', (14 * S, 16 * S), BLACK); d = ImageDraw.Draw(im)
        c = (60, 140, 255) if on else (70, 70, 70)
        c = WHITE if on else (70, 70, 70)
        pts = [(4, 4.5), (10, 11.5), (7, 14.5), (7, 1.5), (10, 4.5), (4, 11.5)]
        d.line([(x * S, y * S) for x, y in pts], fill=c, width=int(1.6 * S))
        ims.append(im.resize((14, 16), Image.LANCZOS))
    return Glyphs(ims)


def time_row(bg, cx, y, hg, mg, colon, gap=2):
    """hh:mm centred on cx. The colon is stamped into the background. Returns the two elements."""
    gw = hg.size[0]
    cw = colon.width
    total = 4 * gw + cw + 2 * gap
    x0 = cx - total // 2
    bg.paste(colon, (x0 + 2 * gw + gap, y + (hg.size[1] - colon.height) // 2))
    return [digits(HOUR, x0, y, hg), digits(MINUTE, x0 + 2 * gw + cw + 2 * gap, y, mg)]


def colon_img(glyphs_like, color, size, name='bahnschrift.ttf', glow=0):
    g = glow_glyphs([':'], font(name, size), color, radius=glow) if glow else plain([':'], name, size, color)
    return g.images[0]


def stamp(bg, im, x, y):
    bg.paste(im, (x, y))


def glow_bg(c, radius=5, strength=1.5):
    """Make everything already drawn on a Canvas glow."""
    im = c.im
    halo = im.filter(ImageFilter.GaussianBlur(radius * S)).point(lambda v: min(255, int(v * strength)))
    c.im = ImageChops.lighter(im, halo)
    c.d = ImageDraw.Draw(c.im)


DATA = DATA_CHARS


# ================================================================ DIGITAL

def d01_neon_mono():   # simple
    bg = Canvas(BLACK).done()
    g = glow_glyphs(DIGITS, font('segoeuil.ttf', 68), WHITE, radius=4, strength=1.2, core_mix=0)
    els = time_row(bg, 120, 92, g, g, colon_img(g, ORANGE, 62, 'segoeuil.ttf', glow=4))
    els.append(by_value(AMPM, 120 - 14, 196, ampm('bahnschrift.ttf', 16, ORANGE, glow=3)))
    els[-1].x = 120 - els[-1].glyphs.size[0] // 2
    return 'D01 Neon Mono', bg, els


def d02_orange_stack():   # simple
    c = Canvas(BLACK)
    c.rect((30, 136, 150, 139), ORANGE)
    bg = c.done()
    h = glow_glyphs(DIGITS, font('seguibl.ttf', 80), ORANGE, radius=5)
    m = glow_glyphs(DIGITS, font('seguibl.ttf', 80), WHITE, radius=3, strength=1.1, core_mix=0)
    ap = ampm('bahnschrift.ttf', 18, PINK, glow=3)
    return 'D02 Orange Stack', bg, [digits(HOUR, 20, 18, h), digits(MINUTE, 20, 142, m),
                                     by_value(AMPM, 168, 40, ap), by_value(WEEKDAY, 168, 72, wk('bahnschrift.ttf', 16, YELLOW))]


def d03_pink_glow():   # medium
    c = Canvas(BLACK)
    c.arc(120, 140, 112, 305, 415, dim(PINK, 0.6), 2)
    c.arc(120, 140, 112, 125, 235, dim(PINK, 0.6), 2)
    bg = c.done()
    g = glow_glyphs(DIGITS, font('bahnschrift.ttf', 54), PINK, radius=6, strength=1.8)
    els = time_row(bg, 120, 86, g, g, colon_img(g, PINK, 50, glow=5))
    els += [by_value(AMPM, 102, 60, ampm('bahnschrift.ttf', 15, WHITE)),
            by_value(WEEKDAY, 66, 178, wk('bahnschrift.ttf', 16, WHITE)),
            digits(DAY, 150, 177, plain(DIGITS, 'bahnschrift.ttf', 18, YELLOW)),
            by_value(BATTERY, 105, 222, batt(GREEN))]
    els[2].x = 120 - els[2].glyphs.size[0] // 2
    els[3].x = 140 - els[3].glyphs.size[0]
    return 'D03 Pink Glow', bg, els


def d04_lime_dashboard():   # busy
    c = Canvas(BLACK)
    tiles = [((10, 146, 116, 206), ORANGE), ((124, 146, 230, 206), PINK), ((10, 212, 116, 272), GREEN), ((124, 212, 230, 272), YELLOW)]
    for box, col in tiles:
        c.rect(box, None, r=12, outline=col, width=2)
    c.steps(26, 164, 6, ORANGE); c.flame(140, 164, 7, PINK); c.heart(26, 230, 6, GREEN)
    c.text((140, 222), 'BATT', 'bahnschrift.ttf', 10, YELLOW, anchor='lm')
    c.text((36, 164), 'STEPS', 'bahnschrift.ttf', 10, ORANGE, anchor='lm')
    c.text((150, 164), 'KCAL', 'bahnschrift.ttf', 10, PINK, anchor='lm')
    c.text((36, 230), 'BPM', 'bahnschrift.ttf', 10, GREEN, anchor='lm')
    bg = c.done()
    t = glow_glyphs(DIGITS, font('bahnschrift.ttf', 48), GREEN, radius=4)
    val = lambda col: plain(DATA, 'bahnschrift.ttf', 22, col)
    pct = plain(DATA, 'bahnschrift.ttf', 22, YELLOW)
    els = time_row(bg, 106, 40, t, t, colon_img(t, GREEN, 44, glow=3))
    els += [by_value(AMPM, 198, 64, ampm('bahnschrift.ttf', 15, WHITE)),
            by_value(WEEKDAY, 14, 12, wk('bahnschrift.ttf', 15, WHITE)),
            digits(MONTH, 140, 12, plain(DATA, 'bahnschrift.ttf', 16, ORANGE)),
            digits(DAY, 172, 12, plain(DATA, 'bahnschrift.ttf', 16, ORANGE)),
            by_value(BLUETOOTH, 212, 12, bt()),
            digits(STEPS, 63, 176, val(WHITE), align=CENTER), digits(KCAL, 177, 176, val(WHITE), align=CENTER),
            digits(HEART, 63, 242, val(WHITE), align=CENTER), digits(BATT_PCT, 196, 242, pct, align=RIGHT),
            by_value(BATTERY, 140, 246, batt(YELLOW, 26, 12))]
    stamp(bg, plain(['/'], 'bahnschrift.ttf', 16, ORANGE).images[0], 162, 12)
    stamp(bg, plain(['%'], 'bahnschrift.ttf', 16, YELLOW).images[0], 200, 246)
    return 'D04 Lime Dashboard', bg, els


def d05_segment():   # medium
    c = Canvas(BLACK)
    c.rect((14, 60, 226, 172), None, r=14, outline=dim(GREEN, 0.35), width=2)
    c.text((24, 50), ' LCD ', 'consolab.ttf', 11, GREEN, anchor='lm')
    bg = c.done()
    big = seg_glyphs(DIGITS, 44, 86, GREEN, t=8)
    els = time_row(bg, 116, 73, big, big, seg_glyphs([':'], 16, 86, GREEN, t=8).images[0], gap=1)
    small = seg_glyphs(DATA, 16, 26, YELLOW, t=3, glow=1)
    els += [by_value(AMPM, 190, 44, ampm('consolab.ttf', 13, GREEN)),
            by_value(WEEKDAY, 30, 196, wk('consolab.ttf', 18, ORANGE)),
            digits(MONTH, 110, 194, small), digits(DAY, 160, 194, small),
            digits(SECOND, 120, 236, seg_glyphs(DIGITS, 14, 24, PINK, t=3, glow=1), align=CENTER)]
    stamp(bg, small.images[11], 143, 194)
    return 'D05 Segment', bg, els


def d06_big_hour():   # simple-medium
    bg = Canvas(BLACK).done()
    h = glow_glyphs(DIGITS, font('impact.ttf', 150), ORANGE, radius=6, pad=6)
    m = glow_glyphs(DIGITS, font('impact.ttf', 52), WHITE, radius=2, strength=1.1, core_mix=0)
    s = plain(DIGITS, 'impact.ttf', 30, YELLOW)
    return 'D06 Big Hour', bg, [digits(HOUR, 4, 54, h), digits(MINUTE, 236, 18, m, align=RIGHT),
                                 digits(SECOND, 236, 82, s, align=RIGHT),
                                 by_value(AMPM, 186, 230, ampm('impact.ttf', 24, PINK, glow=3))]


def d07_cyber_grid():   # busy
    c = Canvas(BLACK)
    for y in range(120, 280, 16):
        c.line([(0, y), (240, y)], dim(PINK, 0.12), 1)
    for x in range(0, 241, 24):
        c.line([(x, 120), (x, 280)], dim(PINK, 0.12), 1)
    c.rect((8, 124, 232, 274), BLACK)
    for box, col in (((8, 124, 116, 196), YELLOW), ((124, 124, 232, 196), PINK), ((8, 202, 116, 274), PINK), ((124, 202, 232, 274), YELLOW)):
        c.rect(box, BLACK, outline=col, width=1)
        c.line([(box[0], box[1] + 10), (box[0] + 10, box[1])], col, 2)
    c.heart(22, 142, 6, PINK); c.steps(138, 142, 6, YELLOW); c.flame(22, 220, 7, YELLOW)
    c.text((34, 142), 'HR', 'consolab.ttf', 11, PINK, anchor='lm'); c.text((150, 142), 'STEP', 'consolab.ttf', 11, YELLOW, anchor='lm')
    c.text((34, 220), 'KCAL', 'consolab.ttf', 11, YELLOW, anchor='lm'); c.text((138, 220), 'PWR', 'consolab.ttf', 11, PINK, anchor='lm')
    bg = c.done()
    t = glow_glyphs(DIGITS, font('consolab.ttf', 50), YELLOW, radius=3)
    v = lambda col: plain(DATA, 'consolab.ttf', 22, col)
    els = time_row(bg, 98, 34, t, t, colon_img(t, PINK, 46, 'consolab.ttf', glow=3), gap=0)
    els += [by_value(AMPM, 200, 38, ampm('consolab.ttf', 16, PINK)),
            digits(SECOND, 200, 62, plain(DIGITS, 'consolab.ttf', 22, WHITE)),
            by_value(WEEKDAY, 14, 4, wk('consolab.ttf', 14, WHITE)),
            digits(DAY, 76, 6, plain(DIGITS, 'consolab.ttf', 15, WHITE)),
            by_value(BLUETOOTH, 216, 4, bt()),
            digits(HEART, 62, 160, v(WHITE), align=CENTER), digits(STEPS, 178, 160, v(WHITE), align=CENTER),
            digits(KCAL, 62, 238, v(WHITE), align=CENTER), digits(BATT_PCT, 196, 238, v(WHITE), align=RIGHT),
            by_value(BATTERY, 136, 242, batt(YELLOW, 24, 12, segments=4))]
    stamp(bg, plain(['%'], 'consolab.ttf', 18, PINK).images[0], 200, 241)
    return 'D07 Cyber Grid', bg, els


def d08_minimal_line():   # simple
    c = Canvas(BLACK)
    c.rect((40, 168, 200, 170), GREEN)
    glow_bg(c, 3)
    bg = c.done()
    t = plain(DIGITS, 'segoeuisl.ttf', 64, WHITE)
    els = time_row(bg, 120, 84, t, t, plain([':'], 'segoeuisl.ttf', 58, WHITE).images[0])
    els += [by_value(AMPM, 0, 182, ampm('segoeuisl.ttf', 16, GREEN)),
            by_value(WEEKDAY, 0, 182, wk('segoeuisl.ttf', 16, WHITE))]
    els[2].x = 196 - els[2].glyphs.size[0]; els[3].x = 44
    return 'D08 Minimal Line', bg, els


def d09_neon_rings():   # busy
    c = Canvas(BLACK)
    for r, col, frac in ((114, ORANGE, 0.72), (104, PINK, 0.55), (94, GREEN, 0.85)):
        c.arc(120, 140, r, 0, 360, dim(col, 0.18), 6)
        c.arc(120, 140, r, 0, 360 * frac, col, 6)
    c.steps(80, 170, 5, ORANGE); c.heart(120, 170, 5, PINK); c.flame(160, 170, 6, GREEN)
    bg = c.done()
    t = glow_glyphs(DIGITS, font('bahnschrift.ttf', 46), WHITE, radius=3, strength=1.1, core_mix=0)
    v = lambda col: plain(DATA, 'bahnschrift.ttf', 14, col)
    els = time_row(bg, 116, 104, t, t, colon_img(t, WHITE, 42), gap=1)
    els += [ampm_center(154, YELLOW, 11),
            by_value(WEEKDAY, 84, 76, wk('bahnschrift.ttf', 13, YELLOW)),
            digits(DAY, 134, 76, plain(DIGITS, 'bahnschrift.ttf', 14, YELLOW)),
            digits(STEPS, 80, 182, v(ORANGE), align=CENTER), digits(HEART, 120, 182, v(PINK), align=CENTER),
            digits(KCAL, 160, 182, v(GREEN), align=CENTER),
            by_value(BATTERY, 106, 222, batt(GREEN, 28, 12))]
    return 'D09 Neon Rings', bg, els


def d10_pixel_neon():   # busy
    c = Canvas(BLACK)
    rnd = random.Random(3)
    for _ in range(28):
        x, y = rnd.randrange(4, 236), rnd.randrange(4, 30)
        c.rect((x, y, x + 2, y + 2), rnd.choice([WHITE, YELLOW, PINK]))
    heart = ["01100110", "11111111", "11111111", "01111110", "00111100", "00011000"]
    for j, row in enumerate(heart):
        for i, b in enumerate(row):
            if b == '1':
                c.rect((20 + i * 3, 176 + j * 3, 23 + i * 3, 179 + j * 3), PINK)
    for x in range(0, 240, 10):
        c.rect((x, 268, x + 8, 276), GREEN if (x // 10) % 2 else ORANGE)
    c.text((20, 206), 'STEP', 'consolab.ttf', 11, YELLOW); c.text((20, 234), 'KCAL', 'consolab.ttf', 11, ORANGE)
    bg = c.done()
    from designs import pixel_glyphs, _mono
    h = pixel_glyphs(DIGITS, font('consolab.ttf', 13), GREEN, BLACK, 4)
    m = pixel_glyphs(DIGITS, font('consolab.ttf', 13), PINK, BLACK, 4)
    sm = pixel_glyphs(DATA, font('consolab.ttf', 11), WHITE, BLACK, 2)
    gw = h.size[0]
    x0 = 120 - (4 * gw + 12) // 2
    for yy in (62, 86):
        stamp(bg, Image.new('RGB', (8, 8), YELLOW), x0 + 2 * gw + 2, yy)
    els = [digits(HOUR, x0, 44, h), digits(MINUTE, x0 + 2 * gw + 12, 44, m),
           by_value(AMPM, 0, 122, Glyphs([_mono(i, YELLOW, BLACK).resize((i.width * 2, i.height * 2), Image.NEAREST)
                                           for i in text_glyphs(['AM', 'PM'], font('consolab.ttf', 10), YELLOW, BLACK).images])),
           by_value(WEEKDAY, 20, 148, Glyphs([_mono(i, WHITE, BLACK) for i in wk('consolab.ttf', 15, WHITE).images])),
           digits(DAY, 82, 146, pixel_glyphs(DIGITS, font('consolab.ttf', 9), ORANGE, BLACK, 2)),
           digits(HEART, 52, 176, sm), digits(STEPS, 62, 204, sm), digits(KCAL, 62, 232, sm),
           by_value(BATTERY, 176, 148, battery_set(40, 16, WHITE, GREEN, BLACK, low=PINK, segments=5))]
    els[2].x = 120 - els[2].glyphs.size[0] // 2
    return 'D10 Pixel Neon', bg, els


# ================================================================ ANALOG

def dial_numbers(c, nums, r, name, size, color):
    for k, n in nums.items():
        a = math.radians(k * 30)
        c.text((120 + math.sin(a) * r, 140 - math.cos(a) * r), n, name, size, color, anchor='mm')


def hands(hc, mc, sc, hl=56, ml=88, sl=102, hw=8, mw=6, shape='bar', hub=5):
    return [hand(HOUR, make_hand(hl, 10, hw, hc, BLACK, shape=shape)),
            hand(MINUTE, make_hand(ml, 12, mw, mc, BLACK, shape=shape)),
            hand(SECOND, make_hand(sl, 22, 2, sc, BLACK, shape='bar', hub=hub, hub_color=sc))]


def ampm_center(y, color, size=13, name='bahnschrift.ttf', glow=0):
    e = by_value(AMPM, 0, y, ampm(name, size, color, glow=glow))
    e.x = 120 - e.glyphs.size[0] // 2
    return e


def a01_pure_minimal():   # simple
    c = Canvas(BLACK)
    for i in range(12):
        a = math.radians(i * 30); r = 104
        s = 4 if i % 3 == 0 else 2.2
        c.ellipse((120 + math.sin(a) * r - s, 140 - math.cos(a) * r - s, 120 + math.sin(a) * r + s, 140 - math.cos(a) * r + s), WHITE)
    glow_bg(c, 3)
    bg = c.done()
    return 'A01 Pure Minimal', bg, [ampm_center(182, ORANGE, glow=2)] + hands(WHITE, WHITE, ORANGE)


def a02_orange_sport():   # busy
    c = Canvas(BLACK)
    c.ticks(120, 140, 117, 60, 5, dim(ORANGE, 0.7), 1, every=5, long=(12, 3))
    dial_numbers(c, {i: str(i * 5 if i else 60) for i in range(12) if i != 6}, 96, 'bahnschrift.ttf', 11, ORANGE)
    for cx, cy, col in ((120, 86, YELLOW), (78, 150, PINK), (162, 150, GREEN)):
        c.ellipse((cx - 24, cy - 24, cx + 24, cy + 24), outline=col, width=2)
    c.steps(120, 74, 5, YELLOW); c.heart(78, 139, 5, PINK); c.flame(162, 139, 6, GREEN)
    c.rect((104, 196, 136, 216), None, r=3, outline=ORANGE, width=1)
    bg = c.done()
    v = lambda col: plain(DATA, 'bahnschrift.ttf', 12, col)
    els = [digits(STEPS, 120, 86, v(WHITE), align=CENTER), digits(HEART, 78, 150, v(WHITE), align=CENTER),
           digits(KCAL, 162, 150, v(WHITE), align=CENTER),
           digits(DAY, 120, 199, plain(DIGITS, 'bahnschrift.ttf', 14, ORANGE), align=CENTER),
           ampm_center(222, WHITE, 12), by_value(BATTERY, 105, 238, batt(ORANGE, 30, 12))]
    return 'A02 Orange Sport', bg, els + hands(WHITE, WHITE, ORANGE, shape='sword', hw=10, mw=8)


def a03_pink_elegance():   # simple
    c = Canvas(BLACK)
    dial_numbers(c, {i: str(i if i else 12) for i in range(12)}, 98, 'georgia.ttf', 20, PINK)
    glow_bg(c, 3, 1.3)
    c.rect((164, 129, 196, 151), None, r=3, outline=dim(PINK, 0.8), width=1)
    bg = c.done()
    return 'A03 Pink Elegance', bg, [digits(DAY, 180, 132, plain(DIGITS, 'georgia.ttf', 14, WHITE), align=CENTER),
                                      ampm_center(186, PINK, 12, 'georgia.ttf')] + \
        hands(WHITE, WHITE, PINK, hl=54, ml=86, shape='sword', hw=9, mw=7)


def a04_green_radar():   # medium
    c = Canvas(BLACK)
    for r in (36, 72, 108):
        c.ellipse((120 - r, 140 - r, 120 + r, 140 + r), outline=dim(GREEN, 0.45), width=1)
    c.line([(12, 140), (228, 140)], dim(GREEN, 0.3), 1); c.line([(120, 32), (120, 248)], dim(GREEN, 0.3), 1)
    for k in range(30):
        c.d.pieslice([(120 - 108) * S, (140 - 108) * S, (120 + 108) * S, (140 + 108) * S], -90 + k, -89 + k, fill=dim(GREEN, 0.25 * (1 - k / 30)))
    c.ticks(120, 140, 116, 12, 8, GREEN, 2)
    c.heart(66, 226, 5, PINK)
    bg = c.done()
    return 'A04 Green Radar', bg, [digits(HEART, 78, 220, plain(DATA, 'consolab.ttf', 14, WHITE)),
                                    by_value(AMPM, 148, 214, ampm('consolab.ttf', 13, GREEN)),
                                    by_value(WEEKDAY, 22, 20, wk('consolab.ttf', 13, GREEN)),
                                    digits(DAY, 218, 20, plain(DIGITS, 'consolab.ttf', 14, GREEN), align=RIGHT)] + \
        hands(GREEN, GREEN, YELLOW, shape='needle', hw=10, mw=8)


def a05_yellow_racing():   # busy
    c = Canvas(BLACK)
    c.ticks(120, 140, 117, 60, 6, dim(YELLOW, 0.6), 1, every=5, long=(14, 4))
    dial_numbers(c, {0: '12', 3: '3', 6: '6', 9: '9'}, 88, 'impact.ttf', 30, YELLOW)
    for cx, col in ((70, ORANGE), (170, PINK)):
        c.ellipse((cx - 22, 118, cx + 22, 162), outline=col, width=2)
    c.text((70, 128), 'STEP', 'bahnschrift.ttf', 8, ORANGE, anchor='mm'); c.text((170, 128), 'BPM', 'bahnschrift.ttf', 8, PINK, anchor='mm')
    c.text((120, 190), 'KCAL', 'bahnschrift.ttf', 8, YELLOW, anchor='mm')
    bg = c.done()
    v = plain(DATA, 'bahnschrift.ttf', 12, WHITE)
    return 'A05 Yellow Racing', bg, [digits(STEPS, 70, 138, v, align=CENTER), digits(HEART, 170, 138, v, align=CENTER),
                                      digits(KCAL, 120, 197, v, align=CENTER), ampm_center(92, YELLOW, 12),
                                      by_value(WEEKDAY, 84, 72, wk('bahnschrift.ttf', 12, WHITE)),
                                      digits(DAY, 136, 72, plain(DIGITS, 'bahnschrift.ttf', 13, ORANGE))] + \
        hands(YELLOW, YELLOW, ORANGE, shape='sword', hw=11, mw=9)


def a06_chrono_white():   # busy
    c = Canvas(BLACK)
    c.ticks(120, 140, 117, 60, 5, WHITE, 1, every=5, long=(11, 3))
    for cx, cy, col in ((120, 84, GREEN), (72, 146, PINK), (168, 146, ORANGE)):
        c.ellipse((cx - 23, cy - 23, cx + 23, cy + 23), outline=dim(WHITE, 0.5), width=1)
        c.arc(cx, cy, 23, 0, 360, col, 2)
    c.text((120, 74), 'BPM', 'bahnschrift.ttf', 8, GREEN, anchor='mm')
    c.text((72, 136), 'STEP', 'bahnschrift.ttf', 8, PINK, anchor='mm')
    c.text((168, 136), 'BAT %', 'bahnschrift.ttf', 8, ORANGE, anchor='mm')
    c.rect((78, 196, 162, 216), None, r=3, outline=WHITE, width=1)
    bg = c.done()
    v = plain(DATA, 'bahnschrift.ttf', 12, WHITE)
    return 'A06 Chrono White', bg, [digits(HEART, 120, 84, v, align=CENTER), digits(STEPS, 72, 146, v, align=CENTER),
                                     digits(BATT_PCT, 168, 146, v, align=CENTER),
                                     by_value(WEEKDAY, 82, 199, wk('bahnschrift.ttf', 11, YELLOW)),
                                     digits(DAY, 157, 200, plain(DIGITS, 'bahnschrift.ttf', 12, WHITE), align=RIGHT),
                                     ampm_center(222, ORANGE, 12), by_value(BLUETOOTH, 113, 240, bt())] + \
        hands(WHITE, WHITE, ORANGE, hw=7, mw=5)


def a07_arc_minimal():   # simple
    c = Canvas(BLACK)
    for i in range(4):
        a = math.radians(i * 90); r0, r1 = 112, 94
        c.line([(120 + math.sin(a) * r0, 140 - math.cos(a) * r0), (120 + math.sin(a) * r1, 140 - math.cos(a) * r1)], ORANGE, 5)
    glow_bg(c, 4, 1.6)
    bg = c.done()
    return 'A07 Arc Minimal', bg, [ampm_center(178, WHITE, 12)] + hands(WHITE, WHITE, PINK, hl=60, ml=98, sl=108, hw=5, mw=3)


def a08_multicolor():   # medium
    c = Canvas(BLACK)
    cols = [ORANGE, PINK, YELLOW, GREEN, WHITE]
    for i in range(12):
        a = math.radians(i * 30); r0, r1 = 112, 96 if i % 3 else 88
        c.line([(120 + math.sin(a) * r0, 140 - math.cos(a) * r0), (120 + math.sin(a) * r1, 140 - math.cos(a) * r1)], cols[i % 5], 5 if i % 3 == 0 else 3)
    glow_bg(c, 3, 1.4)
    bg = c.done()
    return 'A08 Multicolor', bg, [by_value(WEEKDAY, 0, 182, wk('bahnschrift.ttf', 14, YELLOW)),
                                   digits(DAY, 0, 182, plain(DIGITS, 'bahnschrift.ttf', 15, GREEN)),
                                   ampm_center(80, PINK, 13)] + hands(WHITE, WHITE, ORANGE, hw=8, mw=6)


def a09_hybrid():   # busy
    c = Canvas(BLACK)
    c.ticks(120, 140, 117, 60, 4, dim(WHITE, 0.6), 1, every=5, long=(10, 3))
    c.rect((62, 188, 178, 222), None, r=8, outline=PINK, width=1)
    c.steps(36, 92, 5, YELLOW); c.heart(198, 92, 5, GREEN)
    bg = c.done()
    t = plain(DIGITS, 'consolab.ttf', 22, PINK)
    gw = t.size[0]
    x0 = 120 - (4 * gw + 10) // 2 - 12
    stamp(bg, plain([':'], 'consolab.ttf', 22, PINK).images[0], x0 + 2 * gw - 1, 193)
    v = lambda col: plain(DATA, 'consolab.ttf', 13, col)
    return 'A09 Hybrid', bg, [digits(HOUR, x0, 193, t), digits(MINUTE, x0 + 2 * gw + 10, 193, t),
                               by_value(AMPM, x0 + 4 * gw + 14, 197, ampm('consolab.ttf', 12, WHITE)),
                               digits(STEPS, 48, 86, v(YELLOW)), digits(HEART, 188, 86, v(GREEN), align=RIGHT),
                               by_value(WEEKDAY, 80, 58, wk('consolab.ttf', 12, ORANGE)),
                               digits(DAY, 140, 58, plain(DIGITS, 'consolab.ttf', 13, ORANGE)),
                               by_value(BATTERY, 105, 236, batt(GREEN, 30, 12))] + hands(WHITE, WHITE, YELLOW, hw=8, mw=6)


def a10_glow_orbit():   # medium
    c = Canvas(BLACK)
    for k in range(120):
        t0 = k * 3
        f = k / 120
        col = tuple(int(a + (b - a) * f) for a, b in zip(PINK, ORANGE))
        c.arc(120, 140, 108, t0, t0 + 3.5, col, 4)
    glow_bg(c, 6, 1.8)
    c.ellipse((116, 28, 124, 36), WHITE)
    bg = c.done()
    return 'A10 Glow Orbit', bg, [by_value(WEEKDAY, 0, 184, wk('bahnschrift.ttf', 14, WHITE)),
                                   digits(DAY, 0, 184, plain(DIGITS, 'bahnschrift.ttf', 15, ORANGE)),
                                   ampm_center(82, PINK, 13, glow=2)] + hands(WHITE, WHITE, YELLOW, hw=8, mw=6, shape='sword')


def center_pair(els, a, b, y=None, gap=6):
    """Centre a weekday + day pair on x=120."""
    wa, wb = els[a].glyphs.size[0], els[b].glyphs.size[0] * 2
    x0 = 120 - (wa + gap + wb) // 2
    els[a].x = x0; els[b].x = x0 + wa + gap


FACES = [d01_neon_mono, d02_orange_stack, d03_pink_glow, d04_lime_dashboard, d05_segment, d06_big_hour, d07_cyber_grid,
         d08_minimal_line, d09_neon_rings, d10_pixel_neon,
         a01_pure_minimal, a02_orange_sport, a03_pink_elegance, a04_green_radar, a05_yellow_racing, a06_chrono_white,
         a07_arc_minimal, a08_multicolor, a09_hybrid, a10_glow_orbit]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    SAMPLE['ampm'] = 0
    cells = []
    for fn in FACES:
        name, bg, els = fn()
        if fn in (a08_multicolor, a10_glow_orbit):
            center_pair(els, 0, 1)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        if bad:
            print(name, 'OUT OF SCREEN', bad); continue
        prev, size = build(bg, els, os.path.join(out, name + '.bin'))
        full = render(bg, els)
        full.save(os.path.join(out, name + '.png'))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{name:22s} {size:7d} B  elements={len(els):2d}  ' + ('OK' if not warn else f'BOX {warn[:2]}'))
        cells.append((name, full))
    cols = 5
    sheet = Image.new('RGB', (cols * 250, 4 * 305), (40, 40, 40))
    d = ImageDraw.Draw(sheet)
    for i, (n, im) in enumerate(cells):
        x, y = (i % cols) * 250 + 5, (i // cols) * 305 + 5
        sheet.paste(im, (x, y)); d.text((x, y + 284), n, fill=(255, 255, 255))
    sheet.save(os.path.join(out, 'sheet.png'))
