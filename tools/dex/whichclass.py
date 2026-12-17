"""For each line number, print the enclosing class and method from a dexdump -d text file."""
import sys
path = sys.argv[1]
targets = sorted(int(x) for x in sys.argv[2:])
cls = meth = ''
ti = 0
with open(path, encoding='utf-8', errors='replace') as f:
    for i, line in enumerate(f, 1):
        s = line.strip()
        if s.startswith('Class descriptor'):
            cls = s.split("'")[1]
        elif s.startswith('name') and "'" in s:
            meth = s.split("'")[1]
        while ti < len(targets) and i == targets[ti]:
            print(targets[ti], cls, meth)
            ti += 1
        if ti >= len(targets):
            break
