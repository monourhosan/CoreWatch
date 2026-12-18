"""dm.py dump.txt method_prefix [method_prefix...] : compact dump of methods (drops log/string-builder noise)"""
import re, sys
src, names = sys.argv[1], sys.argv[2:]
hdr = re.compile(r'\|\[[0-9a-f]+\] (\S+)')
noise = re.compile(r'StringBuilder|ZLogger|String;\.format|filled-new-array|Integer;\.valueOf|Locale|DfuConstants;\.parse|toHexString|DataConverter;\.bytes2Hex|Boolean;\.valueOf|Arrays;\.toString')
cur = None; on = False
with open(src, encoding='utf-8', errors='replace') as f:
    for line in f:
        m = hdr.search(line)
        if m:
            cur = m.group(1)
            on = any(cur.startswith(n) for n in names)
            if on: print('\n=== ' + cur)
            continue
        if on:
            s = line.split('|', 1)[-1].rstrip()
            if not re.match(r'[0-9a-f]{4}: ', s):
                continue
            if re.search(r'move-result|^\S+: nop', s): continue
            if noise.search(s): continue
            s = re.sub(r' // (method|field|type|string)@[0-9a-f]+', '', s)
            s = s.replace('Lcom/realsil/sdk/dfu/', '').replace('Ljava/lang/', '')
            print(s)
