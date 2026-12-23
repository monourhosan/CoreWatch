"""Build UI_v2.1 watch faces for the XINJI-C1 / CORE C1 (Realtek IC 9) the way the market faces are built.

Everything here copies what the 18 market faces do (see README, "Making new faces"):
  * [0:1536]   MP header + Realtek image header, taken from a real market face (template.bin) with only the
               lengths patched; the image hash at [884:916] is recomputed last (seal()).
  * [1536:2560] element table: 16 entries of 48 bytes from offset 12, what-it-shows / draw-mode at 780 + 2i,
               checksum of the first 10 bytes at 846.
  * [2560:]    "UI_v2.1" block: image count, header size, data size, time, offsets, images, footer.

Element kinds (show code, icon, draw mode) as found in the market faces:
  background      show 0xFF, icon 0, mode 1, raw RGB565
  fixed image     show 0xFF, icon 1, mode 1
  digits          show 1 month, 2 day, 3 hour, 4 minute, 5 second, 11 heart rate, 127 steps, 128 kcal,
                  129 distance, 17 battery %; icon 4, mode 2; one glyph set (all glyphs the same size);
                  byte +40 = alignment of x (0 left, 1 centre, 2 right)
  image by value  show 7 weekday (14 images: 7 Chinese, 7 English, Sunday first), 19 battery level
                  (11 images, 0..100 %), 6 AM/PM (2), 9 Bluetooth link (2); icon 1, mode 4
  hand            show 3 hour, 4 minute, 5 second; icon 3, mode 6; raw RGB565, black (0x0000) is see-through;
                  +20 centre x, +22 centre y, +24 width, +26 height, +28 pivot y inside the image
Glyph images are opaque: they carry the colour of the background they sit on.
"""
import hashlib, os, struct, time
from PIL import Image, ImageDraw, ImageFont

W, H = 240, 280
CX, CY = 120, 140
PREVIEW = (160, 187)
HERE = os.path.dirname(os.path.abspath(__file__))
FONTS = r'C:\Windows\Fonts'

HOUR, MINUTE, SECOND, MONTH, DAY = 3, 4, 5, 1, 2
HEART, STEPS, KCAL, DISTANCE, BATT_PCT = 11, 127, 128, 129, 17
WEEKDAY, BATTERY, AMPM, BLUETOOTH = 7, 19, 6, 9
LEFT, CENTER, RIGHT = 0, 1, 2

WEEK_CN = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
WEEK_EN = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT']

# Until 24 Dec the Chinese names were garbled, 6 or 7 characters long. The older layouts were placed by eye around the
# wide cells that gave, so the cells keep that size; designs11 sets this to None for tight cells.
WEEK_ROOM = [n.encode('utf-8').decode('cp1252', 'replace') for n in WEEK_CN]


def week_cell(cn_font, en_font, en_names):
    """Width and height that hold every weekday name (without margin)."""
    boxes = [cn_font.getbbox(n) for n in WEEK_CN + (WEEK_ROOM or [])] + [en_font.getbbox(n) for n in en_names]
    return max(b[2] - b[0] for b in boxes), max(b[3] - b[1] for b in boxes)


def font(name, size):
    return ImageFont.truetype(os.path.join(FONTS, name), size)


# ---------------------------------------------------------------- pixels

def c565(c):
    r, g, b = c[:3]
    return ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3)


def raw(im):
    im = im.convert('RGB')
    out = bytearray()
    for p in im.getdata():
        v = c565(p); out += bytes((v >> 8, v & 0xFF))
    return bytes(out)


def compressed(im):
    """Per-row: [1][n][colour] for runs of 3+, [n][1][colours] for literals (same as UiDial.compressed)."""
    im = im.convert('RGB')
    w, h = im.size
    px = [c565(p) for p in im.getdata()]
    body = bytearray(); rows = []
    for y in range(h):
        rows.append(4 * h + len(body))
        row = px[y * w:(y + 1) * w]
        lit = []

        def flush():
            if lit:
                body.extend((len(lit), 1))
                for c in lit: body.extend((c >> 8, c & 0xFF))
                lit.clear()
        x = 0
        while x < w:
            c = row[x]; run = 1
            while x + run < w and run < 255 and row[x + run] == c: run += 1
            if run >= 3:
                flush(); body.extend((1, run, c >> 8, c & 0xFF)); x += run
            else:
                lit.append(c); x += 1
                if len(lit) == 255: flush()
        flush()
    return b''.join(struct.pack('<I', o) for o in rows) + bytes(body)


