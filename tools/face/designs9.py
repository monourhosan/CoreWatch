"""14 variants of the 7 photo faces (designs8.py) in which every number is live: two per photo.
python -X utf8 designs9.py <out dir>   (run from tools/face)

The fixed pictures of designs8 (weather, UV, song, appointment, heart-rate graph) are replaced by heart rate, steps,
kcal, battery, seconds, AM/PM and the date. Distance and Bluetooth are left out: never confirmed on the watch.
"""
import math, os, sys
from PIL import Image, ImageDraw
from facelib import *
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import centred
from designs4 import F, num, dig, wkd, ampm
from designs5 import BK, BAHN, polar, label
from designs7 import edge
from designs8 import (BLOCK, GEO, GEO_H, colon, date_row, gauge, heavy, round_arc, runner, strokes, tick_stroke)

COND = (BAHN, b'Bold SemiCondensed')


def seconds_dial(c, x, y, r, t, bg):
    """Marks and numbers of a small seconds dial; the hand is a live element."""
    c.ticks(x, y, r - 3, 60, 3, t['b'], 1, every=5, long=(5, 1))
    for s, a in (('60', 0), ('15', 90), ('30', 180), ('45', 270)):
        label(c, polar(r - 13, a, x, y), s, t['ui'], 9, t['a'])


def seconds_hand(x, y, length, t, bg):
    return hand(SECOND, make_hand(length, 5, 2, t['sec'], bg, hub=2, hub_color=t['sec']), x, y)


