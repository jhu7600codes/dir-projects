"""draws the paper, ink boxes, wax seal, icons and ornaments. usage: make_art.py <output folder>"""
import math, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

out = sys.argv[1]
rng = np.random.default_rng(7)
INK = (43, 29, 26)
PAPER = np.array([233, 217, 182], float)


def noise(w, h, cell, tile=False):
    gw, gh = max(2, w // cell + 2), max(2, h // cell + 2)
    if tile:
        gw, gh = w // cell, h // cell
        g = rng.random((gh, gw))
        g = np.pad(g, ((2, 2), (2, 2)), "wrap")
        im = Image.fromarray((g * 255).astype("u1")).resize((w + 4 * cell, h + 4 * cell), Image.BICUBIC)
        return np.asarray(im, float)[2 * cell:2 * cell + h, 2 * cell:2 * cell + w] / 255
    im = Image.fromarray((rng.random((gh, gw)) * 255).astype("u1")).resize((w + cell, h + cell), Image.BICUBIC)
    return np.asarray(im, float)[:h, :w] / 255


def fbm(w, h, cell, tile=False):
    s, a = 0, 0
    k = 1.0
    while cell >= 2:
        s = s + k * noise(w, h, cell, tile); a += k
        k *= .55; cell //= 2
    return s / a


def paper(w, h, edge=True):
    base = np.ones((h, w, 3)) * PAPER
    n = fbm(w, h, 256)
    fine = rng.normal(0, 1, (h, w))
    base *= (1 + (n - .5)[..., None] * .22 + fine[..., None] * .012)
    stain = np.clip((fbm(w, h, 128) - .56) * 5, 0, 1)
    base = base * (1 - stain[..., None] * np.array([.06, .13, .24]))
    if edge:
        y, x = np.mgrid[0:h, 0:w]
        d = np.minimum(np.minimum(x, w - x), np.minimum(y, h - y)) + (fbm(w, h, 64) - .5) * 90
        burn = np.exp(-np.clip(d, 0, None) / 38)
        base = base * (1 - burn[..., None] * np.array([.35, .5, .62]))
    return np.clip(base, 0, 255).astype("u1")


Image.fromarray(paper(720, 1440)).save(f"{out}/page.png")
Image.fromarray(paper(720, 1280)).save(f"{out}/card.png")
Image.fromarray((fbm(256, 256, 64, True) * 255).astype("u1")).save(f"{out}/noise.png")


def torn(w, h, amp, inset):
    y, x = np.mgrid[0:h, 0:w]
    d = np.minimum(np.minimum(x, w - 1 - x), np.minimum(y, h - 1 - y)).astype(float)
    return d - inset + (fbm(w, h, 24) - .5) * amp * 2


# paper frame around every video: torn inside edge and a soft vignette
w, h = 720, 1280
d = torn(w, h, 16, 20)
rgb = paper(w, h, False).astype(float) * .93
y, x = np.mgrid[0:h, 0:w]
r = np.hypot((x - w / 2) / (w / 2), (y - h / 2) / (h / 2))
vig = np.clip((r - .75) * .75, 0, .55)
a = np.where(d < 0, 1, vig)
rgb = np.where((d < 0)[..., None], rgb, np.array(INK) * .5)
line = np.exp(-((d - 1) / 2.2) ** 2)
rgb = rgb * (1 - line[..., None]) + np.array(INK) * line[..., None]
a = np.maximum(a, line * .8)
Image.fromarray(np.dstack([np.clip(rgb, 0, 255), a * 255]).astype("u1"), "RGBA").save(f"{out}/frame.png")

# torn strip for subtitles
w, h = 660, 230
d = torn(w, h, 9, 14)
rgb = paper(w, h, False).astype(float)
rgb *= (1 - .35 * np.exp(-np.clip(d, 0, None) / 7))[..., None]
a = np.clip(d + .5, 0, 1)
shadow = np.clip(torn(w, h, 9, 10) / 14, 0, 1) * .5
sh = np.where(a > 0, a, shadow * .7)
rgb = np.where((a > 0)[..., None], rgb, np.array(INK) * .4)
Image.fromarray(np.dstack([np.clip(rgb, 0, 255), sh * 255]).astype("u1"), "RGBA").save(f"{out}/strip.png")


def wobble(points, amp, step=5):
    res = []
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        n = max(2, int(math.hypot(x1 - x0, y1 - y0) / step))
        for i in range(n):
            t = i / n
            res.append((x0 + (x1 - x0) * t + rng.normal(0, amp), y0 + (y1 - y0) * t + rng.normal(0, amp)))
    return res + [res[0]]


def ink_box(name, fill, line, double=False):
    s = 4
    im = Image.new("RGBA", (96 * s, 96 * s))
    dr = ImageDraw.Draw(im)
    c = 9
    pts = [(6 + c, 6), (90 - c, 6), (90, 6 + c), (90, 90 - c), (90 - c, 90), (6 + c, 90), (6, 90 - c), (6, 6 + c), (6 + c, 6)]
    shape = [(x * s, y * s) for x, y in wobble(pts, .45)]
    if fill:
        dr.polygon(shape, fill=fill)
    dr.line(shape, fill=line, width=int(2.4 * s), joint="curve")
    if double:
        pts = [(12 + c, 13), (84 - c, 13), (84, 12 + c), (84, 84 - c), (84 - c, 83), (12 + c, 83), (12, 84 - c), (12, 12 + c), (12 + c, 13)]
        dr.line([(x * s, y * s) for x, y in wobble(pts, .35)], fill=line, width=int(1.1 * s), joint="curve")
    im.resize((96, 96), Image.LANCZOS).save(f"{out}/{name}.png")


ink_box("box", (245, 233, 205, 120), INK + (255,), True)
ink_box("box_down", INK + (235,), INK + (255,), True)
ink_box("box_red", (140, 43, 34, 255), (74, 18, 16, 255), True)
ink_box("box_red_down", (100, 27, 22, 255), (50, 12, 10, 255), True)
ink_box("box_field", (250, 241, 218, 190), INK + (170,))
ink_box("box_dark", (35, 24, 21, 255), (20, 12, 10, 255))

# wax seal for the big button
s = 2
n = 460 * s
im = Image.new("RGBA", (n, n))
y, x = np.mgrid[0:n, 0:n]
cx = cy = n / 2
ang = np.arctan2(y - cy, x - cx)
wob = sum(a * np.sin(k * ang + p) for k, a, p in ((3, 7, 1), (5, 6, 2.2), (8, 4, .4), (13, 2, 3)))
rad = np.hypot(x - cx, y - cy)
rim = 208 * s + wob * s
inner = 158 * s
height = np.clip((rim - rad) / (24 * s), 0, 1) ** .5 - .32 * np.clip((inner - rad) / (10 * s), 0, 1)
height += (fbm(n, n, 128) - .5) * .12
gy, gx = np.gradient(np.asarray(Image.fromarray((np.clip(height, 0, 1.2) * 200).astype("u1")).filter(ImageFilter.GaussianBlur(4)), float))
light = np.clip(.78 - (gx + gy) * .11, .35, 1.7)
col = np.array([150, 36, 30]) * light[..., None] + np.clip(light - 1.25, 0, 1)[..., None] * 170
alpha = np.clip((rim - rad) / s, 0, 1)
sh = np.clip((rim + 14 * s - np.hypot(x - cx - 4 * s, y - cy - 9 * s)) / (22 * s), 0, 1) * .45
rgb = np.where((alpha > 0)[..., None], col, 10)
Image.fromarray(np.dstack([np.clip(rgb, 0, 255), np.maximum(alpha, sh) * 255]).astype("u1"), "RGBA").resize((460, 460), Image.LANCZOS).save(f"{out}/seal.png")


# --- ink drawings -----------------------------------------------------------------------------
class Pen:
    def __init__(self, w, h, scale=4, color=INK):
        self.s, self.size, self.color = scale, (w, h), color
        self.im = Image.new("RGBA", (w * scale, h * scale), color + (0,))
        self.d = ImageDraw.Draw(self.im)

    def line(self, pts, width=3, color=None, amp=.35, close=False):
        if close:
            pts = pts + [pts[0]]
        p = wobble(pts, amp, 6)[:-1] + [pts[-1]]
        c = (color or self.color) + (255,)
        for i, (a, b) in enumerate(zip(p, p[1:])):
            ww = width * (.75 + .4 * math.sin(i * .35 + width)) * self.s
            self.d.line([(a[0] * self.s, a[1] * self.s), (b[0] * self.s, b[1] * self.s)], fill=c, width=max(1, int(ww)))
            r = ww / 2
            self.d.ellipse([a[0] * self.s - r, a[1] * self.s - r, a[0] * self.s + r, a[1] * self.s + r], fill=c)

    def arc(self, cx, cy, rx, ry, a0, a1, width=3, color=None):
        n = 28
        self.line([(cx + rx * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + ry * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)], width, color, .15)

    def fill(self, pts, color, alpha=255):
        self.d.polygon([(x * self.s, y * self.s) for x, y in pts], fill=color + (alpha,))

    def blob(self, cx, cy, rx, ry, color, alpha=255):
        self.d.ellipse([(cx - rx) * self.s, (cy - ry) * self.s, (cx + rx) * self.s, (cy + ry) * self.s], fill=color + (alpha,))

    def save(self, name):
        self.im.resize(self.size, Image.LANCZOS).save(f"{out}/{name}.png")


OCHRE, RED, MOSS, CREAM = (197, 139, 42), (140, 43, 34), (92, 107, 58), (245, 233, 205)

# the moon who collects rent: home page picture
p = Pen(420, 300)
for i in range(26):
    a = i / 26 * 2 * math.pi
    r0, r1 = 118, (140 if i % 2 else 132)
    p.line([(210 + r0 * math.cos(a), 150 + r0 * math.sin(a)), (210 + r1 * math.cos(a + .05), 150 + r1 * math.sin(a + .05))], 2.2)
crescent = [(210 + 104 * math.cos(math.radians(t)), 150 + 104 * math.sin(math.radians(t))) for t in range(50, 311, 6)]
face = [(268, 74), (246, 98), (232, 122), (212, 140), (236, 152), (222, 160), (234, 168), (224, 182), (244, 206), (276, 230)]
p.fill(crescent + face, OCHRE, 210)
p.line(crescent, 4)
p.line(face, 4)
p.line([(276, 230), crescent[0]], 4)
p.arc(188, 116, 22, 12, 180, 360, 3); p.arc(188, 118, 22, 10, 0, 180, 2.4); p.blob(194, 117, 7, 8, INK)
p.line([(160, 98), (188, 90), (212, 98)], 3)
p.arc(196, 168, 26, 16, 20, 110, 3)
for i in range(9):
    p.line([(128 + i * 6, 190 + i * 5), (142 + i * 6, 182 + i * 5)], 1.4)
for i in range(6):
    p.line([(118 + i * 3, 126 + i * 9), (130 + i * 3, 120 + i * 9)], 1.4)
p.line([(300, 60), (300, 34)], 2); p.line([(287, 47), (313, 47)], 2)      # stars
p.line([(82, 226), (82, 246)], 2); p.line([(72, 236), (92, 236)], 2)
p.line([(330, 210), (352, 236), (372, 238)], 2.4); p.blob(326, 204, 9, 13, INK)  # a thrown spoon
p.save("moon")

# eye that watches from the corner
p = Pen(150, 100)
p.arc(75, 60, 56, 34, 188, 352, 4); p.arc(75, 44, 58, 34, 14, 166, 3.4)
p.blob(75, 52, 19, 20, RED); p.blob(75, 52, 9, 11, INK); p.blob(80, 47, 3.5, 3.5, CREAM)
for a in range(200, 345, 20):
    c, s_ = math.cos(math.radians(a)), math.sin(math.radians(a))
    p.line([(75 + 58 * c, 60 + 36 * s_), (75 + 70 * c, 58 + 50 * s_)], 2)
p.save("eye")

# snail called sir
p = Pen(200, 130)
sp = [(108 + (4 + t * .115) * math.cos(math.radians(t)), 62 + (4 + t * .1) * math.sin(math.radians(t))) for t in range(0, 380 + 1, 14)]
p.blob(108, 62, 44, 40, OCHRE, 190); p.line(sp, 3.4)
p.arc(108, 62, 45, 41, 0, 360, 3.6)
p.line([(24, 112), (60, 114), (120, 112), (172, 114), (186, 106)], 4)
p.line([(24, 112), (22, 90), (34, 78), (50, 84), (62, 100)], 3.6)
p.line([(28, 80), (18, 58)], 2.6); p.line([(38, 77), (40, 54)], 2.6); p.blob(18, 56, 4, 4, INK); p.blob(40, 52, 4, 4, INK)
p.fill([(20, 40), (36, 34), (40, 48), (24, 52)], INK); p.line([(14, 53), (46, 46)], 3)
p.save("snail")

# flourish between sections
p = Pen(420, 40)
p.line([(20, 20), (170, 20)], 2); p.line([(250, 20), (400, 20)], 2)
p.arc(190, 20, 18, 10, 90, 360, 2.4); p.arc(230, 20, 18, 10, -180, 90, 2.4); p.blob(210, 20, 5, 5, RED)
p.save("flourish")

# little icons
def icon(name, draw, color=INK):
    p = Pen(64, 64, 5, color); draw(p); p.save("icon_" + name)

icon("play", lambda p: p.fill([(18, 12), (52, 32), (18, 52)], p.color))
icon("pause", lambda p: (p.fill([(17, 12), (27, 12), (27, 52), (17, 52)], p.color), p.fill([(37, 12), (47, 12), (47, 52), (37, 52)], p.color)))
icon("next", lambda p: (p.fill([(14, 14), (40, 32), (14, 50)], p.color), p.line([(47, 14), (47, 50)], 6)))
icon("prev", lambda p: (p.fill([(50, 14), (24, 32), (50, 50)], p.color), p.line([(17, 14), (17, 50)], 6)))
icon("back", lambda p: (p.line([(52, 32), (12, 32)], 5), p.line([(28, 14), (11, 32), (28, 50)], 5)))
icon("up", lambda p: p.line([(12, 42), (32, 20), (52, 42)], 6))
icon("down", lambda p: p.line([(12, 22), (32, 44), (52, 22)], 6))
icon("close", lambda p: (p.line([(14, 14), (50, 50)], 6), p.line([(50, 14), (14, 50)], 6)))
icon("plus", lambda p: (p.line([(32, 10), (32, 54)], 6), p.line([(10, 32), (54, 32)], 6)))
icon("copy", lambda p: (p.line([(10, 10), (40, 10), (40, 40), (10, 40)], 4, close=True), p.line([(24, 46), (24, 54), (54, 54), (54, 24), (46, 24)], 4)))

# the icon over a character's head
def feel(name, draw):
    p = Pen(128, 128, 4)
    p.blob(64, 58, 50, 46, CREAM); p.fill([(52, 98), (78, 98), (64, 122)], CREAM)
    p.arc(64, 58, 50, 46, 108, 432, 4); p.line([(50, 101), (63, 122), (79, 100)], 4)
    draw(p); p.save("feel_" + name)

def heart(p):
    pts = [(64 + 1.75 * 16 * math.sin(t) ** 3, 56 - 1.75 * (13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t))) for t in np.linspace(0, 2 * math.pi, 50)]
    p.fill(pts, RED); p.line(pts, 3)

