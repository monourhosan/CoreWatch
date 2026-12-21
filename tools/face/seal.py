"""Write the Realtek image hash into a UI_v2.1 face file (in place, or to a new file).

The 32 bytes at [884:916] (image header offset 372, where Realtek's DFU SDK reads "sha256" for IC type 9)
are SHA-256 over file[524:884] + file[1172:]: the image header after the 12-byte control header up to the
hash, then everything from header offset 660 (after the hash and the empty, all-FF 256-byte RSA signature
slot) to the end. Verified on all 18 market faces (21 Dec 2026). The watch rejects a face whose hash is
wrong with `10 03 05` at validate.

Usage: python -I seal.py <in.bin> [out.bin]      (prints ok / fixed)
"""
import hashlib, sys


def image_hash(d: bytes) -> bytes:
    return hashlib.sha256(d[524:884] + d[1172:]).digest()


def seal(d: bytes) -> bytes:
    return d[:884] + image_hash(d) + d[916:]


if __name__ == '__main__':
    src = sys.argv[1]
    d = open(src, 'rb').read()
    ok = d[884:916] == image_hash(d)
    open(sys.argv[2] if len(sys.argv) > 2 else src, 'wb').write(seal(d))
    print('ok (hash already right)' if ok else 'fixed (hash rewritten)')