# ---------------------------------------------------------------- elements

class Glyphs:
    """A set of same-size opaque images, e.g. digits 0-9 (+ . / - :) or the 14 weekday names."""

    def __init__(self, images):
        self.images = images
        self.size = images[0].size
        assert all(i.size == self.size for i in images)


def text_glyphs(chars, fnt, fg, bg, pad=(1, 0), cell=None, track=0):
    """One glyph per string in chars, all in one cell size, centred, on a solid bg (opaque, like the market faces)."""
    asc, desc = fnt.getmetrics()
    boxes = [fnt.getbbox(c) for c in chars]
    top = min(b[1] for b in boxes); bottom = max(b[3] for b in boxes)
    if cell is None:
        cw = max(b[2] - b[0] for b in boxes) + 2 * pad[0] + track
        ch = bottom - top + 2 * pad[1]
    else:
        cw, ch = cell
    out = []
    for c, b in zip(chars, boxes):
        im = Image.new('RGB', (cw, ch), bg)
        d = ImageDraw.Draw(im)
        x = (cw - (b[2] - b[0])) / 2 - b[0]
        y = (ch - (bottom - top)) / 2 - top
        d.text((x, y), c, font=fnt, fill=fg)
        out.append(im)
    return Glyphs(out)


DIGITS = list('0123456789')
DATA_CHARS = list('0123456789./-:')   # the 14-image number set the market faces use for data fields


class El:
    def __init__(self, show, x, y, glyphs=None, icon=4, mode=2, align=LEFT, hand=None, digits=2):
        self.show, self.x, self.y, self.glyphs = show, x, y, glyphs
        self.icon, self.mode, self.align, self.hand, self.digits = icon, mode, align, hand, digits


def digits(show, x, y, glyphs, align=LEFT):
    return El(show, x, y, glyphs, icon=4, mode=2, align=align)


def by_value(show, x, y, glyphs):
    return El(show, x, y, glyphs, icon=1, mode=4)


def fixed(x, y, im):
    return El(0xFF, x, y, Glyphs([im]), icon=1, mode=1)


class Hand:
    def __init__(self, im, pivot_y):
        self.im, self.pivot_y = im, pivot_y
        self.cx, self.cy = CX, CY   # rotation centre on screen (+20/+22 in the table)


