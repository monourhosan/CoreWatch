"""Dump the element table of UI_v2.1 face files: python -I elements.py <file.bin>..."""
import struct, sys, os

UI = 2560
for p in sys.argv[1:]:
    d = open(p, 'rb').read()
    t = d[1536:2560]
    n = struct.unpack_from('<I', d, UI + 12)[0]
    offs = [struct.unpack_from('<I', d, UI + 64 + 4 * i)[0] for i in range(n)]
    print(f'== {os.path.basename(p)}  images={n}  preview={struct.unpack_from("<HH", t, 8)}')
    for i in range(16):
        o = 12 + 48 * i
        e = t[o:o + 48]
        show, cnt = t[780 + 2 * i], t[781 + 2 * i]
        if not any(e[:18]) and show == 0 and cnt == 0:
            continue
        x, y, a4, a6, w, h, idx, icon = struct.unpack_from('<HHHHHHIH', e, 0)
        rest = e[18:48].hex()
        print(f' {i:2d} show={show:3d} cnt={cnt:2d} icon={icon:3d} x={x:3d} y={y:3d} w={w:3d} h={h:3d} idx={idx:3d} a4={a4} a6={a6} rest={rest}')
    print('   table[812:846]', t[812:846].hex(), ' t[848:]', t[848:880].hex())
