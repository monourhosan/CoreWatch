"""The 10 CoreWatch faces. python -I -X utf8 designs.py <out dir>  ->  <name>.bin + <name>.png per face + sheet.png"""
import math, os, sys
from PIL import Image, ImageDraw
from facelib import *

S = 3  # supersampling for backgrounds


class Canvas:
    """Draw at 3x with 1x coordinates, then shrink: smooth edges, solid areas stay exact."""

    def __init__(self, color):
        self.im = Image.new('RGB', (W * S, H * S), color)
        self.d = ImageDraw.Draw(self.im)

    def _b(self, box):
        return [v * S for v in box]

    def rect(self, box, fill, r=0, outline=None, width=1):
        self.d.rounded_rectangle(self._b(box), radius=r * S, fill=fill, outline=outline, width=width * S)

    def ellipse(self, box, fill=None, outline=None, width=1):
        self.d.ellipse(self._b(box), fill=fill, outline=outline, width=width * S)

    def arc(self, cx, cy, r, a0, a1, color, width):
        self.d.arc(self._b((cx - r, cy - r, cx + r, cy + r)), a0 - 90, a1 - 90, fill=color, width=width * S)

    def line(self, pts, color, width=1):
        self.d.line([(x * S, y * S) for x, y in pts], fill=color, width=width * S)

    def poly(self, pts, fill):
        self.d.polygon([(x * S, y * S) for x, y in pts], fill=fill)

    def text(self, xy, s, name, size, fill, anchor='la'):
        self.d.text((xy[0] * S, xy[1] * S), s, font=font(name, size * S), fill=fill, anchor=anchor)

    def ticks(self, cx, cy, r_out, n, length, color, width, every=None, long=None):
        for i in range(n):
            a = math.radians(i * 360 / n)
            L = long[0] if every and i % every == 0 else length

            wd = long[1] if every and i % every == 0 else width
            x0, y0 = cx + math.sin(a) * r_out, cy - math.cos(a) * r_out
            x1, y1 = cx + math.sin(a) * (r_out - L), cy - math.cos(a) * (r_out - L)
            self.line([(x0, y0), (x1, y1)], color, wd)

    def heart(self, cx, cy, s, color):
        self.ellipse((cx - s, cy - s * 0.7, cx, cy + s * 0.3), color)
        self.ellipse((cx, cy - s * 0.7, cx + s, cy + s * 0.3), color)
        self.poly([(cx - s * 0.97, cy - 0.05 * s), (cx + s * 0.97, cy - 0.05 * s), (cx, cy + s)], color)

    def flame(self, cx, cy, s, color):
        self.ellipse((cx - s * 0.6, cy - s * 0.2, cx + s * 0.6, cy + s), color)
        self.poly([(cx - s * 0.58, cy + s * 0.35), (cx, cy - s), (cx + s * 0.58, cy + s * 0.35)], color)

    def steps(self, cx, cy, s, color):
        self.ellipse((cx - s, cy - s, cx - s * 0.15, cy + s * 0.45), color)
        self.ellipse((cx - s * 0.9, cy + s * 0.55, cx - s * 0.25, cy + s), color)
        self.ellipse((cx + s * 0.15, cy - s * 0.6, cx + s, cy + s * 0.85), color)

    def done(self):
        return self.im.resize((W, H), Image.LANCZOS)


