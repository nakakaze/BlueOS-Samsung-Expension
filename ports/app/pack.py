"""Adds the dex files to aapt2's apk and aligns stored entries to 4 bytes (what zipalign does). pack.py in.apk dexdir out.apk"""
import pathlib
import sys
import zipfile

src, dex, out = sys.argv[1:]
with zipfile.ZipFile(src) as zi, zipfile.ZipFile(out, "w") as zo:
    entries = [(i.filename, zi.read(i), i.compress_type) for i in zi.infolist()]
    entries += [(p.name, p.read_bytes(), zipfile.ZIP_DEFLATED) for p in sorted(pathlib.Path(dex).glob("*.dex"))]
    for name, data, how in entries:
        info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
        info.compress_type = how
        if how == zipfile.ZIP_STORED:
            at = zo.fp.tell() + 30 + len(name.encode())
            info.extra = b"\0" * (-at % 4)
        zo.writestr(info, data)
