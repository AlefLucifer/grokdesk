#!/usr/bin/env python3
"""Derives every launcher icon from morvarid/icon/master.png.

    python3 -m venv /tmp/pv && /tmp/pv/bin/pip install Pillow
    /tmp/pv/bin/python tools/make_icons.py        # run from the morvarid/ directory

The artwork is one flat image, but Android wants two layers, so the mark (pearl + hexagon) is
lifted off the dark field with a luminance mask and the plate colour becomes the background
gradient. That is what makes the adaptive icon survive a circular mask on Samsung/Pixel instead
of showing the square plate inside a circle — the usual giveaway of a hand-made icon.

Re-run this whenever icon/master.png changes.
"""
import pathlib
import sys

try:
    from PIL import Image, ImageChops, ImageDraw, ImageFilter
except ImportError:  # pragma: no cover
    sys.exit("needs Pillow")

ROOT = pathlib.Path(__file__).resolve().parent.parent
MASTER = ROOT / "icon" / "master.png"
RES = ROOT / "app" / "src" / "main" / "res"

SQUARE = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
LAYER = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}

# the mark fills about this much of the 108dp foreground layer (safe zone is 66%)
MARK = 0.62


def crop_center(im: Image.Image, frac: float) -> Image.Image:
    w, h = im.size
    s = int(min(w, h) * frac)
    return im.crop(((w - s) // 2, (h - s) // 2, (w + s) // 2, (h + s) // 2))


def disc(size: int, inner: float, power: float) -> Image.Image:
    """Alpha disc that dissolves before the rim — used for the legacy round mask."""
    a = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(a)
    for i in range(160, 0, -1):
        t = i / 160.0
        r = size / 2 * t
        alpha = 255 if t <= inner else max(0, min(255, int(255 * (1 - (t - inner) / (1 - inner)) ** power)))
        d.ellipse([size / 2 - r, size / 2 - r, size / 2 + r, size / 2 + r], fill=alpha)
    return a


def lift_mark(region: Image.Image) -> Image.Image:
    """Keep what is brighter than the navy plate, feather the cut so no hard edge shows."""
    gray = region.convert("L")
    mask = gray.point(lambda v: 0 if v < 24 else 255 if v > 64 else int((v - 24) * 255 / 40))
    mask = mask.filter(ImageFilter.GaussianBlur(2.5))
    out = region.copy()
    out.putalpha(mask)
    # a whisper of the plate's own glow, so the mark does not look pasted on
    halo = gray.filter(ImageFilter.GaussianBlur(max(2, region.width // 40)))
    halo = halo.point(lambda v: min(70, max(0, int((v - 30) * 1.1))))
    lifted = Image.new("RGBA", region.size, (0, 0, 0, 0))
    glow = Image.new("RGBA", region.size, (22, 96, 104, 255))
    lifted.paste(glow, (0, 0), halo)
    lifted = Image.alpha_composite(lifted, out)
    return lifted


def rounded(im: Image.Image, radius_ratio: float = 0.225) -> Image.Image:
    size = im.width
    r = int(size * radius_ratio)
    mask = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(mask)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=r, fill=255)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    return out


def main() -> None:
    if not MASTER.exists():
        sys.exit(f"missing {MASTER}")
    master = Image.open(MASTER).convert("RGBA")

    # ---- adaptive: mark lifted onto transparent, plate colour behind ----------
    mark = lift_mark(crop_center(master, 0.56))
    for dens, px in LAYER.items():
        d = RES / f"mipmap-{dens}"
        d.mkdir(parents=True, exist_ok=True)
        side = int(px * MARK)
        art = mark.resize((side, side), Image.LANCZOS)
        layer = Image.new("RGBA", (px, px), (0, 0, 0, 0))
        layer.paste(art, ((px - side) // 2, (px - side) // 2), art)
        layer.save(d / "ic_launcher_foreground.png")

    # ---- legacy squares and circles: the plate itself ------------------------
    plate = crop_center(master, 0.84)
    for dens, px in SQUARE.items():
        d = RES / f"mipmap-{dens}"
        d.mkdir(parents=True, exist_ok=True)
        big = plate.resize((px * 3, px * 3), Image.LANCZOS)
        rounded(big, 0.235).resize((px, px), Image.LANCZOS).save(d / "ic_launcher.png")
        circle = Image.new("RGBA", (px * 3, px * 3), (0, 0, 0, 0))
        circle.paste(big, (0, 0), disc(px * 3, 0.93, 2.6))
        circle.resize((px, px), Image.LANCZOS).save(d / "ic_launcher_round.png")

    # ---- monochrome silhouette for themed icons (Android 13+) ----------------
    for dens, px in LAYER.items():
        d = RES / f"mipmap-{dens}"
        side = int(px * MARK)
        gray = mark.resize((side, side), Image.LANCZOS).convert("L")
        gray = gray.point(lambda v: 255 if v > 70 else int(v * 2.2))
        flat = Image.new("RGBA", (side, side), (0, 0, 0, 0))
        flat.paste(Image.new("RGBA", (side, side), (255, 255, 255, 255)), (0, 0), gray)
        layer = Image.new("RGBA", (px, px), (0, 0, 0, 0))
        layer.paste(flat, ((px - side) // 2, (px - side) // 2), flat)
        layer.save(d / "ic_launcher_monochrome.png")

    sheet = Image.new("RGBA", (3 * 324 + 60, 400), (16, 20, 24, 255))
    for i, name in enumerate(["ic_launcher_foreground.png", "ic_launcher_round.png", "ic_launcher.png"]):
        im = Image.open(RES / "mipmap-xxhdpi" / name)
        im = im.resize((324, 324), Image.LANCZOS)
        sheet.paste(im, (20 + i * 334, 40), im)
    sheet.save(ROOT / "icon" / "preview.png")
    print("icons written ->", RES / "mipmap-xxxhdpi")
    print("size:", sum(len((RES / f"mipmap-{d}" / f).read_bytes())
                       for d in LAYER for f in ["ic_launcher_foreground.png", "ic_launcher.png", "ic_launcher_round.png", "ic_launcher_monochrome.png"]))


if __name__ == "__main__":
    main()
