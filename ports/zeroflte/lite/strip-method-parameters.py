#!/usr/bin/env python3
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
"""Copies .jar/.aar files without the MethodParameters attribute of their classes (build.sh runs this).

The Spine libraries were compiled with a newer Java that lists some parameters without a name. Android 13's D8 (3.3.20)
crashes on those with a NullPointerException. The attribute is only information for reflection, so nothing is lost.

usage: strip-method-parameters.py <to folder> <file>...
"""
import io
import os
import struct
import sys
import zipfile

# constant pool: bytes after the tag (1 = Utf8 has its own length; 5 and 6 = Long and Double take two places)
SIZES = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


def u2(b, p):
    return struct.unpack_from('>H', b, p)[0]


def u4(b, p):
    return struct.unpack_from('>I', b, p)[0]


def strip_class(b):
    if u4(b, 0) != 0xCAFEBABE:
        raise ValueError('not a class file')
    names, p, i, count = {}, 10, 1, u2(b, 8)
    while i < count:
        tag = b[p]
        if tag == 1:
            n = u2(b, p + 1)
            names[i] = b[p + 3:p + 3 + n]
            p += 3 + n
        else:
            p += 1 + SIZES[tag]
        i += 2 if tag in (5, 6) else 1
    p += 6                                # access flags, this class, superclass
    p += 2 + 2 * u2(b, p)                 # interfaces
    out, start = bytearray(), 0
    for members in ('fields', 'methods'):
        n = u2(b, p)
        p += 2
        for _ in range(n):
            p += 6                        # access flags, name, type
            at, attributes, kept = p, u2(b, p), 0
            p += 2
            pieces = bytearray()
            for _ in range(attributes):
                end = p + 6 + u4(b, p + 2)
                if members == 'fields' or names[u2(b, p)] != b'MethodParameters':
                    pieces += b[p:end]
                    kept += 1
                p = end
            out += b[start:at] + struct.pack('>H', kept) + pieces
            start = p
    return bytes(out + b[start:])


def strip_zip(data):
    to = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(data)) as src, zipfile.ZipFile(to, 'w', zipfile.ZIP_DEFLATED) as dst:
        for name in src.namelist():
            if name.endswith('/'):
                continue
            content = src.read(name)
            if name.endswith('.class'):
                content = strip_class(content)
            elif name.endswith('.jar'):   # classes.jar in an .aar
                content = strip_zip(content)
            # one fixed date: the same input gives the same file, so it isn't built again
            info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            dst.writestr(info, content)
    return to.getvalue()


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    for path in sys.argv[2:]:
        with open(path, 'rb') as f:
            data = strip_zip(f.read())
        with open(os.path.join(sys.argv[1], os.path.basename(path)), 'wb') as f:
            f.write(data)


if __name__ == '__main__':
    main()
