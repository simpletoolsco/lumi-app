"""Zip the engine (JS + node_modules + CA certificates) into the app's assets. Patches Baileys first (patch_baileys.py)."""
import os, subprocess, sys, zipfile
root = sys.argv[1]; out = sys.argv[2]
subprocess.run([sys.executable, '-I', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'patch_baileys.py'), root], check=True)
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for base, dirs, files in os.walk(root):
        dirs.sort()
        for f in sorted(files):
            p = os.path.join(base, f)
            z.write(p, os.path.relpath(p, root).replace(os.sep, '/'))
print(out, os.path.getsize(out))
