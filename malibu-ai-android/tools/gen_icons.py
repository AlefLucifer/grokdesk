#!/usr/bin/env python3
"""Generate all PNG icons for Malibu AI (Pillow only, no external assets)."""
import math
import os

from PIL import Image, ImageDraw

RES = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "res")
MIP = os.path.join(RES, "mipmap-xhdpi")
DRW = os.path.join(RES, "drawable")
os.makedirs(MIP, exist_ok=True)
os.makedirs(DRW, exist_ok=True)

TEAL_TOP = (30, 90, 107)
TEAL_BOT = (12, 34, 42)
CORAL = (247, 107, 87)
WHITE = (255, 255, 255, 255)


def rounded_mask(size, radius):
    m = Image.new("L", size, 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle([0, 0, size[0] - 1, size[1] - 1], radius=radius, fill=255)
    return m


def gradient(size, top, bot):
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    w, h = size
    for y in range(h):
        t = y / max(1, h - 1)
        r = int(top[0] + (bot[0] - top[0]) * t)
        g = int(top[1] + (bot[1] - top[1]) * t)
        b = int(top[2] + (bot[2] - top[2]) * t)
        for x in range(w):
            img.putpixel((x, y), (r, g, b, 255))
    return img


def star_points(cx, cy, r_out, r_in, n=4, rot=-math.pi / 2):
    pts = []
    for i in range(n * 2):
        ang = rot + i * math.pi / n
        r = r_out if i % 2 == 0 else r_in
        pts.append((cx + r * math.cos(ang), cy + r * math.sin(ang)))
    return pts


def make_logo(path, size=256, rounded=True):
    img = gradient((size, size), TEAL_TOP, TEAL_BOT)
    if rounded:
        img.putalpha(rounded_mask((size, size), int(size * 0.22)))
    d = ImageDraw.Draw(img)
    cx, cy = size / 2, size / 2
    # main coral sparkle
    d.polygon(star_points(cx, cy, size * 0.30, size * 0.10, 4), fill=CORAL + (255,))
    # small white sparkle
    sx, sy = size * 0.72, size * 0.28
    d.polygon(star_points(sx, sy, size * 0.11, size * 0.037, 4), fill=WHITE)
    # thin ring accent
    d.ellipse(
        [size * 0.18, size * 0.18, size * 0.82, size * 0.82],
        outline=(255, 255, 255, 46),
        width=max(2, size // 64),
    )
    img.save(path)


def canvas(px=96):
    img = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    return img, ImageDraw.Draw(img)


def icon_chat(path):
    img, d = canvas()
    d.rounded_rectangle([14, 18, 82, 70], radius=16, fill=WHITE)
    d.polygon([(30, 68), (30, 86), (50, 68)], fill=WHITE)
    for i, x in enumerate((32, 48, 64)):
        d.ellipse([x - 5, 39 - 5, x + 5, 39 + 5], fill=(11, 20, 24, 255))
    img.save(path)


def icon_history(path):
    img, d = canvas()
    d.ellipse([16, 16, 80, 80], outline=WHITE, width=7)
    d.line([(48, 30), (48, 48), (64, 56)], fill=WHITE, width=7, joint="curve")
    img.save(path)


def icon_stats(path):
    img, d = canvas()
    # bars
    d.rounded_rectangle([18, 52, 36, 80], radius=5, fill=WHITE)
    d.rounded_rectangle([41, 34, 59, 80], radius=5, fill=WHITE)
    d.rounded_rectangle([64, 20, 82, 80], radius=5, fill=CORAL + (255,))
    img.save(path)


def icon_settings(path):
    img, d = canvas()
    rows = [(28, 62), (48, 36), (68, 74)]
    for i, (y, kx) in enumerate(rows):
        d.rounded_rectangle([14, y - 3, 82, y + 3], radius=3, fill=(255, 255, 255, 200))
        color = CORAL + (255,) if i == 1 else WHITE
        d.ellipse([kx - 11, y - 11, kx + 11, y + 11], fill=color)
    img.save(path)


def icon_send(path):
    img, d = canvas()
    d.polygon([(16, 46), (84, 20), (60, 82), (48, 56)], fill=WHITE)
    d.polygon([(48, 56), (60, 82), (36, 66)], fill=(230, 240, 242, 255))
    img.save(path)


def icon_stop(path):
    img, d = canvas()
    d.rounded_rectangle([28, 28, 68, 68], radius=8, fill=WHITE)
    img.save(path)


def icon_plus(path):
    img, d = canvas()
    d.rounded_rectangle([42, 18, 54, 78], radius=6, fill=WHITE)
    d.rounded_rectangle([18, 42, 78, 54], radius=6, fill=WHITE)
    img.save(path)


if __name__ == "__main__":
    make_logo(os.path.join(MIP, "ic_launcher.png"), 192)
    make_logo(os.path.join(DRW, "ic_logo.png"), 256)
    icon_chat(os.path.join(DRW, "ic_tab_chat.png"))
    icon_history(os.path.join(DRW, "ic_tab_history.png"))
    icon_stats(os.path.join(DRW, "ic_tab_stats.png"))
    icon_settings(os.path.join(DRW, "ic_tab_settings.png"))
    icon_send(os.path.join(DRW, "ic_send.png"))
    icon_stop(os.path.join(DRW, "ic_stop.png"))
    icon_plus(os.path.join(DRW, "ic_plus.png"))
    print("icons written to", RES)