def star(p):
    pts = [(64 + (32 if i % 2 == 0 else 13) * math.sin(i * math.pi / 5), 59 - (32 if i % 2 == 0 else 13) * math.cos(i * math.pi / 5)) for i in range(10)]
    p.fill(pts, OCHRE); p.line(pts, 3, close=True)

def tear(p):
    pts = [(64, 28)] + [(64 + 21 * math.cos(math.radians(a)), 66 + 21 * math.sin(math.radians(a))) for a in range(-25, 206, 11)]
    p.fill(pts, (74, 111, 128)); p.line(pts, 3, close=True)

def bang(p, x, c=INK):
    p.fill([(x - 7, 24), (x + 7, 24), (x + 3, 66), (x - 3, 66)], c); p.blob(x, 80, 6, 6, c)

def sun(p):
    p.blob(64, 58, 18, 18, OCHRE); p.arc(64, 58, 18, 18, 0, 360, 3); p.arc(64, 58, 9, 8, 20, 160, 2.6)
    for i in range(8):
        a = i * math.pi / 4
        p.line([(64 + 24 * math.cos(a), 58 + 24 * math.sin(a)), (64 + 34 * math.cos(a), 58 + 34 * math.sin(a))], 3.4)

feel("happy", sun)
feel("sad", tear)
feel("scared", lambda p: (bang(p, 50, RED), bang(p, 78, RED)))
feel("surprised", lambda p: bang(p, 64))
feel("angry", lambda p: p.line([(34, 70), (46, 36), (54, 72), (66, 32), (72, 74), (84, 40), (94, 66)], 5, RED))
feel("confused", lambda p: (p.arc(64, 44, 16, 16, 180, 400, 6), p.line([(76, 54), (64, 62), (64, 70)], 6), p.blob(64, 84, 5, 5, INK)))
feel("in_love", heart)
feel("proud", star)
feel("suspicious", lambda p: (p.arc(64, 62, 32, 16, 180, 360, 4), p.arc(64, 56, 32, 16, 0, 180, 4), p.blob(72, 59, 9, 10, INK)))
feel("sleepy", lambda p: (p.line([(36, 40), (58, 40), (36, 66), (58, 66)], 5), p.line([(68, 54), (86, 54), (68, 78), (86, 78)], 4)))

# app icon: the moon on oxblood
s = 432
bg = np.ones((s, s, 3)) * np.array([112, 32, 28]) * (.85 + .3 * fbm(s, s, 128))[..., None]
Image.fromarray(np.clip(bg, 0, 255).astype("u1")).save(f"{out}/app_back.png")
moon = Image.open(f"{out}/moon.png").crop((60, 0, 360, 300))
q = np.asarray(moon).copy()
dark = q[..., :3].sum(-1) < 200
q[dark, :3] = (30, 18, 16)
moon = Image.fromarray(q)
fore = Image.new("RGBA", (s, s)); disc = Pen(s, s, 2); disc.blob(s / 2, s / 2, 124, 124, CREAM); fore.alpha_composite(disc.im.resize((s, s), Image.LANCZOS))
fore.alpha_composite(moon.resize((236, 236), Image.LANCZOS), (98, 98)); fore.save(f"{out}/app_front.png")
full = Image.open(f"{out}/app_back.png").convert("RGBA"); full.alpha_composite(fore); full.crop((66, 66, 366, 366)).resize((192, 192), Image.LANCZOS).save(f"{out}/../icon.png")
