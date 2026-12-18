import struct, sys, glob, os
from PIL import Image, ImageDraw
d = sys.argv[1]
fs = sorted(glob.glob(d + '/*.bin'))
cells = []
for f in fs:
    b = open(f, 'rb').read()
    ok = b[0:3] == b'\x01\x00\x02' and b[512] == 9 and b[2560:2567] == b'UI_v2.1'
    w, h = struct.unpack_from('<HH', b, 1536 + 8)
    s = 2560 + struct.unpack_from('<I', b, 2560 + 64)[0]
    e = 2560 + struct.unpack_from('<I', b, 2560 + 68)[0]
    px = []
    for y in range(h):
        p = s + struct.unpack_from('<I', b, s + 4 * y)[0]
        end = s + struct.unpack_from('<I', b, s + 4 * (y + 1))[0] if y + 1 < h else e
        row = []
        while p + 1 < end and len(row) < w:
            l, r = b[p], b[p + 1]; p += 2
            pat = [struct.unpack_from('>H', b, p + 2 * k)[0] for k in range(l)]; p += 2 * l
            row += pat * r
        row = (row + [0] * w)[:w]
        px += [(((v >> 11) & 31) * 255 // 31, ((v >> 5) & 63) * 255 // 63, (v & 31) * 255 // 31) for v in row]
    im = Image.new('RGB', (w, h)); im.putdata(px)
    cells.append((os.path.basename(f)[:-4], im, ok))
    print(os.path.basename(f), 'app-valid' if ok else 'INVALID', w, h)
cols = 6
m = Image.new('RGB', (cols * 170, ((len(cells) + cols - 1) // cols) * 215), (50, 50, 50))
dr = ImageDraw.Draw(m)
for i, (n, im, ok) in enumerate(cells):
    x, y = (i % cols) * 170 + 5, (i // cols) * 215 + 5
    m.paste(im.resize((160, 187)), (x, y)); dr.text((x + 60, y + 192), n, fill=(255, 255, 255) if ok else (255, 0, 0))
m.save(d + '/previews.png')
