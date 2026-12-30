// the model: what a nation is, how its flag turns into svg, and how untrusted input gets cleaned.
// no dom in here, so node can test it.
import { SYMS } from "./icons.js";
import { DEANARA } from "./deanara.js";

export const H = 600; // flags are always drawn 600 units tall
let uidN = 0;
const uid = () => "u" + ++uidN;
export const rnd = (n) => Math.floor(Math.random() * n);
export const pick = (a) => a[rnd(a.length)];
export const newId = () => Date.now().toString(36) + Math.random().toString(36).slice(2, 8);
export const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const f = (n) => +n.toFixed(2);

// ---------- symbols ----------
const star = (n, inner, rot = 0) => {
  let d = "";
  for (let i = 0; i < n * 2; i++) {
    const a = (Math.PI * i) / n - Math.PI / 2 + rot, r = i % 2 ? 50 * inner : 50;
    d += (i ? "L" : "M") + f(50 + r * Math.cos(a)) + " " + f(50 + r * Math.sin(a));
  }
  return d + "Z";
};
const circle = (r, cx = 50, cy = 50) => `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0Z`;
const poly = (n, rot = 0) => star(n / 1, Math.cos(Math.PI / n), rot);
const plus = (t) => { const a = 50 - t, b = 50 + t; return `M${a} 0H${b}V${a}H100V${b}H${b}V100H${a}V${b}H0V${a}H${a}Z`; };
const rays = (n, r0, r1, w) => {
  let d = "";
  for (let i = 0; i < n; i++) {
    const a = (2 * Math.PI * i) / n - Math.PI / 2, p = (r, o) => f(50 + r * Math.cos(a + o)) + " " + f(50 + r * Math.sin(a + o));
    d += `M${p(r0, -w)}L${p(r1, 0)}L${p(r0, w)}Z`;
  }
  return d;
};
const wheel = (n) => {
  let d = circle(50) + circle(43) + circle(9);
  for (let i = 0; i < n; i++) {
    const a = (2 * Math.PI * i) / n, c = Math.cos(a), s = Math.sin(a), p = (r, o) => f(50 + r * c - o * s) + " " + f(50 + r * s + o * c);
    d += `M${p(7, -0.6)}L${p(26, -1.8)}L${p(44, 0)}L${p(26, 1.8)}L${p(7, 0.6)}Z`;
  }
  return d;
};
const shapes = [
  ["star", star(5, 0.382)], ["star 4", star(4, 0.36)], ["star 6", star(6, 0.577)], ["star 7", star(7, 0.45)],
  ["star 8", star(8, 0.55)], ["star 12", star(12, 0.6)], ["star 16", star(16, 0.62)], ["starburst", star(24, 0.78)],
  ["disc", circle(50)], ["ring", circle(50) + circle(36), 1], ["crescent", "M71 10A46 46 0 1 0 71 90A37 37 0 1 1 71 10Z"],
  ["sun", circle(24) + rays(16, 28, 50, 0.13)], ["sun big", circle(30) + rays(12, 35, 50, 0.2)], ["wheel", wheel(24), 1],
  ["square", "M6 6H94V94H6Z"], ["diamond", "M50 0L88 50L50 100L12 50Z"], ["triangle", "M50 6L100 94H0Z"], ["hexagon", poly(6)],
  ["bar", "M0 40H100V60H0Z"], ["cross", plus(14)], ["cross fat", plus(17)],
  ["latin cross", "M42 0H58V26H84V42H58V100H42V42H16V26H42Z"],
  ["maltese", "M50 44L32 0L50 9L68 0L50 44L100 32L91 50L100 68L56 50L68 100L50 91L32 100L50 56L0 68L9 50L0 32L44 50Z"],
  ["heart", "M50 94C10 62 0 44 0 28C0 12 12 4 26 4C37 4 46 10 50 20C54 10 63 4 74 4C88 4 100 12 100 28C100 44 90 62 50 94Z"],
  ["shield", "M8 4H92V48C92 74 74 90 50 100C26 90 8 74 8 48Z"],
  ["hexagram", "M50 0L93.3 75H6.7ZM50 14L18.8 68H81.2ZM50 100L6.7 25H93.3ZM50 86L81.2 32H18.8Z"],
  ["triskelion", "M50 50C40 20 62 2 88 12C70 14 60 26 62 44C88 30 108 52 94 76C90 58 76 50 60 58C76 82 58 104 32 92C48 90 58 78 50 60C44 86 14 88 4 64C18 72 34 70 44 56C16 56 4 30 22 10C24 28 34 42 50 50Z"],
];
export const SYMBOLS = new Map();
for (const [name, d, eo] of shapes) SYMBOLS.set(name, { id: name, cat: "shapes", d, box: 100, eo: !!eo });
for (const s of SYMS) SYMBOLS.set(s.id, { ...s, box: 512 });
for (const s of DEANARA) SYMBOLS.set(s.id, s);
export const CATS = ["shapes", "animals", "nature", "things", "deanara"];
export const symPath = (id) => {
  const s = SYMBOLS.get(id) ?? SYMBOLS.get("star");
  return `<path d="${s.d}"${s.eo ? ' fill-rule="evenodd"' : ""} transform="scale(${1 / s.box}) translate(${-s.box / 2} ${-s.box / 2})"/>`;
};

