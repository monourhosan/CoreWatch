import sys, time, struct
def frame(cmd, begin=None, end=None):
    f = bytearray(20)
    f[0:6] = b'\xff\xffBG\x01\x00'
    f[6], f[7] = cmd >> 8, cmd & 0xff
    if begin is not None:
        f[10:18] = struct.pack('>II', begin, end)
    s = sum(f)
    f[18], f[19] = (~(s >> 8)) & 0xff, (~s) & 0xff
    return f.hex()
cmd = int(sys.argv[1], 16)
if len(sys.argv) > 2:
    now = int(time.time())
    print(frame(cmd, now - int(sys.argv[2]) * 3600, now))
else:
    print(frame(cmd))
