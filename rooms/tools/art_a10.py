## A-10 "the one who wants you out": a smudge of dark smoke standing outside your hiding
## spot. three violet eyes stacked crooked down its middle, a thin cut of a mouth, and long
## bony fingers curling in from the sides like it's gripping the locker door.
## python tools/art_a10.py [out.png]
from PIL import Image, ImageDraw, ImageFilter
import random, math, sys

W, H = 600, 800
S = 2
rnd = random.Random(10)


def smoke(img):
    # a tall body of soft overlapping blobs: solid dark in the middle, ragged at the edges
    layer = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for i in range(700):
        t = rnd.random()
        y = 70 + t * 690
        width = 135 * math.sin(math.pi * min(1.0, 0.12 + t * 0.92)) + 45
        x = W / 2 + rnd.gauss(0, width * 0.38)
        edge = min(1.0, abs(x - W / 2) / (width + 1))
        r = max(12, rnd.uniform(30, 75) * (1.0 - edge * 0.6))
        shade = rnd.randint(4, 16)
        a = int(rnd.randint(150, 235) * (1.0 - edge * 0.55))
        d.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=(shade, max(0, shade - 4), shade + 10, a))
    # curling wisps coming off it
    for i in range(26):
        side = -1 if i % 2 else 1
        x = W / 2 + side * rnd.uniform(60, 140)
        y = rnd.uniform(90, 680)
        pts = []
        amp = rnd.uniform(10, 24)
        for k in range(36):
            pts.append(((x + side * k * 2.6 + math.sin(k * 0.28 + i) * amp) * S, (y - k * 4.2) * S))
        for w, a in ((9, 60), (5, 110)):
            d.line(pts, fill=(12, 6, 22, a), width=w * S, joint="curve")
    layer = layer.filter(ImageFilter.GaussianBlur(6 * S))
    img.alpha_composite(layer)


def fingers(img):
    # long bony fingers reaching out of the smoke on both sides and curling forward,
    # like it's got hold of the locker door. thick at the knuckle, thin at the tip
    d = ImageDraw.Draw(img)
    for side in (-1, 1):
        for f in range(3):
            y0 = 330 + f * 58 + rnd.uniform(-8, 8)
            reach = rnd.uniform(205, 240)
            curl = rnd.uniform(0.9, 1.3)
            pts = []
            for k in range(48):
                t = k / 47
                ang = t * math.pi * 0.75 * curl
                x = W / 2 + side * (70 + math.sin(ang) * reach * 0.62 + t * reach * 0.45)
                y = y0 - math.sin(ang) * 46 + (1 - math.cos(ang)) * 34
                pts.append((x, y))
            for k in range(len(pts) - 1):
                t = k / (len(pts) - 1)
                w = 15 * (1 - t) + 4
                (x0, y0_), (x1, y1) = pts[k], pts[k + 1]
                d.line([(x0 * S, y0_ * S), (x1 * S, y1 * S)], fill=(10, 7, 14, 255), width=int((w + 4) * S))
            for k in range(len(pts) - 1):
                t = k / (len(pts) - 1)
                w = 15 * (1 - t) + 4
                (x0, y0_), (x1, y1) = pts[k], pts[k + 1]
                c = (int(50 + 40 * t), int(42 + 34 * t), int(58 + 40 * t), 255)
                d.line([(x0 * S, y0_ * S), (x1 * S, y1 * S)], fill=c, width=int(w * 0.55 * S))
            for k in (14, 28, 38):
                x, y = pts[k]
                r = (15 * (1 - k / 47) + 4) * 0.5
                d.ellipse([(x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S], fill=(92, 82, 100, 255))
            x, y = pts[-1]
            px, py = pts[-3]
            dx, dy = x - px, y - py
            ln = math.hypot(dx, dy) or 1
            dx, dy = dx / ln, dy / ln
            d.polygon([((x - dy * 4) * S, (y + dx * 4) * S), ((x + dx * 13) * S, (y + dy * 13) * S), ((x + dy * 4) * S, (y - dx * 4) * S)], fill=(176, 166, 140, 255))


def eyes(img):
    glow = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
    g = ImageDraw.Draw(glow)
    core = ImageDraw.Draw(img)
    # stacked a little crooked down the middle, the middle one biggest
    for (x, y, r) in ((W / 2 - 8, 215, 30), (W / 2 + 14, 305, 40), (W / 2 - 12, 400, 26)):
        for k in range(6, 0, -1):
            rr = r * (1 + k * 0.45)
            g.ellipse([(x - rr) * S, (y - rr * 0.62) * S, (x + rr) * S, (y + rr * 0.62) * S], fill=(150, 40, 255, 22))
        core.ellipse([(x - r) * S, (y - r * 0.55) * S, (x + r) * S, (y + r * 0.55) * S], fill=(205, 140, 255, 255))
        core.ellipse([(x - r * 0.62) * S, (y - r * 0.38) * S, (x + r * 0.62) * S, (y + r * 0.38) * S], fill=(245, 225, 255, 255))
        # a thin slit pupil
        core.ellipse([(x - r * 0.12) * S, (y - r * 0.5) * S, (x + r * 0.12) * S, (y + r * 0.5) * S], fill=(20, 0, 30, 255))
    glow = glow.filter(ImageFilter.GaussianBlur(10 * S))
    out = Image.alpha_composite(glow, img)
    img.paste(out)


def mouth(img):
    d = ImageDraw.Draw(img)
    pts = []
    for k in range(50):
        t = k / 49
        x = W / 2 - 95 + t * 190
        y = 505 + math.sin(t * math.pi) * 18 + math.sin(t * 19) * 2.5 + (t - 0.5) * 22
        pts.append((x * S, y * S))
    d.line(pts, fill=(170, 90, 230, 255), width=4 * S, joint="curve")
    d.line(pts, fill=(255, 220, 255, 255), width=1 * S)


img = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
smoke(img)
fingers(img)
eyes(img)
mouth(img)
img = img.resize((W, H), Image.LANCZOS)
out = sys.argv[1] if len(sys.argv) > 1 else "assets/art/a10.png"
img.save(out)
print("wrote", out)
