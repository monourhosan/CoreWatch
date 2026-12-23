"""21 faces on black: 7 layouts (one per photo of 23 Dec, second set) x 3 themes with their own colours and font.
python -X utf8 designs6.py <out dir>   (run from tools/face)

Original designs in those styles, not copies. Live fields are only what this watch has. The sun arc, the coloured
arcs, the compass marks and the two-colour ring are fixed art. Corner fields stay inside a 42-pixel corner radius,
hands are stored as hour, minute, second, and the background is compressed (see README).
"""
import math, os, sys
from PIL import Image, ImageDraw
from facelib import *
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import runner, ring_set, centred
from designs4 import num, dig, txt, wkd, ampm, F
from designs5 import BK, CARD, BAHN, NARROW, polar, label, glyph_at, lozenge, date_line, clock

GREY = (150, 152, 160)


def upright(a):
    """Turn for a number at angle a, so the lower half does not stand on its head."""
    return a if not 90 < a % 360 < 270 else a + 180


def mix(a, b, f):
    return tuple(int(x * (1 - f) + y * f) for x, y in zip(a, b))


def corner_steps(c, t, col, x=28):
    runner(c, x, 18, 7, col)
    return digits(STEPS, x, 30, num(t['ui'], t.get('steps', 12), WHITE, BK), align=CENTER)


def corner_heart(c, t, col, x=212):
    c.heart(x, 17, 5, col)
    return digits(HEART, x, 28, num(t['ui'], 14, WHITE, BK), align=CENTER)


# ================================================================ 1. sun arc in the middle

def arc_set(w, h, cx, cy, r, a0, a1, col, width):
    """11 battery images: an arc round (cx, cy), given in the image's own pixels, that fills from a0 to a1."""
    out = []
    for i in range(11):
        c = Image.new('RGB', (w * S, h * S), BK)
        d = ImageDraw.Draw(c)

        def stroke(to, colour):
            n = max(1, int((to - a0) * 2))
            for k in range(n + 1):
                x, y = polar(r, a0 + (to - a0) * k / n, cx, cy)
                d.ellipse([v * S for v in (x - width / 2, y - width / 2, x + width / 2, y + width / 2)], fill=colour)
        stroke(a1, dim(col, 0.3))
        if i:
            stroke(a0 + (a1 - a0) * i / 10, col)
        out.append(c.resize((w, h), Image.LANCZOS))
    return Glyphs(out)


def solar(t):
    A, SEC, DIAL, INNER, UI = t['a'], t['sec'], t['dial'], t['inner'], t['ui']
    c = Canvas(BK)
    c.ellipse((27, 47, 213, 233), t['rim']); c.ellipse((29, 49, 211, 231), DIAL)
    for i in range(60):
        big = i % 5 == 0
        c.line([polar(89, i * 6), polar(82 if big else 85, i * 6)], A if big else dim(A, 0.5), 1)
    for h in range(1, 13):
        main = h % 3 == 0
        label(c, polar(69, h * 30), str(h), UI, 21 if main else 13, WHITE if main else A)
    c.ellipse((69, 89, 171, 191), dim(A, 0.6)); c.ellipse((70, 90, 170, 190), INNER)
    for k in range(181):                                     # the day from sunrise to night
        a = -110 + k
        x, y = polar(37, a)
        col = mix(t['dawn'], t['noon'], k / 95) if k <= 95 else mix(INNER, A, 0.3)
        r = 4 if k <= 95 else 2.5
        c.ellipse((x - r, y - r, x + r, y + r), col)
    x, y = polar(37, -15); c.ellipse((x - 6, y - 6, x + 6, y + 6), WHITE)
    x, y = polar(37, -110); c.ellipse((x - 5, y - 5, x + 5, y + 5), t['dawn'])
    x, y = polar(37, 70); c.ellipse((x - 6, y - 6, x + 6, y + 6), A); c.ellipse((x - 3, y - 8, x + 8, y + 3), INNER)
    for a0, a1, col in ((-62, -32, t['s']), (32, 62, t['h']), (118, 148, SEC), (212, 242, t['k'])):
        c.arc(120, 140, 104, a0, a1, col, 5)
    els = [corner_steps(c, t, t['s']), corner_heart(c, t, t['h'])]
    label(c, (28, 262), 'KCAL', UI, 10, t['k'])
    bg = c.done()
    els += [by_value(BATTERY, 84, 33, arc_set(72, 14, 36, 107, 101, -18, 18, SEC, 6)),
            digits(BATT_PCT, 120, 17, num(UI, 14, WHITE, BK), align=CENTER),
            digits(KCAL, 28, 243, num(UI, 12, WHITE, BK), align=CENTER),
            digits(DAY, 212, 247, dig(UI, 17, SEC, BK), align=CENTER),
            centred(by_value(WEEKDAY, 0, 250, wkd(UI, 14, WHITE, BK)), 120)]
    clock(bg, els, 120, 158, dig(UI, 14, WHITE, INNER), WHITE, gap=6, r=1.2)
    els.append(centred(by_value(AMPM, 0, 173, ampm(UI, 10, A, INNER)), 120))
    els += [hand(HOUR, lozenge(46, 0, 7, WHITE, stem_len=12)), hand(MINUTE, lozenge(74, 0, 6, WHITE, stem_len=12)),
            hand(SECOND, make_hand(82, 16, 2, SEC, BK, hub=5, hub_color=SEC))]
    return bg, els


