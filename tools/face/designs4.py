"""21 faces: 7 new smartwatch-style layouts x 3 themes (dial colour + font change, layout kept).
python -X utf8 designs4.py <out dir>   (run from tools/face)

Original designs in the style of the screenshots the user sent, not copies. Only data this watch can show live is
used (time, seconds, AM/PM, weekday, date, heart rate, steps, kcal, battery, hands). Rails, rings, moons, compass
marks and the portrait are decoration. Glyphs are opaque, so every live field sits on a flat colour.
"""
import math, os, sys
from PIL import Image, ImageDraw, ImageFont
from facelib import *
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import runner, gauge_set, ring_set, centred

DATA = DATA_CHARS


def F(spec, size):
    """spec = 'file.ttf' or ('file.ttf', b'Variation name')."""
    name, var = (spec, None) if isinstance(spec, str) else spec
    f = ImageFont.truetype(os.path.join(FONTS, name), size)
    if var:
        f.set_variation_by_name(var)
    return f


def tg(chars, fnt, fg, bg, pad=(0, 0)):
    return text_glyphs(chars, fnt, fg, bg, pad=pad)


def num(spec, size, fg, bg):
    return tg(DATA, F(spec, size), fg, bg)


def dig(spec, size, fg, bg):
    return tg(DIGITS, F(spec, size), fg, bg)


def txt(s, spec, size, fg, bg):
    return tg([s], F(spec, size), fg, bg).images[0]


def wkd(spec, size, fg, bg, upper=True):
    fnt = F(spec, size)
    cn = ImageFont.truetype(os.path.join(FONTS, 'msyhbd.ttc'), max(10, int(size * 0.9)))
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


def ampm(spec, size, fg, bg):
    return tg(['AM', 'PM'], F(spec, size), fg, bg, pad=(1, 0))


def fit(spec, tw, th, fg, bg, big=180):
    """Digits 0-9 drawn large, then scaled to a tw x th cell (for tall / condensed numerals)."""
    g = tg(DIGITS, F(spec, big), fg, bg)
    return Glyphs([im.resize((tw, th), Image.LANCZOS) for im in g.images])


def date_row(els, cx, y, parts):
    """Lay out a row of already-built elements/static images, centred on cx. parts: ('el', fn(x)->El, width) or
    ('img', Image, width)."""
    gap = 0
    total = sum(p[2] for p in parts)
    x = cx - total // 2
    imgs = []
    for kind, obj, w in parts:
        if kind == 'el':
            els.append(obj(x))
        else:
            imgs.append((obj, x))
        x += w
    return imgs


def colon_dots(c, cx, y0, y1, r, col):
    c.ellipse((cx - r, y0 - r, cx + r, y0 + r), col)
    c.ellipse((cx - r, y1 - r, cx + r, y1 + r), col)


# ================================================================ A. tall clock

def tall(t):
    BG, INK, CARD, A = t['bg'], t['ink'], t['card'], t['a1']
    gw, gh, y = t['gw'], t['gh'], 42
    g = fit(t['num'], gw, gh, INK, BG)
    cg = t['cgap']
    x0 = 120 - (4 * gw + cg) // 2
    c = Canvas(BG)
    colon_dots(c, 120, y + gh * 0.34, y + gh * 0.68, 5, A)
    for cx in (52, 120, 188):
        c.ellipse((cx - 28, 208, cx + 28, 264), CARD)
    runner(c, 52, 222, 8, A)
    c.text((52, 256), 'STEPS', t['ui'], 8, A, anchor='mm')
    c.heart(188, 220, 6, A)
    c.text((188, 256), 'BPM', t['ui'], 8, A, anchor='mm')
    bg = c.done()
    sm = 15
    w_ = wkd(t['ui'], sm, INK, BG)
    mo = dig(t['ui'], sm, INK, BG)
    sl = txt('/', t['ui'], sm, A, BG)
    tot = w_.size[0] + 8 + 2 * mo.size[0] + sl.width + 2 * mo.size[0]
    x = 120 - tot // 2
    els = [by_value(WEEKDAY, x, 14, w_)]
    x += w_.size[0] + 8
    els.append(digits(MONTH, x, 14, mo)); x += 2 * mo.size[0]
    bg.paste(sl, (x, 14)); x += sl.width
    els.append(digits(DAY, x, 14, mo))
    els += [digits(HOUR, x0, y, g), digits(MINUTE, x0 + 2 * gw + cg, y, g),
            by_value(BATTERY, 98, 210, ring_set(44, A, dim(A, 0.25), CARD, width=4)),
            digits(BATT_PCT, 120, 226, num(t['ui'], 12, A, CARD), align=CENTER),
            digits(STEPS, 52, 236, num(t['ui'], 11, INK, CARD), align=CENTER),
            digits(HEART, 188, 234, num(t['ui'], 12, INK, CARD), align=CENTER)]
    return bg, els