// ---------- fields: the big shapes that make up a layout ----------
// p: [label, min, max, step, default]
const thick = (d) => ["thickness", 0.02, 0.8, 0.01, d], edge = ["edge width", 0, 0.2, 0.005, 0];
const rect = (x, y, w, h, c) => (c === "none" ? "" : `<rect x="${f(x)}" y="${f(y)}" width="${f(w)}" height="${f(h)}" fill="${c}"/>`);
const strokes = (d, l, h) => {
  const t = h * l.p.thick, e = h * l.p.edge, s = (c, w) => (c === "none" ? "" : `<path d="${d}" fill="none" stroke="${c}" stroke-width="${f(w)}" stroke-linecap="square" stroke-miterlimit="10"/>`);
  return (e ? s(l.colors[1], t + 2 * e) : "") + s(l.colors[0], t);
};
const shaped = (d, l, h) => {
  const e = h * l.p.edge;
  return `<path d="${d}" fill="${l.colors[0]}"${e ? ` stroke="${l.colors[1]}" stroke-width="${f(2 * e)}" stroke-miterlimit="10" paint-order="stroke"` : ""}/>`;
};
const bands = (l, size, put) => {
  const n = l.p.n, ws = Array.from({ length: n }, (_, i) => l.weights?.[i % l.colors.length] ?? 1), sum = ws.reduce((a, b) => a + b, 0);
  let at = 0, out = "";
  // a hair of overlap hides the antialiasing seams between bands
  ws.forEach((w, i) => { const s = (size * w) / sum; out += put(at, s + (i < n - 1 ? 0.6 : 0), l.colors[i % l.colors.length]); at += s; });
  return out;
};
const stripesP = { n: ["stripes", 1, 24, 1, 3] };
export const FIELDS = {
  solid: { name: "solid", colors: 1, p: {}, draw: (l, w, h) => rect(0, 0, w, h, l.colors[0]) },
  hstripes: { name: "stripes across", colors: [1, 12], bands: 1, p: stripesP, draw: (l, w, h) => bands(l, h, (y, s, c) => rect(0, y, w, s, c)) },
  vstripes: { name: "stripes down", colors: [1, 12], bands: 1, p: stripesP, draw: (l, w, h) => bands(l, w, (x, s, c) => rect(x, 0, s, h, c)) },
  cross: { name: "cross", colors: 2, p: { thick: thick(0.2), edge, pos: ["position", 0.1, 0.9, 0.01, 0.5] }, draw: (l, w, h) => strokes(`M${f(w * l.p.pos)} 0V${h}M0 ${h / 2}H${f(w)}`, l, h) },
  saltire: { name: "saltire", colors: 2, p: { thick: thick(0.2), edge }, draw: (l, w, h) => strokes(`M0 0L${f(w)} ${h}M${f(w)} 0L0 ${h}`, l, h) },
  band: { name: "diagonal band", colors: 2, p: { thick: thick(0.25), edge, flip: ["flip", 0, 1, 1, 0] }, draw: (l, w, h) => strokes(l.p.flip ? `M0 0L${f(w)} ${h}` : `M0 ${h}L${f(w)} 0`, l, h) },
  split: { name: "diagonal split", colors: 2, p: { flip: ["flip", 0, 1, 1, 0] }, draw: (l, w, h) => rect(0, 0, w, h, l.colors[0]) + (l.colors[1] === "none" ? "" : `<path d="${l.p.flip ? `M0 0V${h}H${f(w)}Z` : `M0 ${h}H${f(w)}V0Z`}" fill="${l.colors[1]}"/>`) },
  triangle: { name: "hoist triangle", colors: 2, p: { depth: ["depth", 0.1, 2, 0.01, 0.866], base: ["height", 0.2, 1, 0.01, 1], edge }, draw: (l, w, h) => shaped(`M0 ${f((h * (1 - l.p.base)) / 2)}L${f(h * l.p.depth)} ${h / 2}L0 ${f((h * (1 + l.p.base)) / 2)}Z`, l, h) },
  pile: { name: "top triangle", colors: 2, p: { depth: ["depth", 0.1, 1, 0.01, 0.7], edge, flip: ["flip", 0, 1, 1, 0] }, draw: (l, w, h) => shaped(l.p.flip ? `M0 ${h}H${f(w)}L${f(w / 2)} ${f(h - h * l.p.depth)}Z` : `M0 0H${f(w)}L${f(w / 2)} ${f(h * l.p.depth)}Z`, l, h) },
  pall: { name: "pall", colors: 2, p: { thick: thick(0.2), edge, pos: ["position", 0.1, 0.9, 0.01, 0.5] }, draw: (l, w, h) => strokes(`M0 0L${f(w * l.p.pos)} ${h / 2}L0 ${h}M${f(w * l.p.pos)} ${h / 2}H${f(w)}`, l, h) },
  lozenge: { name: "lozenge", colors: 2, p: { size: ["size", 0.2, 1, 0.01, 0.85], edge }, draw: (l, w, h) => { const s = l.p.size, m = (h * (1 - s)) / 2; return shaped(`M${f(w / 2)} ${f(m)}L${f(w - m)} ${h / 2}L${f(w / 2)} ${f(h - m)}L${f(m)} ${h / 2}Z`, l, h); } },
  border: { name: "border", colors: 1, p: { thick: ["thickness", 0.01, 0.4, 0.01, 0.1] }, draw: (l, w, h) => { const t = h * l.p.thick; return `<path fill-rule="evenodd" fill="${l.colors[0]}" d="M0 0H${f(w)}V${h}H0ZM${f(t)} ${f(t)}V${f(h - t)}H${f(w - t)}V${f(t)}Z"/>`; } },
  quarters: { name: "quarters", colors: 4, p: {}, draw: (l, w, h) => [0, 1, 2, 3].map((i) => rect((i % 2) * w / 2, (i >> 1) * h / 2, w / 2, h / 2, l.colors[i])).join("") },
  checker: { name: "checkers", colors: 2, p: { cols: ["columns", 1, 24, 1, 6], rows: ["rows", 1, 24, 1, 4] }, draw: (l, w, h) => {
    const cw = w / l.p.cols, ch = h / l.p.rows; let d = "";
    for (let y = 0; y < l.p.rows; y++) for (let x = y % 2 ? 0 : 1; x < l.p.cols; x += 2) d += `M${f(x * cw)} ${f(y * ch)}h${f(cw)}v${f(ch)}h${f(-cw)}Z`;
    return rect(0, 0, w, h, l.colors[0]) + `<path d="${d}" fill="${l.colors[1]}"/>`;
  } },
  sunburst: { name: "sunburst", colors: 2, p: { n: ["rays", 2, 32, 1, 8], x: ["center x", 0, 1, 0.01, 0.5], y: ["center y", 0, 1, 0.01, 0.5], rot: ["turn", 0, 90, 1, 0] }, draw: (l, w, h) => {
    const R = (w + h) * 1.5, cx = w * l.p.x, cy = h * l.p.y, st = Math.PI / l.p.n; let d = "";
    for (let i = 0; i < l.p.n; i++) {
      const a = 2 * i * st - Math.PI / 2 - st / 2 + (l.p.rot * Math.PI) / 180, m = a + st / 2, pt = (b) => `L${f(cx + R * Math.cos(b))} ${f(cy + R * Math.sin(b))}`;
      d += `M${f(cx)} ${f(cy)}${pt(a)}${pt(m)}${pt(a + st)}Z`;
    }
    return rect(0, 0, w, h, l.colors[1]) + `<path d="${d}" fill="${l.colors[0]}"/>`;
  } },
  serration: { name: "zigzag", colors: 2, p: { n: ["teeth", 1, 20, 1, 5], pos: ["position", 0.05, 0.9, 0.01, 0.3], depth: ["depth", 0, 0.5, 0.01, 0.12] }, draw: (l, w, h) => {
    const x = w * l.p.pos, t = h / l.p.n; let d = `M0 0H${f(x)}`;
    for (let i = 0; i < l.p.n; i++) d += `L${f(x + w * l.p.depth)} ${f(t * (i + 0.5))}L${f(x)} ${f(t * (i + 1))}`;
    return rect(0, 0, w, h, l.colors[1]) + `<path d="${d}H0Z" fill="${l.colors[0]}"/>`;
  } },
  waves: { name: "waves", colors: [1, 6], p: { n: ["bands", 1, 12, 1, 4], level: ["water level", 0, 0.95, 0.01, 0.55], waves: ["waves", 1, 12, 1, 4], amp: ["wave height", 0, 0.1, 0.005, 0.025] }, draw: (l, w, h) => {
    const top = h * l.p.level, s = (h - top) / l.p.n, a = h * l.p.amp, q = w / l.p.waves / 4; let out = "";
    for (let i = 0; i < l.p.n; i++) {
      const y = top + s * i; let d = `M0 ${f(y)}`;
      for (let k = 0; k < l.p.waves; k++) d += `q${f(q)} ${f(-2 * a)} ${f(2 * q)} 0t${f(2 * q)} 0`;
      const c = l.colors[i % l.colors.length];
      if (c !== "none") out += `<path d="${d}V${h}H0Z" fill="${c}"/>`;
    }
    return out;
  } },
  gradient: { name: "gradient", colors: [2, 5], p: { rot: ["angle", 0, 360, 5, 90] }, draw: (l, w, h) => {
    const id = uid(), a = (l.p.rot * Math.PI) / 180, x = Math.cos(a) / 2, y = Math.sin(a) / 2;
    return `<linearGradient id="${id}" x1="${f(0.5 - x)}" y1="${f(0.5 - y)}" x2="${f(0.5 + x)}" y2="${f(0.5 + y)}">${l.colors.map((c, i) => `<stop offset="${f(i / (l.colors.length - 1))}" stop-color="${c === "none" ? "#fff" : c}"${c === "none" ? ' stop-opacity="0"' : ""}/>`).join("")}</linearGradient><rect width="${f(w)}" height="${h}" fill="url(#${id})"/>`;
  } },
  union: { name: "union jack", colors: 3, p: {}, draw: (l, w, h) => {
    const id = uid(), u = h / 30, W = f(w), cx = f(w / 2), cy = h / 2, [b, wh, r] = l.colors, x = `M0 0L${W} ${h}M${W} 0L0 ${h}`, c = `M${cx} 0V${h}M0 ${cy}H${W}`;
    return `<clipPath id="${id}"><path d="M${cx} ${cy}H${W}V${h}ZM${cx} ${cy}V${h}H0ZM${cx} ${cy}H0V0ZM${cx} ${cy}V0H${W}Z"/></clipPath>` + rect(0, 0, w, h, b) +
      `<g fill="none"><path d="${x}" stroke="${wh}" stroke-width="${6 * u}"/><path d="${x}" stroke="${r}" stroke-width="${4 * u}" clip-path="url(#${id})"/><path d="${c}" stroke="${wh}" stroke-width="${10 * u}"/><path d="${c}" stroke="${r}" stroke-width="${6 * u}"/></g>`;
  } },
};
export const REGION = { x: [0, 1], y: [0, 1], w: [0.05, 1], h: [0.05, 1] };

