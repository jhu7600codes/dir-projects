// maps and the shareable cards. everything is svg, 1080-ish units wide.
import { flagInner, flagW, H, usedColors, lum, contrast, esc, symPath, FACTS } from "./core.js";
import { armsInner, armsMotto } from "./arms.js";

const f = (n) => +n.toFixed(1);
const rng = (s) => () => { s = (s + 0x6d2b79f5) | 0; let t = Math.imul(s ^ (s >>> 15), 1 | s); t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t; return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
const cx = document.createElement("canvas").getContext("2d");
const SANS = "sans-serif", SERIF = "serif";
const width = (s, size, fam, w = 400) => { cx.font = `${w} ${size}px ${fam}`; return cx.measureText(s).width; };
const clip = (s, max, size, fam, w) => { if (width(s, size, fam, w) <= max) return s; const a = [...s]; while (a.length && width(a.join("") + "…", size, fam, w) > max) a.pop(); return a.join("") + "…"; };
// shrink to fit, then cut
const line = (s, x, y, max, size, min, fill, { fam = SANS, w = 400, a = "start", extra = "" } = {}) => {
  if (!s) return "";
  const z = Math.max(min, Math.min(size, (size * max) / Math.max(1, width(s, size, fam, w))));
  return `<text x="${f(x)}" y="${f(y)}" font-family="${fam}" font-size="${f(z)}" font-weight="${w}" text-anchor="${a}" fill="${fill}" ${extra}>${esc(clip(s, max + 1, z, fam, w))}</text>`;
};
const theme = (n) => {
  const t = n.card.theme;
  if (t === "paper") return { bg: "#f0e8d6", ink: "#29251f", dim: "#6f6656", rule: "#cbbfa6", sea: "#bcd3d6", land: "#e2cf9c", coast: "#6d5f42", foil: "#7d5a1e", pole: "#6b4a2b" };
  if (t === "flag") {
    const c = usedColors(n.flag), dark = [...c].sort((a, b) => lum(a) - lum(b))[0] ?? "#ffffff", bg = dark;
    const ink = contrast("#ffffff", bg) > 4 ? "#ffffff" : "#111111";
    const pop = [...c].sort((a, b) => contrast(b, bg) - contrast(a, bg))[0] ?? ink, foil = contrast(pop, bg) > 2.5 ? pop : ink;
    return { bg, ink, dim: ink === "#ffffff" ? "#ffffffc4" : "#111111c4", rule: ink + "44", sea: ink + "1f", land: foil, coast: ink, foil, pole: ink === "#ffffff" ? "#d9d6cf" : "#3a3a3a" };
  }
  return { bg: "#15171b", ink: "#f3f0e9", dim: "#a6a7aa", rule: "#383b41", sea: "#1f3340", land: "#d9cba3", coast: "#0c1418", foil: "#dcb965", pole: "#b9b6ae" };
};

// ---------- map ----------
const blob = (r, cx0, cy0, rx, ry, rough = 1) => {
  const w = [2, 3, 5, 7, 11, 17].map((k, i) => [k, r() * 6.28, (rough * (0.7 + r() * 0.6)) / (i + 2) / 2.6]), N = 120, p = [];
  for (let i = 0; i < N; i++) {
    const a = (i / N) * 6.2832; let m = 0.82;
    for (const [k, ph, am] of w) m += Math.sin(a * k + ph) * am;
    m = Math.min(1.05, Math.max(0.3, m));
    p.push([cx0 + Math.cos(a) * rx * m, cy0 + Math.sin(a) * ry * m]);
  }
  return p;
};
const path = (p) => "M" + p.map(([x, y]) => `${f(x)} ${f(y)}`).join("L") + "Z";
let mapN = 0;
export const mapInner = (n, w, h, c = theme(n)) => {
  const r = rng(n.map.seed * 7919 + 13), id = "m" + ++mapN; let out = "", spot = [w * n.map.x, h * n.map.y]; // spot is the capital
  const ink = c.coast, landInk = lum(c.land.slice(0, 7)) > 0.3 ? "#1d1a14" : "#ffffff";
  if (n.map.terrain === "bedroom") {
    const m = h * 0.09, W = w - 2 * m, V = h - 2 * m, box = (x, y, bw, bh, rr = 4) => `<rect x="${f(m + W * x)}" y="${f(m + V * y)}" width="${f(W * bw)}" height="${f(V * bh)}" rx="${rr}" fill="${c.land}" stroke="${landInk}" stroke-opacity=".55" stroke-width="3"/>`;
    const side = r() < 0.5, bx = side ? 0.03 : 0.63, ox = side ? 0.66 : 0.05;
    out += `<rect width="${w}" height="${h}" fill="${c.sea}"/><rect x="${f(m)}" y="${f(m)}" width="${f(W)}" height="${f(V)}" fill="${c.land}" stroke="${ink}" stroke-width="10"/>`;
    for (let i = 1; i < 9; i++) out += `<path d="M${f(m)} ${f(m + (V * i) / 9)}h${f(W)}" stroke="${landInk}" stroke-opacity=".13" stroke-width="2"/>`;
    out += box(bx, 0.04, 0.34, 0.6, 10) + box(bx + 0.04, 0.08, 0.26, 0.13, 8) + `<path d="M${f(m + W * bx)} ${f(m + V * 0.28)}h${f(W * 0.34)}" stroke="${landInk}" stroke-opacity=".55" stroke-width="3"/>`;
    out += box(ox, 0.04, 0.29, 0.2) + box(ox + 0.09, 0.26, 0.11, 0.13, 20) + `<ellipse cx="${f(m + W * (0.45 + r() * 0.1))}" cy="${f(m + V * 0.74)}" rx="${f(W * 0.18)}" ry="${f(V * 0.13)}" fill="none" stroke="${landInk}" stroke-opacity=".45" stroke-width="3" stroke-dasharray="7 6"/>`;
    const dx = m + W * (0.12 + r() * 0.5), dw = W * 0.18;
    out += `<path d="M${f(dx)} ${f(h - m)}h${f(dw)}" stroke="${c.land}" stroke-width="12"/><path d="M${f(dx)} ${f(h - m)}v${f(-dw)}a${f(dw)} ${f(dw)} 0 0 1 ${f(dw)} ${f(dw)}" fill="none" stroke="${landInk}" stroke-opacity=".55" stroke-width="3"/>`;
  } else if (n.map.terrain === "real" && n.map.shape) {
    const s = n.map.shape, k = Math.min((w * 0.82) / s.w, (h * 0.76) / s.h), X = (v) => (w - s.w * k) / 2 + v * k, Y = (v) => (h * 1.04 - s.h * k) / 2 + v * k;
    const d = s.rings.map((g) => { let o = ""; for (let i = 0; i < g.length; i += 2) o += `${i ? "L" : "M"}${f(X(g[i]))} ${f(Y(g[i + 1]))}`; return o + "Z"; }).join("");
    out += `<rect width="${w}" height="${h}" fill="${c.sea}"/><rect width="${w}" height="${h}" fill="${c.land}" opacity=".16"/><path d="${d}" fill="none" stroke="${c.land}" stroke-opacity=".25" stroke-width="22" stroke-linejoin="round"/><path d="${d}" fill="${c.land}" fill-rule="evenodd" stroke="${ink}" stroke-width="3" stroke-linejoin="round"/>`;
    const z = 21 * (h / 480);
    out += s.pins.filter((q) => !q.cap).map((q) => `<circle cx="${f(X(q.x))}" cy="${f(Y(q.y))}" r="${f(z * 0.33)}" fill="#1d1a14" stroke="#fffdf4" stroke-width="3"/>` + line(q.name, X(q.x), Y(q.y) - z * 0.7, w * 0.4, z, z * 0.7, "#1d1a14", { w: 600, a: "middle", extra: 'stroke="#fffdf4" stroke-width="5" stroke-linejoin="round" paint-order="stroke"' })).join("");
    const cp = s.pins.find((q) => q.cap); spot = cp ? [X(cp.x), Y(cp.y)] : null;
  } else {
    const inland = n.map.terrain === "inland";
    out += `<rect width="${w}" height="${h}" fill="${c.sea}"/>`;
    if (inland) out += `<rect width="${w}" height="${h}" fill="${c.land}" opacity=".28"/>`;
    const pts = [];
    if (n.map.terrain === "archipelago") {
      const used = []; // [x, y, radius], islands keep their distance
      for (let i = 0; i < 90 && used.length < 11; i++) {
        const s = h * (used.length ? 0.06 + r() * 0.1 : 0.25), R = s * 1.3, x = R + r() * (w - 2 * R), y = R + r() * (h - 2 * R);
        const [X, Y] = used.length ? [x, y] : [w * (0.4 + r() * 0.2), h * (0.42 + r() * 0.16)];
        if (used.some(([a, b, q]) => Math.hypot(a - X, b - Y) < q + R + 12)) continue;
        used.push([X, Y, R]); pts.push(blob(r, X, Y, s * (0.95 + r() * 0.25), s, 0.8));
      }
    } else pts.push(blob(r, w / 2, h / 2, w * 0.41, h * 0.41, inland ? 0.75 : 1));
    if (inland) {
      const p = pts[0];
      for (let i = 0; i < 5; i++) {
        const k = Math.floor((i / 5 + r() * 0.12) * p.length) % p.length, [x, y] = p[k], dx = x - w / 2, dy = y - h / 2, l = Math.hypot(dx, dy) || 1; let d = `M${f(x)} ${f(y)}`, X = x, Y = y;
        for (let s = 0; s < 9; s++) { X += (dx / l) * w * 0.07 + (r() - 0.5) * w * 0.05; Y += (dy / l) * w * 0.07 + (r() - 0.5) * w * 0.05; d += `L${f(X)} ${f(Y)}`; }
        out += `<path d="${d}" fill="none" stroke="${c.dim}" stroke-opacity=".7" stroke-width="3" stroke-dasharray="12 7"/>`;
      }
    } else for (const s of [44, 26]) out += pts.map((p) => `<path d="${path(p)}" fill="none" stroke="${c.land}" stroke-opacity=".2" stroke-width="${s}" stroke-linejoin="round"/>`).join("");
    const d = pts.map(path).join("");
    out += `<clipPath id="${id}l"><path d="${d}"/></clipPath><path d="${d}" fill="${c.land}" stroke="${ink}" stroke-width="4" stroke-linejoin="round"/><g clip-path="url(#${id}l)" fill="none" stroke="${landInk}" stroke-opacity=".42" stroke-width="3" stroke-linecap="round" stroke-linejoin="round">`;
    for (let i = 0; i < 9; i++) { const x = w * (0.25 + r() * 0.5), y = h * (0.25 + r() * 0.5), s = h * (0.03 + r() * 0.025); out += `<path d="M${f(x - s)} ${f(y + s)}L${f(x)} ${f(y - s)}L${f(x + s)} ${f(y + s)}M${f(x)} ${f(y - s)}l${f(s * 0.25)} ${f(s * 0.9)}"/>`; }
    for (let i = 0; i < 2; i++) { let x = w * (0.35 + r() * 0.3), y = h * (0.35 + r() * 0.3), t = `M${f(x)} ${f(y)}`; const a = r() * 6.28; for (let k = 0; k < 16; k++) { x += Math.cos(a + (r() - 0.5) * 2) * w * 0.04; y += Math.sin(a + (r() - 0.5) * 2) * w * 0.04; t += `L${f(x)} ${f(y)}`; } out += `<path d="${t}"/>`; }
    out += "</g>";
  }
  const [px, py] = spot ?? [0, 0], k = h / 480, cap = spot && (n.info.capital || n.map.shape?.pins[0]?.name || "");
  if (spot) out += `<g transform="translate(${f(px)} ${f(py)}) scale(${f(k * 10) / 10})"><path d="M0 0C-5 -14 -17 -20 -17 -34A17 17 0 1 1 17 -34C17 -20 5 -14 0 0Z" fill="#d3262f" stroke="#fff" stroke-width="3"/><circle cy="-34" r="6" fill="#fff"/></g>`;
  if (cap) {
    const z = 27 * k, tw = Math.min(width(cap, z, SANS, 700), w * 0.8), x = Math.min(w - tw / 2 - 12, Math.max(tw / 2 + 12, px)), y = py + 32 * k > h - 6 ? py - 62 * k : py + 32 * k;
    out += line(cap, x, y, w * 0.8, z, z * 0.6, "#1d1a14", { w: 700, a: "middle", extra: 'stroke="#fffdf4" stroke-width="6" stroke-linejoin="round" paint-order="stroke"' });
  }
  return `<clipPath id="${id}"><rect width="${w}" height="${h}" rx="10"/></clipPath><g clip-path="url(#${id})">${out}</g>`;
};
export const mapSvg = (n) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 960 600">${mapInner(n, 960, 600, theme({ ...n, card: { theme: "night" } }))}</svg>`;

// ---------- cards ----------
const flagAt = (n, x, y, mw, mh, center) => {
  const W = flagW(n.flag), k = Math.min(mw / W, mh / H), ox = center ? (mw - W * k) / 2 : 0, oy = center ? (mh - H * k) / 2 : 0;
  return { svg: `<g transform="translate(${f(x + ox)} ${f(y + oy)}) scale(${k.toFixed(4)})">${flagInner(n)}</g>`, w: W * k, h: H * k };
};
const poster = (n, t) => {
  const W = 1080, V = 1440, name = n.name || "unnamed nation", i = n.info;
  const F = flagAt(n, 134, 104, 860, 480);
  let o = `<rect width="${W}" height="${V}" fill="${t.bg}"/><rect x="118" y="84" width="16" height="590" rx="4" fill="${t.pole}"/><circle cx="126" cy="76" r="17" fill="${t.foil}"/>${F.svg}<path d="M80 674H1000" stroke="${t.rule}" stroke-width="3"/>`;
  const tw = n.arms ? 700 : 920; // the coat of arms sits right of the name
  if (n.arms) o += `<g transform="translate(816 694) scale(.92)">${armsInner(n.arms, armsMotto(n))}</g>`;
  o += line(name, 80, 780, tw, 96, 44, t.ink, { w: 700 }) + line(i.official && i.official !== name ? i.official : "", 80, 834, tw, 34, 22, t.dim);
  o += line(i.motto ? `“${i.motto}”` : "", 80, 884, tw, 34, 22, t.ink, { fam: SERIF, extra: 'font-style="italic"' });
  const rows = FACTS.filter(([k]) => k !== "official" && k !== "motto" && i[k]).slice(0, 9), top = 930;
  const mw = rows.length ? 520 : 920;
  o += `<g transform="translate(80 ${top})">${mapInner(n, mw, 430, t)}</g>`;
  rows.forEach(([k, lab], j) => { const y = top + 30 + j * 49; o += line(lab === "people are called" ? "people" : lab, 636, y, 140, 23, 17, t.dim) + line(i[k], 1000, y, 215, 27, 18, t.ink, { w: 600, a: "end" }); });
  return [W, V, o];
};
const emblem = (n) => { const s = n.flag.layers.filter((l) => l.t === "symbol" && !l.hide).sort((a, b) => b.size - a.size)[0]; return symPath(s?.sym ?? "star 8"); };
const passport = (n, t) => {
  const W = 900, V = 1260, name = n.name || "unnamed nation", o = { a: "middle", fam: SERIF };
  const bg = n.card.theme === "paper" ? "#6b1f2a" : n.card.theme === "night" ? "#16233d" : t.bg, foil = n.card.theme === "flag" ? t.foil : "#dcb965";
  const F = flagAt(n, 350, 1050, 200, 110, 1);
  return [W, V, `<rect width="${W}" height="${V}" rx="38" fill="${bg}"/><rect x="0" width="34" height="${V}" rx="17" fill="#0000002e"/><rect x="62" y="38" width="800" height="1184" rx="22" fill="none" stroke="${foil}" stroke-width="3"/>` +
    line(n.info.official || name, 462, 160, 700, 52, 26, foil, o) + line(n.info.official ? name : "", 462, 225, 700, 34, 20, foil, o) +
    (n.arms ? `<g transform="translate(222 286) scale(2.4)">${armsInner(n.arms, "", { ink: foil, bg })}</g>` : `<g transform="translate(462 560)" fill="none" stroke="${foil}"><circle r="215" stroke-width="5"/><circle r="198" stroke-width="2"/></g><g transform="translate(462 560) scale(250)" fill="${foil}">${emblem(n)}</g>`) +
    line("passport", 462, 890, 700, 76, 40, foil, { ...o, extra: 'letter-spacing="6"' }) + line(n.info.motto, 462, 955, 680, 30, 18, foil, { ...o, extra: 'font-style="italic"' }) + `<g transform="translate(12 0)">${F.svg}</g>`];
};
const stamp = (n, t) => {
  const W = 1200, V = 900, step = 50; let holes = "";
  for (let x = 0; x <= W; x += step) holes += `<circle cx="${x}" cy="0" r="16"/><circle cx="${x}" cy="${V}" r="16"/>`;
  for (let y = step; y < V; y += step) holes += `<circle cx="0" cy="${y}" r="16"/><circle cx="${W}" cy="${y}" r="16"/>`;
  const id = "s" + ++mapN, name = n.name || "unnamed nation", F = flagAt(n, 130, 130, 940, 470, 1);
  return [W, V, `<mask id="${id}"><rect width="${W}" height="${V}" fill="#fff"/><g fill="#000">${holes}</g></mask><g mask="url(#${id})"><rect width="${W}" height="${V}" fill="#fbf8f0"/><rect x="56" y="56" width="1088" height="788" fill="${t.bg}"/>` +
    F.svg + line(name, 100, 745, 660, 84, 38, t.ink, { w: 700 }) + line(n.info.motto, 100, 800, 660, 32, 20, t.dim, { fam: SERIF, extra: 'font-style="italic"' }) +
    line("1", 1100, 745, 100, 104, 104, t.foil, { w: 700, a: "end" }) + line(n.info.currency || "post", 1100, 800, 300, 32, 18, t.dim, { a: "end" }) + "</g>"];
};
export const cardSvg = (n) => {
  const [w, h, body] = { poster, passport, stamp }[n.card.kind](n, theme(n));
  return { w, h, svg: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${w} ${h}">${body}</svg>` };
};

// ---------- citizens ----------
export const PAPERS = [["id", "id card"], ["passport", "passport page"], ["certificate", "certificate"]];
export const personNo = (p) => (p.net ? "e" : "") + String(p.no).padStart(4, "0");
let clipN = 0;
const photo = (p, x, y, w, h, t) => {
  const id = "ph" + ++clipN, box = `<clipPath id="${id}"><rect x="${x}" y="${y}" width="${w}" height="${h}" rx="10"/></clipPath>`;
  return box + `<g clip-path="url(#${id})"><rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${t.sea}"/>` + (p.photo ? `<image href="${p.photo}" x="${x}" y="${y}" width="${w}" height="${h}" preserveAspectRatio="xMidYMid slice"/>`
    : `<g fill="${t.dim}" opacity=".55"><circle cx="${x + w / 2}" cy="${y + h * 0.4}" r="${w * 0.2}"/><path d="M${x + w * 0.12} ${y + h}a${w * 0.38} ${w * 0.38} 0 0 1 ${w * 0.76} 0z"/></g>`) + "</g>";
};
const coat = (n, x, y, k, mono) => (n.arms ? `<g transform="translate(${x} ${y}) scale(${k})">${armsInner(n.arms, "", mono)}</g>` : `<g transform="translate(${x + 100 * k} ${y + 100 * k}) scale(${130 * k})" fill="${mono?.ink ?? "currentColor"}">${emblem(n)}</g>`);
const nice = (d) => new Date(d + "T12:00:00").toLocaleDateString("en", { day: "numeric", month: "long", year: "numeric" });
export const paperSvg = (n, p, kind) => {
  const t = theme(n), name = n.name || "unnamed nation", full = n.info.official || name, no = personNo(p); let W, V, o;
  const small = (lab, val, x, y, max) => line(lab, x, y, max, 22, 16, t.dim) + line(val, x, y + 38, max, 34, 20, t.ink, { w: 600 });
  if (kind === "id") {
    [W, V] = [1080, 680]; const F = flagAt(n, 48, 40, 150, 86);
    o = `<rect width="${W}" height="${V}" rx="40" fill="${t.bg}"/><g opacity=".09">${coat(n, 560, 150, 2.5, { ink: t.ink, bg: t.bg })}</g>${F.svg}` + line(full, 48 + F.w + 28, 80, 930 - F.w, 40, 24, t.ink, { w: 700 }) + line("identity card", 48 + F.w + 28, 116, 700, 25, 18, t.dim) + `<path d="M48 154H1032" stroke="${t.foil}" stroke-width="5"/>` +
      photo(p, 48, 190, 300, 400, t) + line(p.name, 392, 262, 640, 66, 32, t.ink, { w: 700 }) + small("role", p.role, 392, 330, 640) + small("number", no, 392, 430, 280) + small("citizen since", nice(p.since), 700, 430, 332) + (n.info.motto ? line(`“${n.info.motto}”`, 392, 572, 640, 28, 18, t.dim, { fam: SERIF, extra: 'font-style="italic"' }) : "") + line("micronation card, not a government id", 1032, 642, 600, 18, 14, t.dim, { a: "end" });
  } else if (kind === "passport") {
    [W, V] = [1200, 840]; const strip = (s) => s.normalize("NFD").replace(/[^A-Za-z0-9]+/g, "<").toUpperCase(), row = (s) => (s + "<".repeat(40)).slice(0, 40), mrz = (s, y) => `<text x="60" y="${y}" font-family="monospace" font-size="42" textLength="1080" fill="${t.ink}">${esc(s)}</text>`;
    o = `<rect width="${W}" height="${V}" rx="28" fill="${t.bg}"/><g opacity=".1">${coat(n, 640, 90, 2.9, { ink: t.ink, bg: t.bg })}</g>` + line("passport", 60, 92, 400, 44, 30, t.foil, { w: 700 }) + line(full, 1140, 92, 720, 36, 22, t.ink, { w: 600, a: "end" }) + `<path d="M60 122H1140" stroke="${t.rule}" stroke-width="3"/>` +
      photo(p, 60, 156, 345, 460, t) + small("name", p.name, 450, 190, 690) + small("role", p.role, 450, 296, 690) + small("nationality", n.info.demonym || name, 450, 402, 330) + small("passport number", no, 810, 402, 330) + small("citizen since", nice(p.since), 450, 508, 330) + small("place of issue", n.info.capital || name, 810, 508, 330) +
      line("micronation document, not valid for travel", 1140, 640, 600, 18, 14, t.dim, { a: "end" }) + `<rect y="668" width="${W}" height="144" fill="${t.ink}" opacity=".07"/>` + mrz(row(`P<MIC<${strip(name)}<<${strip(p.name)}`), 732) + mrz(row(`${strip(no)}<<${p.since.replace(/-/g, "")}<<${strip(p.role)}`), 788);
  } else {
    [W, V] = [1080, 1400]; const m = { a: "middle", fam: SERIF };
    o = `<rect width="${W}" height="${V}" fill="${t.bg}"/><rect x="40" y="40" width="${W - 80}" height="${V - 80}" fill="none" stroke="${t.foil}" stroke-width="6"/><rect x="56" y="56" width="${W - 112}" height="${V - 112}" fill="none" stroke="${t.foil}" stroke-width="2"/>` + coat(n, 400, 106, 1.4) + line(full, 540, 470, 860, 50, 28, t.ink, { ...m, w: 700 }) + line("certificate of citizenship", 540, 540, 860, 38, 26, t.foil, m) +
      line("this says that", 540, 650, 800, 30, 24, t.dim, m) + line(p.name, 540, 744, 860, 84, 40, t.ink, { ...m, w: 700 }) + line(p.role.toLowerCase() === "citizen" ? `is a citizen of ${name}` : `is ${p.role} and citizen of ${name}`, 540, 812, 860, 34, 22, t.ink, m) + line(`since ${nice(p.since)}, number ${no}`, 540, 868, 860, 28, 20, t.dim, m) + flagAt(n, 390, 940, 300, 170, 1).svg +
      `<path d="M160 1240H470M610 1240H920" stroke="${t.dim}" stroke-width="2"/>` + line(n.info.leader || "the founder", 315, 1276, 310, 24, 16, t.dim, m) + line(n.info.capital || name, 765, 1276, 310, 24, 16, t.dim, m) + line("micronation document", 540, 1322, 500, 18, 14, t.dim, m);
  }
  return { w: W, h: V, svg: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${W} ${V}">${o}</svg>` };
};