# ================================================================ 2. three scales inside each other

def scales(t):
    A, UI = t['a'], t['ui']
    c = Canvas(BK)
    for i in range(60):
        big = i % 5 == 0
        c.line([polar(116, i * 6), polar(109 if big else 111, i * 6)], WHITE if big else dim(WHITE, 0.75), 2 if big else 1)
        c.line([polar(85, i * 6), polar(79 if big else 81, i * 6)], A if big else dim(A, 0.75), 1)
    for i in range(60):
        big = i % 5 == 0
        c.line([polar(55, i * 6), polar(48 if big else 52, i * 6)], t['b'] if big else dim(t['b'], 0.6), 1)
    for i in range(12):
        a, s = i * 30, f'{i * 5 or 60:02d}'
        glyph_at(c, s, UI, t.get('outer', 13), WHITE, 99, a, 120, 140, upright(a))
        glyph_at(c, s, UI, t.get('mid', 11), A, 69, a, 120, 140, upright(a))
    for h in (12, 3, 6, 9):
        label(c, polar(37, h * 30), str(h), UI, 14, t['b'])
    els = [corner_steps(c, t, A), corner_heart(c, t, A)]
    bg = c.done()
    els += [by_value(BATTERY, 14, 240, ring_set(26, A, dim(A, 0.25), BK, width=4)),
            digits(DAY, 212, 254, dig(UI, 14, A, BK), align=CENTER),
            centred(by_value(WEEKDAY, 0, 238, wkd(UI, 12, WHITE, BK)), 212),
            hand(HOUR, lozenge(52, 0, 9, t['edge'], inner=t['core'])), hand(MINUTE, lozenge(88, 0, 9, t['edge'], inner=t['core'])),
            hand(SECOND, make_hand(112, 18, 2, t['sec'], BK, hub=3, hub_color=t['sec']))]
    return bg, els


# ================================================================ 3. summit: marked ring with a small seconds dial