// ---------- layers ----------
export const FONTS = { sans: "sans-serif", serif: "serif", condensed: "sans-serif-condensed, 'Arial Narrow', sans-serif", mono: "monospace", script: "cursive" };
export const field = (kind, colors, p = {}, extra = {}) => {
  const F = FIELDS[kind], d = {};
  for (const k in F.p) d[k] = p[k] ?? F.p[k][4];
  if (F.bands && p.n == null) d.n = colors.length;
  return { id: newId(), t: "field", kind, colors: [...colors], p: d, ...extra };
};
export const symbol = (sym, x, y, size, fill, extra = {}) => ({ id: newId(), t: "symbol", sym, x, y, size, rot: 0, fill, stroke: "none", sw: 0.04, op: 1, flip: 0, rep: null, ...extra });
export const text = (str, x, y, size, fill, extra = {}) => ({ id: newId(), t: "text", text: str, font: "sans", bold: 1, gap: 0, x, y, size, rot: 0, fill, stroke: "none", sw: 0.04, op: 1, flip: 0, ...extra });
export const REP = { n: [2, 60], r: [0.02, 1], cols: [1, 14], rows: [1, 14], gx: [0.01, 0.5], gy: [0.01, 0.5] };
export const ring = (n, r, up = 1) => ({ m: "ring", n, r, up });
export const grid = (cols, rows, gx, gy, stag = 0) => ({ m: "grid", cols, rows, gx, gy, stag });

