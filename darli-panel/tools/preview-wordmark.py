#!/usr/bin/env python3
"""Rasterises the generated Darli wordmark straight out of scripts/brand-wordmark.mjs.

Purpose: proof that the vectorised letterforms actually read "DARLI". The sandbox has no SVG
rasteriser, so this parses the same path data the app ships — translate/scale transforms, M/L/Q/Z
commands — flattens the quadratics and fills each glyph with the even-odd rule.

    /tmp/pv/bin/python tools/preview-wordmark.py
"""
import pathlib
import re
import sys

from PIL import Image, ImageChops, ImageDraw

SRC = pathlib.Path(__file__).resolve().parent.parent / "scripts" / "brand-wordmark.mjs"
W, H = 1500, 420
OUT = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).resolve().parent / "wordmark-preview.png"

CMD = re.compile(r"([MLQZC])([^MLQZC]*)")
NUM = re.compile(r"-?\d*\.?\d+")


def parse(d: str):
    """One path -> list of contours in glyph space (y up, font units)."""
    contours, cur = [], []
    x = y = 0.0
    for cmd, rest in CMD.findall(d):
        nums = [float(n) for n in NUM.findall(rest)]
        i = 0
        if cmd == "M":
            if len(cur) > 2:
                contours.append(cur)
            x, y = nums[0], nums[1]
            cur = [(x, y)]
            i = 2
            while i + 1 < len(nums):                       # implicit lineTo after moveto
                x, y = nums[i], nums[i + 1]
                cur.append((x, y))
                i += 2
        elif cmd == "L":
            while i + 1 < len(nums):
                x, y = nums[i], nums[i + 1]
                cur.append((x, y))
                i += 2
        elif cmd in ("Q", "C"):
            per = 2 if cmd == "Q" else 4
            while i + per - 1 < len(nums):
                ctrl = nums[i:i + per]
                i += per
                ex, ey = ctrl[-2], ctrl[-1]
                c1 = (ctrl[0], ctrl[1])
                c2 = (ctrl[2], ctrl[3]) if cmd == "C" else None
                for s in range(1, 25):
                    t = s / 24.0
                    if c2 is None:
                        a = ((1 - t) ** 2 * x + 2 * (1 - t) * t * c1[0] + t ** 2 * ex,
                             (1 - t) ** 2 * y + 2 * (1 - t) * t * c1[1] + t ** 2 * ey)
                    else:
                        u = 1 - t
                        a = (u ** 3 * x + 3 * u * u * t * c1[0] + 3 * u * t * t * c2[0] + t ** 3 * ex,
                             u ** 3 * y + 3 * u * u * t * c1[1] + 3 * u * t * t * c2[1] + t ** 3 * ey)
                    cur.append(a)
                x, y = ex, ey
        elif cmd == "Z":
            if len(cur) > 2:
                contours.append(cur)
            cur = []
    if len(cur) > 2:
        contours.append(cur)
    return contours


def main() -> None:
    src = SRC.read_text(encoding="utf-8")
    block = re.search(r'export const WORDMARK_PATHS = (?:")([\s\S]*?)(?:"\n\n)', src)
    raw = block.group(1) if block else eval(block.group(0).split("= ", 1)[0] or "''") if block else ""
    if not block:
        m = re.search(r"export const WORDMARK_PATHS = (r?)('''[\s\S]*?'''|\"(?:[^\"\\]|\\.)*\"|'(?:[^'\\]|\\.)*')", src)
        raw = eval(m.group(2), {"__builtins__": {}}, {})
    img = Image.new("RGBA", (W, H), (13, 24, 33, 255))
    acc = Image.new("L", (W, H), 0)
    glyphs = re.findall(r'<path d="([^"]+)"[^>]*transform="translate\(([-\d.]+) ([-\d.]+)\) scale\(([-\d.eE]+) ([-\d.eE]+)\)" fill="([^"]+)"', raw)
    print("glyphs found:", len(glyphs))
    for d, tx, ty, sx, sy, color in glyphs:
        m = Image.new("L", (W, H), 0)
        dr = ImageDraw.Draw(m)
        tx, ty, sx, sy = float(tx), float(ty), float(sx), float(sy)
        for c in parse(d):
            pts = [(tx + px * sx, ty + py * sy) for px, py in c]
            if len(pts) > 2:
                dr.polygon(pts, fill=255)
        acc = ImageChops.difference(acc, m.point(lambda v: 255 if v > 127 else 0))
    tone = (227, 173, 79, 255)
    img.paste(Image.new("RGBA", (W, H), tone), (0, 0), acc)
    img.save(OUT)
    print("wrote", OUT)


if __name__ == "__main__":
    main()
