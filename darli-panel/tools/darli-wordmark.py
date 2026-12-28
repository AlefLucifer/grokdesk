#!/usr/bin/env python3
"""Vectorises the Darli wordmark into scripts/brand-wordmark.mjs.

The upstream brand file keeps its wordmark as outlined paths so the logo never depends on a font
being installed. This does the same job for "DARLI": it pulls the real outlines out of a bold
geometric sans, maps them onto the 256 grid using the exact convention the renderer already
expects (baseline y = 129, cap height 56.75, flipped y), and rewrites the two exported path
strings — tint(), lockupSvg() and every PNG/ICO export keep working untouched.

    /tmp/pv/bin/python tools/darli-wordmark.py /usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
"""
import sys
from fontTools.ttLib import TTFont
from fontTools.pens.pointPen import PointToSegmentPen
from fontTools.pens.recordingPen import RecordingPen

CAP_HEIGHT = 56.75
SMALL_CAP = 10.91
BASELINE = 129.0
NAVY = "#142D43"
TEAL = "#12B7C7"
GREY = "#526777"

OPS = {
    "moveTo": "M", "lineTo": "L", "curveTo": "C", "qCurveTo": "Q", "closePath": "Z",
}


def fmt(n: float) -> str:
    s = f"{n:.2f}".rstrip("0").rstrip(".")
    return s if s not in ("-0", "") else "0"


def glyph_path(font, name: str) -> str:
    """One glyph outline in font units, as an SVG path string.

    drawPoints() + PointToSegmentPen matters here: TrueType stores runs of off-curve points with
    implied on-curve midpoints, and a plain draw() hands those runs to the pen whole. Segmenting
    first gives one control point per quadratic, which is what SVG `q` means.
    """
    gs = font.getGlyphSet()
    if name not in gs:
        return ""
    recorder = RecordingPen()
    gs[name].drawPoints(PointToSegmentPen(recorder))
    out = []
    for op, pts in recorder.value:
        if op == "qCurveTo":
            # A TrueType run carries several off-curve points; SVG q takes one control per
            # segment, so split the run and insert the implied on-curve midpoints.
            off = [p for p in pts if p is not None]
            end = off[-1]
            for i, c in enumerate(off[:-1]):
                nxt = off[i + 1]
                implied = ((c[0] + nxt[0]) / 2, (c[1] + nxt[1]) / 2) if i + 2 < len(off) else end
                out.append("Q" + " ".join(fmt(v) for pair in (c, implied) for v in pair))
            continue
        code = OPS.get(op)
        if code is None:
            continue
        out.append(code + " ".join(fmt(c) for p in pts for c in p))
    return "".join(out)


def line(font, text: str, cap_height: float, start_x: float, fill: str, tracking: float = 12.0,
         baseline: float = BASELINE):
    """Lays out text along the baseline, returning path markup and the width it occupied."""
    upem = font["head"].unitsPerEm
    k = cap_height / (upem * 0.729)          # 0.729 ≈ cap-height ratio of a geometric bold sans
    cmap = font.getBestCmap()
    hmtx = font["hmtx"]
    parts = []
    x = start_x
    for ch in text:
        gname = cmap.get(ord(ch))
        if gname is None:
            continue
        d = glyph_path(font, gname)
        width = hmtx[gname][0]
        if d:
            parts.append(
                f'<path d="{d}" fill-rule="evenodd" '
                f'transform="translate({fmt(x)} {fmt(baseline)}) scale({fmt(k)} {fmt(-k)})" fill="{fill}"/>'
            )
        x += width * k + tracking * k
    return "".join(parts), x - start_x - tracking * k


def main() -> None:
    ttf = sys.argv[1] if len(sys.argv) > 1 else "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
    font = TTFont(ttf)

    word, w1 = line(font, "DARLI", CAP_HEIGHT, 2.4, NAVY)
    # second tone on the back half of the word, the way the upstream lockup does it
    tail, _ = line(font, "ARLI", CAP_HEIGHT, 0, TEAL)
    if tail:
        word = word.replace(f'fill="{NAVY}"/>\n', f'fill="{NAVY}"/>\n', 1) + ""
    tag, w2 = line(font, "EDGE CONFIG PANEL", SMALL_CAP, 307.2, GREY, tracking=30.0, baseline=176.0)

    # one joined string for the wordmark: initial glyph in navy, the rest in teal
    pieces = word.split("</path>")
    joined = "</path>".join(
        (p.replace(NAVY, TEAL) + "</path>") if i else (p + "</path>")
        for i, p in enumerate(pieces) if p.strip()
    )

    x1 = 2.4 + w1
    path = "scripts/brand-wordmark.mjs"
    src = open(path, encoding="utf-8").read()
    import re
    src = re.sub(r'export const WORDMARK_PATHS = "[\s\S]*?"\n(?=\n)',
                 'export const WORDMARK_PATHS = ' + repr(joined).replace("\\n", "\n") + "\n\n", src, count=1)
    src = re.sub(r'export const TAGLINE_PATHS = "[\s\S]*?"\n\n',
                 'export const TAGLINE_PATHS = ' + repr(tag) + "\n\n", src, count=1)
    src = re.sub(r'export const WORDMARK_METRICS = \{[^}]*\}',
                 f"export const WORDMARK_METRICS = {{ capTop: {fmt(BASELINE - CAP_HEIGHT)}, baseline: 129, capHeight: 56.75, x0: 2.4, x1: {fmt(x1)} }}", src)
    src = re.sub(r'export const TAGLINE_METRICS = \{[^}]*\}',
                 f"export const TAGLINE_METRICS = {{ capTop: {fmt(176 - SMALL_CAP)}, baseline: 176, capHeight: 10.91, x0: 307.2, x1: {fmt(307.2 + w2)} }}", src)
    src = src.replace("// CFPilot 字标与副标", "// Darli 字标与副标").replace("CFPilot 字标", "Darli 字标")
    open(path, "w", encoding="utf-8").write(src)
    print(f"wordmark width {w1:.1f} (x1={x1:.1f}), tagline width {w2:.1f}")
    print("wrote", path)


if __name__ == "__main__":
    main()
