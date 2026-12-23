"""16 faces in the styles of popular smartwatch layouts (original designs, not copies): 8 layouts x 2 themes.
python -X utf8 designs3.py <out dir>   (run from tools/face)

Only data this watch can show live is used (time, date, weekday, seconds, AM/PM, heart rate, steps, kcal,
battery, Bluetooth, hands). Rings, rulers and graphs are decoration.
"""
import math, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont
from facelib import *
from designs import Canvas, S
from designs2 import BLACK, WHITE, dim, glow_glyphs

DATA = DATA_CHARS


def vfont(name, size, var=None):
    f = ImageFont.truetype(os.path.join(FONTS, name), size)
    if var:
        f.set_variation_by_name(var)
    return f


def tg(chars, fnt, fg, bg, pad=(0, 0)):
    return text_glyphs(chars, fnt, fg, bg, pad=pad)


def stretch(g, fy):
    return Glyphs([im.resize((im.width, int(im.height * fy)), Image.LANCZOS) for im in g.images])


def wk(fnt, fg, bg, upper=True):
    cn = vfont('msyhbd.ttc', max(10, int(fnt.size * 0.9)))
    names = WEEK_CN + [n if upper else n.title() for n in WEEK_EN]
    fonts = [cn] * 7 + [fnt] * 7
    boxes = [f.getbbox(n) for f, n in zip(fonts, names)]
    cw, ch = (v + 2 for v in week_cell(cn, fnt, names[7:]))
    out = []
    for f, n, b in zip(fonts, names, boxes):
        im = Image.new('RGB', (cw, ch), bg)
        # Whole pixels in y: at a half pixel Pillow cuts off the top row of the letters.
        ImageDraw.Draw(im).text(((cw - (b[2] - b[0])) / 2 - b[0], (ch - (b[3] - b[1])) // 2 - b[1]), n, font=f, fill=fg)
        out.append(im)
    return Glyphs(out)


def trim(g, n):
    """The same images without n empty columns on each side."""
    return Glyphs([im.crop((n, 0, im.width - n, im.height)) for im in g.images])


def ampm_g(fnt, fg, bg):
    return tg(['AM', 'PM'], fnt, fg, bg, pad=(1, 0))


def gauge_set(w, h, color, track, bg, start=-120, sweep=240, width=7, dot=True):
    """11 battery images drawn as an arc gauge (0..100 %)."""
    out = []
    r = min(w / 2, h * 0.9) - width / 2 - 1
    cx, cy = w / 2, r + width / 2 + 1
    for i in range(11):
        im = Image.new('RGB', (w * S, h * S), bg)
        d = ImageDraw.Draw(im)
        box = [(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S]
        d.arc(box, start - 90, start + sweep - 90, fill=track, width=width * S)
        end = start + sweep * i / 10
        if i:
            d.arc(box, start - 90, end - 90, fill=color, width=width * S)
        if dot:
            a = math.radians(end)
            px, py = cx + math.sin(a) * r, cy - math.cos(a) * r
            rr = width * 0.8
            d.ellipse(((px - rr) * S, (py - rr) * S, (px + rr) * S, (py + rr) * S), fill=color, outline=bg, width=S)
        out.append(im.resize((w, h), Image.LANCZOS))
    return Glyphs(out)


def ring_set(d_, color, track, bg, width=5):
    """11 battery images drawn as a full ring."""
    return gauge_set(d_, d_, color, track, bg, start=0, sweep=360, width=width, dot=False)


def centred(e, cx):
    e.x = cx - e.glyphs.size[0] // 2
    return e


def time_pair(bg, cx, y, g, colon, gap=1):
    gw = g.size[0]
    total = 4 * gw + colon.width + 2 * gap
    x0 = cx - total // 2
    bg.paste(colon, (x0 + 2 * gw + gap, y + (g.size[1] - colon.height) // 2))
    return [digits(HOUR, x0, y, g), digits(MINUTE, x0 + 2 * gw + colon.width + 2 * gap, y, g)], x0 + total


def runner(c, cx, cy, s, col):
    """Simple running figure (generic)."""
    c.ellipse((cx + 0.1 * s - 0.22 * s, cy - s - 0.22 * s, cx + 0.1 * s + 0.22 * s, cy - s + 0.22 * s), col)
    w = max(1, int(s * 0.22))
    c.line([(cx, cy - 0.7 * s), (cx - 0.15 * s, cy + 0.1 * s)], col, w)
    c.line([(cx - 0.15 * s, cy + 0.1 * s), (cx + 0.35 * s, cy + 0.45 * s), (cx + 0.2 * s, cy + s)], col, w)
    c.line([(cx - 0.15 * s, cy + 0.1 * s), (cx - 0.45 * s, cy + 0.55 * s), (cx - 0.8 * s, cy + 0.5 * s)], col, w)
    c.line([(cx - 0.05 * s, cy - 0.55 * s), (cx + 0.45 * s, cy - 0.25 * s), (cx + 0.7 * s, cy - 0.5 * s)], col, w)
    c.line([(cx - 0.05 * s, cy - 0.55 * s), (cx - 0.5 * s, cy - 0.35 * s), (cx - 0.65 * s, cy - 0.05 * s)], col, w)


# ================================================================ 1. modular dashboard

def modular(t):
    CARD = t['card']
    c = Canvas(BLACK)
    for side in (8, 232):
        for k, y in enumerate(range(58, 262, 6)):
            L = 8 if k % 5 == 0 else 4
            x0 = side if side < 120 else side - L
            c.line([(x0, y), (x0 + L, y)], dim(WHITE, 0.55 if k % 5 == 0 else 0.3), 1)
    c.rect((4, 108, 12, 140), t['a1'], r=4); c.rect((228, 150, 236, 182), t['a1'], r=4)
    c.rect((22, 118, 218, 196), CARD, r=16)
    c.text((134, 138), t['card_label'], t['ui'], 15, WHITE, anchor='lm')
    for cx, col in ((52, t['a2']), (120, t['a3']), (188, t['a4'])):
        c.ellipse((cx - 28, 202, cx + 28, 258), CARD)
    c.heart(52, 214, 5, t['a2'])
    c.flame(120, 214, 6, t['a3'])
    c.text((52, 251), 'BPM', t['ui'], 8, t['a2'], anchor='mm')
    c.text((120, 251), 'KCAL', t['ui'], 8, t['a3'], anchor='mm')
    c.arc(188, 230, 23, 0, 360, dim(t['a4'], 0.35), 3); c.arc(188, 230, 23, 0, 250, t['a4'], 3)
    c.text((28, 266), t['corner_l'], t['ui'], 9, t['a1'], anchor='lm')
    c.text((212, 266), t['corner_r'], t['ui'], 9, t['a1'], anchor='rm')
    c.text((28, 14), t['corner_tl'], t['ui'], 9, dim(WHITE, 0.6), anchor='lm')
    c.text((212, 14), t['corner_tr'], t['ui'], 9, dim(WHITE, 0.6), anchor='rm')
    bg = c.done()
    big = tg(DIGITS, t['time_font'], WHITE, BLACK)
    els, right = time_pair(bg, 120, 46, big, tg([':'], t['time_font'], WHITE, BLACK).images[0])
    small = vfont(t['ui'], 15)
    w_ = wk(small, WHITE, BLACK)
    d_ = tg(DIGITS, small, WHITE, BLACK)
    ap = ampm_g(small, t['a1'], BLACK)
    total = w_.size[0] + 6 + 2 * d_.size[0] + 6 + ap.size[0]
    x0 = 120 - total // 2
    els += [by_value(WEEKDAY, x0, 26, w_), digits(DAY, x0 + w_.size[0] + 6, 26, d_),
            by_value(AMPM, x0 + w_.size[0] + 12 + 2 * d_.size[0], 26, ap),
            by_value(BATTERY, 34, 128, gauge_set(84, 58, t['a1'], dim(WHITE, 0.25), CARD)),
            digits(BATT_PCT, 76, 156, tg(DATA, vfont(t['ui'], 20), t['a1'], CARD), align=CENTER),
            digits(STEPS, 134, 160, tg(DATA, vfont(t['ui'], 24), t['a1'], CARD)),
            digits(HEART, 52, 224, tg(DATA, vfont(t['ui'], 18), WHITE, CARD), align=CENTER),
            digits(KCAL, 120, 224, tg(DATA, vfont(t['ui'], 16), WHITE, CARD), align=CENTER),
            digits(SECOND, 188, 221, tg(DIGITS, vfont(t['ui'], 18), WHITE, CARD), align=CENTER)]
    return bg, els


# ================================================================ 2. rings analog

def rings(t):
    c = Canvas(BLACK)
    c.ticks(120, 150, 112, 12, 9, dim(WHITE, 0.9), 2)
    for r, col, frac in ((92, t['a1'], 0.80), (74, t['a2'], 0.62), (56, t['a3'], 0.90)):
        c.arc(120, 150, r, 0, 360, dim(col, 0.22), 15)
        c.arc(120, 150, r, 0, 360 * frac, col, 15)
    for cx in (30, 210):
        c.ellipse((cx - 24, 6, cx + 24, 54), t['card'])
    c.heart(30, 18, 5, t['a1'])
    runner(c, 210, 22, 8, t['a3'])
    bg = c.done()
    v = tg(DATA, vfont(t['ui'], 13), WHITE, t['card'])
    wd = wk(vfont(t['ui'], 17), WHITE, BLACK)
    day = tg(DIGITS, vfont(t['ui'], 18), WHITE, BLACK)
    els = [digits(HEART, 30, 30, v, align=CENTER), digits(STEPS, 210, 34, v, align=CENTER),
           by_value(WEEKDAY, 0, 14, wd), digits(DAY, 0, 14, day),
           centred(by_value(AMPM, 0, 176, ampm_g(vfont(t['ui'], 11), dim(WHITE, 0.8), BLACK)), 120)]
    gap = 8; tot = wd.size[0] + gap + 2 * day.size[0]
    els[2].x = 120 - tot // 2; els[3].x = els[2].x + wd.size[0] + gap
    cy = 150
    els += [hand(HOUR, make_hand(50, 10, 9, WHITE, BLACK, shape='bar'), cy=cy),
            hand(MINUTE, make_hand(84, 12, 7, WHITE, BLACK, shape='bar'), cy=cy),
            hand(SECOND, make_hand(100, 20, 2, t['sec'], BLACK, shape='bar', hub=4, hub_color=t['sec']), cy=cy)]
    return bg, els


# ================================================================ 3. lunar ring (second marker rides the ring)

def lunar(t):
    rnd = random.Random(11)
    c = Canvas(BLACK)
    for _ in range(140):
        x, y = rnd.uniform(0, 240), rnd.uniform(0, 280)
        if math.hypot(x - 120, y - 140) < 60 or (y < 50 and (x < 80 or x > 160)) or (y > 240 and (x < 70 or x > 170)):
            continue
        b = rnd.uniform(0.15, 0.6)
        c.ellipse((x - 0.6, y - 0.6, x + 0.6, y + 0.6), dim(WHITE, b))
    # ring of 60 seconds: numbers every 5, moon-phase dots in between
    for i in range(60):
        a = math.radians(i * 6)
        if i % 5 == 0:
            x, y = 120 + math.sin(a) * 104, 140 - math.cos(a) * 104
            c.text((x, y), f'{i:02d}', t['ui'], 11, WHITE if i else t['a1'], anchor='mm')
        x, y = 120 + math.sin(a) * 86, 140 - math.cos(a) * 86
        ph = (i % 30) / 30
        r = 3.2
        c.ellipse((x - r, y - r, x + r, y + r), dim(WHITE, 0.9))
        sh = (ph - 0.5) * 2 * r * 2
        c.ellipse((x - r + sh, y - r, x + r + sh, y + r), (18, 20, 26))
    c.ticks(120, 140, 76, 60, 5, dim(t['a1'], 0.75), 1, every=5, long=(9, 2))
    MOON = t['moon']
    c.ellipse((58, 78, 182, 202), MOON)
    for (x, y, r) in ((84, 96, 9), (150, 104, 6), (100, 184, 7), (160, 176, 10), (74, 166, 5)):
        c.ellipse((x - r, y - r, x + r, y + r), dim(MOON, 0.8))
    c.text((20, 18), t['corner_tl'], t['ui'], 10, dim(WHITE, 0.8), anchor='lm')
    c.text((220, 18), t['corner_tr'], t['ui'], 10, dim(WHITE, 0.8), anchor='rm')
    bg = c.done()
    g = tg(DIGITS, vfont(t['ui'], 34, t.get('var')), WHITE, MOON)
    els, _ = time_pair(bg, 120, 122, g, tg([':'], vfont(t['ui'], 34, t.get('var')), WHITE, MOON).images[0])
    sm = vfont(t['ui'], 12)
    mo = tg(DATA, sm, WHITE, MOON)
    sl = tg(['/'], sm, WHITE, MOON).images[0]
    mx = 120 - (4 * mo.size[0] + sl.width) // 2
    bg.paste(sl, (mx + 2 * mo.size[0], 160))
    els += [digits(MONTH, mx, 160, mo), digits(DAY, mx + 2 * mo.size[0] + sl.width, 160, mo),
            centred(by_value(AMPM, 0, 104, ampm_g(sm, t['a1'], MOON)), 120),
            digits(STEPS, 20, 30, tg(DATA, vfont(t['ui'], 15), t['a1'], BLACK)),
            digits(HEART, 220, 30, tg(DATA, vfont(t['ui'], 15), t['a1'], BLACK), align=RIGHT),
            by_value(BATTERY, 14, 250, gauge_set(40, 22, t['a1'], dim(WHITE, 0.25), BLACK, width=4, dot=False)),
            by_value(WEEKDAY, 190, 254, trim(wk(vfont(t['ui'], 15), WHITE, BLACK), 8))]      # the full cell ran off the screen
    # second marker: a transparent shaft with a coloured tip that rides the dotted ring
    tip = Image.new('RGB', (12, 96), (0, 0, 0))
    d = ImageDraw.Draw(tip)
    d.polygon([(6, 2), (11, 12), (1, 12)], fill=t['a1'])
    els.append(hand(SECOND, Hand(tip, 95)))
    return bg, els


# ================================================================ 4. tall numerals

def tall(t):
    c = Canvas(BLACK)
    for cx in (52, 120, 188):
        c.ellipse((cx - 28, 206, cx + 28, 262), t['card'])
    runner(c, 52, 222, 8, t['a1'])
    c.heart(120, 219, 5, t['a1'])
    c.text((120, 254), 'BPM', t['ui'], 8, t['a1'], anchor='mm')
    bg = c.done()
    raw_g = tg(DIGITS, t['tall_font'], t['a1'], BLACK)
    g = stretch(raw_g, t['stretch'])
    colon = stretch(tg([':'], t['tall_font'], t['a1'], BLACK), t['stretch']).images[0]
    els, _ = time_pair(bg, 120, 52, g, colon, gap=0)
    sm = vfont(t['ui'], 16)
    w_ = wk(sm, t['a1'], BLACK); d_ = tg(DIGITS, sm, t['a1'], BLACK); ap = ampm_g(sm, t['a1'], BLACK)
    tot = w_.size[0] + 6 + 2 * d_.size[0] + 6 + ap.size[0]; x0 = 120 - tot // 2
    els += [by_value(WEEKDAY, x0, 24, w_), digits(DAY, x0 + w_.size[0] + 6, 24, d_),
            by_value(AMPM, x0 + w_.size[0] + 12 + 2 * d_.size[0], 24, ap),
            digits(STEPS, 52, 238, tg(DATA, vfont(t['ui'], 12), t['a1'], t['card']), align=CENTER),
            digits(HEART, 120, 229, tg(DATA, vfont(t['ui'], 17), t['a1'], t['card']), align=CENTER),
            by_value(BATTERY, 166, 212, ring_set(44, t['a1'], dim(t['a1'], 0.25), t['card'], width=4)),
            digits(BATT_PCT, 188, 227, tg(DATA, vfont(t['ui'], 13), t['a1'], t['card']), align=CENTER)]
    return bg, els


# ================================================================ 5. compass duo (dial in the corner)

def duo(t):
    DX, DY, R = 156, 92, 74
    c = Canvas(BLACK)
    c.ellipse((DX - R, DY - R, DX + R, DY + R), t['dial'])
    c.ticks(DX, DY, R - 3, 60, 4, dim(WHITE, 0.5), 1, every=5, long=(11, 3))
    for cy in (42, 116):
        c.ellipse((10, cy - 30, 70, cy + 30), t['card'])
    c.heart(40, 30, 6, t['a2'])
    for x0, h_ in ((40, 104),):
        c.rect((26, 103, 52, 115), None, r=3, outline=t['a1'], width=2)
    # ruler
    for k, x in enumerate(range(12, 230, 6)):
        L = 14 if k % 6 == 0 else 7
        c.line([(x, 236 - L), (x, 236)], dim(WHITE, 0.8 if k % 6 == 0 else 0.45), 1)
    c.poly([(120, 238), (114, 248), (126, 248)], t['a1'])
    c.text((120, 260), t['ruler_label'], t['ui'], 10, WHITE, anchor='mm')
    bg = c.done()
    v = tg(DATA, vfont(t['ui'], 15), WHITE, t['card'])
    big = vfont(t['ui'], 22)
    els = [digits(HEART, 40, 46, v, align=CENTER),
           by_value(BATTERY, 22, 98, ring_set(36, t['a1'], dim(t['a1'], 0.25), t['card'], width=4)),
           digits(STEPS, 14, 180, tg(DATA, big, t['a1'], BLACK)),
           by_value(WEEKDAY, 140, 184, wk(vfont(t['ui'], 15), WHITE, BLACK)),
           digits(DAY, 196, 184, tg(DIGITS, vfont(t['ui'], 15), WHITE, BLACK)),
           by_value(AMPM, 140, 200, ampm_g(vfont(t['ui'], 13), t['a1'], BLACK))]
    bg.paste(tg(['STEPS'], vfont(t['ui'], 10), t['a1'], BLACK).images[0], (16, 206))
    els += [hand(HOUR, make_hand(40, 8, 7, WHITE, t['dial'], shape='bar'), DX, DY),
            hand(MINUTE, make_hand(62, 10, 5, WHITE, t['dial'], shape='bar'), DX, DY),
            hand(SECOND, make_hand(68, 14, 2, t['a1'], t['dial'], shape='bar', hub=3, hub_color=t['a1']), DX, DY)]
    return bg, els


# ================================================================ 6. field instrument

def field(t):
    BZ, RING = t['bezel'], t['a1']
    c = Canvas(BLACK)
    c.ellipse((4, 24, 236, 256), BZ)
    for i in range(60):
        a = math.radians(i * 6)
        if i % 5 == 0:
            c.text((120 + math.sin(a) * 104, 140 - math.cos(a) * 104), f'{i:02d}', t['ui'], 11, t['bezel_ink'], anchor='mm')
        else:
            r0, r1 = 112, 106
            c.line([(120 + math.sin(a) * r0, 140 - math.cos(a) * r0), (120 + math.sin(a) * r1, 140 - math.cos(a) * r1)], t['bezel_ink'], 1)
    c.ellipse((28, 48, 212, 232), RING)
    c.ellipse((36, 56, 204, 224), BLACK)
    c.ticks(120, 140, 82, 60, 3, dim(WHITE, 0.45), 1, every=5, long=(7, 2))
    c.ellipse((140, 128, 184, 172), t['card']); c.ellipse((98, 170, 142, 214), t['card'])
    c.heart(162, 140, 4, RING)
    runner(c, 120, 182, 6, RING)
    bg = c.done()
    sm = vfont(t['ui'], 15)
    g = tg(DIGITS, sm, WHITE, BLACK)
    els, right = time_pair(bg, 112, 94, g, tg([':'], sm, WHITE, BLACK).images[0])
    els += [digits(SECOND, right + 3, 94, tg(DIGITS, sm, RING, BLACK)),
            centred(by_value(AMPM, 0, 76, ampm_g(vfont(t['ui'], 11), dim(WHITE, 0.8), BLACK)), 120),
            digits(HEART, 162, 150, tg(DATA, vfont(t['ui'], 13), WHITE, t['card']), align=CENTER),
            digits(STEPS, 120, 194, tg(DATA, vfont(t['ui'], 11), WHITE, t['card']), align=CENTER),
            by_value(BATTERY, 4, 4, gauge_set(36, 20, RING, dim(WHITE, 0.25), BLACK, width=4, dot=False)),
            by_value(WEEKDAY, 186, 6, wk(vfont(t['ui'], 13), WHITE, BLACK)),
            digits(KCAL, 6, 262, tg(DATA, vfont(t['ui'], 13), RING, BLACK)),
            digits(DAY, 234, 262, tg(DIGITS, vfont(t['ui'], 13), WHITE, BLACK), align=RIGHT)]
    els += [hand(HOUR, make_hand(54, 10, 8, RING, BLACK, shape='bar', tip=(30, WHITE))),
            hand(MINUTE, make_hand(80, 12, 6, RING, BLACK, shape='bar', tip=(40, WHITE))),
            hand(SECOND, make_hand(96, 20, 2, t['sec'], BLACK, shape='bar', hub=4, hub_color=t['sec']))]
    return bg, els


# ================================================================ 7. world ring

def world(t):
    RING, INNER = t['ring'], t['inner']
    c = Canvas(BLACK)
    c.ellipse((10, 30, 230, 250), RING)
    for i in range(12):
        a = math.radians(i * 30)
        c.text((120 + math.sin(a) * 98, 140 - math.cos(a) * 98), t['ring_labels'][i], t['ui'], 10, t['ring_ink'], anchor='mm')
    c.ellipse((26, 46, 214, 234), t['band'])
    for i in range(24):
        a = math.radians(i * 15)
        c.text((120 + math.sin(a) * 85, 140 - math.cos(a) * 85), str(i if i else 24), t['ui'], 8, t['band_ink'], anchor='mm')
    c.ellipse((42, 62, 198, 218), INNER)
    c.ticks(120, 140, 76, 60, 4, dim(WHITE, 0.7), 1, every=5, long=(8, 2))
    for (x0, y0, a0, a1, col) in ((26, 20, 200, 300, t['a1']), (214, 20, 60, 160, t['a2']), (26, 260, 240, 340, t['a2']), (214, 260, 20, 120, t['a1'])):
        pass
    bg = c.done()
    g = tg(DIGITS, vfont(t['ui'], 36, t.get('var')), WHITE, INNER)
    els, _ = time_pair(bg, 120, 118, g, tg([':'], vfont(t['ui'], 36, t.get('var')), WHITE, INNER).images[0])
    els += [centred(by_value(AMPM, 0, 162, ampm_g(vfont(t['ui'], 12), t['a1'], INNER)), 120),
            digits(HEART, 6, 4, tg(DATA, vfont(t['ui'], 18), WHITE, BLACK)),
            digits(BATT_PCT, 234, 4, tg(DATA, vfont(t['ui'], 18), WHITE, BLACK), align=RIGHT),
            digits(STEPS, 6, 256, tg(DATA, vfont(t['ui'], 18), WHITE, BLACK)),
            digits(KCAL, 234, 256, tg(DATA, vfont(t['ui'], 18), WHITE, BLACK), align=RIGHT),
            by_value(WEEKDAY, 0, 96, wk(vfont(t['ui'], 11), dim(WHITE, 0.8), INNER)),
            digits(DAY, 0, 96, tg(DIGITS, vfont(t['ui'], 11), dim(WHITE, 0.8), INNER))]
    wd, dd = els[-2], els[-1]
    tot = wd.glyphs.size[0] + 4 + 2 * dd.glyphs.size[0]
    wd.x = 120 - tot // 2; dd.x = wd.x + wd.glyphs.size[0] + 4
    return bg, els


# ================================================================ 8. health graph

def health(t):
    A = t['a1']
    c = Canvas(BLACK)
    c.ellipse((10, 10, 54, 54), A)
    c.heart(32, 30, 9, BLACK)
    # decorative pulse line and grid (not data)
    for x in range(14, 230, 12):
        c.line([(x, 108), (x, 154)], dim(WHITE, 0.12), 1)
    pts = []
    for x in range(14, 228, 2):
        k = (x - 14) % 54
        y = 134
        if 20 <= k < 24: y = 134 - (k - 20) * 6
        elif 24 <= k < 30: y = 110 + (k - 24) * 7
        elif 30 <= k < 32: y = 152 - (k - 30) * 9
        pts.append((x, y))
    c.line(pts, A, 2)
    for x in range(14, 228, 8):
        h_ = 6 + int(14 * abs(math.sin(x * 0.11)) * (0.6 + 0.4 * math.sin(x * 0.031)))
        c.rect((x, 236 - h_, x + 4, 236), dim(A, 0.85))
    c.text((14, 250), t['bars_label'], t['ui'], 9, dim(WHITE, 0.55), anchor='lm')
    bg = c.done()
    tf = vfont(t['ui'], 50, t.get('var'))
    g = tg(DIGITS, tf, WHITE, BLACK)
    els, right = time_pair(bg, 150, 8, g, tg([':'], tf, WHITE, BLACK).images[0])
    sm = vfont(t['ui'], 15)
    els += [by_value(AMPM, 194, 62, ampm_g(sm, A, BLACK)),
            digits(HEART, 14, 84, tg(DATA, sm, WHITE, BLACK)),
            digits(STEPS, 14, 178, tg(DATA, sm, WHITE, BLACK)),
            digits(KCAL, 226, 178, tg(DATA, sm, A, BLACK), align=RIGHT),
            by_value(WEEKDAY, 88, 62, wk(sm, dim(WHITE, 0.8), BLACK)),
            digits(DAY, 140, 62, tg(DIGITS, sm, dim(WHITE, 0.8), BLACK)),
            by_value(BATTERY, 190, 254, gauge_set(36, 20, A, dim(WHITE, 0.25), BLACK, width=4, dot=False))]
    bg.paste(tg(['BPM ' + t['hr_label']], sm, A, BLACK).images[0], (56, 84))
    bg.paste(tg(['STEPS'], sm, A, BLACK).images[0], (70, 178))
    return bg, els


# ================================================================ themes

CYAN = (40, 220, 255); LIME = (170, 255, 40); RED = (255, 60, 80); ORANGE = (255, 150, 30)
AMBER = (255, 190, 60); GOLD = (232, 170, 110); ICE = (150, 215, 255); TEAL = (40, 230, 190)
VIOLET = (180, 110, 255); YEL = (255, 230, 60); PINK = (255, 70, 170); GREEN = (80, 255, 120)

FACES = [
    ('Modular Pro', modular, dict(ui='seguisb.ttf', time_font=vfont('seguisb.ttf', 70), card=(30, 30, 34), a1=CYAN, a2=RED, a3=LIME, a4=YEL,
                                  card_label='Steps', corner_l='HEART', corner_r='ACTIVE', corner_tl='VITALS', corner_tr='TODAY')),
    ('Modular Amber', modular, dict(ui='bahnschrift.ttf', time_font=vfont('bahnschrift.ttf', 76, b'SemiBold Condensed'), card=(34, 26, 14),
                                    a1=AMBER, a2=ORANGE, a3=YEL, a4=PINK, card_label='Steps', corner_l='PULSE', corner_r='MOVE',
                                    corner_tl='BODY', corner_tr='DAY')),
    ('Rings Analog', rings, dict(ui='seguisb.ttf', card=(28, 28, 30), a1=PINK, a2=LIME, a3=CYAN, sec=ORANGE)),
    ('Rings Violet', rings, dict(ui='Candarab.ttf', card=(26, 20, 36), a1=VIOLET, a2=ORANGE, a3=YEL, sec=TEAL)),
    ('Lunar Ring', lunar, dict(ui='seguisb.ttf', moon=(44, 48, 56), a1=(60, 150, 255), corner_tl='STEPS', corner_tr='PULSE')),
    ('Lunar Gold', lunar, dict(ui='constanb.ttf', moon=(52, 44, 30), a1=GOLD, corner_tl='STEPS', corner_tr='PULSE')),
    ('Tall Numerals', tall, dict(ui='seguisb.ttf', tall_font=vfont('SitkaVF.ttf', 70), stretch=1.6, card=(40, 30, 22), a1=GOLD)),
    ('Tall Ice', tall, dict(ui='bahnschrift.ttf', tall_font=vfont('bahnschrift.ttf', 96, b'Light Condensed'), stretch=1.3, card=(18, 30, 42), a1=ICE)),
    ('Compass Duo', duo, dict(ui='seguisb.ttf', dial=(22, 22, 24), card=(30, 30, 32), a1=ORANGE, a2=RED, ruler_label='N   ·   E   ·   S   ·   W')),
    ('Duo Teal', duo, dict(ui='consolab.ttf', dial=(10, 30, 30), card=(14, 34, 34), a1=TEAL, a2=PINK, ruler_label='0   6   12   18   24')),
    ('Field Instrument', field, dict(ui='seguisb.ttf', bezel=(236, 236, 232), bezel_ink=(30, 30, 30), card=(26, 26, 28), a1=(255, 90, 20), sec=RED)),
    ('Field Night', field, dict(ui='bahnschrift.ttf', bezel=(255, 214, 40), bezel_ink=(20, 20, 20), card=(16, 32, 40), a1=TEAL, sec=PINK)),
    ('World Ring', world, dict(ui='seguisb.ttf', ring=(22, 74, 112), ring_ink=WHITE, band=(232, 226, 210), band_ink=(30, 40, 60), inner=(12, 30, 48),
                               a1=CYAN, a2=AMBER, ring_labels=['N', '1', '2', 'E', '4', '5', 'S', '7', '8', 'W', '10', '11'])),
    ('World Bronze', world, dict(ui='georgiab.ttf', ring=(96, 40, 24), ring_ink=(255, 220, 170), band=(30, 26, 22), band_ink=AMBER, inner=(20, 14, 10),
                                 a1=AMBER, a2=ORANGE, ring_labels=['XII', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX', 'X', 'XI'])),
    ('Health Graph', health, dict(ui='seguisb.ttf', a1=RED, hr_label='HEART', bars_label='ACTIVITY')),
    ('Health Green', health, dict(ui='consolab.ttf', a1=GREEN, hr_label='PULSE', bars_label='MOVEMENT')),
]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    cells = []
    for name, fn, theme in FACES:
        bg, els = fn(theme)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        if bad or len(els) > 15:
            print(name, 'PROBLEM', bad, len(els)); continue
        prev, size = build(bg, els, os.path.join(out, name + '.bin'))
        full = render(bg, els)
        full.save(os.path.join(out, name + '.png'))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{name:18s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:2]}'))
        cells.append((name, full))
    sheet = Image.new('RGB', (4 * 250, 4 * 305), (60, 60, 60))
    d = ImageDraw.Draw(sheet)
    for i, (n, im) in enumerate(cells):
        x, y = (i % 4) * 250 + 5, (i // 4) * 305 + 5
        sheet.paste(im, (x, y)); d.text((x, y + 284), n, fill=(255, 255, 255))
    sheet.save(os.path.join(out, 'sheet.png'))