const canton = (w, h) => ({ box: { x: 0, y: 0, w, h } });
const layerBody = (l, W, images) => {
  if (l.t === "field") {
    // sides on the flag's edge bleed 2 units past it, so lower layers can't show as a hairline there
    const b = l.box ?? { x: 0, y: 0, w: 1, h: 1 }, B = 2, x0 = b.x <= 0 ? -B : W * b.x, y0 = b.y <= 0 ? -B : H * b.y;
    const x1 = b.x + b.w >= 1 ? W + B : W * (b.x + b.w), y1 = b.y + b.h >= 1 ? H + B : H * (b.y + b.h), w = f(x1 - x0), h = f(y1 - y0);
    return `<svg x="${f(x0)}" y="${f(y0)}" width="${w}" height="${h}">${FIELDS[l.kind].draw(l, w, h)}</svg>`;
  }
  const s = l.size * H;
  if (l.t === "image") {
    const src = images?.[l.img]; if (!src) return "";
    return `<image href="${esc(src)}" x="${f((-s * l.ar) / 2)}" y="${f(-s / 2)}" width="${f(s * l.ar)}" height="${f(s)}"/>`;
  }
  if (l.t === "text") return `<text font-size="${f(s)}" font-family="${FONTS[l.font]}" font-weight="${l.bold ? 700 : 400}" letter-spacing="${f(l.gap * s)}" text-anchor="middle" dy="0.36em">${esc(l.text)}</text>`;
  const one = `<g transform="scale(${f(s)})">${symPath(l.sym)}</g>`, r = l.rep;
  if (!r) return one;
  let out = "";
  if (r.m === "ring") for (let i = 0; i < r.n; i++) {
    const a = (360 * i) / r.n;
    out += `<g transform="rotate(${f(a)}) translate(0 ${f(-r.r * H)})${r.up ? ` rotate(${f(-a)})` : ""}">${one}</g>`;
  } else for (let y = 0; y < r.rows; y++) {
    const n = r.stag && y % 2 ? Math.max(1, r.cols - 1) : r.cols;
    for (let x = 0; x < n; x++) out += `<g transform="translate(${f((x - (n - 1) / 2) * r.gx * H)} ${f((y - (r.rows - 1) / 2) * r.gy * H)})">${one}</g>`;
  }
  return out;
};
const layerSvg = (l, W, images) => {
  if (l.hide) return "";
  const body = layerBody(l, W, images);
  if (l.t === "field") return `<g data-id="${l.id}">${body}</g>`;
  // stroke width is relative to the symbol; vector-effect would break exports at other sizes
  const st = l.stroke && l.stroke !== "none" && l.sw ? ` stroke="${l.stroke}" stroke-linejoin="round" paint-order="stroke" stroke-width="${f(l.t === "text" ? l.sw * l.size * H : l.sw * (SYMBOLS.get(l.sym)?.box ?? 100))}"` : "";
  return `<g data-id="${l.id}" data-item="1" transform="translate(${f(l.x * W)} ${f(l.y * H)}) rotate(${f(l.rot)})${l.flip ? " scale(-1 1)" : ""}"${l.t === "image" ? "" : ` fill="${l.fill}"${st}`}${l.op < 1 ? ` opacity="${l.op}"` : ""}>${body}</g>`;
};
export const flagW = (fl) => (H * fl.ratio[1]) / fl.ratio[0];
export const CUTS = {
  rect: null,
  swallowtail: (w) => `M0 0H${f(w)}L${f(w - H * 0.35)} ${H / 2}L${f(w)} ${H}H0Z`,
  pennant: (w) => `M0 0L${f(w)} ${H / 2}L0 ${H}Z`,
  "tapered tail": (w) => `M0 0L${f(w)} ${H * 0.15}L${f(w - H * 0.3)} ${H / 2}L${f(w)} ${H * 0.85}L0 ${H}Z`,
  banner: (w) => `M0 0H${f(w)}V${f(H * 0.82)}L${f(w / 2)} ${H}L0 ${f(H * 0.82)}Z`,
};
// inner markup in a flagW x 600 box
export const flagInner = (n) => {
  const W = flagW(n.flag), cut = CUTS[n.flag.cut]?.(W), id = uid();
  const body = n.flag.layers.map((l) => layerSvg(l, W, n.images)).join("");
  const d = cut ?? `M0 0H${f(W)}V${H}H0Z`;
  return `<clipPath id="${id}"><path d="${d}"/></clipPath><g clip-path="url(#${id})">${body}</g>`;
};
export const flagSvg = (n, px) => {
  const W = f(flagW(n.flag));
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${H}"${px ? ` width="${px}" height="${Math.round((px * H) / W)}"` : ""}>${flagInner(n)}</svg>`;
};

// ---------- colors ----------
export const isHex = (c) => typeof c === "string" && /^#[0-9a-f]{6}$/i.test(c);
export const lum = (c) => {
  if (!isHex(c)) return 1;
  const v = [1, 3, 5].map((i) => { const x = parseInt(c.slice(i, i + 2), 16) / 255; return x <= 0.04045 ? x / 12.92 : ((x + 0.055) / 1.055) ** 2.4; });
  return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
};
export const contrast = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
const slots = (l) => (l.t === "field" ? l.colors.map((c, i) => [l.colors, i]).filter(([, i]) => !(l.p.edge === 0 && i === 1)) : l.t === "image" ? [] : [[l, "fill"], ...(l.stroke !== "none" ? [[l, "stroke"]] : [])]);
export const usedColors = (fl) => [...new Set(fl.layers.filter((l) => !l.hide).flatMap((l) => slots(l).map(([o, k]) => o[k])).filter((c) => c !== "none"))];
export const recolor = (fl, map) => { for (const l of fl.layers) for (const [o, k] of slots(l)) if (map[o[k]]) o[k] = map[o[k]]; };
export const SWATCHES = ["#ffffff", "#f4e9d0", "#ffd100", "#f2a900", "#ff6f1f", "#e4002b", "#c8102e", "#8c1d40", "#f58fb4", "#7a3e9d", "#3a2a78", "#00205b", "#0039a6", "#0072ce", "#5cb8e6", "#00a3ad", "#007a3d", "#00573f", "#78be20", "#7a4a23", "#9aa0a6", "#4a4f57", "#111111"];
export const PALETTES = [
  ["#00205b", "#ffffff", "#c8102e"], ["#007a3d", "#ffd100", "#e4002b"], ["#111111", "#c8102e", "#ffd100"], ["#0072ce", "#ffd100", "#ffffff"],
  ["#5cb8e6", "#ffffff", "#ffd100"], ["#00573f", "#f4e9d0", "#f2a900"], ["#8c1d40", "#f4e9d0", "#00205b"], ["#3a2a78", "#ffd100", "#ffffff"],
  ["#00a3ad", "#ffffff", "#ff6f1f"], ["#111111", "#ffffff", "#0072ce"], ["#ff6f1f", "#ffffff", "#007a3d"], ["#f58fb4", "#ffffff", "#5cb8e6"],
  ["#c8102e", "#ffffff", "#111111"], ["#78be20", "#00205b", "#ffffff"], ["#7a4a23", "#f4e9d0", "#00573f"], ["#7a3e9d", "#f4e9d0", "#111111"],
];

