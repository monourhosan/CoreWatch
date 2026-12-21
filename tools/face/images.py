"""Export every image of a UI_v2.1 face as a contact sheet: python -I images.py <file.bin> <out.png>

Images are found through the element table: each element says where its first image is, how big one glyph
is and whether it is row-compressed (+19). Images not reached by any element are decoded as compressed.
Raw images may be RGB565 (2 bytes/pixel) or carry alpha (3 bytes/pixel); the size decides.
"""
import struct, sys
from PIL import Image, ImageDraw

UI = 2560


def c565(v):
    return (((v >> 11) & 31) * 255 // 31, ((v >> 5) & 63) * 255 // 63, (v & 31) * 255 // 31)


def decode(d, s, e, w, h, comp):
    size = e - s
    if not comp:
        bpp = size // (w * h) if w * h else 0
        px = []
        for i in range(w * h):
            if bpp == 3:  # guess: alpha then RGB565 BE
                a = d[s + 3 * i]; v = struct.unpack_from('>H', d, s + 3 * i + 1)[0]
                r, g, b = c565(v); px.append((r * a // 255, g * a // 255, b * a // 255))
            else:
                px.append(c565(struct.unpack_from('>H', d, s + 2 * i)[0]))
        im = Image.new('RGB', (w, h)); im.putdata(px[:w * h]); return im, bpp
    px = []
    for y in range(h):
        p = s + struct.unpack_from('<I', d, s + 4 * y)[0]
        end = s + struct.unpack_from('<I', d, s + 4 * (y + 1))[0] if y + 1 < h else e
        row = []
        while p + 1 < end and len(row) < w:
            l, r = d[p], d[p + 1]; p += 2
            pat = [struct.unpack_from('>H', d, p + 2 * k)[0] for k in range(l)]; p += 2 * l
            row += pat * r
        px += [c565(v) for v in (row + [0] * w)[:w]]
    im = Image.new('RGB', (w, h)); im.putdata(px); return im, 'c'


if __name__ == '__main__':
    d = open(sys.argv[1], 'rb').read()
    t = d[1536:2560]
    n = struct.unpack_from('<I', d, UI + 12)[0]
    offs = [UI + struct.unpack_from('<I', d, UI + 64 + 4 * i)[0] for i in range(n)] + [len(d) - 18]
    starts = {0: struct.unpack_from('<HH', t, 8) + (1,)}
    for i in range(16):
        o = 12 + 48 * i
        w, h, idx = struct.unpack_from('<HHI', t, o + 8)
        if w and idx not in starts:
            starts[idx] = (w, h, t[o + 19])
    info = {}
    keys = sorted(starts) + [n]
    for a, b in zip(keys, keys[1:]):
        for k in range(a, b):
            info[k] = starts[a]
    cells = []
    for k in range(n):
        w, h, comp = info.get(k, (0, 0, 1))
        try:
            im, kind = decode(d, offs[k], offs[k + 1], w, h, comp)
        except Exception as ex:
            im, kind = Image.new('RGB', (20, 20), (255, 0, 0)), 'err'
        cells.append((k, im, kind, offs[k + 1] - offs[k]))
    cw = max(min(c[1].width, 240) for c in cells) + 10
    ch = max(min(c[1].height, 280) for c in cells) + 24
    cols = 8
    sheet = Image.new('RGB', (cols * cw, ((len(cells) + cols - 1) // cols) * ch), (60, 60, 60))
    dr = ImageDraw.Draw(sheet)
    for j, (k, im, kind, sz) in enumerate(cells):
        x, y = (j % cols) * cw + 5, (j // cols) * ch + 5
        sheet.paste(im, (x, y)); dr.text((x, y + min(im.height, 280) + 2), f'{k} {kind} {sz}', fill=(255, 255, 0))
    sheet.save(sys.argv[2])
    print(n, 'images')
