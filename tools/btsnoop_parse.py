"""Decode the BLE (ATT) traffic in an Android Bluetooth HCI snoop log.

Usage:
    python -I tools/btsnoop_parse.py <bugreport.zip | btsnoop_hci.log> [--out traffic.txt]

Prints every write to the watch and every notification from it, with the characteristic
UUID (when the log contains service discovery) and the bytes in hex.
"""
import struct
import sys
import uuid
import zipfile
from pathlib import Path

BASE_SUFFIX = "-0000-1000-8000-00805f9b34fb"
OPS = {
    0x0A: "READ_REQ", 0x0B: "READ_RSP", 0x12: "WRITE_REQ", 0x52: "WRITE_CMD",
    0x1B: "NOTIFY", 0x1D: "INDICATE", 0x16: "PREP_WRITE",
}


def load(path: Path) -> bytes:
    if path.suffix.lower() == ".zip":
        with zipfile.ZipFile(path) as z:
            names = [n for n in z.namelist() if "btsnoop_hci.log" in n and not n.endswith(".last")]
            if not names:
                names = [n for n in z.namelist() if "btsnoop" in n.lower()]
            if not names:
                sys.exit("No btsnoop log inside the bugreport. Was the HCI snoop log turned on before using OnWear Pro?")
            print(f"# using {names[0]} from zip")
            return z.read(names[0])
    return path.read_bytes()


def fmt_uuid(b: bytes) -> str:
    if len(b) == 2:
        return f"0x{struct.unpack('<H', b)[0]:04X}"
    s = str(uuid.UUID(bytes=bytes(reversed(b))))
    return f"0x{s[4:8].upper()}" if s.endswith(BASE_SUFFIX) and s.startswith("0000") else s


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    data = load(Path(sys.argv[1]))
    out_path = sys.argv[sys.argv.index("--out") + 1] if "--out" in sys.argv else None
    if data[:8] != b"btsnoop\x00":
        sys.exit("Not a btsnoop file (this Android version may store it compressed inside the bugreport text).")

    handle_uuid: dict[int, str] = {}
    pending: dict[int, bytearray] = {}
    lines: list[str] = []
    pos = 16
    t0 = None
    while pos + 24 <= len(data):
        orig_len, incl_len, flags, _drops, ts = struct.unpack(">IIIIq", data[pos:pos + 24])
        pkt = data[pos + 24:pos + 24 + incl_len]
        pos += 24 + incl_len
        if not pkt or pkt[0] != 0x02 or len(pkt) < 5:  # H4 ACL only
            continue
        received = bool(flags & 1)
        hdr, acl_len = struct.unpack("<HH", pkt[1:5])
        conn, pb = hdr & 0x0FFF, (hdr >> 12) & 0x3
        payload = pkt[5:5 + acl_len]
        if pb == 0x1:  # continuation fragment
            if conn not in pending:
                continue
            pending[conn] += payload
        else:
            pending[conn] = bytearray(payload)
        buf = pending[conn]
        if len(buf) < 4:
            continue
        l2_len, cid = struct.unpack("<HH", buf[:4])
        if len(buf) < 4 + l2_len:
            continue  # wait for more fragments
        del pending[conn]
        if cid != 0x0004:  # ATT only
            continue
        att = bytes(buf[4:4 + l2_len])
        op = att[0]

        # Learn characteristic handles from discovery (Read By Type response).
        if op == 0x09 and len(att) > 2:
            each = att[1]
            for i in range(2, len(att) - each + 1, each):
                rec = att[i:i + each]
                if each in (7, 21):  # handle, props, value handle, uuid16/128
                    handle_uuid[struct.unpack("<H", rec[3:5])[0]] = fmt_uuid(rec[5:])
            continue

        if op not in OPS or len(att) < 3:
            continue
        if op == 0x0B:
            handle, value = None, att[1:]
        else:
            handle = struct.unpack("<H", att[1:3])[0]
            value = att[3:] if op != 0x16 else att[5:]
        if t0 is None:
            t0 = ts
        who = "watch→phone" if received else "phone→watch"
        name = handle_uuid.get(handle, f"handle 0x{handle:04X}") if handle is not None else "-"
        lines.append(f"{(ts - t0) / 1e6:9.3f}s  {who}  {OPS[op]:<10} {name:<40} {value.hex(' ').upper()}")

    text = "\n".join(lines)
    if out_path:
        Path(out_path).write_text(text, encoding="utf-8")
        print(f"# wrote {len(lines)} packets to {out_path}")
    else:
        print(text)
    print("# handle map:", {f"0x{h:04X}": u for h, u in sorted(handle_uuid.items())})


if __name__ == "__main__":
    main()