def summit(t):
    A, UI = t['a'], t['ui']
    SX, SY = 176, 204
    c = Canvas(BK)
    for i in range(120):
        if min(i % 30, 30 - i % 30) > 2:
            c.line([polar(116, i * 3), polar(109, i * 3)], A if i % 10 == 0 else dim(GREY, 0.7), 2 if i % 10 == 0 else 1)
    for a, s in ((0, 'N'), (90, 'E'), (180, 'S'), (270, 'W')):
        label(c, polar(111, a), s, UI, 12, A)
    for r in (99, 82):
        c.arc(120, 140, r, 0, 360, dim(A, 0.7), 1)
    c.arc(120, 140, 99, -14, 14, A, 17)
    c.poly([(111, 55), (117, 44), (121, 50), (124, 46), (130, 55)], BK)
    for i in range(60):
        c.line([polar(79, i * 6), polar(74, i * 6)], A if i <= 30 else dim(A, 0.4), 2 if i % 5 == 0 else 1)
    for a, kind in ((-58, 'tent'), (52, 'flag'), (-90, 'dot'), (222, 'dot'), (200, 'tent')):
        x, y = polar(90.5, a)
        c.ellipse((x - 7, y - 7, x + 7, y + 7), A)
        if kind == 'tent':
            c.poly([(x - 4.5, y + 3), (x, y - 4), (x + 4.5, y + 3)], BK)
        elif kind == 'flag':
            c.line([(x - 2, y - 4), (x - 2, y + 4)], BK, 1); c.poly([(x - 2, y - 4), (x + 4, y - 2), (x - 2, y + 1)], BK)
        else:
            c.ellipse((x - 2.5, y - 2.5, x + 2.5, y + 2.5), BK)
    c.ellipse((SX - 47, SY - 47, SX + 47, SY + 47), BK)
    for i in range(60):
        c.line([polar(43, i * 6, SX, SY), polar(37, i * 6, SX, SY)], WHITE if i % 15 == 0 else dim(GREY, 0.6), 2 if i % 5 == 0 else 1)
    label(c, (SX, SY + 14), 'BPM', UI, 10, WHITE)
    label(c, (95, 179), 'STEPS', UI, 10, A)
    label(c, (212, 19), 'KCAL', UI, 10, A)
    bg = c.done()
    els = []
    date_line(bg, els, 120, 88, UI, 14, WHITE, A, month=False)
    clock(bg, els, 120, 112, dig(t['big'], t['bigsize'], WHITE, BK), A, gap=10)
    els += [digits(STEPS, 95, 158, num(UI, 15, WHITE, BK), align=CENTER),
            digits(HEART, SX, SY - 13, num(UI, 19, WHITE, BK), align=CENTER),
            by_value(BATTERY, 10, 10, ring_set(32, A, dim(A, 0.25), BK, width=4)),
            digits(BATT_PCT, 26, 22, num(t.get('tiny', UI), 10, WHITE, BK), align=CENTER),
            digits(KCAL, 212, 28, num(UI, 13, WHITE, BK), align=CENTER),
            by_value(AMPM, 17, 248, ampm(UI, 14, A, BK))]
    tip = Image.new('RGB', (12, 36), BK)
    ImageDraw.Draw(tip).polygon([(6, 1), (10, 10), (6, 8), (2, 10)], fill=A)
    els.append(hand(SECOND, Hand(tip, 35), SX, SY))
    return bg, els


# ================================================================ 4. numerals made of dots

DOTS = ['01110 10001 10001 10001 10001 10001 01110', '00100 01100 00100 00100 00100 00100 01110',
        '01110 10001 00001 00010 00100 01000 11111', '01110 10001 00001 00110 00001 10001 01110',
        '00010 00110 01010 10010 11111 00010 00010', '11111 10000 11110 00001 00001 10001 01110',
        '01110 10000 10000 11110 10001 10001 01110', '11111 00001 00010 00010 00100 00100 00100',
        '01110 10001 10001 01110 10001 10001 01110', '01110 10001 10001 01111 00001 00001 01110']


def dot_digits(shape, col, ghost):
    P, out = 13, []
    for pat in DOTS:
        im = Image.new('RGB', (6 * P * 4, 7 * P * 4), BK)
        d = ImageDraw.Draw(im)
        for y, row in enumerate(pat.split()):
            for x, on in enumerate(row):
                if on == '0' and not ghost:
                    continue
                m, k = (x + .5) * P * 4, (y + .5) * P * 4
                r = 6.1 * 4 if on == '1' else 1.6 * 4
                f = col if on == '1' else ghost
                if shape == 'round':
                    d.ellipse((m - r, k - r, m + r, k + r), fill=f)
                elif shape == 'square':
                    d.rounded_rectangle((m - r * .9, k - r * .9, m + r * .9, k + r * .9), radius=6, fill=f)
                else:
                    d.polygon([(m, k - r * 1.06), (m + r * 1.06, k), (m, k + r * 1.06), (m - r * 1.06, k)], fill=f)
        out.append(im.resize((6 * P, 7 * P), Image.LANCZOS))
    return Glyphs(out)


