"""usage: strmeth.py dump.txt regex  -> prints method names containing a matching line"""
import re, sys
src, pat = sys.argv[1], re.compile(sys.argv[2])
cur = None; seen = {}
hdr = re.compile(r'\|\[[0-9a-f]+\] (\S+)')
with open(src, encoding='utf-8', errors='replace') as f:
    for line in f:
        m = hdr.search(line)
        if m:
            cur = m.group(1); continue
        if pat.search(line):
            seen.setdefault(cur, []).append(line.split('|', 1)[-1].strip()[:150])
for k, v in seen.items():
    print('==', k)
    for x in v[:4]:
        print('   ', x)
