"""Print the bytecode of methods (instruction text only) from a dexdump text.
usage: showmethod.py <dump.txt> <Class.method:(sig) prefix> [...]  (dotted names, as in dexdump headers)"""
import re, sys
path, wanted = sys.argv[1], sys.argv[2:]
on = False
with open(path, encoding='utf-8', errors='replace') as f:
    for line in f:
        m = re.search(r'\|\[[0-9a-f]+\] (\S+)', line)
        if m:
            on = any(m.group(1).startswith(w) for w in wanted)
            if on:
                print('\n=== ' + m.group(1))
            continue
        if on:
            if '|' in line:
                t = line.split('|', 1)[1].rstrip()
                t = re.sub(r' // (method|type|field|string)@[0-9a-f]+', '', t)
                print('  ' + t)
            elif line.strip().startswith(('catches', 'positions', 'locals')):
                on = False
