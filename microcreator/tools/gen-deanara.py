"""regenerates assets/www/deanara.js: symbols and shields from Deanara's flag and coat of arms makers
(deanara/.../draw/Heraldry.kt), flattened to one fillable path each so outlines and exports work.
needs: pip install shapely svgpathtools"""
import json, math, pathlib
from shapely.geometry import LineString, Polygon
from shapely.ops import unary_union
from svgpathtools import parse_path

def circ(x, y, r): return f"M{x-r},{y}a{r},{r} 0 1 0 {2*r},0a{r},{r} 0 1 0 {-2*r},0Z"
def ell(x, y, rx, ry, rot):
    a = math.radians(rot); dx, dy = math.cos(a) * rx, math.sin(a) * rx
    return f"M{x-dx},{y-dy}A{rx},{ry} {rot} 1 0 {x+dx},{y+dy}A{rx},{ry} {rot} 1 0 {x-dx},{y-dy}Z"
def polar(r, a): return f"{math.cos(a)*r},{math.sin(a)*r}"
def snow():
    d = ""
    for deg in (0, 60, 120):
        a = math.radians(deg); q = lambda r, o: polar(r, a + o)
        d += f"M{q(-46,0)}L{q(46,0)}M{q(44,.3)}L{q(26,0)}L{q(44,-.3)}M{q(-44,.3)}L{q(-26,0)}L{q(-44,-.3)}"
    return d
gear = "M" + "L".join(polar(r, (i + o) * math.tau / 9) for i in range(9) for o, r in ((-.3, 36), (-.2, 48), (.2, 48), (.3, 36))) + "Z" + circ(0, 0, 15)
wave = "".join(f"M-46,{y}q11.5,-16 23,0q11.5,16 23,0q11.5,-16 23,0q11.5,16 23,0" for y in (-22, 0, 22))