def week(fnt_en, fg, bg, cn_size=None, upper=True):
    """14 weekday images (7 Chinese, 7 English, Sunday first) in one cell size."""
    size = fnt_en.size
    cn = font('msyhbd.ttc', cn_size or max(10, int(size * 0.9)))
    names = WEEK_CN + [n if upper else n.title() for n in WEEK_EN]
    fonts = [cn] * 7 + [fnt_en] * 7
    boxes = [f.getbbox(n) for f, n in zip(fonts, names)]
    cw, ch = (v + 4 for v in week_cell(cn, fnt_en, names[7:]))
    ims = []
    for f, n, b in zip(fonts, names, boxes):
        im = Image.new('RGB', (cw, ch), bg)
        # Whole pixels in y: at a half pixel Pillow cuts off the top row of the letters.
        ImageDraw.Draw(im).text(((cw - (b[2] - b[0])) / 2 - b[0], (ch - (b[3] - b[1])) // 2 - b[1]), n, font=f, fill=fg)
        ims.append(im)
    return Glyphs(ims)


def battery_set(w, h, outline, fill, bg, low=(230, 60, 50), segments=None):
    ims = []
    for i in range(11):
        im = Image.new('RGB', (w * S, h * S), bg)
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((0, 0, (w - 3) * S - 1, h * S - 1), radius=2 * S, outline=outline, width=S + 1)
        d.rectangle(((w - 3) * S, h * S * 0.3, w * S - 1, h * S * 0.7), fill=outline)
        col = low if i <= 2 else fill
        inner = (w - 3) * S - 4 * S
        if segments:
            seg = inner / segments
            for k in range(round(i / 10 * segments)):
                d.rectangle((2 * S + k * seg + S * 0.5, 2 * S, 2 * S + (k + 1) * seg - S * 0.5, h * S - 2 * S - 1), fill=col)
        elif i:
            d.rectangle((2 * S, 2 * S, 2 * S + inner * i / 10, h * S - 2 * S - 1), fill=col)
        ims.append(im.resize((w, h), Image.LANCZOS))
    return Glyphs(ims)


def text_battery(fnt, fg, bg):
    """Terminal style: [##########]"""
    return text_glyphs(['[' + '#' * i + '.' * (10 - i) + ']' for i in range(11)], fnt, fg, bg)


def pixel_glyphs(chars, fnt, fg, bg, scale):
    g = text_glyphs(chars, fnt, fg, bg, pad=(1, 1))
    return Glyphs([_mono(i, fg, bg).resize((i.width * scale, i.height * scale), Image.NEAREST) for i in g.images])


def _mono(im, fg, bg):
    """Snap every pixel to fg or bg (hard pixel edges)."""
    out = im.copy(); px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            p = px[x, y]
            dfg = sum((a - b) ** 2 for a, b in zip(p, fg)); dbg = sum((a - b) ** 2 for a, b in zip(p, bg))
            px[x, y] = fg if dfg < dbg else bg
    return out


# ============================================================== the faces

def neon_pulse():
    BG = (6, 6, 14); CY_ = (0, 229, 255); MG = (255, 46, 160); DIM = (70, 70, 95)
    c = Canvas(BG)
    for k, col in ((0, CY_), (1, MG)):
        c.arc(120, 140 if k == 0 else 140, 132 + 6 * k, 200, 300, col, 2)
    c.line([(20, 238), (220, 238)], (30, 30, 50), 1)
    c.heart(158, 175, 7, MG)
    c.steps(158, 205, 7, CY_)
    c.text((150, 40), 'NEON', 'bahnschrift.ttf', 11, DIM)
    bg = c.done()
    big = font('seguibl.ttf', 84)
    hr = text_glyphs(DIGITS, big, CY_, BG, pad=(0, 0))
    mn = text_glyphs(DIGITS, big, MG, BG, pad=(0, 0))
    small = text_glyphs(DATA_CHARS, font('bahnschrift.ttf', 20), (235, 235, 245), BG)
    hw = hr.size[0]
    els = [digits(HOUR, 36, 36, hr), digits(MINUTE, 36, 136, mn),
           by_value(WEEKDAY, 150, 62, week(font('bahnschrift.ttf', 18), CY_, BG)),
           digits(DAY, 150, 90, text_glyphs(DIGITS, font('bahnschrift.ttf', 30), (255, 255, 255), BG)),
           digits(HEART, 172, 164, small), digits(STEPS, 172, 194, small),
           by_value(BATTERY, 104, 250, battery_set(32, 14, (150, 150, 170), CY_, BG))]
    return 'Neon Pulse', bg, els


def classic_ivory():
    BG = (240, 234, 218); NAVY = (24, 36, 72); RED = (196, 30, 40)
    c = Canvas((34, 30, 28))
    c.rect((4, 4, 236, 276), BG, r=36)
    c.ticks(120, 140, 112, 60, 5, (90, 85, 80), 1, every=5, long=(12, 3))
    for num, (x, y) in {'12': (120, 48), '3': (208, 140), '6': (120, 232), '9': (32, 140)}.items():
        c.text((x, y), num, 'georgiab.ttf', 26, NAVY, anchor='mm')
    c.text((120, 88), 'COREWATCH', 'georgia.ttf', 10, (110, 100, 90), anchor='mm')
    c.text((120, 101), 'AUTOMATIC', 'georgia.ttf', 7, (140, 130, 120), anchor='mm')
    c.rect((160, 130, 188, 151), (255, 255, 255), r=3, outline=(150, 140, 125), width=1)
    bg = c.done()
    day = text_glyphs(DIGITS, font('georgiab.ttf', 16), NAVY, (255, 255, 255), pad=(0, 0))
    els = [digits(DAY, 174 - day.size[0], 132, day),
           hand(HOUR, make_hand(58, 12, 9, NAVY, BG, shape='sword')),
           hand(MINUTE, make_hand(90, 14, 7, NAVY, BG, shape='sword')),
           hand(SECOND, make_hand(100, 22, 2, RED, BG, shape='bar', hub=5, hub_color=RED))]
    return 'Classic Ivory', bg, els


def midnight_gold():
    BG = (12, 20, 42); GOLD = (222, 184, 106)
    c = Canvas(BG)
    c.ellipse((8, 28, 232, 252), outline=(40, 52, 82), width=1)
    for i in range(12):
        a = math.radians(i * 30)
        r0, r1 = 108, 92 if i % 3 == 0 else 98
        w = 4 if i % 3 == 0 else 2
        if i == 0:
            for dx in (-4, 4):
                c.line([(120 + dx, 140 - r0), (120 + dx, 140 - r1)], GOLD, 3)
            continue
        c.line([(120 + math.sin(a) * r0, 140 - math.cos(a) * r0), (120 + math.sin(a) * r1, 140 - math.cos(a) * r1)], GOLD, w)
    c.text((120, 86), 'MIDNIGHT', 'georgia.ttf', 9, (150, 130, 90), anchor='mm')
    bg = c.done()
    wk = week(font('georgia.ttf', 13), GOLD, BG)
    day = text_glyphs(DIGITS, font('georgia.ttf', 15), GOLD, BG, pad=(0, 0))
    els = [by_value(WEEKDAY, 120 - wk.size[0] - 2, 190, wk), digits(DAY, 124, 189, day),
           hand(HOUR, make_hand(56, 10, 6, GOLD, BG, shape='bar')),
           hand(MINUTE, make_hand(88, 12, 4, GOLD, BG, shape='bar', hub=6, hub_color=GOLD))]
    return 'Midnight Gold', bg, els


def sunset_card():
    CARD = (44, 22, 66); WHITE = (255, 248, 240); PEACH = (255, 190, 140)
    im = Image.new('RGB', (W * S, H * S))
    d = ImageDraw.Draw(im)
    top, bot = (255, 150, 70), (96, 42, 150)
    for y in range(H * S):
        k = y / (H * S)
        d.line([(0, y), (W * S, y)], fill=tuple(int(a + (b - a) * k) for a, b in zip(top, bot)))
    c = Canvas((0, 0, 0)); c.im = im; c.d = d
    c.ellipse((150, 18, 214, 82), (255, 214, 120))
    c.poly([(0, 280), (0, 230), (50, 196), (95, 232), (150, 186), (240, 240), (240, 280)], (70, 30, 90))
    c.poly([(0, 280), (0, 252), (70, 226), (130, 258), (190, 232), (240, 256), (240, 280)], (46, 18, 62))
    c.rect((20, 92, 220, 196), CARD, r=22)
    c.text((44, 106), 'SUNSET', 'bahnschrift.ttf', 10, PEACH, anchor='lm')
    c.ellipse((117, 132, 123, 138), WHITE); c.ellipse((117, 150, 123, 156), WHITE)
    bg = c.done()
    t = text_glyphs(DIGITS, font('segoeuib.ttf', 52), WHITE, CARD, pad=(0, 0))
    tw = t.size[0] * 2
    wk = week(font('bahnschrift.ttf', 14), PEACH, CARD)
    day = text_glyphs(DIGITS, font('bahnschrift.ttf', 15), WHITE, CARD, pad=(0, 0))
    els = [digits(HOUR, 112 - tw, 116, t), digits(MINUTE, 128, 116, t),
           by_value(WEEKDAY, 120 - wk.size[0] - 3, 174, wk), digits(DAY, 124, 174, day),
           by_value(BATTERY, 180, 100, battery_set(26, 12, PEACH, PEACH, CARD))]
    return 'Sunset Card', bg, els


def terminal():
    BG = (4, 14, 6); G = (70, 255, 110); DG = (30, 120, 50)
    c = Canvas(BG)
    c.text((14, 14), 'user@watch:~$ now', 'consola.ttf', 13, DG)
    c.text((14, 120), '> heart', 'consolab.ttf', 14, DG)
    c.text((14, 146), '> steps', 'consolab.ttf', 14, DG)
    c.text((14, 172), '> kcal', 'consolab.ttf', 14, DG)
    c.text((14, 198), '> batt', 'consolab.ttf', 14, DG)
    c.text((14, 238), 'user@watch:~$', 'consola.ttf', 13, DG)
    c.rect((128, 239, 136, 253), G)
    c.text((119, 40), ':', 'consolab.ttf', 54, G, anchor='ma')
    bg = c.done()
    big = text_glyphs(DIGITS, font('consolab.ttf', 54), G, BG, pad=(0, 0))
    mono = text_glyphs(DATA_CHARS, font('consolab.ttf', 14), G, BG, pad=(0, 0))
    els = [digits(HOUR, 108 - big.size[0] * 2, 44, big), digits(MINUTE, 130, 44, big),
           by_value(WEEKDAY, 14, 96, week(font('consolab.ttf', 14), DG, BG)),
           digits(DAY, 60, 97, mono),
           digits(HEART, 96, 122, mono), digits(STEPS, 96, 148, mono), digits(KCAL, 96, 174, mono),
           by_value(BATTERY, 96, 200, text_battery(font('consolab.ttf', 13), G, BG))]
    return 'Terminal', bg, els


def activity_rings():
    BG = (0, 0, 0); RED = (255, 55, 95); GRN = (160, 255, 40); CYN = (40, 220, 255)
    BG = (8, 8, 8)
    c = Canvas(BG)
    for r, col, frac in ((52, RED, 0.78), (38, GRN, 0.62), (24, CYN, 0.9)):
        dim = tuple(v // 4 for v in col)
        c.arc(72, 178, r, 0, 360, dim, 11)
        c.arc(72, 178, r, 0, 360 * frac, col, 11)
    c.steps(146, 146, 7, RED); c.flame(146, 182, 8, GRN); c.heart(146, 216, 7, CYN)
    bg = c.done()
    t = text_glyphs(DIGITS, font('seguisb.ttf', 46), (255, 255, 255), BG, pad=(0, 0))
    c2 = text_glyphs([':'], font('seguisb.ttf', 46), (255, 255, 255), BG, pad=(0, 0))
    val = lambda col: text_glyphs(DATA_CHARS, font('seguisb.ttf', 18), col, BG, pad=(0, 0))
    tw = t.size[0] * 2
    els = [digits(HOUR, 114 - tw, 22, t), fixed(114, 22, c2.images[0]), digits(MINUTE, 114 + c2.size[0], 22, t),
           by_value(WEEKDAY, 22, 90, week(font('seguisb.ttf', 14), (150, 150, 150), BG)),
           digits(DAY, 70, 90, text_glyphs(DIGITS, font('seguisb.ttf', 14), (255, 255, 255), BG, pad=(0, 0))),
           digits(STEPS, 160, 136, val(RED)), digits(KCAL, 160, 172, val(GRN)), digits(HEART, 160, 206, val(CYN)),
           by_value(BATTERY, 186, 92, battery_set(30, 13, (160, 160, 160), GRN, BG))]
    return 'Activity Rings', bg, els


def bold_split():
    RED = (236, 72, 58); CREAM = (247, 241, 230); INK = (40, 30, 30)
    c = Canvas(CREAM)
    c.rect((0, 0, 120, 280), RED)
    c.line([(120, 30), (120, 250)], INK, 2)
    bg = c.done()
    f = font('impact.ttf', 104)
    h = text_glyphs(DIGITS, f, CREAM, RED, pad=(0, 0))
    m = text_glyphs(DIGITS, f, RED, CREAM, pad=(0, 0))
    tw = h.size[0] * 2
    els = [digits(HOUR, 60 - tw // 2, 74, h), digits(MINUTE, 180 - tw // 2, 74, m),
           by_value(WEEKDAY, 60 - 22, 214, week(font('impact.ttf', 20), CREAM, RED)),
           digits(DAY, 180, 212, text_glyphs(DIGITS, font('impact.ttf', 22), INK, CREAM, pad=(0, 0)), align=CENTER),
           by_value(BATTERY, 164, 16, battery_set(32, 14, INK, INK, CREAM))]
    # centre the weekday properly
    els[2].x = 60 - els[2].glyphs.size[0] // 2
    return 'Bold Split', bg, els


def ocean_sport():
    BG = (8, 42, 52); TEAL = (40, 210, 200); WHITE = (240, 250, 250); ORANGE = (255, 140, 40)
    c = Canvas(BG)
    c.ticks(120, 140, 116, 60, 4, (60, 110, 120), 1, every=5, long=(11, 3))
    c.ellipse((70, 44, 170, 104), (14, 58, 70))
    c.ellipse((70, 176, 170, 236), (14, 58, 70))
    c.steps(120, 58, 6, TEAL)
    c.heart(120, 190, 6, ORANGE)
    c.rect((184, 128, 214, 152), (14, 58, 70), r=4)
    bg = c.done()
    SUB = (14, 58, 70)
    val = text_glyphs(DATA_CHARS, font('bahnschrift.ttf', 19), WHITE, SUB, pad=(0, 0))
    els = [digits(STEPS, 120, 70, val, align=CENTER), digits(HEART, 120, 202, val, align=CENTER),
           digits(DAY, 199, 131, text_glyphs(DIGITS, font('bahnschrift.ttf', 17), TEAL, SUB, pad=(0, 0)), align=CENTER),
           by_value(BATTERY, 30, 133, battery_set(30, 13, (120, 170, 175), TEAL, BG)),
           hand(HOUR, make_hand(58, 12, 9, WHITE, BG, shape='bar', tip=(18, TEAL))),
           hand(MINUTE, make_hand(92, 14, 7, WHITE, BG, shape='bar', tip=(22, TEAL))),
           hand(SECOND, make_hand(104, 24, 2, ORANGE, BG, shape='bar', hub=5, hub_color=ORANGE))]
    return 'Ocean Sport', bg, els


def paper():
    BG = (244, 241, 235); INK = (38, 38, 44); ACC = (232, 110, 60); SOFT = (150, 146, 140)
    c = Canvas(BG)
    c.rect((28, 134, 64, 137), ACC)
    c.text((28, 248), 'paper', 'segoeuil.ttf', 12, SOFT)
    bg = c.done()
    f = font('segoeuil.ttf', 92)
    t = text_glyphs(DIGITS, f, INK, BG, pad=(0, 0))
    els = [digits(HOUR, 22, 20, t), digits(MINUTE, 22, 140, t),
           by_value(WEEKDAY, 168, 40, week(font('segoeuisl.ttf', 15), SOFT, BG, upper=False)),
           digits(DAY, 168, 60, text_glyphs(DIGITS, font('segoeuisl.ttf', 30), ACC, BG, pad=(0, 0))),
           digits(STEPS, 216, 246, text_glyphs(DATA_CHARS, font('segoeuisl.ttf', 14), SOFT, BG, pad=(0, 0)), align=RIGHT)]
    return 'Paper', bg, els


def pixel_arcade():
    BG = (22, 18, 64); YEL = (255, 214, 0); PINK = (255, 90, 170); GRN = (60, 200, 80); WHITE = (240, 240, 255)
    c = Canvas(BG)
    import random
    rnd = random.Random(7)
    for _ in range(40):
        x, y = rnd.randrange(4, 236), rnd.randrange(4, 120)
        if 30 < y < 125 and 18 < x < 222:
            continue
        c.rect((x, y, x + 2, y + 2), (200, 200, 255) if rnd.random() < .7 else YEL)
    for x in range(0, 240, 12):
        c.rect((x, 252, x + 11, 263), GRN if (x // 12) % 2 else (40, 160, 60))
        c.rect((x, 264, x + 11, 280), (120, 70, 30) if (x // 12) % 2 else (100, 56, 24))
    for (x, y) in ((116, 58), (116, 82)):
        c.rect((x, y, x + 8, y + 8), WHITE)
    # pixel heart
    heart = ["01100110", "11111111", "11111111", "01111110", "00111100", "00011000"]
    for j, row in enumerate(heart):
        for i, b in enumerate(row):
            if b == '1':
                c.rect((26 + i * 3, 160 + j * 3, 26 + i * 3 + 3, 160 + j * 3 + 3), PINK)
    c.text((26, 196), 'STEPS', 'consolab.ttf', 11, (160, 160, 220))
    bg = c.done()
    big_h = pixel_glyphs(DIGITS, font('consolab.ttf', 13), YEL, BG, 4)
    big_m = pixel_glyphs(DIGITS, font('consolab.ttf', 13), PINK, BG, 4)
    small = pixel_glyphs(DATA_CHARS, font('consolab.ttf', 11), WHITE, BG, 2)
    tw = big_h.size[0] * 2
    els = [digits(HOUR, 110 - tw, 38, big_h), digits(MINUTE, 132, 38, big_m),
           by_value(WEEKDAY, 26, 128, Glyphs([_mono(i, WHITE, BG) for i in week(font('consolab.ttf', 14), WHITE, BG).images])),
           digits(DAY, 80, 127, pixel_glyphs(DIGITS, font('consolab.ttf', 9), YEL, BG, 2)),
           digits(HEART, 58, 160, small), digits(STEPS, 74, 192, small),
           by_value(BATTERY, 178, 128, battery_set(34, 14, WHITE, GRN, BG, low=PINK, segments=5))]
    return 'Pixel Arcade', bg, els


FACES = [neon_pulse, classic_ivory, midnight_gold, sunset_card, terminal, activity_rings, bold_split,
         ocean_sport, paper, pixel_arcade]

if __name__ == '__main__':
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    cells = []
    for fn in FACES:
        name, bg, els = fn()
        path = os.path.join(out, name + '.bin')
        prev, size = build(bg, els, path)
        full = render(bg, els)
        full.save(os.path.join(out, name + '.png'))
        warn = check_opaque(bg, els)
        print(f'{name:16s} {size:7d} bytes  elements={len(els)}  ' + ('OK' if not warn else f'BOX WARN {warn[:3]}'))
        cells.append((name, full))
    sheet = Image.new('RGB', (5 * 250, 2 * 305), (60, 60, 60))
    d = ImageDraw.Draw(sheet)
    for i, (n, im) in enumerate(cells):
        x, y = (i % 5) * 250 + 5, (i // 5) * 305 + 5
        sheet.paste(im, (x, y)); d.text((x, y + 284), n, fill=(255, 255, 255))
    sheet.save(os.path.join(out, 'sheet.png'))
