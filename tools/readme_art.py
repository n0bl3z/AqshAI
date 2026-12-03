#!/usr/bin/env python3
"""Builds README images from raw emulator screenshots.

usage: python3 tools/readme_art.py <shots_dir> <out_dir>
Expects in <shots_dir>: home.png analytics.png categories.png accounts.png goals.png chat.png fab.png
light_home.png light_analytics.png (1080x2400 screencaps).
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

shots, out = Path(sys.argv[1]), Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
FONT = Path(__file__).resolve().parent.parent / "app/src/main/res/font/roboto_flex.ttf"


def flex(size, wght, wdth=100):
    # BASIC layout: the Raqm engine ignores variable-font axes when drawing.
    f = ImageFont.truetype(str(FONT), size, layout_engine=ImageFont.Layout.BASIC)
    axes = {b"Weight": wght, b"Width": wdth, b"Optical Size": min(144, size)}
    f.set_variation_by_axes([axes.get(a["name"], a["default"]) for a in f.get_variation_axes()])
    return f


def phone(name, width):
    """Screenshot scaled to `width`, rounded corners, thin outline like a device frame."""
    img = Image.open(shots / f"{name}.png").convert("RGB")
    h = round(img.height * width / img.width)
    img = img.resize((width, h), Image.LANCZOS)
    r = width // 9
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, width - 1, h - 1], r, fill=255)
    framed = Image.new("RGBA", (width + 12, h + 12), (0, 0, 0, 0))
    ImageDraw.Draw(framed).rounded_rectangle([0, 0, width + 11, h + 11], r + 6, fill=(28, 27, 31, 255))
    framed.paste(img, (6, 6), mask)
    return framed


def strip(names, path, bg, width=360, gap=36, pad=56):
    phones = [phone(n, width) for n in names]
    w = pad * 2 + sum(p.width for p in phones) + gap * (len(phones) - 1)
    h = pad * 2 + max(p.height for p in phones)
    canvas = Image.new("RGBA", (w, h), bg)
    x = pad
    for p in phones:
        canvas.alpha_composite(p, (x, pad))
        x += p.width + gap
    canvas.convert("RGB").save(path, optimize=True)


# Banner: brand title + three phones, solid dark surface (no gradients).
BG = (19, 19, 24, 255)
INK = (232, 225, 233)
ACCENT = (190, 196, 255)
phones = [phone(n, 330) for n in ("analytics", "home", "accounts")]
W, H = 1800, 900
banner = Image.new("RGBA", (W, H), BG)
d = ImageDraw.Draw(banner)
d.text((96, 250), "AqshAI", font=flex(150, 900, 75), fill=INK)
d.text((100, 440), "Чеки → категории → бюджет.", font=flex(46, 600, 100), fill=ACCENT)
d.text((100, 510), "Сканер чеков и ИИ-учёт финансов\nдля Android. Работает офлайн.", font=flex(36, 400, 100), fill=(200, 196, 204), spacing=14)
d.rounded_rectangle([100, 650, 520, 718], 34, fill=(190, 196, 255))
d.text((134, 662), "Material 3 Expressive", font=flex(32, 700, 100), fill=(30, 33, 80))
xs = [820, 1140, 1460]
ys = [150, 70, 150]
for p, x, y in zip(phones, xs, ys):
    banner.alpha_composite(p, (x - p.width // 2 + 100, y))
banner.convert("RGB").save(out / "banner.png", optimize=True)

strip(["home", "analytics", "categories", "fab"], out / "screens-dark.png", BG)
strip(["accounts", "goals", "chat"], out / "screens-more.png", BG)
strip(["light_home", "light_analytics"], out / "screens-light.png", (245, 242, 250, 255))
print("ok ->", out)
