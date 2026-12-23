"""16 variants of the 8 photo faces of designs10.py, two per photo, in new colours and full of live data.
python -X utf8 designs11.py <out dir>   (run from tools/face)

Live: time, date, heart rate, steps, kcal, battery, seconds. The flowers carry the numbers on their petals or in their
centres; the little cloud changes its face with the battery. Distance and Bluetooth are left out (never confirmed).
"""
import math, os, sys
from PIL import Image, ImageDraw
from facelib import *
import facelib
import designs10 as P
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import centred
from designs4 import F, num, dig, wkd, ampm, fit
from designs5 import BK, BAHN, polar, label
from designs8 import GEO, GEO_H, date_row, gauge, heavy, runner, strokes

facelib.WEEK_ROOM = None          # tight weekday cells
COND = (BAHN, b'Bold SemiCondensed')
SEMI, ARB, TRB, BLACK = 'seguisb.ttf', 'arialbd.ttf', 'trebucbd.ttf', 'seguibl.ttf'
INK = (14, 14, 18)


# ---------------------------------------------------------------- parts

def ink(im, col, paint):
    """paint(canvas) draws in white; the result is laid over the picture in col, with smooth edges."""
    c = Canvas(BK)
    paint(c)
    im.paste(Image.new('RGB', im.size, col), (0, 0), c.done().convert('L').crop((0, 0) + im.size))


def icon(c, kind, x, y, s=6):
    """Heart, runner, bolt or flame, about 2 s high."""
    if kind == 'heart':
        c.heart(x, y, s * .85, WHITE)
    elif kind == 'run':
        runner(c, x, y, s * 1.05, WHITE)
    elif kind == 'bolt':
        c.poly([(x + a * s, y + b * s) for a, b in ((.25, -1), (-.65, .15), (-.05, .15), (-.25, 1), (.65, -.2), (.05, -.2))], WHITE)
    elif kind == 'fire':
        c.poly([(x + a * s, y + b * s) for a, b in ((.05, -1), (.3, -.45), (.7, .1), (.6, .7), (.2, 1), (-.25, 1), (-.65, .65),
                                                    (-.65, .1), (-.35, -.25), (-.15, 0))], WHITE)


KIND = {HEART: 'heart', STEPS: 'run', KCAL: 'fire', BATT_PCT: 'bolt'}