// ---------- layouts: a = background, b/c = the other colors. spot = where a symbol looks good ----------
const L = (name, make, spot) => ({ name, make, spot });
const S = (c) => field("solid", [c]);
export const LAYOUTS = [
  L("solid", (a) => [S(a)], [0.5, 0.5, 0.55, 0]),
  L("tribar", (a, b, c) => [field("hstripes", [a, b, c])], [0.5, 0.5, 0.26, 1]),
  L("tricolor", (a, b, c) => [field("vstripes", [a, b, c])], [0.5, 0.5, 0.36, 1]),
  L("bicolor", (a, b) => [field("hstripes", [a, b])]),
  L("vertical bicolor", (a, b) => [field("vstripes", [a, b])]),
  L("wide middle", (a, b) => [field("hstripes", [a, b, a], {}, { weights: [1, 2, 1] })], [0.5, 0.5, 0.36, 1]),
  L("pale", (a, b) => [field("vstripes", [a, b, a], {}, { weights: [1, 2, 1] })], [0.5, 0.5, 0.5, 1]),
  L("fimbriated", (a, b, c) => [field("hstripes", [a, b, c, b, a], {}, { weights: [6, 1, 6, 1, 6] })], [0.5, 0.5, 0.24, 2]),
  L("nordic", (a, b) => [S(a), field("cross", [b, b], { pos: 0.37 })]),
  L("nordic edged", (a, b, c) => [S(a), field("cross", [c, b], { pos: 0.37, thick: 0.13, edge: 0.06 })]),
  L("cross", (a, b) => [S(a), field("cross", [b, b])]),
  L("saltire", (a, b) => [S(a), field("saltire", [b, b])]),
  L("saltire edged", (a, b, c) => [S(a), field("saltire", [c, b], { thick: 0.14, edge: 0.05 })]),
  L("triangle", (a, b, c) => [field("hstripes", [b, a]), field("triangle", [c, c])], [0.19, 0.5, 0.26, 2]),
  L("triangle stripes", (a, b, c) => [field("hstripes", [a, b, a, b, a]), field("triangle", [c, c])], [0.19, 0.5, 0.26, 2]),
  L("canton", (a, b) => [S(a), field("solid", [b], {}, canton(0.4, 0.5))], [0.2, 0.25, 0.34, 1]),
  L("canton stripes", (a, b, c) => [field("hstripes", [a, b], { n: 9 }), field("solid", [c], {}, canton(0.42, 0.5555))], [0.21, 0.278, 0.36, 2]),
  L("hoist band", (a, b) => [S(a), field("solid", [b], {}, canton(0.3, 1))], [0.15, 0.5, 0.3, 1]),
  L("diagonal", (a, b) => [field("split", [a, b])]),
  L("diagonal band", (a, b, c) => [field("split", [a, c]), field("band", [b, b])]),
  L("sunburst", (a, b) => [field("sunburst", [b, a])], [0.5, 0.5, 0.4, 0]),
  L("rising sun", (a, b, c) => [field("sunburst", [b, a], { n: 12, y: 1 }), symbol("disc", 0.5, 1, 0.6, c)]),
  L("pall", (a, b, c) => [field("hstripes", [a, c]), field("pall", [b, b])]),
  L("quarters", (a, b) => [field("quarters", [a, b, b, a])]),
  L("checkers", (a, b) => [field("checker", [a, b])]),
  L("border", (a, b) => [S(a), field("border", [b])], [0.5, 0.5, 0.5, 0]),
  L("lozenge", (a, b) => [S(a), field("lozenge", [b, b])], [0.5, 0.5, 0.4, 1]),
  L("zigzag", (a, b) => [field("serration", [b, a])], [0.7, 0.5, 0.4, 0]),
  L("pile", (a, b) => [S(a), field("pile", [b, b])], [0.5, 0.26, 0.3, 1]),
  L("sea", (a, b, c) => [S(a), field("waves", [b, c])], [0.5, 0.3, 0.4, 0]),
  L("gradient", (a, b) => [field("gradient", [a, b])], [0.5, 0.5, 0.5, 0]),
];

