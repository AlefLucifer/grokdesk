#!/usr/bin/env python3
"""Renders the Darli wordmark to a PNG so the vector work can be eyeballed.

The sandbox has no cairo/rsvg, and the brand file keeps outlines as raw path data, so this walks
the same fontTools outlines the generator uses and fills each contour into its own mask, XOR-ing
them together — which is exactly the even-odd rule the SVG relies on (counters stay open).
Not part of the build.

    /tmp/pv/bin/python tools/darli-preview.py tools/darli-preview.png
"""
import sys

from PIL import Image, ImageChops, ImageDraw
from fontTools.ttLib import TTFont
from fontTools.pens.recordingPen import RecordingPen

TTF = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
TEXT = "DARLI"
W, H = 1300, 340
SIZE = 210          # cap height in device pixels
BASE_Y = 262


def contours(font, ch, scale, ox, oy):
    """Closed contours of one glyph in device space (y flipped, baseline at oy)."""
    name = font.getBestCmap().get(ord(ch))
    if name is None:
        return []
    pen = RecordingPen()
    font.getGlyphSet()[name].draw(pen)
    out, cur = [], []

    def pt(p):
        return (ox + p[0] * scale, oy - p[1] * scale)

    for op, pts in pen.value:
        if op == "moveTo":
            if len(cur) > 2:
                out.append(cur)
            cur = [pt(pts[0])]
        elif op == "lineTo":
            cur.append(pt(pts[0]))
        elif op == "qCurveTo":
            cps = [pt(p) for p in pts if p is not None]
            start, end = cur[-1], cps[-1]
            offs = cps[:-1]
            steps = 16
            for i in range(1, steps + 1):
                t = i / steps
                poly = [start] + offs + [end]
                while len(poly) > 2:                     # de Casteljau
                    poly = [((1 - t) * a[0] + t * b[0], (1 - t) * a[1] + t * b[1])
                            for a, b in zip(poly, poly[1:])]
                cur.append(poly[0])
        elif op in ("closePath", "endPath"):
            if len(cur) > 2:
                out.append(cur)
            cur = []
    if len(cur) > 2:
        out.append(cur)
    return out


def main() -> None:
    dst = sys.argv[1] if len(sys.argv) > 1 else "tools/darli-preview.png"
    font = TTFont(TTF)
    scale = SIZE / font["head"].unitsPerEm
    hmtx = font["hmtx"]
    cmap = font.getBestCmap()

    acc = Image.new("L", (W, H), 0)
    x = 70.0
    for ch in TEXT:
        for c in contours(font, ch, scale, x, BASE_Y):
            one = Image.new("L", (W, H), 0)
            ImageDraw.Draw(one).polygon(c, fill=255)
            acc = ImageChops.difference(acc, one.point(lambda v: 255 if v > 127 else 0))
        x += hmtx[cmap[ord(ch)]][0] * scale * 1.04

    img = Image.new("RGBA", (W, H), (13, 24, 33, 255))
    img.paste(Image.new("RGBA", (W, H), (227, 173, 79, 255)), (0, 0), acc)
    img.save(dst)
    print("wrote", dst)


if __name__ == "__main__":
    main()
