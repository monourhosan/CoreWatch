"""21 faces on black from 7 photos of 23 Dec (third set): first the 7 layouts with white text, then each again in two
neon versions with bold numerals.
python -X utf8 designs7.py <out dir>   (run from tools/face)

Original designs in those styles, not copies (no maker's logos). Live fields are only what this watch has; the globe
and the arcs are fixed art. FACES is in the order the user asked for: 1-7 white, 8-21 neon.
"""
import math, os, sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter
from facelib import *
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import runner, ring_set, centred
from designs4 import num, dig, wkd, ampm, F, fit
from designs5 import BK, BAHN, NARROW, polar, label, date_line, clock


def slanted(spec, gw, gh, col, slope=0.13):
    """Digits in gw x gh cells, leaning to the right."""
    k = 4
    lean = int(gh * slope)
    out = []
    for im in fit(spec, (gw - lean - 2) * k, gh * k, WHITE, BK, big=320).images:
        wide = Image.new('L', (gw * k, gh * k), 0)
        wide.paste(im.convert('L'), (k, 0))
        m = wide.transform(wide.size, Image.AFFINE, (1, slope, -lean * k, 0, 1, 0), Image.BICUBIC).resize((gw, gh), Image.LANCZOS)
        g = Image.new('RGB', (gw, gh), BK)
        g.paste(Image.new('RGB', (gw, gh), col), (0, 0), m)
        out.append(g)
    return Glyphs(out)


def corners(c, t, day=True):
    """Steps, heart rate and battery in the corners, day of the month at the lower right."""
    A, B, UI = t['a'], t['b'], t['ui']
    runner(c, 28, 18, 7, B); c.heart(212, 17, 5, B)
    return [digits(STEPS, 28, 30, num(UI, t.get('steps', 12), A, BK), align=CENTER),
            digits(HEART, 212, 28, num(UI, 14, A, BK), align=CENTER),
            by_value(BATTERY, 14, 240, ring_set(26, B, dim(B, 0.25), BK, width=4)),
            digits(DAY, 212, 247, dig(UI, 17, B, BK), align=CENTER)]


# ================================================================ 1. tower: very tall serif numerals

