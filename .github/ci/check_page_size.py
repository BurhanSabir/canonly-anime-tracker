"""Google Play needs 64-bit native libraries that work with 16 KB memory pages.

Reads every .so file in an app bundle or APK and fails when one is built only for 4 KB pages.
Usage: python3 check_page_size.py app.aab
"""
import struct
import sys
import zipfile

PAGE = 16 * 1024
LOAD = 1
bad = []
count = 0
with zipfile.ZipFile(sys.argv[1]) as package:
    for name in package.namelist():
        if not name.endswith(".so") or not ("/arm64-v8a/" in name or "/x86_64/" in name):
            continue
        data = package.read(name)
        assert data[:4] == b"\x7fELF" and data[4] == 2, f"{name} is not a 64-bit library"
        count += 1
        offset, = struct.unpack_from("<Q", data, 32)
        size, number = struct.unpack_from("<HH", data, 54)
        aligns = []
        for index in range(number):
            start = offset + index * size
            if struct.unpack_from("<I", data, start)[0] == LOAD:
                aligns.append(struct.unpack_from("<Q", data, start + 48)[0])
        ok = min(aligns) >= PAGE
        print("ok  " if ok else "BAD ", name, min(aligns))
        if not ok:
            bad.append(name)
print(f"{count} libraries checked, {len(bad)} not ready for 16 KB pages")
sys.exit(1 if bad else 0)
