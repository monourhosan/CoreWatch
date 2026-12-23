"""15 faces on pure black: 5 layouts (one per screenshot of 23 Dec) x 3 themes, each with its own colours and font.
python -X utf8 designs5.py <out dir>   (run from tools/face)

Original designs in those styles, not copies. Live fields are only what this watch has (time, date, weekday, AM/PM,
heart rate, steps, kcal, battery, hands). The month ring of moon phases and the city ring are fixed art; the cities
stand next to their standard-time UTC offset, so that ring is correct without having to turn.
The screen's corners are rounded: corner fields stay inside a radius of 42 pixels.
The background is written compressed, which makes the files about half as big and so quicker to install.
"""
import math, os, random, sys
from PIL import Image, ImageDraw
from facelib import *
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import runner, ring_set, gauge_set, centred
from designs4 import F, tg, num, dig, txt, wkd, ampm, fit

BK = (0, 0, 0)
CARD = (28, 28, 32)
CX_, CY_ = 120, 140


def label(c, xy, s, spec, size, col, anchor='mm'):
    c.d.text((xy[0] * S, xy[1] * S), s, font=F(spec, size * S), fill=col, anchor=anchor)


def polar(r, deg, cx=CX_, cy=CY_):
    a = math.radians(deg)
    return cx + math.sin(a) * r, cy - math.cos(a) * r


