"""7 faces that follow the 7 photos of designs7.py as closely as this watch allows (same places, sizes and colours).
python -X utf8 designs8.py <out dir>   (run from tools/face)

Live, in the photo's place: time, weekday, date, heart rate, steps, battery, seconds. Fixed pictures, as in the photo,
because the watch has no such data: weather, UV, music, the heart-rate graph, the appointment and the activity line.
The sports maker's logo is replaced by a plain stroke. Dates are numbers (day/month): the watch has no month names.
"""
import math, os, sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter
from facelib import *
from designs import Canvas, S
from designs2 import WHITE, dim
from designs3 import centred
from designs4 import F, num, dig, wkd, ampm
from designs5 import BK, BAHN, polar, label, arc_text, glyph_at
from designs7 import edge

SF, SFB, SEMI = 'arial.ttf', 'arialbd.ttf', 'seguisb.ttf'


# ---------------------------------------------------------------- numerals

def paint(mask, fg, bg):
    g = Image.new('RGB', mask.size, bg)
    g.paste(Image.new('RGB', mask.size, fg), (0, 0), mask)
    return g


def arc(cx, cy, rx, ry, a0, a1):
    n = 60
    return [(cx + math.sin(math.radians(a0 + (a1 - a0) * i / n)) * rx, cy - math.cos(math.radians(a0 + (a1 - a0) * i / n)) * ry)
            for i in range(n + 1)]


def smooth(line, times=2):
    """Rounds the corners of a polyline (corner cutting); a closed line stays closed."""
    closed = line[0] == line[-1]
    for _ in range(times):
        pts = [] if closed else [line[0]]
        for i, (p, q) in enumerate(zip(line, line[1:])):
            a, b = (.75 * p[0] + .25 * q[0], .75 * p[1] + .25 * q[1]), (.25 * p[0] + .75 * q[0], .25 * p[1] + .75 * q[1])
            pts += ([] if not closed and i == 0 else [a]) + ([] if not closed and i == len(line) - 2 else [b])
        line = pts + ([pts[0]] if closed else [line[-1]])
    return line


def strokes(paths, gw, gh, bw, bh, width, fg, bg, slope=0.0, unit_h=1.0, thin=None, butt=False):
    """Digits drawn with a round pen. paths: per digit a list of polylines in 0..1 x 0..unit_h; bw x bh is the box of the
    pen's centre line inside the gw x gh cell."""
    k, out = 6, []
    x0, y0 = (gw - bw) / 2, (gh - bh) / 2
    for d_, lines in enumerate(paths):
        m = Image.new('L', (gw * k, gh * k), 0)
        dr = ImageDraw.Draw(m)
        for j, line in enumerate(lines):
            w = thin if thin and d_ == 0 and j == 1 else width
            pts = []
            for x, y in line:
                yy = y0 + y / unit_h * bh
                pts.append(((x0 + x * bw + (gh / 2 - yy) * slope) * k, yy * k))
            dr.line(pts, fill=255, width=round(w * k))
            for x, y in pts[1:-1] if butt and line[0] != line[-1] else pts:
                r = w * k / 2
                dr.ellipse((x - r, y - r, x + r, y + r), fill=255)
        out.append(paint(m.resize((gw, gh), Image.LANCZOS), fg, bg))
    return Glyphs(out)


