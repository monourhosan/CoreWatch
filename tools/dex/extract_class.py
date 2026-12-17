"""Extract whole classes (by descriptor prefix) from a dexdump -d text into a smaller file.
usage: extract_class.py <dump.txt> <out.txt> <prefix> [<prefix> ...]
Also prints the list of matched classes with line counts."""
import sys
src, out, prefixes = sys.argv[1], sys.argv[2], sys.argv[3:]
buf, keep, cur, counts = [], False, None, {}
with open(src, encoding='utf-8', errors='replace') as f, open(out, 'w', encoding='utf-8') as o:
    for line in f:
        if line.startswith('Class #'):
            keep = False
        s = line.strip()
        if s.startswith('Class descriptor'):
            cur = s.split("'")[1]
            keep = any(cur.startswith(p) for p in prefixes)
            if keep:
                o.write('\n#### ' + cur + '\n')
                counts[cur] = 0
        if keep:
            o.write(line)
            counts[cur] += 1
for k, v in sorted(counts.items()):
    print(v, k)
