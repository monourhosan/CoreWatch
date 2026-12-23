"""check_ui.py face.bin out.png [HH MM weekday(0=Sun) day month]
Checks a UI_v2.1 DFU face file the way the watch would read it and renders it at a given time."""
import hashlib, struct, sys, zlib

f = sys.argv[1]; outp = sys.argv[2]
hh, mm, wd, dd, mo = (int(x) for x in (sys.argv[3:8] if len(sys.argv) >= 8 else (10, 8, 4, 18, 12)))
b = open(f, 'rb').read(); L = len(b)
errs = []
def ok(c, m):
    if not c: errs.append(m)

# MP header items
p = 0; items = {}
while p < 512:
    i, n = struct.unpack_from('<HB', b, p)
    if i == 0: break
    items[i] = b[p + 3:p + 3 + n]; p += 3 + n
ok(items.get(1) == b'\x03\x09', 'bin id')
ok(struct.unpack('<I', items[4])[0] == L - 512, 'mp data length %d vs %d' % (struct.unpack('<I', items[4])[0], L - 512))
ok(struct.unpack('<I', items[0x14])[0] == L - 512, 'mp image size')
ok(items.get(0x12) == b'\xfe\xff', 'image id')
ok(b[p:512].count(0) == 512 - p, 'MP tail not zero')
# image header
ok(b[512:520] == bytes.fromhex('09007019feff0000'), 'ctrl header')
ok(struct.unpack_from('<I', b, 520)[0] == L - 1536, 'payload len')
ok(b[524:540].hex() == '1d6a69f12f38ea1182a767370a3ca32e', 'uuid')
ok(b[608:612] == b'\0\0\0\x08', 'version')
# table
T = 1536
s10 = sum(b[T:T + 10]); ok(struct.unpack_from('<H', b, T + 846)[0] == (~s10) & 0xFFFF, 'table checksum')
pw, ph = struct.unpack_from('<HH', b, T + 8)
# UI block
U = 2560
ok(b[U:U + 8] == b'UI_v2.1\0', 'UI magic')
n = struct.unpack_from('<I', b, U + 12)[0]
hs, ds = struct.unpack_from('<II', b, U + 52)
ok(hs == 64 + 4 * n, 'header size')
offs = list(struct.unpack_from('<%dI' % n, b, U + 64))
ok(offs[0] == hs, 'first offset')
E = U + hs + ds  # end of the images: a 16-byte footer follows, then FF up to a multiple of 4 bytes
ok(b[E:E + 8] == b'UI_v2.1\0' and set(b[E + 16:]) <= {0xFF} and L - E - 16 < 4, 'footer')
ok(L % 4 == 0, 'size is not a multiple of 4')
ok(b[884:916] == hashlib.sha256(b[524:884] + b[1172:]).digest(), 'image hash')
ends = offs[1:] + [E - U]
imgs = [b[U + offs[k]:U + ends[k]] for k in range(n)]

def decode(data, w, h, raw):
    if raw:
        ok(len(data) == w * h * 2, 'raw size'); return [struct.unpack_from('>H', data, 2 * i)[0] for i in range(w * h)]
    rows = struct.unpack_from('<%dI' % h, data, 0); out = []
    for r in range(h):
        q = rows[r]; e = rows[r + 1] if r + 1 < h else len(data); row = []
        while q < e:
            a, m = data[q], data[q + 1]; q += 2
            ok(a > 0 and m > 0, 'zero op'); pat = [struct.unpack_from('>H', data, q + 2 * k)[0] for k in range(a)]; q += 2 * a; row += pat * m
        ok(len(row) == w, 'row width %d != %d (image h %d row %d)' % (len(row), w, h, r)); out += (row + [0] * w)[:w]
    return out

ok(len(decode(imgs[0], pw, ph, False)) == pw * ph, 'preview')
els = []
for i in range(16):
    o = T + 12 + 48 * i
    x, y = struct.unpack_from('<HH', b, o); w, h = struct.unpack_from('<HH', b, o + 8)
    idx = struct.unpack_from('<I', b, o + 12)[0]; icon = struct.unpack_from('<H', b, o + 16)[0]
    sp, em = b[T + 780 + 2 * i], b[T + 781 + 2 * i]
    if w and h:
        els.append((sp, em, x, y, w, h, idx, icon, b[o + 19], b[o + 40]))
print('elements:', [(hex(e[0]), e[1], 'xy', e[2], e[3], 'wh', e[4], e[5], 'idx', e[6], 'icon', e[7], 'comp', e[8]) for e in els])
canvas = [0] * (240 * 280)
def blit(px, x, y, w, h):
    ok(x + w <= 240 and y + h <= 280, 'element off screen at %d,%d %dx%d' % (x, y, w, h))
    for r in range(h):
        for c in range(w):
            if 0 <= x + c < 240 and 0 <= y + r < 280: canvas[(y + r) * 240 + x + c] = px[r * w + c]
DATA = {11: '72', 127: '88888', 128: '888', 129: '8', 17: '100'}  # widest usual values
for (sp, em, x, y, w, h, idx, icon, comp, al) in els:
    if em == 6:  # hand: one raw picture, checked but not drawn
        decode(imgs[idx], w, h, True); continue
    if sp in DATA and em == 2:
        for k in range(14): decode(imgs[idx + k], w, h, False)
        s = DATA[sp]; x -= (0, w * len(s) // 2, w * len(s))[al]
        for j, ch in enumerate(s): blit(decode(imgs[idx + int(ch)], w, h, False), x + j * w, y, w, h)
        continue
    if sp == 0xFF:  # background, or a fixed image (em 1)
        blit(decode(imgs[idx], w, h, not comp), x, y, w, h); continue
    if sp not in (1, 2, 3, 4, 5, 7):  # by-value images (AM/PM, Bluetooth, battery): all checked, last one drawn
        for k in range({19: 11}.get(sp, 2)): px = decode(imgs[idx + k], w, h, False)
        blit(px, x, y, w, h); continue
    if sp == 7:
        for k in range(14): decode(imgs[idx + k], w, h, False)
        blit(decode(imgs[idx + 7 + wd], w, h, False), x, y, w, h); continue
    for k in range(10): decode(imgs[idx + k], w, h, False)
    v = {3: hh, 4: mm, 5: 36, 2: dd, 1: mo}[sp]; x -= (0, w, 2 * w)[al]
    for j, dgt in enumerate((v // 10, v % 10)):
        blit(decode(imgs[idx + dgt], w, h, False), x + j * w, y, w, h)
def png(path, w, h, px):
    rgb = lambda v: (((v >> 11) & 31) * 255 // 31, ((v >> 5) & 63) * 255 // 63, (v & 31) * 255 // 31)
    raw = b''.join(b'\0' + bytes(c for v in px[r * w:(r + 1) * w] for c in rgb(v)) for r in range(h))
    ch = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d) & 0xffffffff)
    open(path, 'wb').write(b'\x89PNG\r\n\x1a\n' + ch(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + ch(b'IDAT', zlib.compress(raw)) + ch(b'IEND', b''))
png(outp, 240, 280, canvas)
print('size', L, 'images', n, 'errors:', errs if errs else 'none')
