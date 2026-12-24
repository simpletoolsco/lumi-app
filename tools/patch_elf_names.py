"""Rename Termux's versioned shared libraries (libz.so.1 ...) to lib*.so names that Android packages
and extracts, and patch NEEDED / SONAME / verneed strings inside every ELF file to match.
New names are never longer than the old ones, so strings are rewritten in place."""
import struct, sys, os, shutil
RENAME = {
    'libz.so.1': 'libz1.so', 'libcrypto.so.4': 'libcrypto4.so', 'libssl.so.4': 'libssl4.so',
    'libicui18n.so.79': 'libicui18n79.so', 'libicuuc.so.79': 'libicuuc79.so', 'libicudata.so.79': 'libicudata79.so',
}
def patch(path):
    d = bytearray(open(path, 'rb').read())
    assert d[:4] == b'\x7fELF' and d[4] == 2, path
    shoff, = struct.unpack_from('<Q', d, 0x28); shentsize, shnum, _ = struct.unpack_from('<HHH', d, 0x3A)
    secs = [struct.unpack_from('<IIQQQQIIQQ', d, shoff + i * shentsize) for i in range(shnum)]
    dyn = next(s for s in secs if s[1] == 6)          # SHT_DYNAMIC
    strtab = secs[dyn[6]]; base = strtab[4]
    offs = set()
    for i in range(0, dyn[5], 16):
        tag, val = struct.unpack_from('<qQ', d, dyn[4] + i)
        if tag in (1, 14): offs.add(val)              # DT_NEEDED, DT_SONAME
    for s in secs:                                      # SHT_GNU_verneed: vn_file names
        if s[1] == 0x6ffffffe:
            o = s[4]
            while True:
                _, cnt, file_, aux, nxt = struct.unpack_from('<HHIII', d, o)
                offs.add(file_)
                if not nxt: break
                o += nxt
    changed = []
    for off in offs:
        a = base + off; e = d.index(b'\0', a); name = d[a:e].decode()
        if name in RENAME:
            new = RENAME[name].encode(); assert len(new) <= e - a
            d[a:e] = new + b'\0' * (e - a - len(new)); changed.append(f'{name}->{RENAME[name]}')
    open(path, 'wb').write(d); return changed
src, dst = sys.argv[1], sys.argv[2]
for f in os.listdir(src):
    if f == 'cacert.pem': continue
    out = 'libnode.so' if f == 'node' else RENAME.get(f, f)
    shutil.copy(os.path.join(src, f), os.path.join(dst, out))
    print(out, patch(os.path.join(dst, out)))