def dots(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    c.heart(205, 127, 6, B); runner(c, 205, 172, 8, B)
    bg = c.done()
    hh, mm = dot_digits(t['shape'], A, t.get('ghost')), dot_digits(t['shape'], B, t.get('ghost'))
    els = [digits(HOUR, 17, 37, hh), digits(MINUTE, 17, 152, mm),
           centred(by_value(WEEKDAY, 0, 45, wkd(UI, 16, A, BK)), 205),
           digits(DAY, 205, 66, dig(UI, 28, WHITE, BK), align=CENTER),
           centred(by_value(AMPM, 0, 95, ampm(UI, 13, GREY, BK)), 205),
           digits(HEART, 205, 139, num(UI, 16, WHITE, BK), align=CENTER),
           digits(STEPS, 205, 185, num(UI, t.get('steps', 13), WHITE, BK), align=CENTER),
           by_value(BATTERY, 192, 208, ring_set(26, A, dim(A, 0.25), BK, width=4))]
    return bg, els


# ================================================================ 5. log panel with two filled cards

def panel(t):
    A, SEC, INK, UI, BIG = t['a'], t['sec'], t['ink'], t['ui'], t['big']
    k = t.get('k', 1)
    c = Canvas(BK)
    label(c, (32, 27), 'TODAY', UI, 14, A, anchor='lm')
    c.rect((9, 96, 14, 176), SEC, r=2)
    label(c, (112, 104), 'BATTERY', UI, 11, GREY, anchor='lm'); label(c, (112, 117), 'PERCENT', UI, 11, dim(GREY, 0.7), anchor='lm')
    for x in (24, 124):
        c.rect((x, 134, x + 94, 252), A, r=20)
    runner(c, 71, 150, 9, INK); c.heart(171, 148, 8, INK)
    for x, y, s in ((71, 195, 'STEPS'), (171, 195, 'BPM'), (71, 239, 'KCAL'), (171, 239, 'SEC')):
        label(c, (x, y), s, UI, 10, mix(A, INK, 0.75))
    c.line([(38, 205), (104, 205)], mix(A, INK, 0.35), 1); c.line([(138, 205), (204, 205)], mix(A, INK, 0.35), 1)
    bg = c.done()
    els = []
    date_line(bg, els, 168, 20, UI, 14, WHITE, A)
    g = dig(BIG, t['bigsize'], A, BK)
    clock(bg, els, 24 + (4 * g.size[0] + 12) // 2, 44, g, WHITE, gap=12, r=3)
    els += [by_value(AMPM, 184, 46, ampm(UI, 17, WHITE, BK)),
            by_value(BATTERY, 22, 97, ring_set(28, SEC, dim(SEC, 0.25), BK, width=5)),
            digits(BATT_PCT, 58, 101, num(UI, round(25 * k), WHITE, BK)),
            digits(STEPS, 71, 166, num(UI, round(27 * k), INK, A), align=CENTER),
            digits(HEART, 171, 166, num(UI, round(27 * k), INK, A), align=CENTER),
            digits(KCAL, 71, 213, num(UI, round(22 * k), INK, A), align=CENTER),
            digits(SECOND, 171, 213, dig(UI, round(22 * k), INK, A), align=CENTER)]
    return bg, els


# ================================================================ 6. two-colour ring

def twin(t):
    A, B, DAYC, UI = t['a'], t['b'], t['day'], t['ui']
    c = Canvas(BK)
    c.arc(120, 140, 117, -90, 90, A, 24); c.arc(120, 140, 117, 90, 270, B, 24)
    for i in range(1, 24):
        x, y = polar(105, i * 15)
        if i % 2:
            c.ellipse((x - 1.6, y - 1.6, x + 1.6, y + 1.6), WHITE)
        else:
            c.line([polar(109, i * 15), polar(101, i * 15)], WHITE, 2)
    c.poly([(120, 43), (112, 29), (128, 29)], WHITE)
    for i in range(60):
        c.line([polar(91, i * 6), polar(85 if i % 5 == 0 else 87, i * 6)], WHITE if i % 5 == 0 else GREY, 2 if i % 5 == 0 else 1)
    for h in range(1, 13):
        label(c, polar(71, h * 30), str(h), UI, t.get('hours', 21), WHITE)
    els = [corner_steps(c, t, t['i']), corner_heart(c, t, t['i'])]
    bg = c.done()
    els += [digits(DAY, 157, 133, dig(UI, 16, DAYC, BK), align=CENTER),
            by_value(BATTERY, 14, 240, ring_set(26, t['i'], dim(t['i'], 0.25), BK, width=4)),
            centred(by_value(WEEKDAY, 0, 246, wkd(UI, 14, WHITE, BK)), 210),
            hand(HOUR, lozenge(56, 0, 9, WHITE, inner=(10, 12, 12))), hand(MINUTE, lozenge(96, 0, 9, WHITE, inner=(10, 12, 12))),
            hand(SECOND, make_hand(100, 20, 2, DAYC, BK, hub=3, hub_color=DAYC))]
    return bg, els


# ================================================================ 7. nested stripes

def stripes(t):
    c = Canvas(BK)
    cols, N = t['cols'], t['n']
    for i in range(N):
        f = 1 - i / N
        w, h = 117 * f + 2, 137 * f + 2
        r = max(3, 46 * f)
        k = i / max(1, N - 1) * (len(cols) - 1)
        col = cols[min(len(cols) - 1, int(i * len(cols) / N))] if t.get('steps') else mix(cols[int(k)], cols[min(int(k) + 1, len(cols) - 1)], k % 1)
        c.rect((120 - w, 140 - h, 120 + w, 140 + h), BK, r=r)
        c.rect((121 - w, 141 - h, 119 + w, 139 + h), col, r=r - 1)
        if t.get('line'):
            g = 1 + t['line']
            c.rect((120 - w + g, 140 - h + g, 120 + w - g, 140 + h - g), BK, r=max(1, r - g))
    bg = c.done()
    els = [hand(HOUR, lozenge(58, 0, 11, t['hand'])), hand(MINUTE, lozenge(98, 0, 11, t['hand'])),
           hand(SECOND, make_hand(108, 20, 2, t['sec'], BK, hub=3, hub_color=t['sec']))]
    return bg, els


# ================================================================ themes

SEMI, COND = (BAHN, b'SemiBold'), (BAHN, b'SemiBold SemiCondensed')
LIME, ORANGE = (190, 255, 60), (255, 150, 20)

FACES = [
    ('Solar Teal', solar, dict(a=(120, 164, 190), rim=(168, 206, 208), dial=(16, 38, 50), inner=(6, 14, 20), sec=ORANGE,
                               dawn=(90, 180, 255), noon=(255, 206, 100), s=LIME, h=(255, 90, 110), k=(110, 196, 255), ui='seguisb.ttf')),
    ('Solar Wine', solar, dict(a=(214, 140, 150), rim=(240, 180, 170), dial=(46, 12, 22), inner=(20, 4, 10), sec=(255, 210, 80),
                               dawn=(255, 90, 130), noon=(255, 220, 130), s=(255, 170, 90), h=(255, 80, 110), k=(255, 210, 80), ui='cambriab.ttf')),
    ('Solar Violet', solar, dict(a=(164, 150, 230), rim=(190, 170, 255), dial=(26, 18, 56), inner=(12, 6, 28), sec=(90, 240, 210),
                                 dawn=(150, 90, 255), noon=(255, 170, 220), s=(90, 240, 210), h=(255, 110, 190), k=(255, 200, 90), ui=COND)),
    ('Scale Blue', scales, dict(a=(80, 176, 255), b=(150, 226, 240), edge=(150, 210, 255), core=(24, 92, 200), sec=WHITE, ui=SEMI)),
    ('Scale Ember', scales, dict(a=(255, 130, 60), b=(255, 206, 120), edge=(255, 220, 190), core=(200, 60, 20), sec=(255, 230, 90), ui='trebucbd.ttf')),
    ('Scale Lime', scales, dict(a=(150, 240, 70), b=(220, 255, 170), edge=(230, 255, 200), core=(50, 130, 30), sec=(255, 80, 130), ui='consolab.ttf', outer=14, mid=12)),
    ('Summit Pink', summit, dict(a=(255, 168, 216), ui='seguisb.ttf', big=(BAHN, b'SemiLight SemiCondensed'), bigsize=52, tiny=(BAHN, NARROW))),
    ('Summit Aqua', summit, dict(a=(90, 230, 230), ui=COND, big='seguibl.ttf', bigsize=42)),
    ('Summit Gold', summit, dict(a=(250, 200, 90), ui='cambriab.ttf', big='cambriab.ttf', bigsize=46, tiny=(BAHN, NARROW))),
    ('Dots White', dots, dict(a=WHITE, b=WHITE, shape='round', ui='seguisb.ttf')),
    ('Dots Amber', dots, dict(a=(255, 176, 40), b=(255, 110, 40), shape='square', ghost=(60, 40, 16), ui='consolab.ttf')),
    ('Dots Cyan', dots, dict(a=(80, 230, 255), b=(190, 130, 255), shape='diamond', ui=COND, steps=14)),
    ('Depth Aqua', panel, dict(a=(30, 232, 212), sec=ORANGE, ink=(0, 26, 26), ui='seguisb.ttf', big='segoeui.ttf', bigsize=56, k=0.95)),
    ('Depth Coral', panel, dict(a=(255, 124, 104), sec=(255, 220, 80), ink=(44, 6, 6), ui='trebucbd.ttf', big='cambriab.ttf', bigsize=58, k=0.95)),
    ('Depth Volt', panel, dict(a=(206, 255, 50), sec=(255, 70, 140), ink=(20, 28, 0), ui=COND, big=(BAHN, b'Bold SemiCondensed'), bigsize=60)),
    ('Twin Navy', twin, dict(a=(24, 76, 112), b=(206, 60, 66), day=ORANGE, i=(255, 110, 110), ui='seguisb.ttf')),
    ('Twin Forest', twin, dict(a=(20, 96, 66), b=(206, 150, 40), day=(255, 214, 90), i=(120, 226, 160), ui='timesbd.ttf', hours=23)),
    ('Twin Violet', twin, dict(a=(86, 50, 170), b=(0, 140, 150), day=(255, 110, 200), i=(190, 150, 255), ui=SEMI, hours=22)),
    ('Stripe Rainbow', stripes, dict(cols=[(214, 10, 14), (255, 60, 10), (255, 110, 10), (255, 190, 10), (250, 250, 30), (130, 200, 50), (0, 160, 220), (190, 40, 140)],
                                     n=20, steps=True, hand=WHITE, sec=(230, 230, 230))),
    ('Stripe Ocean', stripes, dict(cols=[(6, 30, 84), (0, 90, 190), (0, 170, 220), (60, 230, 200), (210, 255, 230)], n=16, hand=WHITE, sec=(255, 150, 60))),
    ('Stripe Neon', stripes, dict(cols=[(255, 40, 140), (190, 60, 255), (60, 120, 255), (40, 230, 255), (120, 255, 140)], n=11, line=2.2, hand=(255, 240, 200), sec=(255, 220, 60))),
]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    sheet = Image.new('RGB', (7 * 250, 3 * 305), (60, 60, 60))
    for i, (name, fn, theme) in enumerate(FACES):
        bg, els = fn(theme)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        assert not bad and len(els) <= 15, (name, bad, len(els))
        _, size = build(bg, els, os.path.join(out, name + '.bin'), pack_bg=True)
        full = render(bg, els)
        full.save(os.path.join(out, name + '.png'))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{name:16s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:3]}'))
        x, y = (i // 3) * 250 + 5, (i % 3) * 305 + 5
        sheet.paste(full, (x, y))
        ImageDraw.Draw(sheet).text((x, y + 284), name, fill=WHITE)
    sheet.save(os.path.join(out, 'sheet.png'))
