#!/usr/bin/env python3
"""draws the liberty family bubble art: sunset, city skyline, a big chair.
outputs ABM files (for the lcs bubble) and the LFVitaH livearea files.
vita livearea pngs must be 8-bit paletted, so everything gets quantized."""
import random
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter

BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
OUT = Path(__file__).resolve().parent / "out"


def sunset(w, h):
    img = Image.new("RGB", (w, h))
    px = img.load()
    top, mid, bot = (40, 20, 70), (230, 90, 50), (255, 190, 80)
    for y in range(h):
        t = y / max(1, h - 1)
        a, b, k = (top, mid, t / 0.6) if t < 0.6 else (mid, bot, (t - 0.6) / 0.4)
        c = tuple(int(a[i] + (b[i] - a[i]) * k) for i in range(3))
        for x in range(w):
            px[x, y] = c
    return img


def skyline(d, w, h, base, seed=7, color=(25, 15, 35)):
    rnd = random.Random(seed)
    x = 0
    while x < w:
        bw = rnd.randint(w // 30, w // 12)
        bh = rnd.randint(h // 8, h // 2)
        d.rectangle([x, base - bh, x + bw, base], fill=color)
        if rnd.random() < 0.3:  # antenna
            d.rectangle([x + bw // 2 - 1, base - bh - h // 20, x + bw // 2 + 1, base - bh], fill=color)
        for wy in range(base - bh + 6, base - 6, max(6, h // 40)):  # lit windows
            for wx in range(x + 4, x + bw - 4, max(6, w // 120)):
                if rnd.random() < 0.18:
                    s = max(2, w // 320)
                    d.rectangle([wx, wy, wx + s, wy + s], fill=(255, 220, 120))
        x += bw + rnd.randint(0, w // 60)
    d.rectangle([0, base, w, h], fill=color)


def chair(d, cx, by, s, color=(20, 10, 25), outline=None):
    """a simple office-ish chair, s = scale, by = floor y."""
    def r(x0, y0, x1, y1):
        d.rounded_rectangle([cx + x0 * s, by - y1 * s, cx + x1 * s, by - y0 * s],
                            radius=max(1, int(s * 0.6)), fill=color, outline=outline,
                            width=max(1, int(s * 0.35)) if outline else 0)
    r(-6, 9, 6, 11)      # seat
    r(-6, 11, -4.5, 24)  # back post
    r(-6.5, 18, 2, 24)   # backrest
    r(-5.5, 0, -4.3, 9)  # legs
    r(4.3, 0, 5.5, 9)
    r(-1, 0, 0.2, 9)


def title(d, w, y, size, text, color=(255, 255, 255), shadow=(40, 10, 30)):
    f = ImageFont.truetype(BOLD, size)
    tw = d.textlength(text, font=f)
    x = (w - tw) / 2
    off = max(2, size // 14)
    d.text((x + off, y + off), text, font=f, fill=shadow)
    d.text((x, y), text, font=f, fill=color)


def scene(w, h, chair_scale, with_title=True, sub=True):
    img = sunset(w, h)
    d = ImageDraw.Draw(img)
    # the sun
    sr = h // 5
    d.ellipse([w * 0.72 - sr, h * 0.62 - sr, w * 0.72 + sr, h * 0.62 + sr], fill=(255, 230, 140))
    skyline(d, w, h, int(h * 0.82))
    chair(d, int(w * 0.5), int(h * 0.97), chair_scale, color=(255, 200, 70), outline=(40, 10, 30))
    if with_title:
        title(d, w, int(h * 0.06), max(12, h // 7), "LIBERTY FAMILY")
        if sub:
            title(d, w, int(h * 0.06) + int(h / 7 * 1.25), max(9, h // 16), "edition  -  now with chairs",
                  color=(255, 230, 160))
    return img


def save(img, path, colors=256):
    path.parent.mkdir(parents=True, exist_ok=True)
    img.convert("RGB").quantize(colors=colors, method=Image.Quantize.MEDIANCUT).save(path, optimize=True)


def icon(size=128):
    img = sunset(size, size)
    d = ImageDraw.Draw(img)
    skyline(d, size, size, int(size * 0.8), seed=3)
    chair(d, size // 2 + 4, int(size * 0.97), size / 48, color=(255, 200, 70), outline=(40, 10, 30))
    title(d, size, 6, 22, "LCS", color=(255, 255, 255))
    title(d, size, 30, 11, "family", color=(255, 230, 160))
    return img


def main():
    # lcs bubble art for adrenaline bubbles manager -> ux0:ABM/ULUS10041/
    abm = OUT / "ABM" / "ULUS10041"
    save(icon(), abm / "icon0.png")
    save(scene(840, 500, 9), abm / "bg0.png")
    save(scene(280, 158, 3, sub=False), abm / "startup.png")
    save(scene(960, 544, 10), abm / "pic0.png")
    scene(480, 272, 5).save(abm / "boot.png")  # boot screen: 24-bit is fine here

    # LFVitaH's own livearea
    lf = OUT / "sce_sys"
    ic = icon()
    d = ImageDraw.Draw(ic)
    d.rectangle([0, 104, 128, 128], fill=(30, 15, 40))
    title(d, 128, 106, 15, "LFVitaH", color=(255, 220, 120))
    save(ic, lf / "icon0.png")
    save(scene(840, 500, 9), lf / "livearea/contents/bg.png")
    save(scene(280, 158, 3, sub=False), lf / "livearea/contents/startup.png")
    (lf / "livearea/contents/template.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<livearea style="a1" format-ver="01.00" content-rev="1">\n'
        '  <livearea-background>\n    <image>bg.png</image>\n  </livearea-background>\n'
        '  <gate>\n    <startup-image>startup.png</startup-image>\n  </gate>\n'
        '</livearea>\n')
    print("done:", *sorted(str(p.relative_to(OUT)) for p in OUT.rglob("*.*")), sep="\n  ")


if __name__ == "__main__":
    main()
