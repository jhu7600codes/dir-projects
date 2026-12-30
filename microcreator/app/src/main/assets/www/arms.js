// coat of arms, ported from Deanara (draw/Heraldry.kt) onto the same 200x222 sheet, with more patterns.
// no dom in here, so node can test it.
import { FIELDS, SWATCHES, symPath, usedColors, lum, contrast, esc, pick, field, setArmsPainter, setArmsParts } from "./core.js";

const f = (n) => +n.toFixed(2);
export const SHIELDS = {
  heater: "M4 4H96V56C96 88 72 106 50 117C28 106 4 88 4 56Z",
  french: "M4 4H96V92C96 104 88 106 76 106C62 106 54 109 50 117C46 109 38 106 24 106C12 106 4 104 4 92Z",
  swiss: "M4 6C20 12 36 10 50 3C64 10 80 12 96 6C93 40 98 54 95 72C91 96 70 108 50 117C30 108 9 96 5 72C2 54 7 40 4 6Z",
  round: "M4 4H96V68A46 46 0 0 1 4 68Z",
  oval: "M50 3C82 3 96 28 96 60C96 92 82 117 50 117C18 117 4 92 4 60C4 28 18 3 50 3Z",
  disc: "M50 14A46 46 0 1 1 49.9 14Z",
  lozenge: "M50 2L96 60L50 118L4 60Z",
};
const r = (x, y, w, h, c) => `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${c}"/>`;
const p = (d, c) => `<path d="${d}" fill="${c}"/>`, st = (d, w, c) => `<path d="${d}" fill="none" stroke="${c}" stroke-width="${w}"/>`;
// the flag fields work inside a shield too: first color is the background, so overlays only bring the second
const F = (kind, params, flip) => (b, a) => FIELDS[kind].draw(field(kind, flip ? [a, b] : [b, b], params), 100, 120);
export const PATTERNS = {
  plain: () => "", pale: (b) => r(50, 0, 50, 120, b), fess: (b) => r(0, 58, 100, 62, b), bend: (b) => p("M100 0V120H0Z", b),
  quarters: (b) => r(50, 0, 50, 56, b) + r(0, 56, 50, 64, b), chief: (b) => r(0, 0, 100, 34, b), chevron: (b) => st("M-6 100L50 50L106 100", 17, b),
  cross: (b) => r(41, 0, 18, 120, b) + r(0, 44, 100, 18, b), saltire: (b) => st("M-4 -4L104 116M104 -4L-4 116", 16, b),
  bars: (b) => [22, 62, 102].map((y) => r(0, y, 100, 20, b)).join(""), pales: (b) => r(20, 0, 20, 120, b) + r(60, 0, 20, 120, b),
  waves: (b) => [78, 93, 108].map((y) => st(`M-4 ${y}${"q4.5 -9 9 0q4.5 9 9 0".repeat(7)}`, 7, b)).join(""),
  "bend band": (b) => st("M-6 -2L106 118", 22, b), stripes: F("dstripes", { n: 8 }, 1), pall: (b) => st("M-4 -4L50 54L104 -4M50 54V124", 16, b),
  pile: (b) => p("M12 0H88L50 92Z", b), base: (b) => p("M0 84Q50 70 100 84V120H0Z", b), border: (b) => `<path data-b="1" fill="none" stroke="${b}" stroke-width="22" d="@"/>`,
  checkers: F("checker", { cols: 5, rows: 6 }, 1), gyronny: F("sunburst", { n: 4, y: 0.47 }), lozenges: F("lozenges", { cols: 4, rows: 4 }),
  scales: F("scales", { cols: 5, rows: 7 }, 1), mountains: F("mountains", { n: 3, height: 0.42 }), battlement: (b) => p("M0 0H100V44H86V34H71V44H57V34H43V44H29V34H14V44H0Z", b),
};
export const TOPS = { none: null, crown: "deanara-crown", star: "star", tower: "deanara-tower", sun: "sun", eagle: "deanara-eagle", helmet: "imperial-crown", lion: "lion", cat: "deanara-cat", moon: "crescent" };
export const SIDES = ["none", "laurel", "wheat", "swords", "wings", "flags", "axes"];
const GOLD = "#c9a24b", INK = "#1e2b4a";
const shade = (c, k) => "#" + [1, 3, 5].map((i) => { const v = parseInt(c.slice(i, i + 2), 16); return Math.round(k < 0 ? v * (1 + k) : v + (255 - v) * k).toString(16).padStart(2, "0"); }).join("");
const sym = (id, x, y, rad, c, rot = 0) => `<g transform="translate(${f(x)} ${f(y)}) rotate(${rot}) scale(${f(rad * 2)})" fill="${c}">${symPath(id)}</g>`;
const ell = (x, y, a, b, c, rot) => `<ellipse rx="${a}" ry="${b}" fill="${c}" transform="translate(${f(x)} ${f(y)}) rotate(${f(rot)})"/>`;
const mirror = (s) => s + `<g transform="translate(200 0) scale(-1 1)">${s}</g>`;
export const SPOTS = { 1: [[50, 56, 31]], 2: [[29, 56, 19], [71, 56, 19]], 3: [[29, 36, 17], [71, 36, 17], [50, 78, 17]], 4: [[29, 34, 16], [71, 34, 16], [29, 78, 16], [71, 78, 16]] };
let n = 0;
/** mono = { ink, bg }: one color print for passport covers */
export const armsInner = (a, motto, mono) => {
  const id = "a" + ++n, col = (c) => mono?.ink ?? c, gold = col(a.metal ?? GOLD), [A, B] = a.colors; let o = "";
  if (a.side === "laurel" || a.side === "wheat") {
    const c = col(a.side === "laurel" ? "#5d8a54" : "#d3a640"), at = (d) => `${f(100 + 76 * Math.cos((d * Math.PI) / 180))} ${f(100 + 76 * Math.sin((d * Math.PI) / 180))}`; let s = `<path d="M${at(100)}A76 76 0 0 1 ${at(215)}" fill="none" stroke="${c}" stroke-width="3" stroke-linecap="round"/>`;
    for (let i = 0; i < 9; i++) { const t = 1.9 + i * 0.22; for (const k of [-0.65, 0.65]) s += ell(100 + Math.cos(t) * (76 + k * 9), 100 + Math.sin(t) * (76 + k * 9), 10, 4.3, c, (t + 1.57 + k) * 57.3); }
    o += mirror(s);
  }
  if (a.side === "swords") o += mirror(sym("deanara-sword", 100, 100, 92, col("#aab3bd"), -42));
  if (a.side === "axes") o += mirror(sym("deanara-axe", 100, 100, 92, col("#aab3bd"), -42));
  if (a.side === "wings") { let s = ""; for (let i = 0; i < 6; i++) s += ell(46 - i * 4, 62 + i * 13, 38 - i * 3, mono ? 5.5 : 7.5, gold, (0.55 - i * 0.13) * 57.3); o += mirror(s); }
  if (a.side === "flags") o += mirror(`<path d="M128 172L34 26" stroke="${col("#7a5a3a")}" stroke-width="4" stroke-linecap="round"/>` + [0, 1].map((i) => `<path fill="${col(a.colors[i])}"${mono ? ` fill-opacity="${0.55 + i * 0.4}"` : ""} d="M${36 + i * 15} ${30 + i * 23}Q${14 + i * 6} ${44 + i * 24} ${6 + i * 8} ${74 + i * 22}L${24 + i * 8} ${92 + i * 14}Q${34 + i * 8} ${64 + i * 22} ${51 + i * 15} ${53 + i * 23}Z"/>`).join(""));
  const sh = SHIELDS[a.shield], back = mono ? mono.bg : A;
  const pat = PATTERNS[a.pattern](col(B), back).replace(' data-b="1"', "").replace('d="@"', `d="${sh}"`);
  o += `<clipPath id="${id}"><path d="${sh}"/></clipPath><g transform="translate(50 38)"><path d="${sh}" fill="${back}"/><g clip-path="url(#${id})">${mono ? `<g opacity=".3">${pat}</g>` : pat}${a.sym === "none" ? "" : SPOTS[a.count].map(([x, y, s]) => sym(a.sym, x, y, s * a.scale, col(a.ink))).join("")}</g>` +
    `<path d="${sh}" fill="none" stroke="${gold}" stroke-width="5" stroke-linejoin="round"/>${mono ? "" : `<path d="${sh}" fill="none" stroke="${INK}" stroke-width="1.4"/>`}</g>`;
  const top = TOPS[a.top]; if (top) o += sym(top, 100, a.top === "eagle" ? 18 : 20, a.top === "star" ? 17 : 21, gold);
  if (motto) {
    const rc = a.ribbon, ink = mono?.ink ?? (lum(rc) > 0.3 ? INK : "#fffaf0"), size = f(Math.min(14, 270 / Math.max(1, [...motto].length)));
    o += mirror(p("M38 172L3 166L12 178L3 192L38 194Z", mono?.ink ?? shade(rc, -0.3))) + `<path d="M22 176Q100 196 178 176V197Q100 217 22 197Z" fill="${mono?.bg ?? rc}" stroke="${mono?.ink ?? INK}" stroke-width="${mono ? 2 : 0.6}"/>` +
      `<path id="${id}m" d="M22 187Q100 207 178 187" fill="none"/><text font-family="serif" font-size="${size}" fill="${ink}" text-anchor="middle" dy="${f(size * 0.3)}"><textPath href="#${id}m" startOffset="50%">${esc(motto)}</textPath></text>`;
  }
  return o;
};
export const armsMotto = (nat) => (nat.arms.ribbonOn ? nat.arms.motto || nat.info?.motto || nat.name || "" : "");
export const armsSvg = (nat) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 222">${armsInner(nat.arms, armsMotto(nat))}</svg>`;