# ================================================================ B. vital dash (rails + readiness card)

def vital(t):
    BG, INK, CARD, A1, A2 = t['bg'], t['ink'], t['card'], t['a1'], t['a2']
    c = Canvas(BG)
    for x in (12, 228):
        for k, y in enumerate(range(52, 236, 6)):
            L = 7 if k % 3 == 0 else 4
            c.line([(x - L / 2, y), (x + L / 2, y)], dim(INK, 0.6 if k % 3 == 0 else 0.3), 1)
    c.rect((7, 112, 17, 144), A1, r=5); c.rect((223, 168, 233, 200), A1, r=5)
    c.ellipse((115, 6, 125, 16), dim(INK, 0.6))
    c.text((32, 24), 'VITALS', t['ui'], 9, dim(INK, 0.65), anchor='lm')
    c.text((208, 24), 'TRAINING', t['ui'], 9, dim(INK, 0.65), anchor='rm')
    c.rect((26, 118, 214, 182), CARD, r=14)
    c.text((106, 134), 'Battery', t['ui'], 14, INK, anchor='lm')
    c.text((106, 166), 'Go For It', t['ui'], 14, A2, anchor='lm')
    for cx in (56, 120, 184):
        c.ellipse((cx - 28, 196, cx + 28, 252), CARD)
    c.heart(56, 207, 5, A1)
    c.text((56, 242), 'BPM', t['ui'], 8, A1, anchor='mm')
    runner(c, 120, 222, 10, A2)
    c.arc(184, 224, 26, 0, 360, dim(A2, 0.3), 3); c.arc(184, 224, 26, 0, 280, A2, 3)
    c.text((22, 266), 'TYPICAL', t['ui'], 9, A2, anchor='lm')
    c.text((218, 266), 'STEADY', t['ui'], 9, A2, anchor='rm')
    bg = c.done()
    big = dig(t['big'], t['bigsize'], INK, BG)
    gw = big.size[0]
    colw = 10
    x0 = 120 - (4 * gw + colw) // 2
    bg.paste(txt(':', t['big'], t['bigsize'], A1, BG), (x0 + 2 * gw, 56 + (big.size[1] - 14) // 2 - 6))
    sm = 14
    w_ = wkd(t['ui'], sm, INK, BG); mo = dig(t['ui'], sm, INK, BG)
    sl = txt('/', t['ui'], sm, A2, BG)
    tot = w_.size[0] + 8 + 4 * mo.size[0] + sl.width
    x = 120 - tot // 2
    els = [by_value(WEEKDAY, x, 36, w_)]; x += w_.size[0] + 8
    els.append(digits(MONTH, x, 36, mo)); x += 2 * mo.size[0]
    bg.paste(sl, (x, 36)); x += sl.width
    els.append(digits(DAY, x, 36, mo))
    els += [digits(HOUR, x0, 56, big), digits(MINUTE, x0 + 2 * gw + colw, 56, big),
            by_value(BATTERY, 32, 124, gauge_set(64, 44, A2, dim(INK, 0.25), CARD, width=6)),
            digits(BATT_PCT, 106, 142, num(t['ui'], 20, INK, CARD)),
            digits(HEART, 56, 218, num(t['ui'], 17, INK, CARD), align=CENTER),
            digits(STEPS, 184, 216, num(t['ui'], 12, INK, CARD), align=CENTER)]
    return bg, els


# ================================================================ C. trail compass

def trail(t):
    BG, INK, A1, A2, A3, DISC = t['bg'], t['ink'], t['a1'], t['a2'], t['a3'], t['disc']
    cx, cy = 120, 140
    c = Canvas(BG)
    for i in range(120):
        a = math.radians(i * 3)
        L = 7 if i % 10 == 0 else 4 if i % 2 == 0 else 2
        col = A2 if i % 30 == 0 else dim(INK, 0.55)
        r0 = 113
        c.line([(cx + math.sin(a) * r0, cy - math.cos(a) * r0), (cx + math.sin(a) * (r0 - L), cy - math.cos(a) * (r0 - L))], col, 1)
    for i, ch in ((0, 'N'), (30, 'E'), (60, 'S'), (90, 'W')):
        a = math.radians(i * 3)
        c.text((cx + math.sin(a) * 97, cy - math.cos(a) * 97), ch, t['ui'], 10, A2, anchor='mm')
    c.arc(cx, cy, 86, 0, 360, dim(INK, 0.35), 1)
    c.arc(cx, cy, 86, 20, 120, A1, 3)
    c.ellipse((cx - 8 + 0, 26, cx + 8, 34), None)
    c.poly([(cx, 36), (cx - 5, 28), (cx + 5, 28)], A2)
    # sub-dial for the seconds hand (lower right)
    SX, SY, SR = 168, 208, 42
    c.ellipse((SX - SR, SY - SR, SX + SR, SY + SR), DISC)
    c.ticks(SX, SY, SR - 3, 60, 3, dim(INK, 0.5), 1, every=5, long=(7, 2))
    # bar at the bottom-left
    for k in range(40):
        f = k / 39
        col = tuple(int(a * (1 - f) + b * f) for a, b in zip(A1, A3))
        c.rect((24 + k * 1.9, 236, 26.4 + k * 1.9, 242), col)
    c.ellipse((24 + 20 * 1.9 - 4, 235, 24 + 20 * 1.9 + 4, 243), INK)
    bg = c.done()
    sm = 14
    els = []
    # top row: heart rate, month, day in three colours
    hr = num(t['ui'], sm, A1, BG); mo = dig(t['ui'], sm, A3, BG); dy = dig(t['ui'], sm, A2, BG)
    tot = 3 * hr.size[0] + 4 + 2 * mo.size[0] + 4 + 2 * dy.size[0] + 12
    x = 120 - tot // 2
    els.append(digits(HEART, x, 4, hr)); x += 3 * hr.size[0] + 6
    bg.paste(txt('·', t['ui'], sm, dim(INK, 0.8), BG), (x - 3, 4)); x += 3
    els.append(digits(MONTH, x, 4, mo)); x += 2 * mo.size[0] + 3
    bg.paste(txt('·', t['ui'], sm, dim(INK, 0.8), BG), (x, 4)); x += 4
    els.append(digits(DAY, x, 4, dy))
    big = dig(t['big'], t['bigsize'], INK, BG)
    gw = big.size[0]; colw = 9
    x0 = cx - (4 * gw + colw) // 2
    bg.paste(txt(':', t['big'], t['bigsize'], INK, BG), (x0 + 2 * gw - 1, 100 + (big.size[1] - 16) // 2 - 4))
    els += [by_value(WEEKDAY, 0, 82, wkd(t['ui'], 12, A2, BG)),
            digits(HOUR, x0, 100, big), digits(MINUTE, x0 + 2 * gw + colw, 100, big),
            by_value(AMPM, 0, 100 + big.size[1] + 6, ampm(t['ui'], 11, dim(INK, 0.8), BG)),
            digits(BATT_PCT, 14, 28, num(t['ui'], 15, INK, BG)),
            by_value(BATTERY, 10, 52, gauge_set(44, 26, A3, dim(INK, 0.25), BG, width=5, dot=True)),
            digits(STEPS, 18, 258, num(t['ui'], 14, A1, BG)),
            digits(KCAL, SX, 224, num(t['ui'], 12, INK, DISC), align=CENTER)]
    centred(els[3], cx)
    wd = els[3 + 0]
    # weekday above the time, centred
    wd = [e for e in els if e.show == WEEKDAY][0]
    wd.x = cx - wd.glyphs.size[0] // 2
    ap = [e for e in els if e.show == AMPM][0]
    ap.x = cx - ap.glyphs.size[0] // 2
    els.append(hand(SECOND, make_hand(36, 8, 2, A2, DISC, shape='bar', hub=3, hub_color=A2), SX, SY))
    return bg, els


# ================================================================ D. face art (portrait)

def face(t):
    BACK, HAIR, SKIN, BODY, INK = t['back'], t['hair'], t['skin'], t['body'], t['ink']
    c = Canvas(BACK)
    c.rect((60, 84, 290, 256), SKIN, r=46)
    c.ellipse((-30, 240, 270, 380), BODY)
    c.rect((0, 252, 240, 280), BODY)
    c.rect((22, 20, 214, 92), HAIR, r=26)
    c.rect((22, 20, 104, 176), HAIR, r=26)
    # nose and mouth (line art)
    tf = t['big']
    big = dig(tf, t['bigsize'], INK, SKIN)
    gw, gh = big.size
    y = 102
    sx = 174
    c.line([(sx + 8, y + 2), (sx - 4, y + gh - 2), (sx - 4, y + gh + 40), (sx + 16, y + gh + 42)], INK, 2)
    c.ellipse((sx - 4, y + gh + 74, sx + 30, y + gh + 86), None, outline=INK, width=2)
    bg = c.done()
    colw = 0
    hx = sx - 6 - 2 * gw
    els = [digits(HOUR, hx, y, big), digits(MINUTE, sx + 12, y, big)]
    # small data on the shoulders
    sm = 12
    els += [by_value(WEEKDAY, 14, 258, wkd(t['ui'], sm, WHITE, BODY)),
            digits(DAY, 56, 258, dig(t['ui'], sm, WHITE, BODY)),
            digits(HEART, 120, 258, num(t['ui'], sm, WHITE, BODY)),
            digits(STEPS, 226, 258, num(t['ui'], sm, WHITE, BODY), align=RIGHT)]
    return bg, els


# ================================================================ E. daily rings (digital + rings)

def rings_glyphs(d_, cols, tracks, bg, fixed=(None, 0.7, 0.45), width=7, gap=3):
    """11 images: three concentric rings; the outer one follows the battery, the others are fixed art."""
    out = []
    for i in range(11):
        im = Image.new('RGB', (d_ * S, d_ * S), bg)
        d = ImageDraw.Draw(im)
        for k in range(3):
            r = d_ / 2 - width / 2 - 1 - k * (width + gap)
            frac = i / 10 if k == 0 else fixed[k]
            box = [(d_ / 2 - r) * S, (d_ / 2 - r) * S, (d_ / 2 + r) * S, (d_ / 2 + r) * S]
            d.arc(box, 0 - 90, 360 - 90, fill=tracks[k], width=width * S)
            if frac > 0:
                d.arc(box, -90, 360 * frac - 90, fill=cols[k], width=width * S)
        out.append(im.resize((d_, d_), Image.LANCZOS))
    return Glyphs(out)


def daily(t):
    BG, INK, CARD, R, G, B = t['bg'], t['ink'], t['card'], t['a1'], t['a2'], t['a3']
    c = Canvas(BG)
    c.ellipse((8, 8, 56, 56), CARD); c.ellipse((184, 8, 232, 56), CARD)
    c.text((32, 22), 'BATT', t['ui'], 8, R, anchor='mm')
    runner(c, 208, 32, 9, G)
    bg = c.done()
    big = dig(t['big'], t['bigsize'], INK, BG)
    gw = big.size[0]
    sm = dig(t['big'], t['bigsize'], INK, BG)
    colw = txt(':', t['big'], t['bigsize'], INK, BG)
    # HH:MM:SS across the top right
    total = 6 * gw + 2 * colw.width + 2
    x0 = 232 - total
    bg.paste(colw, (x0 + 2 * gw + 1, 66)); bg.paste(colw, (x0 + 4 * gw + colw.width + 1, 66))
    els = [digits(HOUR, x0, 66, big), digits(MINUTE, x0 + 2 * gw + colw.width, 66, big),
           digits(SECOND, x0 + 4 * gw + 2 * colw.width, 66, big)]
    ny = 66 + big.size[1] + 6
    for k, (show, col) in enumerate(((KCAL, R), (STEPS, G), (HEART, B))):
        pass
    els += [digits(KCAL, 232, ny, num(t['num'], t['numsize'], R, BG), align=RIGHT),
            digits(STEPS, 232, ny + t['numsize'] + 8, num(t['num'], t['numsize'], G, BG), align=RIGHT),
            digits(HEART, 232, ny + 2 * (t['numsize'] + 8), num(t['num'], t['numsize'], B, BG), align=RIGHT),
            by_value(BATTERY, 10, 128, rings_glyphs(104, (R, G, B), (dim(R, 0.25), dim(G, 0.25), dim(B, 0.25)), BG)),
            digits(BATT_PCT, 32, 36, num(t['ui'], 12, INK, CARD), align=CENTER)]
    # date line at the bottom
    s = 14
    w_ = wkd(t['ui'], s, INK, BG); d_ = dig(t['ui'], s, INK, BG); mo = dig(t['ui'], s, INK, BG)
    sl = txt('/', t['ui'], s, G, BG)
    tot = w_.size[0] + 8 + 4 * d_.size[0] + sl.width
    x = 120 - tot // 2
    els.append(by_value(WEEKDAY, x, 252, w_)); x += w_.size[0] + 8
    els.append(digits(MONTH, x, 252, mo)); x += 2 * mo.size[0]
    bg.paste(sl, (x, 252)); x += sl.width
    els.append(digits(DAY, x, 252, d_))
    return bg, els


# ================================================================ F. dive bezel (analog)

def dive(t):
    BG, INK, BEZ, DIAL, A1, A2 = t['bg'], t['ink'], t['bezel'], t['dial'], t['a1'], t['a2']
    cx, cy = 120, 140
    c = Canvas(BG)
    c.ellipse((cx - 112, cy - 112, cx + 112, cy + 112), BEZ)
    c.ellipse((cx - 86, cy - 86, cx + 86, cy + 86), DIAL)
    for i in range(60):
        a = math.radians(i * 6)
        if i % 10 == 0 and i:
            c.text((cx + math.sin(a) * 99, cy - math.cos(a) * 99), str(i), t['ui'], 14, INK, anchor='mm')
        elif i % 5 == 0:
            c.line([(cx + math.sin(a) * 110, cy - math.cos(a) * 110), (cx + math.sin(a) * 105, cy - math.cos(a) * 105)], INK, 2)
    c.poly([(cx, 36), (cx - 7, 22), (cx + 7, 22)], A2)
    for i in range(12):
        a = math.radians(i * 30)
        c.ellipse((cx + math.sin(a) * 66 - 9, cy - math.cos(a) * 66 - 9, cx + math.sin(a) * 66 + 9, cy - math.cos(a) * 66 + 9), t['dots'])
    # corner complications
    c.ellipse((190, 6, 236, 52), t['card'])
    runner(c, 213, 26, 8, A1)
    c.heart(26, 250, 6, A1)
    bg = c.done()
    els = [digits(STEPS, 8, 8, num(t['ui'], 14, INK, BG)),
           digits(DAY, 150, 124, dig(t['ui'], 14, A2, DIAL)),
           digits(HEART, 42, 262, num(t['ui'], 14, INK, BG)),
           digits(BATT_PCT, 232, 262, num(t['ui'], 14, INK, BG), align=RIGHT)]
    bg.paste(txt('STEPS', t['ui'], 8, A1, BG), (8, 26))
    bg.paste(txt('PULSE', t['ui'], 8, A1, BG), (44, 248))
    bg.paste(txt('BATTERY', t['ui'], 8, A1, BG), (190, 248))
    els += [hand(HOUR, make_hand(46, 12, 8, t['hand'], DIAL, shape='sword')),
            hand(MINUTE, make_hand(74, 12, 6, t['hand'], DIAL, shape='sword')),
            hand(SECOND, make_hand(84, 22, 2, A2, DIAL, shape='bar', hub=4, hub_color=A2))]
    return bg, els


# ================================================================ G. moon stack

def moon_icon(c, x, y, r, ph, lit, dark):
    c.ellipse((x - r, y - r, x + r, y + r), lit)
    sh = (ph - 0.5) * 2 * r * 1.6
    c.ellipse((x - r + sh, y - r, x + r + sh, y + r), dark)


def moonstack(t):
    BG, INK, CARD, A1, A2 = t['bg'], t['ink'], t['card'], t['a1'], t['a2']
    c = Canvas(BG)
    c.ellipse((8, 8, 60, 60), CARD)
    runner(c, 34, 30, 9, t['a3'])
    # moon calendar strip
    for k in range(7):
        x = 14 + k * 30
        c.line([(x - 3, 98), (x - 3, 164)], dim(INK, 0.3), 1)
        moon_icon(c, x + 12, 126, 9, 0.25 + 0.06 * k, dim(INK, 0.85), dim(INK, 0.28))
        c.text((x + 12, 152), 'MTWTFSS'[k], t['ui'], 11, INK, anchor='mm')
    c.text((14, 182), 'HEART', t['ui'], 11, A1, anchor='lm')
    c.heart(66, 181, 4, A1)
    c.text((140, 182), 'STEPS', t['ui'], 11, A2, anchor='lm')
    c.line([(120, 176), (120, 250)], dim(INK, 0.3), 1)
    bg = c.done()
    big = dig(t['big'], t['bigsize'], INK, BG)
    gw = big.size[0]; colw = 12
    x0 = 232 - (4 * gw + colw)
    bg.paste(txt(':', t['big'], t['bigsize'], INK, BG), (x0 + 2 * gw + 1, 10 + (big.size[1] - 18) // 2 - 4))
    sm = 14
    w_ = wkd(t['ui'], sm, A2, BG); d_ = dig(t['ui'], sm, A2, BG)
    sl = txt('/', t['ui'], sm, A2, BG)
    x = 14
    els = [digits(HOUR, x0, 10, big), digits(MINUTE, x0 + 2 * gw + colw, 10, big),
           by_value(WEEKDAY, x, 72, w_)]
    x += w_.size[0] + 8
    els.append(digits(MONTH, x, 72, d_)); x += 2 * d_.size[0]
    bg.paste(sl, (x, 72)); x += sl.width
    els.append(digits(DAY, x, 72, d_))
    els += [digits(HEART, 14, 198, num(t['big'], 34, INK, BG)),
            digits(STEPS, 130, 200, num(t['big'], 28, INK, BG)),
            digits(BATT_PCT, 40, 252, num(t['ui'], 13, A1, BG), align=RIGHT)]
    bg.paste(txt('BPM', t['ui'], 10, dim(INK, 0.6), BG), (14, 236))
    bg.paste(txt('% BATTERY', t['ui'], 13, A1, BG), (42, 252))
    bg.paste(txt('keep moving', t['ui'], 10, dim(INK, 0.6), BG), (130, 236))
    return bg, els


# ================================================================ themes

BK = (0, 0, 0)
CYAN = (40, 220, 255); LIME = (170, 255, 40); RED = (255, 60, 80); ORANGE = (255, 150, 30)
AMBER = (255, 190, 60); GOLD = (232, 170, 110); ICE = (150, 215, 255); TEAL = (40, 230, 190)
VIOLET = (180, 110, 255); YEL = (255, 230, 60); PINK = (255, 70, 170); GREEN = (80, 255, 120)
BLUE = (60, 150, 255); MINT = (120, 240, 190); CREAM = (250, 240, 220)
SEGO = 'seguisb.ttf'; SEGOB = 'seguibl.ttf'; BAHN = ('bahnschrift.ttf', b'SemiBold Condensed')
BAHNL = ('bahnschrift.ttf', b'Light Condensed')

FACES = [
    # A. tall clock: dial colour + numeral font change
    ('Tall Clock', tall, dict(bg=BK, ink=WHITE, card=(34, 34, 38), a1=WHITE, ui=SEGO, num=BAHNL, gw=46, gh=134, cgap=26)),
    ('Tall Bronze', tall, dict(bg=(30, 20, 12), ink=CREAM, card=(56, 38, 22), a1=GOLD, ui='timesbd.ttf', num='SitkaVF.ttf', gw=44, gh=134, cgap=26)),
    ('Tall Mint', tall, dict(bg=(8, 30, 28), ink=(220, 255, 244), card=(16, 52, 48), a1=MINT, ui='bahnschrift.ttf', num='impact.ttf', gw=40, gh=134, cgap=26)),
    # B. vital dash
    ('Vital Dash', vital, dict(bg=BK, ink=WHITE, card=(34, 34, 38), a1=BLUE, a2=TEAL, ui=SEGO, big=SEGOB, bigsize=46)),
    ('Vital Navy', vital, dict(bg=(8, 20, 48), ink=WHITE, card=(18, 38, 84), a1=ORANGE, a2=YEL, ui='trebucbd.ttf', big='cambriab.ttf', bigsize=46)),
    ('Vital Crimson', vital, dict(bg=(40, 6, 14), ink=(255, 236, 236), card=(72, 14, 26), a1=PINK, a2=AMBER, ui='bahnschrift.ttf', big=BAHN, bigsize=54)),
    # C. trail compass
    ('Trail Compass', trail, dict(bg=(10, 24, 56), ink=WHITE, a1=RED, a2=ORANGE, a3=GREEN, disc=(18, 30, 64), ui=SEGO, big=SEGOB, bigsize=40)),
    ('Trail Forest', trail, dict(bg=(10, 30, 20), ink=(236, 255, 236), a1=AMBER, a2=LIME, a3=MINT, disc=(16, 46, 30), ui='trebucbd.ttf', big='cambriab.ttf', bigsize=40)),
    ('Trail Dusk', trail, dict(bg=(30, 12, 44), ink=(250, 236, 255), a1=PINK, a2=GOLD, a3=CYAN, disc=(46, 20, 66), ui='bahnschrift.ttf', big=BAHN, bigsize=46)),
    # D. face art
    ('Face Art', face, dict(back=(88, 92, 128), hair=(232, 160, 124), skin=(200, 92, 84), body=(70, 66, 66), ink=(40, 30, 40), ui=SEGO, big=('seguili.ttf'), bigsize=44)),
    ('Face Sunset', face, dict(back=(40, 40, 90), hair=(255, 210, 120), skin=(236, 110, 90), body=(30, 24, 52), ink=(60, 20, 30), ui='timesbd.ttf', big='times.ttf', bigsize=40)),
    ('Face Mint', face, dict(back=(30, 70, 70), hair=(244, 236, 190), skin=(110, 190, 160), body=(20, 40, 44), ink=(20, 50, 44), ui='bahnschrift.ttf', big=BAHNL, bigsize=50)),
    # E. daily rings
    ('Daily Rings', daily, dict(bg=BK, ink=WHITE, card=(34, 34, 38), a1=(255, 40, 90), a2=(170, 255, 0), a3=(0, 220, 255), ui=SEGO, big=SEGOB, bigsize=30, num=SEGOB, numsize=34)),
    ('Daily Navy', daily, dict(bg=(8, 16, 44), ink=WHITE, card=(20, 34, 80), a1=ORANGE, a2=YEL, a3=CYAN, ui='trebucbd.ttf', big='cambriab.ttf', bigsize=30, num='cambriab.ttf', numsize=34)),
    ('Daily Plum', daily, dict(bg=(32, 10, 40), ink=(250, 236, 255), card=(60, 22, 74), a1=PINK, a2=MINT, a3=ICE, ui='bahnschrift.ttf', big=BAHN, bigsize=34, num=BAHN, numsize=38)),
    # F. dive bezel
    ('Dive Bezel', dive, dict(bg=BK, ink=WHITE, bezel=(24, 76, 124), dial=BK, dots=(236, 226, 208), card=(34, 34, 38), a1=ORANGE, a2=RED, hand=WHITE, ui=SEGO)),
    ('Dive Green', dive, dict(bg=(6, 20, 12), ink=(236, 255, 240), bezel=(20, 96, 56), dial=(8, 26, 16), dots=(220, 255, 200), card=(16, 44, 28), a1=LIME, a2=YEL, hand=(236, 255, 236), ui='trebucbd.ttf')),
    ('Dive Orange', dive, dict(bg=(24, 8, 4), ink=(255, 240, 224), bezel=(200, 80, 20), dial=(10, 10, 12), dots=(255, 236, 200), card=(44, 20, 10), a1=AMBER, a2=CYAN, hand=(255, 240, 224), ui='bahnschrift.ttf')),
    # G. moon stack
    ('Moon Stack', moonstack, dict(bg=BK, ink=WHITE, card=(34, 34, 38), a1=CYAN, a2=LIME, a3=LIME, ui=SEGO, big=SEGOB, bigsize=46)),
    ('Moon Plum', moonstack, dict(bg=(28, 10, 36), ink=(250, 236, 255), card=(58, 22, 70), a1=PINK, a2=GOLD, a3=PINK, ui='timesbd.ttf', big='timesbd.ttf', bigsize=42)),
    ('Moon Ocean', moonstack, dict(bg=(6, 24, 44), ink=(230, 248, 255), card=(14, 50, 84), a1=TEAL, a2=ICE, a3=TEAL, ui='bahnschrift.ttf', big=BAHN, bigsize=52)),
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
        print(f'{name:16s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:2]}'))
        cells.append((name, full))
    cols = 7
    sheet = Image.new('RGB', (cols * 250, 3 * 305), (60, 60, 60))
    cells = [cells[(i % cols) * 3 + i // cols] for i in range(len(cells))]
    d = ImageDraw.Draw(sheet)
    for i, (n, im) in enumerate(cells):
        x, y = (i % cols) * 250 + 5, (i // cols) * 305 + 5
        sheet.paste(im, (x, y)); d.text((x, y + 284), n, fill=(255, 255, 255))
    sheet.save(os.path.join(out, 'sheet.png'))