# a string is a filled part, (width, path) is a stroked one
SYMS = {
    "crescent": ["M18,-44A46,46 0 1 0 18,44A48,48 0 0 1 18,-44Z"],
    "heart": ["M0,42C-66,0 -40,-48 0,-18C40,-48 66,0 0,42Z"],
    "tree": ["M-6,10H6V46H-6Z", circ(0, -22, 23), circ(-20, -2, 19), circ(20, -2, 19)],
    "pine": ["M0,-48L20,-18H10L27,8H14L34,32H6V46H-6V32H-34L-14,8H-27L-10,-18H-20Z"],
    "leaf": ["M0,-48C34,-22 34,14 4,30V46H-4V30C-34,14 -34,-22 0,-48Z"],
    "flower": [ell(math.cos(math.radians(a)) * 27, math.sin(math.radians(a)) * 27, 20, 12, a) for a in range(-90, 270, 60)] + [circ(0, 0, 11)],
    "wheat": [(5, "M0,-20V46"), ell(0, -36, 13, 7, 90)] + [e for y in (-20, -2, 16) for e in (ell(-13, y, 13, 6.5, 48), ell(13, y, 13, 6.5, -48))],
    "mountain": ["M-48,34L-17,-32L-2,-3L14,-24L48,34Z"],
    "wave": [(9, wave)],
    "anchor": [(7, circ(0, -35, 9)), (8, "M0,-25V40M-19,-12H19M-38,10C-36,34 -16,42 0,42C16,42 36,34 38,10")],
    "sword": ["M0,-50L7,-39V14H-7V-39Z", "M-21,14H21V22H-21Z", "M-4,22H4V39H-4Z", circ(0, 43, 6)],
    "axe": ["M-4,-46H4V46H-4Z", "M4,-36C14,-37 22,-42 27,-47C36,-32 36,-10 27,5C22,0 14,-5 4,-6Z", "M-4,-36C-14,-37 -22,-42 -27,-47C-36,-32 -36,-10 -27,5C-22,0 -14,-5 -4,-6Z"],
    "gear": [gear],
    "hammer": ["M-5,-16H5V46H-5Z", "M-30,-42H22L32,-29L22,-16H-30Z"],
    "key": [(9, circ(0, -26, 16)), "M-5,-10H5V46H-5Z", "M5,28H20V38H5Z", "M5,12H15V21H5Z"],
    "crown": ["M-38,18L-46,-24L-22,0L0,-36L22,0L46,-24L38,18Z", "M-38,24H38V34H-38Z", circ(0, -40, 5), circ(-46, -28, 5), circ(46, -28, 5)],
    "tower": ["M-30,46V-20H-36V-46H-20V-36H-8V-46H8V-36H20V-46H36V-20H30V46H10V22A10,10 0 0 0 -10,22V46Z"],
    "eagle": ["M0,-42C7,-42 10,-36 9,-30L16,-26L9,-23C9,-17 11,-15 15,-18L30,-34L48,-40L45,-24L40,-17L41,-8L33,-5L33,5L25,5L22,13L12,11L10,20L19,40L7,34L0,47L-7,34L-19,40L-10,20L-12,11L-22,13L-25,5L-33,5L-33,-5L-41,-8L-40,-17L-45,-24L-48,-40L-30,-34L-15,-18C-11,-15 -9,-17 -9,-23C-9,-35 -7,-42 0,-42Z"],
    "cat": ["M-38,-42L-17,-27C-6,-31 6,-31 17,-27L38,-42L40,4C40,28 20,42 0,42C-20,42 -40,28 -40,4Z" + circ(-15, 0, 6) + circ(15, 0, 6) + "M-6,15H6L0,22Z"],
    "paw": ["M0,2C16,2 28,18 26,31C24,44 10,38 0,38C-10,38 -24,44 -26,31C-28,18 -16,2 0,2Z", ell(-34, -4, 9, 12, -25), ell(34, -4, 9, 12, 25), ell(-13, -26, 9, 14, -8), ell(13, -26, 9, 14, 8)],
    "fish": ["M-46,-22L-26,-4C-10,-28 26,-26 46,0C26,26 -10,28 -26,4L-46,22C-40,8 -40,-8 -46,-22Z" + circ(28, -5, 4)],
    "bolt": ["M10,-48L-28,8H-4L-12,48L28,-10H4Z"],
    "book": ["M-3,-26C-16,-36 -32,-36 -46,-32V28C-32,24 -16,24 -3,34Z", "M3,-26C16,-36 32,-36 46,-32V28C32,24 16,24 3,34Z"],
    "snow": [(6, snow())],
}
SHIELDS = {  # on a 100x120 sheet
    "heater": "M4,4H96V56C96,88 72,106 50,117C28,106 4,88 4,56Z",
    "french": "M4,4H96V92C96,104 88,106 76,106C62,106 54,109 50,117C46,109 38,106 24,106C12,106 4,104 4,92Z",
    "swiss": "M4,6C20,12 36,10 50,3C64,10 80,12 96,6C93,40 98,54 95,72C91,96 70,108 50,117C30,108 9,96 5,72C2,54 7,40 4,6Z",
    "round": "M4,4H96V68A46,46 0 0 1 4,68Z",
    "oval": "M50,3C82,3 96,28 96,60C96,92 82,117 50,117C18,117 4,92 4,60C4,28 18,3 50,3Z",
}

def lines(d):
    for sub in parse_path(d).continuous_subpaths():
        pts = []
        for seg in sub:
            n = 1 if type(seg).__name__ == "Line" else 48
            pts += [seg.point(i / n) for i in range(n)]
        yield [(p.real, p.imag) for p in pts + [sub[-1].end]]
def area(part):
    if isinstance(part, tuple):
        return unary_union([LineString(l).buffer(part[0] / 2, quad_segs=24) for l in lines(part[1])])
    out = Polygon()
    for l in lines(part): out = out.symmetric_difference(Polygon(l))  # even-odd, like the game
    return out
def path(shape, dx, dy):
    shape = shape.simplify(0.015)
    ring = lambda r: "M" + "L".join(f"{x+dx:.2f} {y+dy:.2f}" for x, y in r.coords[:-1]) + "Z"
    return "".join(ring(r) for g in getattr(shape, "geoms", [shape]) for r in (g.exterior, *g.interiors))

out = [{"id": "deanara-" + k, "cat": "deanara", "d": path(unary_union([area(p) for p in v]), 50, 50), "box": 100, "eo": True} for k, v in SYMS.items()]
out += [{"id": f"deanara-{k}-shield", "cat": "deanara", "d": path(area(v), 10, 0), "box": 120} for k, v in SHIELDS.items()]
dst = pathlib.Path(__file__).parent.parent / "app/src/main/assets/www/deanara.js"
dst.write_text("// generated by tools/gen-deanara.py, don't edit\nexport const DEANARA = " + json.dumps(out, separators=(",", ":")) + ";\n")
print(len(out), "shapes", dst.stat().st_size, "bytes")