def stat(bg, els, show, x, y, spec, size, col, on, mark=None):
    """Icon with its live number below, together centred on (x, y)."""
    g = num(spec, size, col, on)
    ink(bg, mark or col, lambda c: icon(c, KIND[show], x, y - g.size[1] / 2 - 1, 5.5))
    els.append(digits(show, x, y + 7 - g.size[1] // 2 + 1, g, align=CENTER))


def side(bg, els, show, x, y, spec, size, col, on, mark=None):
    """Icon with its live number to the right; x is the middle of the icon."""
    g = num(spec, size, col, on)
    ink(bg, mark or col, lambda c: icon(c, KIND[show], x, y, 6))
    els.append(digits(show, x + 9, y - g.size[1] // 2, g))


def names(spec, size, col, on):
    """Weekday names in a cell no wider than the English ones, so that it fits on a petal."""
    f, cell = F(spec, size), text_glyphs(WEEK_EN, F(spec, size), col, on, pad=(0, 1))
    n = size
    while text_glyphs(WEEK_CN, F('msyhbd.ttc', n), col, on).size[0] > cell.size[0]:
        n -= 1
    return Glyphs(text_glyphs(WEEK_CN, F('msyhbd.ttc', n), col, on, cell=cell.size).images + cell.images)


def misfit(bg, els):
    """Pixels of live cells, at their widest value, that do not have their own colour behind them."""
    out = {}
    for e in els:
        if e.mode == 6 or e.show == BATTERY:
            continue
        n = {STEPS: 5, KCAL: 4, HEART: 3, BATT_PCT: 3}.get(e.show, 2) if e.mode == 2 else 1
        w, h = e.glyphs.size[0] * n, e.glyphs.size[1]
        x = e.x - (0, w // 2, w)[e.align]
        on = e.glyphs.images[0].getpixel((0, 0))
        k = sum(max(abs(a - b) for a, b in zip(bg.getpixel((i, j)), on)) > 24 for i in range(x, x + w) for j in range(e.y, e.y + h))
        if k:
            out[e.show] = k
    return out


def day_block(els, x, y, spec, size, col, on):
    """Weekday with the day of the month below, centred on (x, y)."""
    w_, d_ = names(spec, size, col, on), dig(spec, size + 4, col, on)
    top = y - (w_.size[1] + d_.size[1] + 1) // 2
    els += [centred(by_value(WEEKDAY, 0, top, w_), x), digits(DAY, x, top + w_.size[1] + 1, d_, align=CENTER)]


def art(fn, **colours):
    """The picture of a designs10 flower face in other colours (without its hands)."""
    old = {k: getattr(P, k) for k in colours}
    try:
        for k, v in colours.items():
            setattr(P, k, v)
        return fn()[0]
    finally:
        for k, v in old.items():
            setattr(P, k, v)


def disc(bg, x, y, r, col):
    m = Image.new('L', (W * S, H * S), 0)
    ImageDraw.Draw(m).ellipse([v * S for v in (x - r, y - r, x + r, y + r)], fill=255)
    bg.paste(Image.new('RGB', bg.size, col), (0, 0), m.resize(bg.size, Image.LANCZOS))


# ---------------------------------------------------------------- the faces

def duo(t):
    TOP, LOW, A, B = t['top'], t['low'], t['a'], t['b']
    bg = Image.new('RGB', (W, H), TOP)
    ImageDraw.Draw(bg).rectangle((0, 139, W, H), fill=LOW)
    if t.get('big'):
        g1, g2 = (heavy(t['big'], 92, 88, 84, c, on, 0, t.get('bold', 0)) for c, on in ((A, TOP), (B, LOW)))
        x = 28
    else:
        g1, g2 = (strokes(P.BLOCKS, 96, 90, 70, 69, 19, c, on, butt=True) for c, on in ((A, TOP), (B, LOW)))
        x = 24
    els = [digits(HOUR, x, 43, g1), digits(MINUTE, x, 146, g2)]
    date_row(bg, els, 100, 19, t['ui'], 17, A, TOP)
    els.append(centred(by_value(AMPM, 0, 21, ampm(t['ui'], 17, A, TOP)), 186))
    side(bg, els, HEART, 38, 253, t['ui'], 15, B, LOW, t['mark'])
    side(bg, els, STEPS, 95, 253, t['ui'], 15, B, LOW, t['mark'])
    side(bg, els, BATT_PCT, 171, 253, t['ui'], 15, B, LOW, t['mark'])
    return bg, els


def orbit(t):
    A, B, UI = t['a'], t['b'], t['ui']
    c = Canvas(BK)
    X, Y = 40, 140
    for r, n0, first, nr, size, col in ((108, 15.5, 35, 96, 12, B), (74, -9, 30, 62, 11, t['c'])):
        for i in range(-3, 32):
            x, y = polar(r, i * 6 + 3, X, Y)
            if x > 14:
                c.ellipse((x - 1.4, y - 1.4, x + 1.4, y + 1.4), col)
        for k in range(7):
            v, a = first - 5 * k, n0 + 31 * k
            if v < 0 or a > 180:
                break
            x, y = polar(nr, a, X, Y)
            m = Image.new('L', (40 * S, 40 * S), 0)
            ImageDraw.Draw(m).text((20 * S, 20 * S), f'{v:02d}', font=F(COND, size * S), fill=255, anchor='mm')
            m = m.rotate(90 - a, resample=Image.BICUBIC)
            c.im.paste(Image.new('RGB', m.size, dim(col, .8)), (round((x - 20) * S), round((y - 20) * S)), m)
    c.d = ImageDraw.Draw(c.im)
    c.rect((14, 98, 70, 184), BK)
    c.d.rounded_rectangle([v * S for v in (72, 122, 157, 158)], radius=18 * S, fill=t['pill'], outline=A, width=round(2.5 * S))
    label(c, (40, 175), '-', UI, 15, B)
    bg = c.done()
    d_ = dig(UI, 14, B, BK)
    els = [digits(HOUR, 24, 124, fit(t['big'], 23, 30, A, BK)), digits(MINUTE, 81, 131, fit(t['big'], 15, 19, A, t['pill'])),
           digits(SECOND, 121, 133, fit(t['big'], 12, 15, t['c'], t['pill'])),
           centred(by_value(WEEKDAY, 0, 101, wkd(UI, 14, B, BK)), 41),
           digits(MONTH, 36 - 2 * d_.size[0], 175 - d_.size[1] // 2, d_), digits(DAY, 44, 175 - d_.size[1] // 2, d_)]
    # three open rings with their icon in the gap; the lowest one fills with the battery
    for show, x, y in ((STEPS, 163, 53), (HEART, 186, 140), (BATT_PCT, 163, 227)):
        ring = gauge(46, 3.5, t['c'], dim(t['c'], .3), BK, disc=48)
        for im in ring.images:
            ink(im, t['c'], lambda c: icon(c, KIND[show], 24, 41, 5.5))
        if show == BATT_PCT:
            els.append(by_value(BATTERY, x - 24, y - 24, ring))
        else:
            bg.paste(ring.images[10], (x - 24, y - 24))
        g = num(COND if show == STEPS else UI, 12 if show == STEPS else 15, A, BK)
        els.append(digits(show, x, y - g.size[1] // 2, g, align=CENTER))
    return bg, els


CLOUD = [(120, 306), (145, 294), (185, 296), (232, 303), (272, 303), (300, 290), (322, 298), (338, 322), (342, 345), (330, 370), (346, 396),
         (340, 428), (318, 446), (290, 452), (272, 472), (245, 483), (215, 476), (194, 455), (160, 453), (130, 437), (120, 412), (127, 385),
         (114, 360), (112, 330)]


def moods(body, dark, cheek):
    """11 faces for the battery level: asleep when it is low, laughing when it is full."""
    out = []
    for i in range(11):
        c = Canvas(body)
        for x in (17, 47):
            if i <= 2:
                c.arc(x, 11, 6, 100, 260, dark, 2)                      # closed eyes
            else:
                c.ellipse((x - 5.5, 4, x + 5.5, 20), dark)
                c.ellipse((x - 3.5, 6, x + .5, 11), WHITE)
        if i <= 2:
            c.ellipse((30, 26, 34, 30), dark)
        elif i <= 6:
            c.arc(32, 20, 7, 125, 235, dark, 2)
        else:
            c.d.pieslice([v * S for v in (23, 15, 41, 35)], 0, 180, fill=dark)
        if i >= 5:
            for x in (6, 58):
                c.ellipse((x - 5, 23, x + 5, 29), cheek)
        out.append(c.done().crop((0, 0, 64, 38)))
    return Glyphs(out)


def buddy(t):
    A, B, NIGHT, UI = t['a'], t['b'], t['bg'], t['ui']
    p = P.Paper(NIGHT)
    if t.get('round'):
        pts = [(240 + math.sin(a) * r, 342 - math.cos(a) * r) for a, r in
               ((k * math.pi / 40, 94 * (1 + .11 * math.cos(6 * k * math.pi / 40))) for k in range(80))]
    else:
        pts = [(240 + (x - 229) * 1.02, 342 + (y - 386) * .95) for x, y in CLOUD]
    p.shape(t['body'], pts)
    for y in (61, 88):
        p.shape(A, [(240 + math.cos(k * math.pi / 8) * 11, 2 * y + math.sin(k * math.pi / 8) * 11) for k in range(16)])
    bg = p.done()
    if t.get('big'):
        g = heavy(t['big'], 45, 60, 41, A, NIGHT, 0, t.get('bold', 0)); y = 45
    else:
        g = strokes(GEO, 46, 68, 30, 53, 11, A, NIGHT, unit_h=GEO_H); y = 40
    w = g.size[0]
    els = [digits(HOUR, 110 - 2 * w, y, g), digits(MINUTE, 130, y, g)]
    date_row(bg, els, 120, 18, UI, 16, B, NIGHT)
    els.append(by_value(BATTERY, 88, 150, moods(t['body'], INK, t['cheek'])))
    for show, x in ((HEART, 38), (STEPS, 95), (BATT_PCT, 171)):
        side(bg, els, show, x, 246, UI, 15, A, NIGHT, t['mark'])
    return bg, els


def flowers(t, fn, spots):
    """Five flowers whose centres hold the live numbers."""
    bg = art(fn, **t['paper'])
    els = []
    for (show, x, y, r), col in zip(spots, t['discs']):
        disc(bg, x, y, r, col)
        if show == DAY:
            day_block(els, x, y, t['ui'], 11, t['ink'], col)
        else:
            stat(bg, els, show, x, y, t['ui'], 12 if show in (STEPS, KCAL) else 14, t['ink'], col, t.get('mark'))
    return bg, els + P.bloom_hands(t['blend'], 57, 99, WHITE, t['sec'])


def garden(t):
    return flowers(t, P.garden_red, ((DAY, 116, 53, 21), (HEART, 41, 142, 20), (KCAL, 42, 214, 20), (STEPS, 125, 246, 22), (BATT_PCT, 202, 232, 20)))


def meadow(t):
    return flowers(t, P.garden_violet, ((DAY, 119, 59, 21), (HEART, 58, 143, 20), (KCAL, 47, 222, 20), (STEPS, 127, 247, 22), (BATT_PCT, 203, 232, 20)))


def petals(t, fn, day, spots):
    """One big flower with the live numbers on its petals."""
    bg = art(fn, **t['paper'])
    els, on = [], t['on']
    day_block(els, day[0], day[1], t['ui'], 13, t['ink'], on)
    for show, x, y in spots:
        stat(bg, els, show, x, y, t['ui'], 13 if show in (STEPS, KCAL) else 16, t['ink'], on, t.get('mark'))
    return bg, els + P.bloom_hands(t['blend'], 57, 105, t.get('hands', WHITE), t['sec'])


def pansy(t):
    return petals(t, P.pansy, (127, 61), ((HEART, 39, 135), (BATT_PCT, 207, 107), (KCAL, 199, 178), (STEPS, 75, 210)))


def poppy(t):
    return petals(t, P.poppy, (118, 86), ((HEART, 56, 122), (BATT_PCT, 183, 113), (KCAL, 160, 187), (STEPS, 80, 187)))


def daisy(t):
    bg = art(P.daisy, **t['paper'])
    els, col, on, UI = [], t['ink'], t['on'], t['ui']
    d_, s_, w_, m_ = dig(UI, 17, col, on), dig(UI, 17, col, on), names(COND, 13, col, on), ampm(UI, 12, col, on)
    els += [centred(by_value(WEEKDAY, 0, 52, w_), 105), digits(DAY, 154, 66, d_, align=CENTER),
            centred(by_value(AMPM, 0, 82, m_), 53), digits(SECOND, 60, 205, s_, align=CENTER)]
    for show, x, y in ((HEART, 201, 107), (KCAL, 189, 183), (STEPS, 123, 222), (BATT_PCT, 47, 139)):
        stat(bg, els, show, x, y, COND if show == STEPS else UI, 13 if show in (STEPS, KCAL) else 14, col, on, t.get('mark'))
    return bg, els + P.bloom_hands(t['blend'], 57, 105, t.get('hands', WHITE), t['sec'])


CREAM = (255, 238, 208)
FACES = [
    ('Duo Live Coral', duo, dict(top=(255, 122, 92), low=(74, 18, 52), a=INK, b=(255, 232, 214), mark=(255, 150, 120), ui=SEMI)),
    ('Orbit Live Cyan', orbit, dict(a=WHITE, b=(120, 215, 255), c=(0, 230, 220), pill=(6, 44, 58), ui=COND, big=BLACK)),
    ('Cloud Live Pink', buddy, dict(bg=(22, 12, 26), body=(255, 140, 184), cheek=(255, 92, 140), a=(255, 214, 230), b=(255, 160, 198),
                                    mark=(255, 140, 184), ui=SEMI)),
    ('Garden Live Candy', garden, dict(paper=dict(RED=(255, 74, 140), YELLOW=(255, 150, 60), GREEN=(0, 178, 170), PINE=(30, 66, 96),
                                                  MAROON=(104, 40, 132)), discs=[CREAM] * 5, ink=(40, 14, 46), mark=(214, 20, 96),
                                       ui=COND, blend=(80, 40, 80), sec=(255, 220, 60))),
    ('Pansy Live Blue', pansy, dict(paper=dict(PINE=(8, 18, 44), VIOLET=(64, 150, 255), PURPLE=(20, 56, 150), YELLOW=(255, 205, 50)),
                                    on=(64, 150, 255), ink=INK, mark=(8, 28, 96), ui=TRB, blend=(60, 110, 200), sec=(255, 90, 60))),
    ('Meadow Live Sun', meadow, dict(paper=dict(VIOLET=(255, 196, 40), PURPLE=(228, 84, 40), GREEN=(120, 178, 60), PINE=(40, 84, 58),
                                                MAROON=(170, 40, 60), YELLOW=(255, 236, 190), BROWN=(240, 130, 30), RED=(250, 90, 110)),
                                     discs=[INK] * 5, ink=(255, 240, 214), mark=(255, 196, 40), ui=COND, blend=(90, 70, 50), sec=(225, 40, 50))),
    ('Poppy Live Gold', poppy, dict(paper=dict(GREEN=(0, 88, 92), RED=(255, 184, 36), YELLOW=(120, 44, 20)), on=(255, 184, 36), ink=INK,
                                    mark=(176, 40, 10), ui=SEMI, blend=(190, 150, 80), sec=(230, 40, 40))),
    ('Daisy Live Pink', daisy, dict(paper=dict(GREEN=(255, 96, 160), MAROON=(255, 214, 70)), on=(255, 96, 160), ink=INK, mark=(110, 0, 60),
                                    ui=COND, blend=(200, 110, 150), sec=(60, 40, 200))),
    ('Duo Live Lime', duo, dict(top=BK, low=(20, 26, 20), a=(184, 255, 40), b=WHITE, mark=(184, 255, 40), ui=COND, big=BLACK, bold=6)),
    ('Orbit Live Amber', orbit, dict(a=(255, 196, 60), b=(255, 236, 200), c=(255, 110, 50), pill=(52, 26, 6), ui=TRB, big='impact.ttf')),
    ('Cloud Live Mint', buddy, dict(bg=BK, body=(96, 232, 176), cheek=(255, 150, 130), a=WHITE, b=(96, 232, 176), mark=(96, 232, 176),
                                    ui=TRB, round=True, big=BLACK, bold=4)),
    ('Garden Live Night', garden, dict(paper=dict(RED=(110, 80, 255), YELLOW=(0, 200, 255), GREEN=(36, 80, 200), PINE=(24, 32, 84),
                                                  MAROON=(150, 40, 150)), discs=[(10, 10, 34)] * 5, ink=WHITE, mark=(0, 225, 255),
                                       ui=TRB, blend=(50, 50, 120), sec=(255, 90, 170))),
    ('Pansy Live Peach', pansy, dict(paper=dict(PINE=(48, 22, 34), VIOLET=(255, 176, 140), PURPLE=(200, 60, 80), YELLOW=(255, 236, 190),
                                                GREEN=(110, 150, 90)), on=(255, 176, 140), ink=(48, 16, 28), mark=(190, 30, 60), ui=SEMI,
                                     blend=(220, 150, 130), sec=(60, 20, 40))),
    ('Meadow Live Ice', meadow, dict(paper=dict(VIOLET=(150, 220, 255), PURPLE=(60, 110, 200), GREEN=(0, 150, 160), PINE=(24, 62, 90),
                                                MAROON=(70, 60, 140), YELLOW=(200, 236, 255), BROWN=(120, 130, 240), RED=(230, 90, 170)),
                                     discs=[(240, 248, 255)] * 5, ink=(12, 24, 60), mark=(210, 40, 130), ui=SEMI, blend=(80, 100, 130),
                                     sec=(255, 70, 90))),
    ('Poppy Live Violet', poppy, dict(paper=dict(GREEN=(38, 24, 70), RED=(150, 84, 240), YELLOW=(255, 206, 60), BK=(14, 8, 28)),
                                      on=(150, 84, 240), ink=WHITE, mark=(255, 220, 100), ui=COND, blend=(150, 110, 190), sec=(255, 80, 120))),
    ('Daisy Live White', daisy, dict(paper=dict(GREEN=(244, 240, 228), MAROON=(255, 186, 20)), on=(244, 240, 228), ink=INK, mark=(220, 50, 40),
                                     ui=TRB, hands=(60, 130, 235), blend=(150, 180, 220), sec=(225, 40, 50))),
]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    sheet = Image.new('RGB', (8 * 246, 4 * 286), (70, 70, 70))
    widest = dict(SAMPLE, hour=20, minute=48, second=8, weekday=3, day=28, heart=188, steps=28888, kcal=1888, batt=100, ampm=1)
    low = dict(SAMPLE, hour=7, minute=31, second=50, weekday=5, day=6, month=2, heart=58, steps=40, kcal=3, batt=15)
    for i, (name, fn, th) in enumerate(FACES):
        bg, els = fn(th)
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        assert not bad and len(els) <= 15, (name, bad, len(els))
        _, size = build(bg, els, os.path.join(out, name + '.bin'), pack_bg=True)
        sheet.paste(render(bg, els), (i % 8 * 246, i // 8 * 572))
        sheet.paste(render(bg, els, low if i % 3 == 2 else widest), (i % 8 * 246, i // 8 * 572 + 286))
        warn = misfit(bg, els)
        print(f'{name:18s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn}'))
    sheet.save(os.path.join(out, 'sheet.png'))
