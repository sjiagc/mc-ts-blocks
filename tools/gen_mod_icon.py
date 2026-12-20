"""Builds the mod-list icon: the switch block's front face, with ts-common's "TS" icon as a smaller badge in the
top-right corner, the same way Floating Base builds its icon.

The two 16x16 textures go on a 48x48 canvas: the front face scaled up 3 times fills it, and the TS icon sits at its own
size in the top-right corner, a third of the face's size. The result is scaled up ICON_SCALE times so it stays sharp
(iconBlur=false in neoforge.mods.toml).

Run from the project root:  python tools/gen_mod_icon.py
Reads   src/main/resources/assets/ts/textures/block/switch_block_front.png
        ../mc-ts-common/src/main/resources/assets/ts/textures/item/ts.png (ts-common, next to this project)
Writes  src/main/resources/ts_blocks.png
"""
import os
import struct
import zlib

FACE_SCALE = 3
ICON_SCALE = 5

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FACE = os.path.join(ROOT, "src/main/resources/assets/ts/textures/block/switch_block_front.png")
TS_ICON = os.path.join(os.path.dirname(ROOT), "mc-ts-common/src/main/resources/assets/ts/textures/item/ts.png")
OUT = os.path.join(ROOT, "src/main/resources/ts_blocks.png")


def read_png(path):
    """Reads an 8-bit RGBA, non-interlaced PNG into rows of (r, g, b, a) tuples."""
    with open(path, "rb") as f:
        data = f.read()
    assert data[:8] == b"\x89PNG\r\n\x1a\n", path
    pos, idat = 8, b""
    width = height = 0
    while pos < len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        kind, body = data[pos + 4:pos + 8], data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if kind == b"IHDR":
            width, height, depth, colour, _, _, interlace = struct.unpack(">IIBBBBB", body)
            assert depth == 8 and colour == 6 and interlace == 0, f"{path}: expected 8-bit RGBA"
        elif kind == b"IDAT":
            idat += body
    raw = zlib.decompress(idat)
    stride, bpp = width * 4, 4
    rows, prev, i = [], bytearray(stride), 0
    for _ in range(height):
        kind, line = raw[i], bytearray(raw[i + 1:i + 1 + stride])
        i += 1 + stride
        for x in range(stride):
            a = line[x - bpp] if x >= bpp else 0
            b = prev[x]
            c = prev[x - bpp] if x >= bpp else 0
            if kind == 1:
                line[x] = (line[x] + a) & 255
            elif kind == 2:
                line[x] = (line[x] + b) & 255
            elif kind == 3:
                line[x] = (line[x] + (a + b) // 2) & 255
            elif kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append([tuple(line[x:x + 4]) for x in range(0, stride, 4)])
        prev = line
    return rows


def write_png(path, rows):
    h, w = len(rows), len(rows[0])
    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in rows)

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


def scale(rows, factor):
    return [[px for px in row for _ in range(factor)] for row in rows for _ in range(factor)]


face = read_png(FACE)
badge = read_png(TS_ICON)
canvas = scale(face, FACE_SCALE)
size = len(canvas)
# The badge's empty top row is left off the canvas, so the letters sit right in the corner.
top = next(y for y, row in enumerate(badge) if any(px[3] for px in row))
for y, row in enumerate(badge[top:]):
    for x, px in enumerate(row):
        if px[3]:
            canvas[y][size - len(row) + x] = px

write_png(OUT, scale(canvas, ICON_SCALE))
print(f"wrote {os.path.relpath(OUT, ROOT)} ({size * ICON_SCALE}x{size * ICON_SCALE})")
