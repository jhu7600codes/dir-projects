"""turns the art in GJ_Assets_and_Inspirations into game files.

usage: python3 make_assets.py <art folder> <decoded apk folder>

- endless button: white background + shadow removed, saved as
  assets/GJ_endlessBtn_001.png (+ -hd)
- title logo: pasted over GJ_logo_001.png in GJ_LaunchSheet(-hd).png
- app icon: res/drawable-*/icon.png
"""
import os
import plistlib
import re
import sys
from collections import deque

from PIL import Image

art, apk = sys.argv[1], sys.argv[2]
assets = os.path.join(apk, "assets")


def remove_background(im):
    """flood fills from the edges through bright, grey-ish pixels (the white
    background and the soft shadow) and makes them transparent. it stops at the
    black outline, so the white sticker border inside the icon stays."""
    im = im.convert("RGBA")
    w, h = im.size
    px = im.load()

    def is_bg(p):
        r, g, b, _ = p
        return max(r, g, b) > 110 and max(r, g, b) - min(r, g, b) < 28

    seen = bytearray(w * h)
    q = deque()
    for x in range(w):
        q.append((x, 0)); q.append((x, h - 1))
    for y in range(h):
        q.append((0, y)); q.append((w - 1, y))
    while q:
        x, y = q.popleft()
        i = y * w + x
        if seen[i] or not is_bg(px[x, y]):
            continue
        seen[i] = 1
        px[x, y] = (0, 0, 0, 0)
        if x > 0: q.append((x - 1, y))
        if x < w - 1: q.append((x + 1, y))
        if y > 0: q.append((x, y - 1))
        if y < h - 1: q.append((x, y + 1))
    return im.crop(im.getbbox())


def fit(im, w, h):
    s = min(w / im.width, h / im.height)
    return im.resize((max(1, round(im.width * s)), max(1, round(im.height * s))), Image.LANCZOS)


def endless_button():
    src = Image.open(os.path.join(art, "endlessmodeicon-needs-transparency.jpg"))
    icon = remove_background(src)
    for suffix, size in (("", 44), ("-hd", 88)):
        out = Image.new("RGBA", (size, size))
        f = fit(icon, size, size)
        out.paste(f, ((size - f.width) // 2, (size - f.height) // 2), f)
        out.save(os.path.join(assets, f"GJ_endlessBtn_001{suffix}.png"))
    print("endless button done")


def parse_rect(s):
    n = [int(v) for v in re.findall(r"-?\d+", s)]
    return n[0], n[1], n[2], n[3]


def title_logo():
    logo = Image.open(os.path.join(art, "logo.png")).convert("RGBA")
    logo = logo.crop(logo.getbbox())
    for suffix in ("", "-hd"):
        sheet_path = os.path.join(assets, f"GJ_LaunchSheet{suffix}.png")
        with open(os.path.join(assets, f"GJ_LaunchSheet{suffix}.plist"), "rb") as f:
            frame = plistlib.load(f)["frames"]["GJ_logo_001.png"]
        x, y, w, h = parse_rect(frame["frame"])
        rotated = frame.get("rotated", False)
        sheet = Image.open(sheet_path).convert("RGBA")

        box = Image.new("RGBA", (w, h))
        f = fit(logo, w, h)
        box.paste(f, ((w - f.width) // 2, (h - f.height) // 2), f)
        if rotated:  # texturepacker stores rotated frames turned clockwise
            box = box.rotate(-90, expand=True)
        sheet.paste(Image.new("RGBA", box.size), (x, y))
        sheet.paste(box, (x, y))
        sheet.save(sheet_path)
    print("title logo done")


def app_icon():
    icon = Image.open(os.path.join(art, "icon.png")).convert("RGBA")
    sizes = {"ldpi": 36, "mdpi": 48, "hdpi": 72, "xhdpi": 96}
    for folder, size in sizes.items():
        d = os.path.join(apk, "res", f"drawable-{folder}")
        if os.path.isdir(d):
            icon.resize((size, size), Image.LANCZOS).save(os.path.join(d, "icon.png"))
    print("app icon done")


endless_button()
title_logo()
app_icon()