// ---------- nations ----------
export const FACTS = [["official", "official name"], ["motto", "motto"], ["capital", "capital"], ["government", "government"], ["leader", "leader"], ["language", "language"], ["currency", "currency"], ["population", "population"], ["founded", "founded"], ["anthem", "anthem"], ["demonym", "people are called"], ["animal", "national animal"], ["dish", "national dish"]];
export const TERRAINS = ["island", "archipelago", "inland", "bedroom"];
export const CARDS = ["poster", "passport", "stamp"];
export const THEMES = ["night", "paper", "flag"];
export const nation = (name = "", flag) => ({
  id: newId(), v: 1, at: Date.now(), name, info: {}, lore: "", images: {},
  flag: { ratio: [2, 3], cut: "rect", layers: [S("#ffffff")], ...flag },
  map: { seed: rnd(1e6), terrain: "island", x: 0.5, y: 0.5 }, card: { kind: "poster", theme: "night" },
});
const shuffled = (a) => { a = [...a]; for (let i = a.length - 1; i > 0; i--) { const j = rnd(i + 1); [a[i], a[j]] = [a[j], a[i]]; } return a; };
export const randomFlag = () => {
  const lay = pick(LAYOUTS), pal = shuffled(pick(PALETTES)), layers = lay.make(...pal), s = lay.spot;
  if (s && Math.random() < 0.7) {
    const bg = pal[s[3]], fill = [...pal].sort((a, b) => contrast(b, bg) - contrast(a, bg))[0], [x, y, size] = s;
    const simple = ["star", "star 7", "star 8", "crescent", "sun", "sun big", "disc", "maltese"];
    const id = Math.random() < 0.55 ? pick(simple) : pick(SYMS.filter((s) => s.id !== "hammer-sickle")).id, r = Math.random();
    layers.push(r < 0.15 ? symbol(pick(["star", "disc", "star 4"]), x, y, size * 0.2, fill, { rep: ring(5 + rnd(8), size * 0.4) }) : symbol(id, x, y, size, fill));
  }
  return { ratio: pick([[2, 3], [2, 3], [3, 5], [1, 2]]), cut: "rect", layers };
};
const A = ["al", "bor", "cor", "dra", "el", "fen", "gra", "hel", "ist", "kar", "lum", "mor", "nor", "os", "pel", "quen", "rav", "sel", "tor", "ul", "val", "wen", "yr", "zan"];
const B = ["a", "e", "i", "o", "u", "ae", "ia"], C = ["land", "ia", "stan", "mark", "ovia", "ria", "heim", "onia", "avia", "mere"];
export const randomName = () => { const s = pick(A) + (Math.random() < 0.6 ? pick(B) + pick(A).slice(0, 2) : "") + pick(C); return s.replace(/(.)\1\1+/g, "$1$1").replace(/([aeiou])\1/g, "$1"); };
const GOV = ["absolute monarchy", "constitutional monarchy", "federal republic", "people's republic", "elective dictatorship", "rule by committee", "council of cats", "direct democracy", "parliament of two"];
const OFF = { "absolute monarchy": "kingdom of", "constitutional monarchy": "united kingdom of", "federal republic": "federal republic of", "people's republic": "people's republic of" };
export const randomInfo = (name) => {
  const n = name || randomName(), gov = pick(GOV), stem = n.replace(/(land|ia|stan|mark|heim|mere|a|e|o)$/, "") || n;
  return {
    official: `${OFF[gov] ?? pick(["free state of", "commonwealth of", "grand duchy of", "sovereign territory of"])} ${n}`, government: gov,
    motto: pick(["small but loud", "we were here first, probably", "from this room, the world", "strength in snacks", "borders are a mindset", "always almost ready", "united by wifi", "by land, by sea, by couch", "nobody asked, we answered", "in stars we trust"]),
    capital: pick(["new ", "port ", "fort ", "saint ", "upper ", ""]) + stem + pick(["burg", "grad", "ville", "ton", "polis", "haven"]),
    leader: pick(["the founder", "her loudness", "supreme captain", "president for the weekend", "the grand librarian", "a very wise goose"]),
    language: stem + pick(["ish", "ese", "ic"]), currency: pick(["crown", "button", "bottle cap", "shell", "doubloon", "token", "sticker"]),
    population: String(pick([1, 2, 3, 4, 7, 12, 31, 208, 1405])), founded: String(2026 - rnd(30)),
    anthem: pick(["ode to the kettle", "march of the slippers", "our hills are fine", "the long hallway", "wake up, it's independence day"]),
    demonym: stem + pick(["ians", "ers", "ites"]), animal: pick(["goose", "house cat", "snail", "raven", "stag", "crab", "moth"]), dish: pick(["toast", "dumplings", "cold pizza", "potato soup", "pancakes", "instant noodles"]),
  };
};