const against = (c, pool) => { const o = pool.filter((x) => contrast(x, c) > 2.2); return o.length ? pick(o) : lum(c) > 0.3 ? "#111111" : "#ffffff"; };
/** a random coat that matches the flag */
export const randomArms = (flag) => {
  const used = usedColors(flag), pool = used.length > 1 ? used : SWATCHES, a = pick(pool), b = against(a, pool), pattern = pick(Object.keys(PATTERNS));
  const own = flag.layers.filter((l) => l.t === "symbol" && !l.rep).map((l) => l.sym), symbols = ["star", "crescent", "sun", "deanara-tree", "deanara-eagle", "deanara-cat", "deanara-key", "deanara-crown", "deanara-tower", "deanara-fish", "deanara-snow", "lion", "griffin-symbol", "stag-head", "fleur-de-lys", "rose", "anchor", "sailboat"];
  const inks = ["#ffffff", "#ffd100", "#111111", ...pool].filter((c) => contrast(c, a) > 2.2 && contrast(c, b) > 1.6);
  return { shield: pick(Object.keys(SHIELDS)), pattern, colors: [a, b], sym: own.length && Math.random() < 0.6 ? own[0] : pick(symbols), ink: inks.length ? pick(inks) : against(a, SWATCHES), count: pick([1, 1, 1, 2, 3]), scale: 1, top: pick(Object.keys(TOPS)), side: pick(SIDES), ribbonOn: 1, ribbon: pick(["#c8372d", "#fffaf0", "#1e3f78", "#e9b949"]), motto: "", metal: GOLD };
};
setArmsPainter((nat) => armsInner(nat.arms, armsMotto(nat)));
setArmsParts({ shields: Object.keys(SHIELDS), patterns: Object.keys(PATTERNS), tops: Object.keys(TOPS), sides: SIDES });
