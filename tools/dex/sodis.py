"""dis.py lib.so [symbol-substring...] : list dynamic symbols, disassemble matching functions (arm64)"""
import sys
from elftools.elf.elffile import ELFFile
from capstone import Cs, CS_ARCH_ARM64, CS_MODE_ARM
path, pats = sys.argv[1], sys.argv[2:]
f = open(path, 'rb'); elf = ELFFile(f); data = open(path, 'rb').read()
syms = []
for secname in ('.dynsym', '.symtab'):
    s = elf.get_section_by_name(secname)
    if s:
        for sym in s.iter_symbols():
            if sym['st_value'] and sym['st_info']['type'] == 'STT_FUNC':
                syms.append((sym['st_value'], sym['st_size'], sym.name))
syms = sorted(set(syms))
def off(va):
    for seg in elf.iter_segments():
        if seg['p_type'] == 'PT_LOAD' and seg['p_vaddr'] <= va < seg['p_vaddr'] + seg['p_filesz']:
            return va - seg['p_vaddr'] + seg['p_offset']
if not pats:
    for v, sz, n in syms: print(hex(v), sz, n)
    sys.exit()
md = Cs(CS_ARCH_ARM64, CS_MODE_ARM)
for v, sz, n in syms:
    if any(p in n for p in pats):
        print('\n====', n, hex(v), sz)
        o = off(v)
        for ins in md.disasm(data[o:o + sz], v):
            print('  %x: %s %s' % (ins.address, ins.mnemonic, ins.op_str))