// ---------- cleaning: share codes and backups come from strangers, so rebuild every value ----------
const num = (v, lo, hi, d) => (typeof v === "number" && Number.isFinite(v) ? Math.min(hi, Math.max(lo, v)) : d);
const str = (v, max) => (typeof v === "string" ? v.slice(0, max) : "");
const col = (c, d = "#ffffff") => (c === "none" ? "none" : isHex(c) ? c.toLowerCase() : d);
const has = (o, k) => typeof k === "string" && Object.hasOwn(o, k);
const obj = (o) => (o && typeof o === "object" ? o : {});
const imgOk = (s) => typeof s === "string" && s.length < 6e6 && /^data:image\/(png|jpeg|webp);base64,[A-Za-z0-9+/=]+$/.test(s);
const cleanLayer = (l, images) => {
  l = obj(l);
  const base = { id: newId(), t: l.t, ...(l.hide ? { hide: 1 } : {}), ...(l.lock ? { lock: 1 } : {}) };
  if (l.t === "field") {
    if (!has(FIELDS, l.kind)) return null;
    const F = FIELDS[l.kind], [lo, hi] = Array.isArray(F.colors) ? F.colors : [F.colors, F.colors], p = {};
    for (const k in F.p) { const [, a, b, step, d] = F.p[k]; p[k] = num(obj(l.p)[k], a, b, d); if (step === 1) p[k] = Math.round(p[k]); }
    const colors = (Array.isArray(l.colors) ? l.colors : []).slice(0, hi).map((c) => col(c));
    while (colors.length < lo) colors.push("#ffffff");
    const out = { ...base, kind: l.kind, colors, p };
    if (F.bands && Array.isArray(l.weights)) out.weights = colors.map((_, i) => num(l.weights[i], 0.25, 12, 1));
    if (l.box) { out.box = {}; for (const k in REGION) out.box[k] = num(l.box[k], ...REGION[k], k === "x" || k === "y" ? 0 : 1); }
    return out;
  }
  Object.assign(base, { x: num(l.x, -0.5, 1.5, 0.5), y: num(l.y, -0.5, 1.5, 0.5), size: num(l.size, 0.02, 4, 0.4), rot: num(l.rot, -360, 360, 0), op: num(l.op, 0.05, 1, 1), flip: l.flip ? 1 : 0 });
  if (l.t === "image") return typeof l.img === "string" && has(images, l.img) ? { ...base, img: l.img, ar: num(l.ar, 0.05, 20, 1) } : null;
  Object.assign(base, { fill: col(l.fill), stroke: col(l.stroke, "none"), sw: num(l.sw, 0, 0.4, 0.04) });
  if (l.t === "text") return { ...base, text: str(l.text, 80), font: has(FONTS, l.font) ? l.font : "sans", bold: l.bold ? 1 : 0, gap: num(l.gap, -0.1, 1, 0) };
  if (l.t !== "symbol" || !SYMBOLS.has(l.sym)) return null;
  let rep = null; const r = l.rep;
  if (r?.m === "ring") rep = ring(Math.round(num(r.n, ...REP.n, 5)), num(r.r, ...REP.r, 0.3), r.up ? 1 : 0);
  if (r?.m === "grid") rep = grid(Math.round(num(r.cols, ...REP.cols, 3)), Math.round(num(r.rows, ...REP.rows, 3)), num(r.gx, ...REP.gx, 0.1), num(r.gy, ...REP.gy, 0.1), r.stag ? 1 : 0);
  return { ...base, sym: l.sym, rep };
};
export const clean = (raw) => {
  const r = obj(raw), fl = obj(r.flag), n = nation(str(r.name, 60));
  if (!Array.isArray(fl.layers)) throw new Error("not a nation");
  for (const [k, v] of Object.entries(obj(r.images)).slice(0, 20)) if (/^[a-z0-9]{1,40}$/.test(k) && imgOk(v)) n.images[k] = v;
  n.flag.layers = fl.layers.slice(0, 80).map((l) => cleanLayer(l, n.images)).filter(Boolean);
  const used = new Set(n.flag.layers.map((l) => l.img));
  for (const k in n.images) if (!used.has(k)) delete n.images[k];
  const q = Array.isArray(fl.ratio) ? fl.ratio : [];
  n.flag.ratio = [num(q[0], 1, 100, 2), num(q[1], 1, 100, 3)];
  if (n.flag.ratio[1] / n.flag.ratio[0] > 4 || n.flag.ratio[1] / n.flag.ratio[0] < 0.25) n.flag.ratio = [2, 3];
  n.flag.cut = has(CUTS, fl.cut) ? fl.cut : "rect";
  for (const [k] of FACTS) { const v = str(obj(r.info)[k], 120); if (v) n.info[k] = v; }
  n.lore = str(r.lore, 2000);
  const m = obj(r.map), c = obj(r.card);
  n.map = { seed: Math.round(num(m.seed, 0, 1e9, 1)), terrain: TERRAINS.includes(m.terrain) ? m.terrain : "island", x: num(m.x, 0, 1, 0.5), y: num(m.y, 0, 1, 0.5) };
  n.card = { kind: CARDS.includes(c.kind) ? c.kind : "poster", theme: THEMES.includes(c.theme) ? c.theme : "night" };
  n.at = num(r.at, 0, 1e14, Date.now());
  return n;
};