def make_hand(length, tail, width, color, dial, shape='bar', tip=None, hub=0, hub_color=None, ss=4):
    """A hand pointing up, pivot at (w/2, pivot_y). Edges are blended into the dial colour; pure black means
    see-through on the watch, so no pixel of the hand itself may become 0x0000."""
    w = max(width, hub * 2) + 4
    w += w % 2
    h = length + tail + 2
    S = ss
    big = Image.new('RGBA', (w * S, h * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    cx = w * S / 2; py = (length + 1) * S
    if shape == 'bar':
        d.rounded_rectangle((cx - width * S / 2, S, cx + width * S / 2, py + tail * S), radius=width * S / 2, fill=color)
    elif shape == 'sword':
        d.polygon([(cx, S), (cx + width * S / 2, py - length * S * 0.25), (cx + width * S / 3, py + tail * S),
                   (cx - width * S / 3, py + tail * S), (cx - width * S / 2, py - length * S * 0.25)], fill=color)
    elif shape == 'needle':
        d.polygon([(cx, S), (cx + width * S / 2, py + tail * S), (cx - width * S / 2, py + tail * S)], fill=color)
    if tip:
        d.rounded_rectangle((cx - width * S / 2, S, cx + width * S / 2, S + tip[0] * S), radius=width * S / 2, fill=tip[1])
    if hub:
        d.ellipse((cx - hub * S, py - hub * S, cx + hub * S, py + hub * S), fill=hub_color or color)
    small = big.resize((w, h), Image.LANCZOS)
    out = Image.new('RGB', (w, h), (0, 0, 0))
    po = out.load(); ps = small.load()
    for yy in range(h):
        for xx in range(w):
            r, g, b, a = ps[xx, yy]
            if a < 40:
                continue
            k = a / 255
            c = tuple(int(v * k + dv * (1 - k)) for v, dv in zip((r, g, b), dial))
            if c565(c) == 0:
                c = (8, 8, 8)
            po[xx, yy] = c
    return Hand(out, length + 1)


def hand(show, h, cx=CX, cy=CY):
    h.cx, h.cy = cx, cy
    return El(show, 0, 0, Glyphs([h.im]), icon=3, mode=6, hand=h)


# ---------------------------------------------------------------- render (for previews and checks)

SAMPLE = dict(hour=10, minute=8, second=36, month=12, day=21, weekday=1, heart=72, steps=8436, kcal=326,
              distance=5, batt=80, bt=1, ampm=0)


def value_of(show, s):
    return {HOUR: s['hour'], MINUTE: s['minute'], SECOND: s['second'], MONTH: s['month'], DAY: s['day'],
            HEART: s['heart'], STEPS: s['steps'], KCAL: s['kcal'], DISTANCE: s['distance'], BATT_PCT: s['batt']}.get(show)


def render(bg, elements, s=SAMPLE, english=True):
    im = bg.copy().convert('RGB')
    for e in elements:
        g = e.glyphs
        if e.mode == 1:
            im.paste(g.images[0], (e.x, e.y))
        elif e.mode == 2:
            v = value_of(e.show, s)
            txt = f'{v:02d}' if e.show in (HOUR, MINUTE, SECOND, MONTH, DAY) else str(v)
            gw = g.size[0]; tw = gw * len(txt)
            x0 = e.x if e.align == LEFT else e.x - tw // 2 if e.align == CENTER else e.x - tw
            for k, ch in enumerate(txt):
                im.paste(g.images[int(ch)], (x0 + k * gw, e.y))
        elif e.mode == 4:
            if e.show == WEEKDAY:
                i = s['weekday'] + (7 if english else 0)
            elif e.show == BATTERY:
                i = min(10, s['batt'] // 10)
            elif e.show == BLUETOOTH:
                i = s['bt']
            else:
                i = s['ampm']
            im.paste(g.images[i], (e.x, e.y))
        elif e.mode == 6:
            ang = {HOUR: (s['hour'] % 12 + s['minute'] / 60) * 30, MINUTE: (s['minute'] + s['second'] / 60) * 6,
                   SECOND: s['second'] * 6}[e.show]
            h = e.hand
            hw, hh = h.im.size
            canvas = Image.new('RGB', (W * 2, H * 2), (0, 0, 0))
            canvas.paste(h.im, (W - hw // 2, H - h.pivot_y))
            rot = canvas.rotate(-ang, center=(W, H), resample=Image.NEAREST)
            rot = rot.crop((W - h.cx, H - h.cy, W - h.cx + W, H - h.cy + H))
            mask = rot.convert('L').point(lambda v: 255 if v > 0 else 0)
            im.paste(rot, (0, 0), mask)
    return im


def check_opaque(bg, elements, tol=24):
    """Warn when a glyph's own background differs from the face background under it (it would show as a box)."""
    warn = []
    for e in elements:
        if e.mode not in (2, 4) or not e.glyphs:
            continue
        gw, gh = e.glyphs.size
        g0 = e.glyphs.images[0]
        border = [g0.getpixel((x, y)) for x in range(gw) for y in (0, gh - 1)] + \
                 [g0.getpixel((x, y)) for y in range(gh) for x in (0, gw - 1)]
        cell_bg = max(set(border), key=border.count)
        n = 5 if e.mode == 2 and e.show in (STEPS, KCAL, DISTANCE) else 3 if e.show == HEART else 2 if e.mode == 2 else 1
        tw = gw * n
        x0 = e.x if e.align == LEFT else e.x - tw // 2 if e.align == CENTER else e.x - tw
        for x in range(max(0, x0), min(W, x0 + tw)):
            for y in (e.y, e.y + gh - 1):
                if 0 <= y < H:
                    p = bg.getpixel((x, y))
                    if max(abs(a - b) for a, b in zip(p[:3], cell_bg[:3])) > tol:
                        warn.append((e.show, x, y, p, cell_bg)); break
            else:
                continue
            break
    return warn


# ---------------------------------------------------------------- file

def build(bg, elements, path, when=None, pack_bg=False):
    when = int(when or time.time())
    assert len(elements) <= 15, 'at most 15 elements besides the background'
    # All market faces store the hands as hour, minute, second. With the seconds first the watch left out the hour hand.
    order = [e.show for e in elements if e.mode == 6]
    assert order == sorted(order), 'hands must be in the order hour, minute, second'
    bg = bg.convert('RGB')
    assert bg.size == (W, H)
    preview = render(bg, elements).resize(PREVIEW, Image.LANCZOS)

    images = [compressed(preview), compressed(bg) if pack_bg else raw(bg)]
    first = []
    seen = {}
    for e in elements:
        key = id(e.glyphs)
        if key in seen:
            first.append(seen[key]); continue
        seen[key] = len(images); first.append(len(images))
        for im in e.glyphs.images:
            images.append(raw(im) if e.mode == 6 else compressed(im))

    n = len(images)
    hs = 64 + 4 * n
    data = sum(len(i) for i in images)
    head = bytearray(hs)
    head[0:8] = b'UI_v2.1\0'
    struct.pack_into('<I', head, 12, n)
    struct.pack_into('<III', head, 52, hs, data, when)
    at = hs
    for i, img in enumerate(images):
        struct.pack_into('<I', head, 64 + 4 * i, at); at += len(img)
    footer = b'UI_v2.1\0' + struct.pack('<II', 0, when)
    ui = bytes(head) + b''.join(images) + footer
    # Like the market faces: FF after the footer so the file is a multiple of 4 bytes. The watch writes flash
    # in words and rejects the last DFU buffer otherwise (status 07 on opcode 0A, seen 21 Dec).
    ui += b'\xff' * ((-(2560 + len(ui))) % 4)

    t = bytearray(1024)
    struct.pack_into('<I', t, 0, when)
    struct.pack_into('<HH', t, 8, *PREVIEW)

    def entry(i, x, y, w, h, idx, icon, comp, show, mode, align=0, hd=None):
        o = 12 + 48 * i
        struct.pack_into('<HH', t, o, x, y)
        struct.pack_into('<HHIH', t, o + 8, w, h, idx, icon)
        t[o + 18] = 1
        t[o + 19] = comp
        if hd is not None:
            struct.pack_into('<HHHHH', t, o + 20, hd.cx, hd.cy, w, h, hd.pivot_y)
        t[o + 40] = align
        t[780 + 2 * i] = show
        t[781 + 2 * i] = mode

    entry(0, 0, 0, W, H, 1, 0, 1 if pack_bg else 0, 0xFF, 1)
    for i, e in enumerate(elements):
        gw, gh = e.glyphs.size
        entry(i + 1, e.x, e.y, gw, gh, first[i], e.icon, 0 if e.mode == 6 else 1, e.show, e.mode, e.align,
              e.hand if e.mode == 6 else None)
    struct.pack_into('<H', t, 846, (~sum(t[:10])) & 0xFFFF)

    tpl = open(os.path.join(HERE, 'template_header.bin'), 'rb').read()
    assert len(tpl) == 1536
    out = bytearray(tpl) + t + ui
    total = len(out)
    struct.pack_into('<I', out, 50, total - 512)    # MP item 0x04 data length
    struct.pack_into('<I', out, 66, total - 512)    # MP item 0x14 image size
    struct.pack_into('<I', out, 520, total - 1536)  # control header payload length
    out[884:916] = hashlib.sha256(bytes(out[524:884] + out[1172:])).digest()
    open(path, 'wb').write(out)
    return preview, total