def glyph_at(c, ch, spec, size, col, r, deg, cx, cy, turn):
    """One character centred at radius r, angle deg (0 = 12 o'clock), turned by `turn` degrees clockwise."""
    k = 4                                   # drawn at 4x of the canvas' own 3x, so small letters stay clean
    f = F(spec, size * S * k)
    box = int(size * S * k * 1.8)
    m = Image.new('L', (box, box), 0)
    ImageDraw.Draw(m).text((box / 2, box / 2), ch, font=f, fill=255, anchor='mm' if len(ch) > 1 else 'ms')
    if len(ch) == 1:                        # keep a common baseline, centred on the capitals' height
        up = -f.getbbox('H', anchor='ms')[1]
        m = m.transform(m.size, Image.AFFINE, (1, 0, 0, 0, 1, -up / 2))
    m = m.rotate(-turn, resample=Image.BICUBIC).resize((box // k, box // k), Image.LANCZOS)
    x, y = polar(r, deg, cx, cy)
    at = (round(x * S - m.width / 2), round(y * S - m.height / 2))
    c.im.paste(Image.new('RGB', m.size, col), at, m)


def arc_text(c, s, spec, size, col, r, mid, cx=CX_, cy=CY_, track=0.4):
    """Text along a circle, centred on angle mid; in the lower half it runs the other way, so it reads upright."""
    f = F(spec, size * 16)
    widths = [f.getlength(ch) / 16 + track for ch in s]
    flip = 90 < mid % 360 < 270
    sign = -1 if flip else 1
    pos = -sum(widths) / 2
    for ch, w in zip(s, widths):
        deg = mid + sign * math.degrees((pos + w / 2) / r)
        if ch != ' ':
            glyph_at(c, ch, spec, size, col, r, deg, cx, cy, deg + (180 if flip else 0))
        pos += w


def lozenge(length, tail, width, color, stem=3, stem_len=16, inner=None, hub=5):
    """Thin stem at the hub, then a wide round-ended bar; `inner` paints a core, which leaves an outline."""
    w = max(width, hub * 2) + 4
    w += w % 2
    h = length + max(tail, hub) + 3
    k = 6
    im = Image.new('RGBA', (w * k, h * k), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    mx, py = w * k / 2, (length + 1) * k

    def bar(wd, y0, y1, col, r=None):
        d.rounded_rectangle((mx - wd * k / 2, y0, mx + wd * k / 2, y1), radius=(wd * k / 2 if r is None else r), fill=col)
    bar(stem, k, py + tail * k, color)
    bar(width, k, py - stem_len * k, color)
    if inner:
        bar(width - 3.4, k * 2.7, py - (stem_len + 1.7) * k, inner)
    d.ellipse((mx - hub * k, py - hub * k, mx + hub * k, py + hub * k), fill=color)
    im = im.resize((w, h), Image.LANCZOS)
    out = Image.new('RGB', (w, h), BK)
    for y in range(h):
        for x in range(w):
            r, g, b, a = im.getpixel((x, y))
            if a >= 60:
                col = tuple(v * a // 255 for v in (r, g, b))
                out.putpixel((x, y), col if c565(col) else (8, 8, 8))
    return Hand(out, length + 1)


def date_line(bg, els, cx, y, spec, size, ink, accent, month=True):
    """WED 23/12 as live fields, centred on cx."""
    w_, d_ = wkd(spec, size, accent, BK), dig(spec, size, ink, BK)
    sl = txt('/', spec, size, accent, BK)
    dw = d_.size[0]
    tot = w_.size[0] + 5 + 2 * dw + ((sl.width + 2 * dw) if month else 0)
    x = cx - tot // 2
    dy = (w_.size[1] - d_.size[1]) // 2
    els.append(by_value(WEEKDAY, x, y, w_)); x += w_.size[0] + 5
    els.append(digits(DAY, x, y + dy, d_)); x += 2 * dw
    if month:
        bg.paste(sl, (x, y + dy)); x += sl.width
        els.append(digits(MONTH, x, y + dy, d_))


def clock(bg, els, cx, y, g, colon_col, gap=10, r=2.6):
    """HH:MM with two round dots, centred on cx."""
    gw, gh = g.size
    x0 = cx - (4 * gw + gap) // 2
    els += [digits(HOUR, x0, y, g), digits(MINUTE, x0 + 2 * gw + gap, y, g)]
    k = 6
    d = Image.new('RGB', (gap * k, gh * k), bg.getpixel((x0 + 2 * gw + gap // 2, y + gh // 2)))
    for f in (0.3, 0.7):
        ImageDraw.Draw(d).ellipse(((gap / 2 - r) * k, (gh * f - r) * k, (gap / 2 + r) * k, (gh * f + r) * k), fill=colon_col)
    bg.paste(d.resize((gap, gh), Image.LANCZOS), (x0 + 2 * gw, y))


# ================================================================ 1. big numerals, analog

def numerals(t):
    A, SEC, UI, HANDS, k = t['a'], t['sec'], t['ui'], t.get('hands', WHITE), t.get('k', 1)
    c = Canvas(BK)
    for i in range(60):
        big = i % 5 == 0
        x0, y0 = polar(116, i * 6); x1, y1 = polar(107 if big else 110, i * 6)
        c.line([(x0, y0), (x1, y1)], WHITE if big else dim(A, 0.5), 2 if big else 1)
    for h in range(1, 13):
        x, y = polar(88, h * 30)
        c.d.text((x * S, y * S), str(h), font=F(UI, round(27 * k) * S), fill=A, anchor='mm')
    c.ellipse((8, 8, 50, 50), CARD); c.ellipse((190, 8, 232, 50), CARD)
    c.heart(29, 19, 5, (255, 70, 90))
    runner(c, 211, 21, 7, SEC)
    bg = c.done()
    els = [digits(HEART, 29, 29, num(UI, round(13 * k), WHITE, CARD), align=CENTER),
           digits(STEPS, 211, 32, num(UI, round(11 * k), WHITE, CARD), align=CENTER),
           digits(DAY, 158, 131, dig(UI, round(18 * k), SEC, BK), align=CENTER),
           by_value(WEEKDAY, 6, 251, wkd(UI, round(14 * k), A, BK)),
           digits(BATT_PCT, 212, 253, num(UI, round(14 * k), WHITE, BK), align=RIGHT)]
    bg.paste(txt('%', UI, 13, A, BK), (213, 253))
    els += [hand(HOUR, lozenge(58, 0, 10, HANDS)), hand(MINUTE, lozenge(98, 0, 10, HANDS)),
            hand(SECOND, make_hand(108, 20, 2, SEC, BK, hub=3, hub_color=SEC))]
    return bg, els


# ================================================================ 2. moon month

def moon_disc(c, x, y, r, age, lit, dark):
    """Moon at `age` (0 new, 0.5 full, 1 new), northern view: lit on the right while waxing."""
    k = 8
    n = int(2 * r * S * k)
    im = Image.new('RGB', (n, n), dark); px = im.load()
    t = math.cos(2 * math.pi * age)
    for j in range(n):
        v = (j + .5) / n * 2 - 1
        e = math.sqrt(max(0, 1 - v * v))
        for i in range(n):
            u = (i + .5) / n * 2 - 1
            if (u > t * e) if age <= 0.5 else (u < -t * e):
                px[i, j] = lit
    m = Image.new('L', (n, n), 0); ImageDraw.Draw(m).ellipse((0, 0, n - 1, n - 1), fill=255)
    z = (n // k, n // k)
    c.im.paste(im.resize(z, Image.LANCZOS), (round((x - r) * S), round((y - r) * S)), m.resize(z, Image.LANCZOS))


def moon(t):
    GOLD, INK, MOON, UI = t['a'], t['ink'], t['moon'], t['ui']
    rnd = random.Random(7)
    c = Canvas(BK)
    for _ in range(46):
        x, y = rnd.uniform(4, 236), rnd.uniform(4, 276)
        if math.hypot(x - 120, y - 140) > 122 and 34 < x < 206:
            c.ellipse((x - .7, y - .7, x + .7, y + .7), dim(INK, rnd.uniform(.35, .8)))
    for r in (117, 97, 79):
        c.arc(120, 140, r, 0, 360, dim(GOLD, 0.45), 1)
    for i in range(30):
        a = i * 12
        c.line([polar(117, a + 6), polar(79, a + 6)], dim(GOLD, 0.25), 1)
        full = i == 14
        glyph_at(c, f'{i + 1:02d}', UI, t.get('ring', 11), GOLD if full or i == 0 else dim(INK, 0.8), 107, a, 120, 140, a if not 90 < a < 270 else a + 180)
        x, y = polar(88, a)
        moon_disc(c, x, y, 5.6, i / 29.5, INK, t['dark'])
    c.ticks(120, 140, 75, 60, 4, dim(GOLD, 0.7), 1, every=5, long=(7, 2))
    c.ellipse((55, 75, 185, 205), MOON)
    for x, y, r in ((82, 104, 8), (146, 92, 6), (104, 188, 7), (152, 184, 9), (72, 166, 5), (122, 88, 4)):
        c.ellipse((x - r, y - r, x + r, y + r), dim(MOON, 0.72))
    c.heart(212, 17, 5, GOLD); runner(c, 28, 18, 7, GOLD)
    bg = c.done()
    els = []
    clock(bg, els, 120, 124, dig(t['big'], t['bigsize'], INK, MOON), GOLD, gap=10)
    els += [centred(by_value(AMPM, 0, 104, ampm(UI, 13, GOLD, MOON)), 120),
            centred(by_value(WEEKDAY, 0, 164, wkd(UI, 14, INK, MOON)), 120),
            digits(STEPS, 28, 30, num(UI, t.get('steps', 12), INK, BK), align=CENTER),
            digits(HEART, 212, 28, num(UI, 14, INK, BK), align=CENTER),
            by_value(BATTERY, 14, 240, ring_set(26, GOLD, dim(GOLD, 0.25), BK, width=4)),
            digits(DAY, 212, 247, dig(UI, 17, GOLD, BK), align=CENTER)]
    # a small marker that runs along the minute track once a minute
    tip = Image.new('RGB', (10, 78), BK)
    ImageDraw.Draw(tip).polygon([(5, 1), (8, 9), (2, 9)], fill=t['sec'])
    els.append(hand(SECOND, Hand(tip, 77)))
    return bg, els


# ================================================================ 3. chronograph with three sub-dials

def chrono(t):
    RING, DARK, FACE, RED = t['ring'], t['dark'], t['face'], t['sec']
    UI = t['ui']
    c = Canvas(BK)
    c.ellipse((4, 24, 236, 256), RING)
    for i in range(300):
        if i % 5:
            c.line([polar(115, i * 1.2), polar(112, i * 1.2)], dim(RING, 0.5), 1)
    for i in range(60):
        c.line([polar(115, i * 6), polar(108 if i % 5 else 105, i * 6)], DARK, 2 if i % 5 == 0 else 1)
    for h in range(1, 13):
        x, y = polar(94, h * 30)
        c.d.text((x * S, y * S), str(h), font=F(UI, t.get('hours', 18) * S), fill=DARK, anchor='mm')
    c.ellipse((38, 58, 202, 222), BK)
    label(c, (120, 84), 'CHRONO', UI, 12, RING, anchor='mm')
    for x, y in ((76, 140), (164, 140), (120, 186)):
        c.ellipse((x - 30, y - 30, x + 30, y + 30), FACE)
    c.ticks(120, 186, 28, 60, 3, (150, 160, 156), 1, every=5, long=(4, 1))
    for v, a in ((60, 0), (15, 90), (30, 180), (45, 270)):
        x, y = polar(18, a, 120, 186)
        label(c, (x, y), str(v), UI, 9, (20, 24, 24), anchor='mm')
    c.heart(164, 125, 6, RED)
    label(c, (164, 158), 'BPM', UI, 8, (70, 80, 78), anchor='mm')
    runner(c, 28, 18, 7, RING)
    bg = c.done()
    ink = (16, 20, 20)
    week = wkd(UI, 13, WHITE, BK)
    els = [by_value(BATTERY, 56, 120, ring_set(40, t['batt'], (196, 210, 204), FACE, width=4)),
           digits(BATT_PCT, 76, 135, num(UI, t.get('steps', 12), ink, FACE), align=CENTER),
           digits(HEART, 164, 135, num(UI, 17, ink, FACE), align=CENTER),
           digits(STEPS, 28, 30, num(UI, t.get('steps', 12), WHITE, BK), align=CENTER),
           by_value(WEEKDAY, 209 - week.size[0] // 2, 19, week),
           digits(DAY, 212, 250, dig(UI, 15, RING, BK), align=CENTER),
           by_value(AMPM, 17, 250, ampm(UI, 14, RING, BK)),
           hand(HOUR, lozenge(60, 0, 9, WHITE, inner=(10, 12, 12))),
           hand(MINUTE, lozenge(100, 0, 9, WHITE, inner=(10, 12, 12))),
           hand(SECOND, make_hand(25, 6, 2, RED, FACE, hub=3, hub_color=RED), 120, 186)]
    return bg, els


# ================================================================ 4. world time

CITIES = [('LONDON', 0), ('PARIS', 1), ('CAIRO', 2), ('MOSCOW', 3), ('DUBAI', 4), ('KARACHI', 5), ('DHAKA', 6),
          ('BANGKOK', 7), ('BEIJING', 8), ('TOKYO', 9), ('SYDNEY', 10), ('NOUMEA', 11), ('AUCKLAND', 12),
          ('SAMOA', -11), ('HAWAII', -10), ('ALASKA', -9), ('L.A.', -8), ('DENVER', -7), ('MEXICO', -6),
          ('NEW YORK', -5), ('CARACAS', -4), ('RIO', -3), ('S.GEORGIA', -2), ('AZORES', -1)]


def world(t):
    RING, PAPER, INNER, HOT = t['ring'], t['paper'], t['inner'], t['a']
    NAR, UI = t.get('city', ('bahnschrift.ttf', b'SemiBold Condensed')), t['ui']
    c = Canvas(BK)
    c.ellipse((1, 21, 239, 259), RING)
    c.ellipse((37, 57, 203, 223), PAPER)
    c.ellipse((54, 74, 186, 206), INNER)
    for k in (18, 38, 56):                                   # globe lines
        c.ellipse((120 - k, 75, 120 + k, 205), None, outline=dim(RING, 1.0), width=1)
    for y in (96, 184):
        half = math.sqrt(65 ** 2 - (y - 140) ** 2)
        c.line([(120 - half, y), (120 + half, y)], RING, 1)
    for i, (name, off) in enumerate(CITIES):
        a = i * 15
        arc_text(c, name, NAR, t.get('citysize', 10), PAPER if i % 2 else WHITE, 111 if i % 2 == 0 else 97, a)
        s = f'{off:+d}' if off else '0'
        glyph_at(c, s, NAR, 11, INNER if off else (190, 40, 40), 74.5, a, 120, 140, a if not 90 < a < 270 else a + 180)
    c.heart(28, 17, 5, HOT); runner(c, 212, 18, 7, HOT)
    bg = c.done()
    # The time sits on a flat band, because the digits carry their own background.
    ImageDraw.Draw(bg).rectangle((62, 119, 178, 161), fill=INNER)
    els = []
    g = dig(t.get('big', UI), t['bigsize'], WHITE, INNER)
    clock(bg, els, 120, 140 - g.size[1] // 2, g, HOT, gap=10)
    els += [centred(by_value(AMPM, 0, 100, ampm(UI, 13, HOT, INNER)), 120),
            centred(by_value(WEEKDAY, 0, 166, wkd(UI, 14, WHITE, INNER)), 120),
            digits(HEART, 28, 28, num(UI, 14, WHITE, BK), align=CENTER),
            digits(STEPS, 212, 30, num(UI, t.get('steps', 12), WHITE, BK), align=CENTER),
            by_value(BATTERY, 14, 240, ring_set(26, HOT, dim(HOT, 0.25), BK, width=4)),
            digits(DAY, 212, 247, dig(UI, 17, HOT, BK), align=CENTER)]
    ImageDraw.Draw(bg).rectangle((els[2].x - 2, 98, els[2].x + els[2].glyphs.size[0] + 1, 114), fill=INNER)
    ImageDraw.Draw(bg).rectangle((els[3].x - 1, 165, els[3].x + els[3].glyphs.size[0], 167 + els[3].glyphs.size[1]), fill=INNER)
    return bg, els


# ================================================================ 5. rails around the edge

def rail_set(w, h, col, bg):
    """11 battery images: an upright rail that fills from the bottom."""
    out = []
    for i in range(11):
        im = Image.new('RGB', (w * S, h * S), bg)
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((0, 0, w * S - 1, h * S - 1), radius=w * S // 2, fill=dim(col, 0.25))
        if i:
            top = (h - max(w, h * i / 10)) * S
            d.rounded_rectangle((0, top, w * S - 1, h * S - 1), radius=w * S // 2, fill=col)
        out.append(im.resize((w, h), Image.LANCZOS))
    return Glyphs(out)


def rails(t):
    A, B, G, P = t['a'], t['b'], t['g'], t['p']
    UI, BIG, k = t['ui'], t['big'], t.get('k', 1)
    c = Canvas(BK)
    w, r = 7, 46

    def corner(x0, x1, y0, y1, right, col):
        """Rail along the top and round one upper corner, with round ends."""
        cx = x1 - r if right else x0 + r
        c.d.arc(c._b((cx - r, y0, cx + r, y0 + 2 * r)), 270 if right else 180, 360 if right else 270, fill=col, width=w * S)
        if right:
            c.rect((x0, y0, cx + 1, y0 + w), col, r=3); c.rect((x1 - w, y0 + r - 1, x1, y1), col, r=3)
            c.rect((cx - 6, y0, cx + 1, y0 + w), col); c.rect((x1 - w, y0 + r - 1, x1, y0 + r + 6), col)
        else:
            c.rect((cx - 1, y0, x1, y0 + w), col, r=3); c.rect((x0, y0 + r - 1, x0 + w, y1), col, r=3)
            c.rect((cx - 1, y0, cx + 6, y0 + w), col); c.rect((x0, y0 + r - 1, x0 + w, y0 + r + 6), col)
    corner(4, 116, 4, 136, False, A)
    corner(124, 236, 4, 136, True, B)
    c.rect((4, 144, 4 + w, 246), P, r=3)
    c.rect((20, 116, 220, 186), CARD, r=14)
    runner(c, 40, 136, 9, G)
    label(c, (56, 137), 'Steps today', UI, round(15 * k), WHITE, anchor='lm')
    for x in (52, 120, 188):
        c.ellipse((x - 29, 192, x + 29, 250), CARD)
    c.heart(52, 204, 6, B)
    label(c, (52, 240), 'BPM', UI, 10, B, anchor='mm')
    c.flame(188, 205, 7, A)
    label(c, (188, 240), 'KCAL', UI, 10, A, anchor='mm')
    c.arc(120, 221, 24, 0, 360, dim(P, 0.4), 3)
    bg = c.done()
    els = []
    date_line(bg, els, 120, 20, UI, round(17 * k), WHITE, A)
    g = dig(BIG, t['bigsize'], WHITE, BK)
    clock(bg, els, 120, 46, g, A, gap=16, r=4)
    els += [digits(STEPS, 32, 152, num(BIG, t['stepsize'], G, CARD)),
            by_value(AMPM, 184, 156, ampm(UI, round(18 * k), WHITE, CARD)),
            digits(HEART, 52, 214, num(UI, round(20 * k), WHITE, CARD), align=CENTER),
            digits(SECOND, 120, 212, dig(UI, round(24 * k), P, CARD), align=CENTER),
            digits(KCAL, 188, 216, num(UI, round(16 * k), WHITE, CARD), align=CENTER),
            by_value(BATTERY, 236 - w, 144, rail_set(w, 102, G, BK)),
            digits(BATT_PCT, 118, 259, num(UI, 15, G, BK), align=RIGHT)]
    bg.paste(txt('% BATTERY', UI, 13, G, BK), (120, 260))
    return bg, els


BAHN, NARROW = 'bahnschrift.ttf', b'SemiBold Condensed'

FACES = [
    ('Pilot Ice', numerals, dict(a=(120, 214, 255), sec=(255, 120, 40), ui=(BAHN, b'SemiBold'))),
    ('Pilot Lime', numerals, dict(a=(182, 255, 60), sec=(255, 60, 120), ui='seguibl.ttf', k=0.9)),
    ('Pilot Rose', numerals, dict(a=(255, 150, 170), sec=(255, 214, 90), ui='timesbd.ttf', hands=(255, 236, 226), k=1.04)),
    ('Moon Month Gold', moon, dict(a=(240, 196, 110), ink=(255, 246, 226), moon=(38, 34, 30), dark=(58, 50, 40),
                                   sec=(255, 120, 60), ui='cambriab.ttf', big='cambria.ttc', bigsize=42)),
    ('Moon Month Silver', moon, dict(a=(140, 196, 255), ink=(240, 246, 255), moon=(28, 34, 46), dark=(44, 54, 74),
                                     sec=(255, 90, 110), ui='seguisb.ttf', big='segoeuil.ttf', bigsize=44)),
    ('Moon Month Jade', moon, dict(a=(80, 226, 176), ink=(230, 255, 244), moon=(20, 38, 34), dark=(32, 62, 54),
                                   sec=(255, 200, 70), ui='consolab.ttf', big='consola.ttf', bigsize=44)),
    ('Chrono Mint', chrono, dict(ring=(64, 224, 168), dark=(2, 40, 30), face=(236, 244, 240), sec=(230, 40, 60),
                                 batt=(16, 160, 112), ui='trebucbd.ttf')),
    ('Chrono Sun', chrono, dict(ring=(255, 206, 40), dark=(48, 32, 0), face=(255, 248, 226), sec=(220, 50, 30),
                                batt=(214, 140, 0), ui=(BAHN, b'Bold'), hours=20)),
    ('Chrono Sky', chrono, dict(ring=(96, 172, 255), dark=(4, 20, 56), face=(236, 242, 252), sec=(240, 90, 20),
                                batt=(40, 104, 220), ui='timesbd.ttf', hours=21, steps=13)),
    ('World Plum', world, dict(ring=(104, 28, 72), paper=(255, 226, 204), inner=(52, 14, 40), a=(255, 150, 90),
                               ui='framd.ttf', bigsize=44)),
    ('World Forest', world, dict(ring=(16, 82, 58), paper=(232, 246, 214), inner=(6, 38, 28), a=(255, 206, 80),
                                 ui='cambriab.ttf', bigsize=42)),
    ('World Cobalt', world, dict(ring=(28, 52, 140), paper=(214, 232, 255), inner=(10, 20, 62), a=(90, 230, 255),
                                 ui='seguisb.ttf', big='segoeuil.ttf', bigsize=46, city='seguisb.ttf', citysize=9)),
    ('Rail Amber', rails, dict(a=(255, 176, 32), b=(255, 92, 60), g=(150, 240, 70), p=(60, 210, 230),
                               ui=(BAHN, b'SemiBold SemiCondensed'), big=(BAHN, b'Bold SemiCondensed'), bigsize=66, stepsize=32)),
    ('Rail Ocean', rails, dict(a=(70, 180, 255), b=(120, 120, 255), g=(60, 240, 200), p=(190, 230, 255),
                               ui='seguisb.ttf', big='seguibl.ttf', bigsize=60, stepsize=28, k=0.92)),
    ('Rail Candy', rails, dict(a=(255, 110, 190), b=(190, 110, 255), g=(255, 220, 80), p=(110, 240, 160),
                               ui='trebucbd.ttf', big='cambriab.ttf', bigsize=64, stepsize=32, k=0.9)),
]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    sheet = Image.new('RGB', (5 * 250, 3 * 305), (60, 60, 60))
    for i, (name, fn, theme) in enumerate(FACES):
        bg, els = fn(theme)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        assert not bad and len(els) <= 15, (name, bad, len(els))
        _, size = build(bg, els, os.path.join(out, name + '.bin'), pack_bg=True)
        full = render(bg, els)
        full.save(os.path.join(out, name + '.png'))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{name:18s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:3]}'))
        x, y = (i // 3) * 250 + 5, (i % 3) * 305 + 5
        sheet.paste(full, (x, y))
        ImageDraw.Draw(sheet).text((x, y + 284), name, fill=WHITE)
    sheet.save(os.path.join(out, 'sheet.png'))