// share codes: "mc1." + deflated json in url-safe base64
const pipe = async (bytes, s) => new Uint8Array(await new Response(new Blob([bytes]).stream().pipeThrough(s)).arrayBuffer());
export const b64 = (u8) => { let s = ""; for (let i = 0; i < u8.length; i += 32768) s += String.fromCharCode(...u8.subarray(i, i + 32768)); return btoa(s); };
export const encode = async (n) => {
  const { id, at, ...rest } = n;
  return "mc1." + b64(await pipe(new TextEncoder().encode(JSON.stringify(rest)), new CompressionStream("deflate"))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};
export const decode = async (code) => {
  const m = String(code).replace(/\s+/g, "").match(/mc1\.([\w-]+)/);
  if (!m) throw new Error("no code");
  const bin = Uint8Array.from(atob(m[1].replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
  // read with a cap so a tiny code can't unpack into gigabytes
  const rd = new Blob([bin]).stream().pipeThrough(new DecompressionStream("deflate")).getReader(), parts = []; let size = 0;
  for (;;) { const { done, value } = await rd.read(); if (done) break; size += value.length; if (size > 3e7) { rd.cancel(); throw new Error("too big"); } parts.push(value); }
  return clean(JSON.parse(await new Blob(parts).text()));
};

// ---------- real flags, as starting points ----------
const h3 = (...c) => [field("hstripes", c)], v3 = (...c) => [field("vstripes", c)], W = "#ffffff";
const nordic = (bg, c, e, edge = 0.0625, th = 0.125, pos = 0.364) => [S(bg), field("cross", [c, e ?? c], { pos, thick: th, edge: e ? edge : 0 })];
const T = (name, ratio, layers) => ({ name, ratio, layers });
export const TEMPLATES = [
  T("argentina", [5, 8], () => [...h3("#74acdf", W, "#74acdf"), symbol("sun", 0.5, 0.5, 0.28, "#f6b40e")]),
  T("armenia", [1, 2], () => h3("#d90012", "#0033a0", "#f2a800")),
  T("austria", [2, 3], () => h3("#c8102e", W, "#c8102e")),
  T("bangladesh", [3, 5], () => [S("#006a4e"), symbol("disc", 0.45, 0.5, 0.667, "#f42a41")]),
  T("belgium", [13, 15], () => v3("#2d2926", "#ffcd00", "#c8102e")),
  T("botswana", [2, 3], () => [field("hstripes", ["#6da9d2", W, "#111111", W, "#6da9d2"], {}, { weights: [9, 1, 4, 1, 9] })]),
  T("bulgaria", [3, 5], () => h3(W, "#00966e", "#d62612")),
  T("chile", [2, 3], () => [field("hstripes", [W, "#da291c"]), field("solid", ["#0032a0"], {}, canton(1 / 3, 0.5)), symbol("star", 1 / 6, 0.25, 0.25, W)]),
  T("china", [2, 3], () => [S("#ee1c25"), symbol("star", 1 / 6, 0.25, 0.3, "#ffff00"), ...[[10, 2, 23], [12, 4, 46], [12, 7, 70], [10, 9, 21]].map(([x, y, rot]) => symbol("star", x / 30, y / 20, 0.1, "#ffff00", { rot }))]),
  T("colombia", [2, 3], () => [field("hstripes", ["#ffcd00", "#003087", "#c8102e"], {}, { weights: [2, 1, 1] })]),
  T("cuba", [1, 2], () => [field("hstripes", ["#002a8f", W, "#002a8f", W, "#002a8f"]), field("triangle", ["#cb1515", "#cb1515"]), symbol("star", 0.144, 0.5, 0.333, W)]),
  T("czechia", [2, 3], () => [field("hstripes", [W, "#d7141a"]), field("triangle", ["#11457e", "#11457e"], { depth: 0.75 })]),
  T("denmark", [28, 37], () => [S("#c8102e"), field("cross", [W, W], { pos: 0.378, thick: 0.1429 })]),
  T("england", [3, 5], () => [S(W), field("cross", ["#ce1124", "#ce1124"])]),
  T("estonia", [7, 11], () => h3("#0072ce", "#111111", W)),
  T("european union", [2, 3], () => [S("#003399"), symbol("star", 0.5, 0.5, 0.111, "#ffcc00", { rep: ring(12, 1 / 3) })]),
  T("finland", [11, 18], () => [S(W), field("cross", ["#002f6c", "#002f6c"], { pos: 0.361, thick: 0.2727 })]),
  T("france", [2, 3], () => v3("#000091", W, "#e1000f")),
  T("germany", [3, 5], () => h3("#111111", "#dd0000", "#ffcc00")),
  T("greece", [2, 3], () => [field("hstripes", ["#004c98", W], { n: 9 }), field("solid", ["#004c98"], {}, canton(10 / 27, 5 / 9)), field("cross", [W, W], { thick: 0.2 }, canton(10 / 27, 5 / 9))]),
  T("hungary", [1, 2], () => h3("#ce2939", W, "#477050")),
  T("iceland", [18, 25], () => nordic("#02529c", "#dc1e35", W, 0.0556, 0.1111, 0.36)),
  T("india", [2, 3], () => [...h3("#ff6a13", W, "#046a38"), symbol("wheel", 0.5, 0.5, 0.308, "#06038d")]),
  T("indonesia", [2, 3], () => h3("#ff0000", W)),
  T("ireland", [1, 2], () => v3("#169b62", W, "#ff883e")),
  T("israel", [8, 11], () => [field("hstripes", [W, "#0038b8", W, "#0038b8", W], {}, { weights: [1.5, 2.5, 8, 2.5, 1.5] }), symbol("hexagram", 0.5, 0.5, 0.41, "#0038b8")]),
  T("italy", [2, 3], () => v3("#008c45", W, "#cd212a")),
  T("jamaica", [1, 2], () => [S("#111111"), field("pile", ["#009b3a", "#009b3a"], { depth: 0.5 }), field("pile", ["#009b3a", "#009b3a"], { depth: 0.5, flip: 1 }), field("saltire", ["#fed100", "#fed100"], { thick: 0.18 })]),
  T("japan", [2, 3], () => [S(W), symbol("disc", 0.5, 0.5, 0.6, "#bc002d")]),
  T("latvia", [1, 2], () => [field("hstripes", ["#a4343a", W, "#a4343a"], {}, { weights: [2, 1, 2] })]),
  T("lithuania", [3, 5], () => h3("#ffb81c", "#046a38", "#be3a34")),
  T("netherlands", [2, 3], () => h3("#ad1d25", W, "#1e4785")),
  T("nigeria", [1, 2], () => v3("#008751", W, "#008751")),
  T("norway", [8, 11], () => nordic("#ba0c2f", "#00205b", W)),
  T("palestine", [1, 2], () => [...h3("#111111", W, "#009639"), field("triangle", ["#ed2e38", "#ed2e38"], { depth: 0.667 })]),
  T("poland", [5, 8], () => h3(W, "#dc143c")),
  T("qatar", [11, 28], () => [field("serration", [W, "#8a1538"], { n: 9, pos: 0.286, depth: 0.081 })]),
  T("romania", [2, 3], () => v3("#002b7f", "#fcd116", "#ce1126")),
  T("russia", [2, 3], () => h3(W, "#0039a6", "#d52b1e")),
  T("scotland", [3, 5], () => [S("#005eb8"), field("saltire", [W, W])]),
  T("somalia", [2, 3], () => [S("#4189dd"), symbol("star", 0.5, 0.5, 0.52, W)]),
  T("south africa", [2, 3], () => [field("hstripes", ["#e03c31", "#001489"]), field("pall", ["#007749", W], { thick: 0.2, edge: 0.0667 }), field("triangle", ["#111111", "#ffb81c"], { depth: 0.4495, base: 0.6, edge: 0.0555 })]),
  T("spain (civil)", [2, 3], () => [field("hstripes", ["#aa151b", "#f1bf00", "#aa151b"], {}, { weights: [1, 2, 1] })]),
  T("sweden", [5, 8], () => [S("#006aa7"), field("cross", ["#fecc02", "#fecc02"], { pos: 0.375 })]),
  T("switzerland", [1, 1], () => [S("#da291c"), symbol("cross fat", 0.5, 0.5, 0.625, W)]),
  T("tanzania", [2, 3], () => [field("split", ["#1eb53a", "#00a3dd"]), field("band", ["#111111", "#fcd116"], { thick: 0.27, edge: 0.06 })]),
  T("thailand", [2, 3], () => [field("hstripes", ["#a51931", W, "#2d2a4a", W, "#a51931"], {}, { weights: [1, 1, 2, 1, 1] })]),
  T("ukraine", [2, 3], () => h3("#0057b7", "#ffd700")),
  T("united kingdom", [1, 2], () => [field("union", ["#012169", W, "#c8102e"])]),
  T("united states", [10, 19], () => [field("hstripes", ["#b31942", W], { n: 13 }), field("solid", ["#0a3161"], {}, canton(0.4, 7 / 13)), symbol("star", 0.2, 3.5 / 13, 0.0616, W, { rep: grid(6, 9, 0.126, 0.0538, 1) })]),
  T("vietnam", [2, 3], () => [S("#da251d"), symbol("star", 0.5, 0.5, 0.6, "#ffff00")]),
];