def tower(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    c = Canvas(BK)
    for x in (52, 120, 188):
        c.ellipse((x - 28, 190, x + 28, 246), CARD)
    runner(c, 120, 208, 9, B); c.heart(188, 203, 6, B)
    label(c, (188, 235), 'BPM', UI, 10, B)
    bg = c.done()
    els = []
    date_line(bg, els, 120, 18, UI, 16, A, B)
    clock(bg, els, 120, 46, fit(t['big'], 44, 132, A, BK), B, gap=22, r=5)
    els += [by_value(BATTERY, 33, 199, ring_set(38, B, dim(B, 0.25), CARD, width=4)),
            digits(BATT_PCT, 52, 213, num(UI, 13, A, CARD), align=CENTER),
            digits(STEPS, 120, 224, num(UI, t.get('steps', 12), A, CARD), align=CENTER),
            digits(HEART, 188, 213, num(UI, 18, A, CARD), align=CENTER),
            centred(by_value(AMPM, 0, 255, ampm(UI, 13, B, BK)), 120)]
    return bg, els


# ================================================================ 2. frame: ticks round the edge, battery chart

def edge(n, inset, r):
    """n points along a rounded rectangle, clockwise from the top centre: (x, y, nx, ny), n pointing inwards."""
    w, h = W - 2 * inset, H - 2 * inset
    q = math.pi * r / 2
    parts = [(w / 2 - r, 'l', (W / 2, inset), (1, 0)), (q, 'a', (W - inset - r, inset + r), 0),
             (h - 2 * r, 'l', (W - inset, inset + r), (0, 1)), (q, 'a', (W - inset - r, H - inset - r), 90),
             (w - 2 * r, 'l', (W - inset - r, H - inset), (-1, 0)), (q, 'a', (inset + r, H - inset - r), 180),
             (h - 2 * r, 'l', (inset, H - inset - r), (0, -1)), (q, 'a', (inset + r, inset + r), 270),
             (w / 2 - r, 'l', (inset + r, inset), (1, 0))]
    total = sum(p[0] for p in parts)
    for i in range(n):
        s = total * i / n
        for size, kind, p, d in parts:
            if s < size:
                break
            s -= size
        if kind == 'l':
            yield p[0] + d[0] * s, p[1] + d[1] * s, -d[1], d[0]
        else:
            a = math.radians(d + s / r * 180 / math.pi)
            yield p[0] + math.sin(a) * r, p[1] - math.cos(a) * r, -math.sin(a), math.cos(a)


def chart_set(w, h, col, bg):
    """11 battery images: a row of 20 bars, lit from the left up to the battery level."""
    hs = [.45, .6, .5, .7, .55, .8, .62, .9, .7, 1, .78, .6, .85, .66, .95, .72, .58, .8, .65, .9]
    out = []
    for i in range(11):
        im = Image.new('RGB', (w * S, h * S), bg)
        d = ImageDraw.Draw(im)
        step = w / 20
        for k, f in enumerate(hs):
            d.rounded_rectangle(((k * step + 1.5) * S, (h - h * f) * S, ((k + 1) * step - 1.5) * S, h * S - 1), radius=S,
                                fill=col if k < 2 * i else dim(col, 0.28))
        out.append(im.resize((w, h), Image.LANCZOS))
    return Glyphs(out)


def frame(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    c = Canvas(BK)
    for i, (x, y, nx, ny) in enumerate(edge(96, 5, 40)):
        L = 10 if i % 8 == 0 else 7
        c.line([(x, y), (x + nx * L, y + ny * L)], B if i <= 48 else dim(B, 0.45), 2)
    c.rect((25, 94, 215, 174), CARD, r=12)
    for x in (58, 120, 182):
        c.ellipse((x - 27, 182, x + 27, 236), CARD)
    label(c, (100, 110), 'BPM', UI, 13, B, anchor='lm')
    c.heart(41, 109, 6, B)
    label(c, (36, 163), 'BATTERY', UI, 11, B, anchor='lm'); label(c, (204, 163), '%', UI, 11, B, anchor='rm')
    label(c, (58, 226), 'SEC', UI, 10, B); runner(c, 120, 200, 8, B); label(c, (182, 226), 'KCAL', UI, 10, B)
    bg = c.done()
    els = []
    date_line(bg, els, 120, 22, UI, 14, A, B)
    clock(bg, els, 120, 42, fit(t['big'], t.get('gw', 34), 46, A, BK), B, gap=14, r=3.6)
    els += [digits(HEART, 54, 102, num(UI, 20, A, CARD)),
            by_value(BATTERY, 36, 122, chart_set(168, 32, A, CARD)),
            digits(BATT_PCT, 191, 158, num(UI, 12, A, CARD), align=RIGHT),
            digits(SECOND, 58, 198, dig(UI, 22, A, CARD), align=CENTER),
            digits(STEPS, 120, 215, num(UI, t.get('steps', 12), A, CARD), align=CENTER),
            digits(KCAL, 182, 201, num(UI, 17, A, CARD), align=CENTER),
            centred(by_value(AMPM, 0, 244, ampm(UI, 14, B, BK)), 120)]
    return bg, els


# ================================================================ 3. globe: stacked leaning numerals on a wire globe

def globe(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    R, tilt, roll = 107, math.radians(38), math.radians(24)

    def project(lat, lon):
        x, y, z = math.cos(lat) * math.sin(lon), math.sin(lat), math.cos(lat) * math.cos(lon)
        y, z = y * math.cos(tilt) - z * math.sin(tilt), y * math.sin(tilt) + z * math.cos(tilt)
        x, y = x * math.cos(roll) + y * math.sin(roll), y * math.cos(roll) - x * math.sin(roll)
        return 120 + x * R, 140 - y * R, z

    def curve(points):
        last = None
        for x, y, z in points:
            if last and z > 0 and last[2] > 0:
                c.line([(last[0], last[1]), (x, y)], dim(t['wire'], 0.35 + 0.45 * z), 1)
            last = (x, y, z)
    for lon in range(0, 360, 12):
        curve([project(math.radians(l), math.radians(lon)) for l in range(-84, 85, 4)])
    for lat in range(-84, 85, 12):
        curve([project(math.radians(lat), math.radians(l)) for l in range(0, 361, 5)])
    c.ellipse((13, 33, 227, 247), None, outline=dim(t['wire'], 0.5), width=1)
    # The numerals carry their own black background, so the globe fades to black behind them.
    m = Image.new('L', (W * S, H * S), 255)
    ImageDraw.Draw(m).rounded_rectangle((44 * S, 50 * S, 196 * S, 226 * S), radius=30 * S, fill=0)
    m = m.filter(ImageFilter.GaussianBlur(6 * S))
    m = m.point(lambda v: max(0, int((v - 60) * 255 / 195)))
    c.im = ImageChops.multiply(c.im, Image.merge('RGB', (m, m, m))); c.d = ImageDraw.Draw(c.im)
    c.poly([(74, 222), (150, 214), (146, 219), (72, 226)], B)
    els = corners(c, t)
    bg = c.done()
    g = slanted(t['big'], 56, 70, A)
    els += [digits(HOUR, 68, 62, g), digits(MINUTE, 58, 138, g),
            centred(by_value(WEEKDAY, 0, 256, wkd(UI, 14, A, BK)), 120)]
    return bg, els


# ================================================================ 4. column: tall numerals over three dials

def column(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    c = Canvas(BK)
    Y = 218
    for x in (54, 120, 186):
        c.ellipse((x - 29, Y - 29, x + 29, Y + 29), CARD)
        c.arc(x, Y, 29, 0, 360, dim(B, 0.7), 1)
    c.ticks(54, Y, 27, 48, 4, B, 1); c.ticks(186, Y, 27, 60, 3, B, 1, every=5, long=(5, 1))
    label(c, (54, Y + 11), 'STEPS', UI, 8, B)
    c.heart(120, Y - 15, 5, B); label(c, (120, Y + 16), 'BPM', UI, 10, B)
    for s, a in (('60', 0), ('15', 90), ('30', 180), ('45', 270)):
        label(c, polar(16, a, 186, Y), s, UI, 9, A)
    bg = c.done()
    els = []
    date_line(bg, els, 120, 16, UI, 15, A, B)
    clock(bg, els, 120, 40, fit(t['big'], 46, 138, A, BK), B, gap=18, r=4.5)
    els += [digits(STEPS, 54, Y - 9, num(UI, t.get('steps', 11), A, CARD), align=CENTER),
            digits(HEART, 120, Y - 7, num(UI, 18, A, CARD), align=CENTER),
            by_value(AMPM, 0, 256, ampm(UI, 13, B, BK)),
            hand(SECOND, make_hand(25, 6, 2, t['sec'], CARD, hub=3, hub_color=t['sec']), 186, Y)]
    centred(els[-2], 120)
    return bg, els


# ================================================================ 5. corner: big dial at the top right, data strip below

def corner(t):
    A, B, UI, CARD = t['a'], t['b'], t['ui'], t['card']
    DX, DY = 156, 90
    c = Canvas(BK)
    c.ellipse((DX - 74, DY - 74, DX + 74, DY + 74), CARD)
    c.ticks(DX, DY, 72, 60, 5, dim(B, 0.8), 1, every=5, long=(7, 3))
    for y in (54, 126):
        c.ellipse((14, y - 28, 70, y + 28), CARD)
    c.heart(42, 113, 7, B)
    for k, s in enumerate(('STEPS', 'KCAL', 'SEC', 'AM/PM')):
        x = 42 + 52 * k
        label(c, (x, 208), s, UI, 10, B)
        if k:
            c.line([(x - 26, 200), (x - 26, 244)], dim(B, 0.45), 1)
    bg = c.done()
    g = slanted(t['big'], 42, 46, A)
    g = Glyphs([ImageChops.lighter(im, Image.new('RGB', im.size, CARD)) for im in g.images])
    els = [digits(HOUR, 119, 42, g), digits(MINUTE, 110, 93, g),
           by_value(BATTERY, 23, 35, ring_set(38, B, dim(B, 0.25), CARD, width=4)),
           digits(BATT_PCT, 42, 49, num(UI, 13, A, CARD), align=CENTER),
           digits(HEART, 42, 125, num(UI, 19, A, CARD), align=CENTER),
           digits(STEPS, 42, 221, num(UI, 15 if t.get('narrow') else 13, A, BK), align=CENTER),
           digits(KCAL, 94, 220, num(UI, 17, A, BK), align=CENTER),
           digits(SECOND, 146, 220, dig(UI, 17, A, BK), align=CENTER),
           centred(by_value(AMPM, 0, 221, ampm(UI, 15, A, BK)), 198)]
    date_line(bg, els, 120, 174, UI, 18, A, B)
    return bg, els


# ================================================================ 6. sprint: the biggest leaning numerals

def sprint(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    for a0 in (-60, 36):
        c.arc(120, 140, 121, a0, a0 + 24, B, 5)
    for k in range(3):
        y = 176 + 9 * k
        c.poly([(16 + 5 * k, y), (42, y), (40, y + 4), (14 + 5 * k, y + 4)], B)
    els = corners(c, t)
    bg = c.done()
    g = slanted(t['big'], 66, 94, A)
    els += [digits(HOUR, 56, 44, g), digits(MINUTE, 48, 144, g),
            centred(by_value(WEEKDAY, 0, 250, wkd(UI, 16, A, BK)), 120),
            centred(by_value(AMPM, 0, 134, ampm(UI, 15, B, BK)), 206)]
    return bg, els


# ================================================================ 7. poster: one huge hour, a small minute

def poster(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    c.line([(24, 156), (216, 156)], dim(B, 0.6), 1)
    c.heart(32, 175, 6, B); runner(c, 32, 202, 8, B)
    label(c, (214, 176), 'BPM', UI, 13, B, anchor='rm'); label(c, (214, 202), 'STEPS', UI, 13, B, anchor='rm')
    f = F(UI, 16)
    base = 237 + f.getmetrics()[0] - min(f.getbbox(ch)[1] for ch in DATA_CHARS)      # the digits' baseline
    label(c, (194, base), '%', UI, 16, B, anchor='ls')
    bg = c.done()
    els = [digits(HOUR, 22, 28, fit(t['big'], 62, 114, A, BK)), digits(MINUTE, 150, 86, fit(t['big'], 32, 56, B, BK)),
           by_value(AMPM, 154, 62, ampm(UI, 16, A, BK)),
           digits(HEART, 52, 167, num(UI, 22, A, BK)), digits(STEPS, 52, 193, num(UI, 22, A, BK)),
           digits(BATT_PCT, 192, 237, num(UI, 16, A, BK), align=RIGHT)]
    date_line(bg, els, 82, 235, UI, 16, A, B)
    return bg, els


# ================================================================ themes

NRED, NPINK, NGREEN, NYEL = (255, 36, 48), (255, 40, 170), (40, 255, 80), (248, 255, 20)
NBLUE, NCYAN, NORANGE, NPURPLE, NLIME = (40, 140, 255), (0, 240, 255), (255, 126, 0), (190, 80, 255), (176, 255, 0)
SOFT, DARK = (226, 230, 238), (30, 30, 34)
COND = (BAHN, b'Bold SemiCondensed')


def theme(a, b, ui, big, card=None, **more):
    return dict(a=a, b=b, ui=ui, big=big, card=card or dim(a, 0.13), **more)


FACES = [
    # 1-7: white text
    ('Tower White', tower, theme(WHITE, SOFT, 'seguisb.ttf', 'times.ttf', DARK)),
    ('Frame White', frame, theme(WHITE, SOFT, 'seguisb.ttf', 'seguisb.ttf', DARK)),
    ('Globe White', globe, theme(WHITE, SOFT, COND, 'seguibl.ttf', wire=WHITE)),
    ('Column White', column, theme(WHITE, SOFT, COND, 'cambria.ttc', DARK, sec=WHITE)),
    ('Corner White', corner, theme(WHITE, SOFT, COND, (BAHN, b'Bold Condensed'), DARK, narrow=True)),
    ('Sprint White', sprint, theme(WHITE, SOFT, COND, 'impact.ttf')),
    ('Poster White', poster, theme(WHITE, SOFT, 'seguisb.ttf', 'segoeuil.ttf')),
    # 8-14: neon
    ('Tower Red', tower, theme(NRED, NYEL, 'trebucbd.ttf', 'timesbd.ttf')),
    ('Frame Yellow', frame, theme(NYEL, NPINK, COND, 'seguibl.ttf')),
    ('Globe Blue', globe, theme(NBLUE, NCYAN, 'seguisb.ttf', 'impact.ttf', wire=NCYAN)),
    ('Column Pink', column, theme(NPINK, NCYAN, 'seguisb.ttf', 'cambriab.ttf', sec=NYEL)),
    ('Corner Green', corner, theme(NGREEN, NYEL, 'trebucbd.ttf', 'impact.ttf')),
    ('Sprint Yellow', sprint, theme(NYEL, NRED, 'trebucbd.ttf', 'seguibl.ttf')),
    ('Poster Red', poster, theme(NRED, NYEL, COND, 'seguibl.ttf')),
    # 15-21: neon, second colour
    ('Tower Green', tower, theme(NGREEN, NCYAN, COND, 'impact.ttf')),
    ('Frame Pink', frame, theme(NPINK, NYEL, 'trebucbd.ttf', 'impact.ttf', gw=30)),
    ('Globe Orange', globe, theme(NORANGE, NYEL, 'trebucbd.ttf', (BAHN, b'Bold'), wire=NORANGE)),
    ('Column Cyan', column, theme(NCYAN, NPINK, COND, 'timesbd.ttf', sec=NPINK)),
    ('Corner Purple', corner, theme(NPURPLE, NCYAN, 'seguisb.ttf', 'seguibl.ttf')),
    ('Sprint Blue', sprint, theme(NBLUE, NLIME, 'seguisb.ttf', (BAHN, b'Bold'))),
    ('Poster Lime', poster, theme(NLIME, NPINK, 'trebucbd.ttf', 'impact.ttf')),
]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    sheet = Image.new('RGB', (7 * 250, 3 * 305), (60, 60, 60))
    for i, (name, fn, th) in enumerate(FACES):
        bg, els = fn(th)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        assert not bad and len(els) <= 15, (name, bad, len(els))
        _, size = build(bg, els, os.path.join(out, name + '.bin'), pack_bg=True)
        full = render(bg, els)
        full.save(os.path.join(out, name + '.png'))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{i + 1:2d} {name:14s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:3]}'))
        x, y = (i % 7) * 250 + 5, (i // 7) * 305 + 5
        sheet.paste(full, (x, y))
        ImageDraw.Draw(sheet).text((x, y + 284), f'{i + 1} {name}', fill=WHITE)
    sheet.save(os.path.join(out, 'sheet.png'))