def heavy(spec, gw, gh, zero_w, fg, bg, slope, bold=0):
    """Font digits squeezed so that 0 is zero_w wide and gh high, optionally fattened, leaning to the right."""
    k, size = 4, 360
    f = F(spec, size)
    zb = f.getbbox('0', stroke_width=bold)
    sx, sy = zero_w * k / (zb[2] - zb[0]), gh * k / (zb[3] - zb[1])
    out = []
    edge0 = gw * k - (gw - zero_w) * k // 2                 # right edge of the 0; the narrow 1 ends there too, like the photos
    for ch in DIGITS:
        b = f.getbbox(ch, stroke_width=bold)
        big = Image.new('L', (b[2] - b[0], zb[3] - zb[1]), 0)
        ImageDraw.Draw(big).text((-b[0], -zb[1]), ch, font=f, fill=255, stroke_width=bold)
        im = big.resize((max(1, round(big.width * sx)), gh * k), Image.LANCZOS)
        m = Image.new('L', (gw * k, gh * k), 0)
        m.paste(im, (edge0 - im.width if ch == '1' else (gw * k - im.width) // 2, 0))
        m = m.transform(m.size, Image.AFFINE, (1, slope, -slope * gh * k / 2, 0, 1, 0), Image.BICUBIC)
        out.append(paint(m.resize((gw, gh), Image.LANCZOS), fg, bg))
    return Glyphs(out)


def tall_digits(gw, gh, fg, bold=0, stem=.18):
    """Very tall serif digits; the 4 has the photo's long diagonal and short stem."""
    g = heavy('times.ttf', gw, gh, gw - 3, fg, BK, 0, bold)
    k = 8
    m = Image.new('L', (gw * k, gh * k), 0)
    d = ImageDraw.Draw(m)
    X, Y = gw * k, gh * k
    d.polygon([(X * .64, 0), (X * (.68 + stem / 2), 0), (X * (.07 + stem / 2), Y * .80), (X * .02, Y * .80)], fill=255)
    d.rectangle((X * .03, Y * .79, X * .97, Y * .812), fill=255)
    d.polygon([(X * (.76 - stem), Y * .39), (X * .76, Y * .36), (X * .76, Y), (X * (.76 - stem), Y)], fill=255)
    d.rectangle((X * .36, Y * .98, X * .96, Y), fill=255)
    g.images[4] = paint(m.resize((gw, gh), Image.LANCZOS), fg, BK)
    return g


LOOP = [(.25, 0), (.75, 0), (1, .2), (1, .8), (.75, 1), (.25, 1), (0, .8), (0, .2), (.25, 0)]
SIX = [(.95, 0), (.3, 0), (0, .22), (0, .8), (.22, 1), (.78, 1), (1, .82), (1, .62), (.8, .45), (0, .45)]
BLOCK = [[LOOP, [(.12, .72), (.88, .28)]],
         [[(.05, 0), (.55, 0), (.55, 1)], [(.05, 1), (1, 1)]],
         [[(0, .06), (.2, 0), (.8, 0), (1, .17), (1, .34), (0, .82), (0, 1), (1, 1)]],
         [[(0, 0), (.8, 0), (1, .15), (1, .34), (.8, .48), (.3, .48)], [(.8, .48), (1, .64), (1, .85), (.8, 1), (0, 1)]],
         [[(.15, 0), (0, .62), (1, .62)], [(.78, .25), (.78, 1)]],
         [[(1, 0), (.05, 0), (.05, .43), (.8, .43), (1, .6), (1, .82), (.8, 1), (0, 1)]],
         [SIX],
         [[(0, 0), (1, 0), (1, .2), (.4, 1)]],
         [[(.22, 0), (.78, 0), (1, .14), (1, .34), (.78, .48), (.22, .48), (0, .34), (0, .14), (.22, 0)],
          [(.22, .48), (.78, .48), (1, .64), (1, .85), (.78, 1), (.22, 1), (0, .85), (0, .64), (.22, .48)]],
         [[(1 - x, 1 - y) for x, y in SIX]]]

BLOCK = [[ln if len(ln) < 3 else smooth(ln) for ln in g] for g in BLOCK]
BLOCK[1] = [[(.42, 0), (.78, 0), (.78, 1)], [(.42, 1), (1.05, 1)]]

GEO_H = 1.45
GEO = [[arc(.5, .725, .5, .725, 0, 360)],
       [[(.22, .24), (.62, 0), (.62, GEO_H)]],
       [arc(.5, .46, .46, .46, -80, 128) + [(.02, GEO_H), (1, GEO_H)]],
       [arc(.5, .37, .37, .37, -65, 180), arc(.5, 1.0, .45, .45, -5, 245)],
       [[(.78, GEO_H), (.78, 0), (0, 1.03), (1, 1.03)]],
       [[(.9, 0), (.22, 0), (.12, .66)] + arc(.47, .98, .47, .47, -48, 235)],
       [arc(.5, .95, .5, .5, 0, 360), [(.07, .70), (.78, 0)]],
       [[(0, 0), (1, 0), (.3, GEO_H)]],
       [arc(.5, .36, .36, .36, 0, 360), arc(.5, 1.085, .45, .365, 0, 360)],
       [arc(.5, .5, .5, .5, 0, 360), [(.93, .75), (.22, GEO_H)]]]


# ---------------------------------------------------------------- icons and small parts

def limb(c, pts, w, col):
    c.d.line([(x * S, y * S) for x, y in pts], fill=col, width=round(w * S), joint='curve')
    for x, y in pts:
        c.ellipse((x - w / 2, y - w / 2, x + w / 2, y + w / 2), col)


def runner(c, x, y, s, col):
    """Running figure about 2.2 s high, centred on (x, y)."""
    c.ellipse((x + .12 * s, y - 1.12 * s, x + .54 * s, y - .70 * s), col)
    limb(c, [(x + .12 * s, y - .48 * s), (x - .08 * s, y + .12 * s)], .36 * s, col)
    limb(c, [(x + .02 * s, y + .12 * s), (x + .34 * s, y + .42 * s), (x + .22 * s, y + .98 * s)], .2 * s, col)
    limb(c, [(x - .12 * s, y + .16 * s), (x - .28 * s, y + .62 * s), (x - .78 * s, y + .82 * s)], .2 * s, col)
    limb(c, [(x + .14 * s, y - .5 * s), (x + .42 * s, y - .14 * s), (x + .8 * s, y - .22 * s)], .16 * s, col)
    limb(c, [(x + .06 * s, y - .52 * s), (x - .42 * s, y - .42 * s), (x - .58 * s, y - .02 * s)], .16 * s, col)


def ball(c, x, y, r, col, w):
    c.ellipse((x - r, y - r, x + r, y + r), None, outline=col, width=w)
    q = r - w / 2
    limb(c, [(x + q * t / 20, y + .20 * r * math.sin(t / 20 * math.pi)) for t in range(-20, 21)], w * .85, col)


def note(c, x, y, s, col):
    for dx, dy in ((-.62, .72), (.5, .5)):
        c.ellipse((x + (dx - .32) * s, y + (dy - .24) * s, x + (dx + .32) * s, y + (dy + .24) * s), col)
    c.line([(x - .38 * s, y + .7 * s), (x - .38 * s, y - .62 * s)], col, max(1, round(.17 * s)))
    c.line([(x + .74 * s, y + .48 * s), (x + .74 * s, y - .84 * s)], col, max(1, round(.17 * s)))
    c.poly([(x - .46 * s, y - .66 * s), (x + .82 * s, y - .94 * s), (x + .82 * s, y - .56 * s), (x - .46 * s, y - .28 * s)], col)


def sun(c, x, y, r, col):
    c.ellipse((x - r * .55, y - r * .55, x + r * .55, y + r * .55), col)
    for i in range(8):
        limb(c, [polar(r * .78, i * 45, x, y), polar(r, i * 45, x, y)], r * .15, col)


def tick_stroke(c, x, y, w, col):
    """A plain rising stroke where the photo has the maker's logo."""
    c.poly([(x - w / 2, y + w * .10), (x + w / 2, y - w * .13), (x - w * .36, y + w * .22)], col)


def round_arc(c, r, a0, a1, w, col, cx=120, cy=140):
    n = max(2, int(abs(a1 - a0) * 1.5))
    for i in range(n + 1):
        x, y = polar(r, a0 + (a1 - a0) * i / n, cx, cy)
        c.ellipse((x - w / 2, y - w / 2, x + w / 2, y + w / 2), col)


def gauge(d_, w, lit, track, bg, knob=None, span=250, disc=50, rim=None, ends=()):
    """11 battery images: an open gauge with round ends and, like the photos, a bright knob."""
    out = []
    for i in range(11):
        im = Image.new('RGB', (disc * S, disc * S), BK)
        d = ImageDraw.Draw(im)
        d.ellipse((0, 0, disc * S - 1, disc * S - 1), fill=bg, outline=rim, width=S)
        r = d_ / 2 - w / 2 - .5
        for x, s_ in ends:
            d.text((x * S, (disc - 7) * S), s_, font=F(SFB, 8 * S), fill=lit, anchor='mm')

        def dot(a, rr, col):
            x, y = polar(r, a, disc / 2, disc / 2)
            d.ellipse([v * S for v in (x - rr, y - rr, x + rr, y + rr)], fill=col)
        end = -span / 2 + span * i / 10
        for a in range(-span // 2, span // 2 + 1, 2):
            dot(a, w / 2, track)
        if lit:
            for a in range(-span // 2, int(end) + 1, 2):
                dot(a, w / 2, lit)
        if knob:
            dot(end, w / 2 + 1, bg); dot(end, w / 2, knob)
        out.append(im.resize((disc, disc), Image.LANCZOS))
    return Glyphs(out)


def date_row(bg, els, cx, y, spec, size, col, on=BK):
    """WED 24/12, close together like the photos' date line. The weekday sits right next to the numbers."""
    w_, d_ = wkd(spec, size, col, on), dig(spec, size, col, on)
    sl = text_glyphs(['/'], F(spec, size), col, on).images[0]
    names = [ImageChops.difference(im, Image.new('RGB', im.size, on)).getbbox() for im in w_.images[7:]]
    ink = max(b[2] - b[0] for b in names)
    # push the names to the right edge of their cell, so there is no wide gap before the date
    for i, im in enumerate(w_.images):
        b = ImageChops.difference(im, Image.new('RGB', im.size, on)).getbbox()
        n = Image.new('RGB', im.size, on); n.paste(im.crop(b), (im.width - (b[2] - b[0]), b[1])); w_.images[i] = n
    dw, gap = d_.size[0], round(size * .4)
    tot = ink + gap + 4 * dw + sl.width
    x = cx - tot // 2 + ink - w_.size[0]
    dy = (w_.size[1] - d_.size[1]) // 2
    els.append(by_value(WEEKDAY, x, y, w_)); x += w_.size[0] + gap
    els.append(digits(DAY, x, y + dy, d_)); x += 2 * dw
    bg.paste(sl, (x, y + dy)); x += sl.width
    els.append(digits(MONTH, x, y + dy, d_))


def colon(c, x, y0, y1, r, col):
    for y in (y0, y1):
        c.ellipse((x - r, y - r, x + r, y + r), col)


# ================================================================ the faces, in the order of the photos

def photo1():
    INK, CARD = (255, 214, 165), (34, 28, 21)
    c = Canvas(BK)
    colon(c, 114, 93, 150, 5.5, INK)
    for x in (55, 120, 186):
        c.ellipse((x - 28, 203, x + 28, 259), CARD, outline=dim(INK, .28), width=1)
    ball(c, 120, 231, 19, INK, 3)
    c.heart(186, 217, 4.5, INK); label(c, (186, 246), 'BPM', SFB, 9, INK)
    bg = c.done()
    g = tall_digits(37, 133, INK, 2)
    els = [digits(HOUR, 34, 55, g), digits(MINUTE, 122, 55, g)]
    date_row(bg, els, 120, 27, SF, 17, INK)
    els += [by_value(BATTERY, 27, 203, gauge(42, 7, None, (92, 74, 54), CARD, knob=INK, span=180, disc=57, rim=dim(INK, .28))),
            digits(BATT_PCT, 55, 226, num(SFB, 14, INK, CARD), align=CENTER),
            digits(HEART, 186, 224, num(SFB, 18, INK, CARD), align=CENTER)]
    return bg, els


def photo2():
    CARD, GREY = (30, 30, 30), (150, 150, 150)
    c = Canvas(BK)
    for i, (x, y, nx, ny) in enumerate(edge(112, 6, 46)):
        right = i <= 56
        y = 140 + (y - 140) * .95
        c.line([(x, y), (x + nx * 9, y + ny * 9)], WHITE if right else (140, 140, 140), 3 if right else 2)
    colon(c, 112, 76, 95, 3.6, WHITE)
    c.rect((25, 115, 215, 193), CARD, r=13, outline=(70, 70, 70), width=1)
    label(c, (52, 130), 'BPM NOW', SFB, 13, WHITE, anchor='lm')
    label(c, (47, 145), '120', SFB, 9, WHITE, anchor='rm'); label(c, (47, 170), '52', SFB, 9, WHITE, anchor='rm')
    for k in range(25):
        x = 53 + 6.3 * k
        c.line([(x, 140), (x, 188 if k % 6 == 0 else 176)], (86, 86, 86) if k % 6 == 0 else (58, 58, 58), 1)
    for k, s in enumerate(('12AM', '6AM', '12PM', '6PM')):
        label(c, (56 + 37.8 * k, 184), s, SF, 9, GREY, anchor='lm')
    trace = [(161, 166), (164, 170), (165, 170), (163, 169), (164, 168), (164, 169), (163, 168), (165, 169), (164, 170), (166, 171),
             (166, 170), (165, 171), (163, 170), (150, 166), (142, 160), (154, 168), (158, 165)]
    for k, (a, b) in enumerate(trace):
        limb(c, [(54.5 + 3.3 * k, a), (54.5 + 3.3 * k, b)], 2, WHITE)
    c.ellipse((109, 158, 114, 163), None, outline=WHITE, width=1)
    for x in (58, 120, 182):
        c.ellipse((x - 25, 200, x + 25, 250), CARD, outline=(64, 64, 64), width=1)
    ball(c, 120, 225, 17, WHITE, 3); runner(c, 181, 225, 13, WHITE)
    bg = c.done()
    g = heavy(SF, 38, 44, 36, WHITE, BK, 0, 6)
    els = [digits(HOUR, 32, 62, g), digits(MINUTE, 119, 62, g)]
    date_row(bg, els, 120, 40, SFB, 15, WHITE)
    els += [digits(HEART, 49, 124, num(SFB, 13, WHITE, CARD), align=RIGHT),
            by_value(BATTERY, 33, 200, gauge(45, 4, WHITE, (90, 90, 90), CARD, span=240, disc=51, rim=(64, 64, 64), ends=((16, '0'), (34, '100')))),
            digits(BATT_PCT, 58, 218, num(SFB, 14, WHITE, CARD), align=CENTER)]
    return bg, els


def photo3():
    RED = (228, 110, 110)
    GX, GY, R = 114, 140, 100
    c = Canvas(BK)
    pole = (31, 67)                                          # where the globe's pole shows, right and up of the centre
    pz = math.sqrt(R * R - pole[0] ** 2 - pole[1] ** 2)
    P = (pole[0] / R, pole[1] / R, pz / R)
    U = (P[2], 0, -P[0]); n = math.hypot(U[0], U[2]); U = (U[0] / n, 0, U[2] / n)
    V = (P[1] * U[2] - P[2] * U[1], P[2] * U[0] - P[0] * U[2], P[0] * U[1] - P[1] * U[0])

    def at(lat, lon):
        a, b, h = math.cos(lat) * math.cos(lon), math.cos(lat) * math.sin(lon), math.sin(lat)
        x, y, z = (a * U[i] + b * V[i] + h * P[i] for i in range(3))
        return GX + x * R, GY - y * R, z

    def curve(pts):
        for p, q in zip(pts, pts[1:]):
            if p[2] > 0 and q[2] > 0:
                c.line([p[:2], q[:2]], dim(WHITE, .38 + .22 * p[2]), 1)
    for lon in range(0, 360, 8):
        curve([at(math.radians(l), math.radians(lon)) for l in range(-88, 81, 4)])
    for lat in range(-88, 81, 8):
        curve([at(math.radians(lat), math.radians(l)) for l in range(0, 361, 4)])
    c.ellipse((GX - R, GY - R, GX + R, GY + R), None, outline=dim(WHITE, .45), width=1)
    c.ellipse((GX + 19, GY - 76, GX + 43, GY - 58), BK)                                      # the dark hole at the pole
    HX, HY, MX, MY, gw, gh = 60, 80, 60, 141, 52, 58
    m = Image.new('L', (W * S, H * S), 255)
    d = ImageDraw.Draw(m)
    for x, y in ((HX, HY), (MX, MY)):
        d.rectangle(((x - 1) * S, (y - 1) * S, (x + 2 * gw + 1) * S, (y + gh + 1) * S), fill=0)
    d.rectangle(((HX - 2) * S, (HY - 2) * S, (HX + 2 * gw + 2) * S, (MY + gh + 2) * S), fill=0)
    soft = m.filter(ImageFilter.GaussianBlur(2 * S))
    m = ImageChops.darker(m, soft.point(lambda v: min(255, v * 2)))
    c.im = ImageChops.multiply(c.im, Image.merge('RGB', (m, m, m))); c.d = ImageDraw.Draw(c.im)
    c.poly([(84, 208), (128, 202), (124, 208), (88, 220)], BK)
    tick_stroke(c, 108, 212, 40, RED)
    c.ellipse((23, 24, 55, 56), (28, 28, 30)); c.ellipse((171, 24, 203, 56), (40, 18, 20))
    runner(c, 39, 40, 9.5, RED)
    c.ellipse((176, 30, 199, 49), RED); c.poly([(180, 44), (178, 52), (189, 48)], RED)
    c.arc(39, 240, 11, 25, 325, RED, 2); limb(c, [(39, 241), (34, 234)], 2, RED); c.line([(39, 229), (39, 233)], RED, 1)
    arc_text(c, 'MUSIC', SFB, 12, RED, 112, 142, cx=112, cy=140)
    note(c, 191, 247, 8.5, WHITE)
    bg = c.done()
    g = strokes(BLOCK, gw, gh, 30, 43, 13, WHITE, BK, slope=.17, thin=6)
    return bg, [digits(HOUR, HX, HY, g), digits(MINUTE, MX, MY, g)]


def photo4():
    INK, CARD, RIM = (244, 248, 255), (20, 28, 74), (120, 150, 230)
    c = Canvas(BK)
    Y = 227
    colon(c, 115, 90, 147, 5.5, INK)
    for x in (53, 120, 187):
        c.ellipse((x - 28, Y - 28, x + 28, Y + 28), CARD, outline=dim(RIM, .7), width=1)
    c.ticks(53, Y, 25, 60, 4, (170, 196, 255), 1); c.ticks(187, Y, 25, 60, 4, (170, 196, 255), 1, every=5, long=(6, 1))
    c.poly([(30, Y), (37, Y - 4), (37, Y + 4)], INK)
    label(c, (54, Y + 9), 'BPM', SFB, 8, INK)
    for s, a, r in (('60', 0, 15), ('15', 90, 13), ('30', 180, 15), ('45', 270, 13)):
        label(c, polar(r, a, 187, Y), s, SFB, 9, INK)
    bg = c.done()
    g = tall_digits(39, 132, INK, 8, stem=.24)
    els = [digits(HOUR, 30, 52, g), digits(MINUTE, 124, 52, g)]
    date_row(bg, els, 120, 25, SFB, 17, INK)
    els += [digits(HEART, 54, Y - 9, num(SFB, 12, INK, CARD), align=CENTER),
            digits(STEPS, 120, Y - 5, num(SFB, 15, INK, CARD), align=CENTER),
            hand(SECOND, make_hand(20, 5, 2, INK, CARD, hub=2, hub_color=INK), 187, Y)]
    return bg, els


def photo5():
    DISC, INK, CYAN, YEL = (205, 211, 213), (8, 8, 8), (70, 200, 250), (255, 214, 10)
    DX, DY = 146, 80
    c = Canvas(BK)
    for y in (47, 120):
        c.ellipse((14, y - 27, 68, y + 27), (28, 28, 30))
    note(c, 40, 47, 14, WHITE); runner(c, 41, 120, 14.5, (160, 255, 0))
    c.ellipse((DX - 70, DY - 70, DX + 70, DY + 70), DISC)
    for i in range(60):
        c.line([polar(67, i * 6, DX, DY), polar(60, i * 6, DX, DY)], INK if i <= 30 else (140, 146, 148), 2 if i <= 30 else 1)
    tick_stroke(c, 104, 90, 30, (255, 92, 40))
    c.poly([(17, 171), (28, 165), (23, 177), (22, 172)], CYAN)
    label(c, (31, 171), '81°', SF, 15, CYAN, anchor='lm'); label(c, (61, 171), 'H:84° L:55°', SF, 15, WHITE, anchor='lm')
    for k, (deg, at) in enumerate((('81°', 'NOW'), ('84°', '3PM'), ('83°', '4PM'), ('81°', '5PM'), ('77°', '6PM'))):
        x = 35 + 39 * k
        label(c, (x + 1, 189), deg, SFB, 11, WHITE); sun(c, x, 211, 9, YEL)
        label(c, (x, 235), at, SFB if k == 0 else SF, 11, WHITE if k == 0 else (174, 174, 178))
    for k in range(6):
        c.line([(16 + 39 * k, 184), (16 + 39 * k, 239)], (74, 74, 78), 1)
    bg = c.done()
    g = heavy('seguibl.ttf', 33, 43, 28, INK, DISC, .17, 8)
    return bg, [digits(HOUR, 107, 35, g), digits(MINUTE, 122, 81, g)]


def photo6():
    INK, ORANGE = (203, 209, 211), (255, 92, 40)
    c = Canvas(BK)
    round_arc(c, 116, -46, -9, 7, INK); round_arc(c, 116, 17, 53, 7, INK)
    for a in (-17, 43):
        x, y = polar(116, a); c.ellipse((x - 6, y - 6, x + 6, y + 6), BK); c.ellipse((x - 3.8, y - 3.8, x + 3.8, y + 3.8), INK)
    glyph_at(c, '9', SFB, 20, INK, 134, -34, 120, 140, -34)
    arc_text(c, 'UVI', SEMI, 13, INK, 113, -54.5)
    arc_text(c, '54', SEMI, 13, INK, 113, 10); arc_text(c, '79', SEMI, 13, INK, 113, 59.5)
    arc_text(c, '73°', SFB, 19, INK, 134, 34)
    tick_stroke(c, 46, 152, 42, ORANGE)
    arc_text(c, '178 • 09 • 05', SFB, 12, INK, 118, 214, track=1.6)
    arc_text(c, 'GASOLINE - THE...', SFB, 12, INK, 118, 146, track=1)
    for r, a1 in ((13, 170), (9, 200), (5, 230)):
        c.arc(36, 249, r, 0, 360, (58, 60, 62), 3); c.arc(36, 249, r, 0, a1, INK, 3)
    note(c, 203, 249, 9, WHITE)
    bg = c.done()
    g = heavy('seguibl.ttf', 58, 78, 50, INK, BK, .14, 8)
    return bg, [digits(HOUR, 56, 53, g), digits(MINUTE, 70, 138, g)]


def photo7():
    ROSE = (232, 192, 164)
    FNT, FB = 'segoeui.ttf', 'calibrib.ttf'
    c = Canvas(BK)
    label(c, (40, 199), '11:30 – 12:00', FB, 14, WHITE, anchor='lm'); label(c, (122, 196), 'PM', FB, 9, WHITE, anchor='lm')
    label(c, (40, 213), 'Lunch with Phillip', FB, 14, WHITE, anchor='lm')
    label(c, (202, 243), '%', FNT, 13, WHITE, anchor='rm')
    bg = c.done()
    big = strokes(GEO, 70, 124, 60, 114, 8.5, WHITE, BK, unit_h=GEO_H, butt=True)
    small = strokes(GEO, 25, 34, 20, 30, 2.4, ROSE, BK, unit_h=GEO_H, butt=True)
    els = [digits(HOUR, 28, 47, big), digits(MINUTE, 170, 137, small)]
    d_ = dig(FNT, 14, WHITE, BK)
    sl = text_glyphs(['/'], F(FNT, 14), WHITE, BK).images[0]
    dw = d_.size[0]
    els += [digits(DAY, 40, 238, d_), digits(MONTH, 40 + 2 * dw + sl.width, 238, d_)]
    bg.paste(sl, (40 + 2 * dw, 238))
    w_ = wkd(FNT, 14, WHITE, BK)
    els += [by_value(WEEKDAY, 40 + 4 * dw + sl.width - 2, 236, w_), digits(BATT_PCT, 188, 238, num(FNT, 14, WHITE, BK), align=RIGHT)]
    return bg, els


FACES = [('Photo 1 Cream', photo1), ('Photo 2 Modular', photo2), ('Photo 3 Globe', photo3), ('Photo 4 Tall', photo4),
         ('Photo 5 Compact', photo5), ('Photo 6 Bold', photo6), ('Photo 7 Rose', photo7)]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    # the same times as in the photos, for the side-by-side check
    when = [(12, 34), (10, 9), (10, 9), (10, 40), (10, 9), (10, 9), (9, 46)]
    for (name, fn), (hh, mm) in zip(FACES, when):
        bg, els = fn()
        bad = [(e.show, e.x, e.y) for e in els if not (0 <= e.x < W and 0 <= e.y < H)]
        assert not bad and len(els) <= 15, (name, bad, len(els))
        _, size = build(bg, els, os.path.join(out, name + '.bin'), pack_bg=True)
        render(bg, els, dict(SAMPLE, hour=hh, minute=mm)).save(os.path.join(out, name + '.png'))
        warn = [w for w in check_opaque(bg, els) if w[0] not in (BATTERY, BLUETOOTH)]
        print(f'{name:16s} {size:7d} B  elements={len(els):2d}  mod4={size % 4}  ' + ('OK' if not warn else f'BOX {warn[:3]}'))
