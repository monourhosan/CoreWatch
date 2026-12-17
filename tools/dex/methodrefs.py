"""For every method of a class in a dexdump text, list referenced fields/methods matching a pattern.
usage: methodrefs.py <dump.txt> <class descriptor> <regex>"""
import re, sys
path, cls, pat = sys.argv[1], sys.argv[2], re.compile(sys.argv[3])
inside = False
meth = None
refs = {}
order = []
with open(path, encoding='utf-8', errors='replace') as f:
    for line in f:
        s = line.strip()
        if s.startswith('Class descriptor'):
            inside = s.split("'")[1] == cls
            continue
        if not inside:
            continue
        m = re.search(r'\[[0-9a-f]+\] ([\w.$]+)\.([\w$<>]+):(\(.*)', s)
        if m:
            meth = m.group(2) + m.group(3)
            order.append(meth)
            refs[meth] = []
            continue
        if meth and '|' in s:
            for r in pat.findall(s):
                if r not in refs[meth]:
                    refs[meth].append(r)
for k in order:
    if refs[k]:
        print(k, '->', ', '.join(refs[k]))