# 1. tall numerals; battery, steps, heart rate
def live1(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    c = Canvas(BK)
    colon(c, 114, 93, 150, 5, B)
    for x in (55, 120, 186):
        c.ellipse((x - 28, 203, x + 28, 259), CARD, outline=dim(B, .4), width=1)
    runner(c, 120, 219, 8, B); c.heart(186, 217, 4.5, B); label(c, (186, 247), 'BPM', UI, 9, B)
    bg = c.done()
    g = heavy(t['big'], 38, 133, 35, A, BK, 0, t.get('bold', 2))
    els = [digits(HOUR, 32, 55, g), digits(MINUTE, 123, 55, g)]
    date_row(bg, els, 120, 27, UI, 17, B)
    els += [by_value(BATTERY, 27, 203, gauge(44, 5, B, dim(B, .25), CARD, disc=57, rim=dim(B, .4))),
            digits(BATT_PCT, 55, 224, num(UI, 14, A, CARD), align=CENTER),
            digits(STEPS, 120, 233, num(UI, 12, A, CARD), align=CENTER),
            digits(HEART, 186, 224, num(UI, 17, A, CARD), align=CENTER),
            centred(by_value(AMPM, 0, 262, ampm(UI, 11, B, BK)), 120)]
    return bg, els


# 2. ticks round the edge; card with heart rate, steps and calories
def live2(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    c = Canvas(BK)
    for i, (x, y, nx, ny) in enumerate(edge(112, 6, 46)):
        right = i <= 56
        y = 140 + (y - 140) * .95
        c.line([(x, y), (x + nx * 9, y + ny * 9)], B if right else dim(B, .5), 3 if right else 2)
    colon(c, 120, 76, 95, 3.6, B)
    c.rect((25, 115, 215, 193), CARD, r=13, outline=dim(B, .4), width=1)
    c.heart(42, 132, 6, B); label(c, (202, 133), 'BPM NOW', UI, 13, B, anchor='rm')
    c.line([(36, 149), (204, 149)], dim(B, .4), 1); c.line([(126, 155), (126, 187)], dim(B, .4), 1)
    label(c, (76, 184), 'STEPS', UI, 10, B); label(c, (166, 184), 'KCAL', UI, 10, B)
    for x in (58, 120, 182):
        c.ellipse((x - 25, 200, x + 25, 250), CARD, outline=dim(B, .4), width=1)
    seconds_dial(c, 120, 225, 25, t, CARD)
    bg = c.done()
    g = heavy(t['big'], 38, 44, 35, A, BK, 0, t.get('bold', 0))
    els = [digits(HOUR, 38, 62, g), digits(MINUTE, 126, 62, g)]
    date_row(bg, els, 120, 40, UI, 15, B)
    ap = ampm(UI, 17, A, CARD)
    els += [digits(HEART, 56, 123, num(UI, 21, A, CARD)),
            digits(STEPS, 76, 156, num(UI, 20, A, CARD), align=CENTER),
            digits(KCAL, 166, 156, num(UI, 20, A, CARD), align=CENTER),
            by_value(BATTERY, 33, 200, gauge(45, 4, B, dim(B, .25), CARD, disc=51, rim=dim(B, .4))),
            digits(BATT_PCT, 58, 218, num(UI, 14, A, CARD), align=CENTER),
            centred(by_value(AMPM, 0, 225 - ap.size[1] // 2, ap), 182),
            seconds_hand(120, 225, 19, t, CARD)]
    return bg, els


# 3. globe with leaning numerals; live fields in the corners
def live3(t):
    A, B, UI = t['a'], t['b'], t['ui']
    GX, GY, R = 120, 140, 98
    c = Canvas(BK)
    P = (.31, .67, math.sqrt(1 - .31 ** 2 - .67 ** 2))
    n = math.hypot(P[0], P[2]); U = (P[2] / n, 0, -P[0] / n)
    V = (P[1] * U[2] - P[2] * U[1], P[2] * U[0] - P[0] * U[2], P[0] * U[1] - P[1] * U[0])

    def at(lat, lon):
        lat, lon = math.radians(lat), math.radians(lon)
        k = (math.cos(lat) * math.cos(lon), math.cos(lat) * math.sin(lon), math.sin(lat))
        x, y, z = (k[0] * U[i] + k[1] * V[i] + k[2] * P[i] for i in range(3))
        return GX + x * R, GY - y * R, z

    def curve(pts):
        for p, q in zip(pts, pts[1:]):
            if p[2] > 0 and q[2] > 0:
                c.line([p[:2], q[:2]], dim(t['wire'], .45 + .3 * p[2]), 1)
    for lon in range(0, 360, 10):
        curve([at(l, lon) for l in range(-88, 81, 4)])
    for lat in range(-80, 81, 10):
        curve([at(lat, l) for l in range(0, 361, 4)])
    c.ellipse((GX - R, GY - R, GX + R, GY + R), None, outline=dim(t['wire'], .6), width=1)
    HX, HY, MY, gw, gh = 68, 80, 141, 52, 58
    c.d.rounded_rectangle([v * S for v in (HX - 3, HY - 3, HX + 2 * gw + 3, MY + gh + 3)], radius=8 * S, fill=BK)
    runner(c, 32, 21, 8, B); c.heart(208, 19, 5.5, B)
    bg = c.done()
    if t['big']:
        g = heavy(t['big'], gw, gh, 40, A, BK, .15, t.get('bold', 0))
    else:
        g = strokes(BLOCK, gw, gh, 30, 43, 13, A, BK, slope=.17, thin=6)
    return bg, [digits(HOUR, HX, HY, g), digits(MINUTE, HX, MY, g),
                digits(STEPS, 34, 33, num(UI, 13, A, BK), align=CENTER), digits(HEART, 206, 31, num(UI, 15, A, BK), align=CENTER),
                by_value(BATTERY, 13, 226, gauge(36, 4, B, dim(B, .25), BK, disc=38)),
                digits(BATT_PCT, 32, 238, num(UI, 11, A, BK), align=CENTER),
                centred(by_value(WEEKDAY, 0, 227, wkd(UI, 13, B, BK)), 206), digits(DAY, 206, 243, dig(UI, 17, A, BK), align=CENTER),
                centred(by_value(AMPM, 0, 250, ampm(UI, 13, B, BK)), 120)]


# 4. tall numerals; heart rate with battery ring, steps, running seconds
def live4(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    Y = 227
    c = Canvas(BK)
    colon(c, 117, 90, 147, 5.5, B)
    for x in (53, 120, 187):
        c.ellipse((x - 28, Y - 28, x + 28, Y + 28), CARD, outline=dim(B, .6), width=1)
    seconds_dial(c, 187, Y, 28, t, CARD)
    label(c, (120, Y + 13), 'STEPS', UI, 9, B); runner(c, 120, Y - 15, 6, B)
    bg = c.done()
    g = heavy(t['big'], 39, 132, 36, A, BK, 0, t.get('bold', 6))
    els = [digits(HOUR, 33, 52, g), digits(MINUTE, 124, 52, g)]
    date_row(bg, els, 120, 25, UI, 17, B)
    # the ring shows the battery, the number inside is the heart rate
    ring = gauge(54, 4, B, dim(B, .25), CARD, disc=57, rim=dim(B, .6))
    for im in ring.images:
        c2 = Canvas(BK); c2.heart(28, 14, 4, B); label(c2, (28, 42), 'BPM', UI, 9, B)
        over = c2.done().crop((0, 0, 57, 57))
        im.paste(over, (0, 0), over.convert('L').point(lambda v: 255 if v > 60 else 0))
    els += [by_value(BATTERY, 25, Y - 28, ring), digits(HEART, 53, Y - 9, num(UI, 16, A, CARD), align=CENTER),
            digits(STEPS, 120, Y - 6, num(UI, 13, A, CARD), align=CENTER),
            centred(by_value(AMPM, 0, 262, ampm(UI, 11, B, BK)), 120), seconds_hand(187, Y, 21, t, CARD)]
    return bg, els


# 5. coloured disc with the time; live strip where the photo has the weather
def live5(t):
    A, B, UI, CARD, DISC, INK = t['a'], t['b'], t['ui'], t['card'], t['disc'], (8, 8, 8)
    DX, DY = 146, 80
    c = Canvas(BK)
    for y in (47, 120):
        c.ellipse((13, y - 28, 69, y + 28), CARD)
    c.heart(41, 34, 7, B); runner(c, 41, 107, 9, B)
    c.ellipse((DX - 70, DY - 70, DX + 70, DY + 70), DISC)
    for i in range(60):
        c.line([polar(67, i * 6, DX, DY), polar(60, i * 6, DX, DY)], INK if i <= 30 else dim(DISC, .6), 2 if i <= 30 else 1)
    tick_stroke(c, 104, 90, 30, t['mark'])
    cols = [41 + 53 * k for k in range(4)]
    for x, s in zip(cols, ('BATT %', 'KCAL', 'SEC', 'AM/PM')):
        label(c, (x, 199), s, UI, 11, B)
        if x > 60:
            c.line([(x - 26, 192), (x - 26, 236)], dim(B, .45), 1)
    bg = c.done()
    g = heavy(t['big'], 33, 43, 28, INK, DISC, .17, t.get('bold', 0))
    els = [digits(HOUR, 107, 35, g), digits(MINUTE, 122, 81, g)]
    date_row(bg, els, 120, 164, UI, 18, A)
    els += [digits(HEART, 41, 46, num(UI, 18, A, CARD), align=CENTER), digits(STEPS, 41, 122, num(UI, 13, A, CARD), align=CENTER),
            digits(BATT_PCT, cols[0], 214, num(UI, 17, A, BK), align=CENTER), digits(KCAL, cols[1], 214, num(UI, 17, A, BK), align=CENTER),
            digits(SECOND, cols[2], 214, dig(UI, 17, A, BK), align=CENTER),
            centred(by_value(AMPM, 0, 214, ampm(UI, 17, A, BK)), cols[3])]
    return bg, els


# 6. biggest leaning numerals; the left arc is the battery, a dot runs round the edge with the seconds
def arc_set(x, y, w, h, a0, a1, width, col, ui):
    """11 images of an arc round the screen centre, filled up to the battery level."""
    out = []
    for i in range(11):
        c = Canvas(BK)
        round_arc(c, 116, a0, a1, width, dim(col, .28))
        if i:
            round_arc(c, 116, a0, a0 + (a1 - a0) * i / 10, width, col)
        label(c, (62, 23), '%', ui, 13, col)
        out.append(c.done().crop((x, y, x + w, y + h)))
    return Glyphs(out)


def live6(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    round_arc(c, 116, 10, 40, 7, dim(B, .28))
    c.heart(176, 23, 5, B)
    tick_stroke(c, 34, 150, 40, B)
    label(c, (66, 237), 'STEPS', UI, 11, B); label(c, (174, 237), 'KCAL', UI, 11, B)
    bg = c.done()
    g = heavy(t['big'], 60, 76, 51, A, BK, .14, t.get('bold', 0))
    # a hand that is empty except for its tip: the dot
    dot = make_hand(119, 0, 7, t['sec'], BK)
    ImageDraw.Draw(dot.im).rectangle((0, 8, dot.im.width, dot.im.height), fill=(0, 0, 0))
    els = [digits(HOUR, 56, 57, g), digits(MINUTE, 68, 137, g),
           by_value(BATTERY, 38, 12, arc_set(38, 12, 68, 44, -40, -10, 7, B, UI)),
           digits(BATT_PCT, 42, 15, num(UI, 15, A, BK), align=CENTER),
           digits(HEART, 200, 15, num(UI, 15, A, BK), align=CENTER),
           digits(STEPS, 66, 215, num(UI, 16, A, BK), align=CENTER), digits(KCAL, 174, 215, num(UI, 16, A, BK), align=CENTER),
           centred(by_value(WEEKDAY, 0, 214, wkd(UI, 15, B, BK)), 120), digits(DAY, 120, 233, dig(UI, 15, A, BK), align=CENTER),
           hand(SECOND, dot)]
    return bg, els


# 7. thin huge hour, small minutes; live lines where the photo has the appointment
def live7(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    c.heart(47, 190, 5, B); runner(c, 47, 212, 7.5, B)
    label(c, (202, 191), 'KCAL', UI, 12, B, anchor='rm'); label(c, (202, 212), 'SEC', UI, 12, B, anchor='rm')
    label(c, (204, 246), '%', UI, 14, B, anchor='rm')
    bg = c.done()
    w = t.get('pen', 8.5)
    big = strokes(GEO, 70, 124, 68 - w, 122 - w, w, A, BK, unit_h=GEO_H, butt=True)
    small = strokes(GEO, 26, 36, 20, 30, t.get('pen2', 2.6), B, BK, unit_h=GEO_H, butt=True)
    els = [digits(HOUR, 26, 47, big), digits(MINUTE, 170, 135, small),
           centred(by_value(AMPM, 0, 112, ampm(UI, 15, A, BK)), 196),
           digits(HEART, 62, 185, num(UI, 16, A, BK)), digits(STEPS, 62, 206, num(UI, 16, A, BK)),
           digits(KCAL, 166, 185, num(UI, 16, A, BK), align=RIGHT), digits(SECOND, 172, 206, dig(UI, 16, A, BK), align=RIGHT),
           digits(BATT_PCT, 190, 240, num(UI, 15, A, BK), align=RIGHT)]
    date_row(bg, els, 82, 238, UI, 15, B)
    return bg, els


def theme(a, b, ui, big, sec=None, card=None, **more):
    return dict(a=a, b=b, ui=ui, big=big, sec=sec or b, card=card or dim(b, .14), **more)


SEMI, ARB, TRB = 'seguisb.ttf', 'arialbd.ttf', 'trebucbd.ttf'
FACES = [
    ('Live 1 Mint', live1, theme((170, 255, 214), (90, 230, 180), SEMI, 'times.ttf')),
    ('Live 2 Blue', live2, theme(WHITE, (80, 175, 255), SEMI, 'seguisb.ttf', sec=(255, 80, 80))),
    ('Live 3 Green', live3, theme(WHITE, (60, 255, 110), COND, None, wire=(60, 255, 110))),
    ('Live 4 Red', live4, theme((255, 70, 70), (255, 190, 170), ARB, 'timesbd.ttf', sec=(255, 230, 60), bold=0)),
    ('Live 5 Yellow', live5, theme(WHITE, (255, 214, 30), SEMI, 'seguibl.ttf', disc=(255, 214, 30), mark=(220, 30, 30), bold=8)),
    ('Live 6 Lime', live6, theme((190, 255, 40), (0, 225, 255), COND, 'seguibl.ttf', sec=(255, 70, 160), bold=8)),
    ('Live 7 Sky', live7, theme(WHITE, (110, 200, 255), SEMI, None)),
    ('Live 1 Coral', live1, theme((255, 130, 105), (255, 205, 150), ARB, 'cambriab.ttf', bold=0)),
    ('Live 2 Orange', live2, theme((255, 160, 40), (255, 235, 200), COND, 'impact.ttf', sec=(255, 90, 30))),
    ('Live 3 Violet', live3, theme((255, 220, 70), (200, 130, 255), TRB, 'seguibl.ttf', wire=(190, 110, 255), bold=4)),
    ('Live 4 Gold', live4, theme((255, 205, 90), (255, 240, 205), SEMI, 'cambria.ttc', sec=(255, 110, 60), bold=2)),
    ('Live 5 Cyan', live5, theme(WHITE, (0, 225, 235), TRB, 'impact.ttf', disc=(0, 225, 235), mark=(230, 30, 90))),
    ('Live 6 Pink', live6, theme((255, 70, 170), (255, 220, 60), TRB, 'impact.ttf', sec=(0, 235, 255))),
    ('Live 7 Rose', live7, theme((255, 175, 190), (255, 215, 120), TRB, None, pen=13, pen2=4)),
]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    sheet = Image.new('RGB', (7 * 246, 4 * 286), (70, 70, 70))
    widest = dict(SAMPLE, hour=20, minute=48, second=8, weekday=3, day=28, heart=188, steps=28888, kcal=888, batt=100, ampm=1)
    for i, (name, fn, th) in enumerate(FACES):
        bg, els = fn(th)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        assert not bad and len(els) <= 15, (name, bad, len(els))
        _, size = build(bg, els, os.path.join(out, name + '.bin'), pack_bg=True)
        sheet.paste(render(bg, els), (i % 7 * 246, i // 7 * 286))
        sheet.paste(render(bg, els, widest), (i % 7 * 246, (i // 7 + 2) * 286))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{name:14s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:3]}'))
    sheet.save(os.path.join(out, 'sheet.png'))
