"""Generate simple launcher PNG icons (pure stdlib, no Pillow)."""
import math
import os
import struct
import zlib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', 'android', 'res'))
SIZES = {'mipmap-mdpi': 48, 'mipmap-hdpi': 72, 'mipmap-xhdpi': 96, 'mipmap-xxhdpi': 144}


def chunk(tag, data):
    return struct.pack('>I', len(data)) + tag + data + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff)


def make_png(size):
    rows = []
    cx = cy = size / 2.0
    r1, r2 = size * 0.30, size * 0.18
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            t = (x + y) / (2.0 * size)
            r = int(11 + 15 * t)
            g = int(18 + 24 * t)
            b = int(32 + 40 * t)
            d = math.hypot(x - cx, y - cy)
            lw = max(1.5, size * 0.035)
            if abs(d - r1) < lw / 2 or abs(d - r2) < lw / 2 * 0.8:
                r, g, b = 255, 255, 255
            # sweep line from center to upper right
            dx, dy = size * 0.24, -size * 0.24
            len2 = dx * dx + dy * dy
            px, py = x - cx, y - cy
            u = max(0.0, min(1.0, (px * dx + py * dy) / len2))
            dd = math.hypot(px - u * dx, py - u * dy)
            if dd < lw / 2 * 0.8:
                r, g, b = 255, 255, 255
            if math.hypot(x - cx, y - cy) < size * 0.075:
                r, g, b = 255, 91, 91
            if math.hypot(x - (cx + dx), y - (cy + dy)) < size * 0.05:
                r, g, b = 246, 185, 76
            row += bytes((r, g, b, 255))
        rows.append(bytes(row))
    raw = b''.join(rows)
    ihdr = struct.pack('>IIBBBBB', size, size, 8, 6, 0, 0, 0)
    return b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b'')


if __name__ == '__main__':
    for folder, size in SIZES.items():
        d = os.path.join(ROOT, folder)
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, 'ic_launcher.png'), 'wb') as f:
            f.write(make_png(size))
        print(folder, size)
