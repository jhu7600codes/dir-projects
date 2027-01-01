"""draws the flag and the launcher icon: a red field, a cream stripe near the left and a big gold ѣ.
the letter's outline comes from DejaVu Serif Bold. needs: pip install fonttools

  python3 tools/make_flag.py /usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf"""
import sys
from pathlib import Path

from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res/drawable"
RED, CREAM, GOLD = "#8C1C24", "#F2E8CF", "#E5B33D"

font = TTFont(sys.argv[1])
glyphs = font.getGlyphSet()
glyph = glyphs[font.getBestCmap()[ord("ѣ")]]
bounds = BoundsPen(glyphs)
glyph.draw(bounds)


def yat(cx, cy, height):
    """the letter's path, centered at (cx, cy)"""
    x0, y0, x1, y1 = bounds.bounds
    k = height / (y1 - y0)
    pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:.2f}".rstrip("0").rstrip("."))
    glyph.draw(TransformPen(pen, (k, 0, 0, -k, cx - k * (x0 + x1) / 2, cy + k * (y0 + y1) / 2)))
    return pen.getCommands()


def rect(x, y, w, h):
    return f"M{x},{y}h{w}v{h}h-{w}z"


def vector(w, h, paths, dp=None):
    body = "\n".join(f'    <path android:fillColor="{c}" android:pathData="{d}" />' for c, d in paths)
    return f"""<?xml version="1.0" encoding="utf-8"?>
<!-- made by tools/make_flag.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{w}dp"
    android:height="{h}dp"
    android:viewportWidth="{w}"
    android:viewportHeight="{h}">
{body}
</vector>
"""


flag = [(RED, rect(0, 0, 150, 100)), (CREAM, rect(20, 0, 12, 100)), (GOLD, yat(91, 50, 70))]
RES.mkdir(parents=True, exist_ok=True)
(RES / "flag.xml").write_text(vector(150, 100, flag), encoding="utf-8")
# launchers cut the icon to the middle 72 of 108, often a circle: the stripe and the letter stay inside it
(RES / "ic_launcher_background.xml").write_text(vector(108, 108, [(RED, rect(0, 0, 108, 108)), (CREAM, rect(29, 0, 6, 108))]), encoding="utf-8")
(RES / "ic_launcher_foreground.xml").write_text(vector(108, 108, [(GOLD, yat(61, 54, 40))]), encoding="utf-8")
svg = "".join(f'<path fill="{c}" d="{d}"/>' for c, d in flag)
(ROOT / "docs/flag.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 150 100">{svg}</svg>\n', encoding="utf-8")
