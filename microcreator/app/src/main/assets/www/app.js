import * as C from "./core.js";
import { UI } from "./icons.js";
import { cardSvg, mapSvg } from "./cards.js";
import * as A from "./arms.js";
import * as Land from "./land.js";
import * as People from "./people.js";
import * as Site from "./site.js";

const $ = (s, el = document) => el.querySelector(s), { esc, H } = C;
const ic = (n) => `<svg class="ic" viewBox="0 0 24 24" aria-hidden="true">${UI[n]}</svg>`;
const native = window.Mc; // the android side, missing in a normal browser

// ---------- storage ----------
const db = await new Promise((ok, no) => { const r = indexedDB.open("microcreator", 1); r.onupgradeneeded = () => r.result.createObjectStore("n", { keyPath: "id" }); r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });
const tx = (mode, fn) => new Promise((ok, no) => { const t = db.transaction("n", mode), r = fn(t.objectStore("n")); t.oncomplete = () => ok(r.result); t.onerror = t.onabort = () => no(t.error); });
let list = await tx("readonly", (s) => s.getAll());
let saveT = 0;
const saveNow = () => { if (!saveT) return; clearTimeout(saveT); saveT = 0; const n = S.n; if (n) tx("readwrite", (s) => s.put(n)).catch(() => toast("couldn't save, storage may be full")); };
const save = () => { S.n.at = Date.now(); clearTimeout(saveT); saveT = setTimeout(saveNow, 250); };
addEventListener("visibilitychange", saveNow);
addEventListener("pagehide", saveNow);
const put = async (n) => { await tx("readwrite", (s) => s.put(n)); list = list.filter((x) => x.id !== n.id); list.push(n); };

// ---------- state + tiny ui helpers ----------
const S = { n: null, tab: "flag", panel: "layout", sel: null, wave: false, hist: [], hi: 0, stack: false, cat: "shapes", over: "bars", snap: true, ap: "shield", pen: null, np: "about", world: false };
const sel = () => S.n?.flag.layers.find((l) => l.id === S.sel);
// each region owns its handlers, so re-rendering one never leaks or breaks another
const reg = {}; let scope = "";
const on = (fn) => `data-h="${scope}.${reg[scope].push(fn) - 1}"`;
const render = (el, html) => { const was = scope, y = el.scrollTop; scope = el.id; reg[scope] = []; el.innerHTML = html(); scope = was; el.scrollTop = y; };
const call = (e, type) => {
  const el = e.target.closest?.("[data-h]"); if (!el || el.disabled) return;
  const isInput = /^(INPUT|TEXTAREA)$/.test(el.tagName); if (isInput === (type === "click")) return;
  const [r, i] = el.dataset.h.split("."); reg[r][i]?.(el, type);
};
for (const t of ["click", "input", "change"]) document.addEventListener(t, (e) => call(e, t));
let toastT; const toast = (m) => { const t = $("#toast"); t.textContent = m; t.classList.add("on"); clearTimeout(toastT); toastT = setTimeout(() => t.classList.remove("on"), 2400); };
const btn = (label, icon, fn, cls = "") => `<button class="btn ${cls}" ${on(fn)}>${icon ? ic(icon) : ""}${label}</button>`;
const ib = (icon, label, fn, cls = "", dis = false) => `<button class="ib ${cls}" aria-label="${label}" title="${label}" ${dis ? "disabled" : ""} ${on(fn)}>${ic(icon)}</button>`;
const chips = (opts, cur, fn, cls = "") => `<div class="chips ${cls}">${opts.map((o) => { const [v, l] = Array.isArray(o) ? o : [o, o]; return `<button class="chip ${v === cur ? "on" : ""}" aria-pressed="${v === cur}" ${on(() => fn(v))}>${l}</button>`; }).join("")}</div>`;
const toggle = (label, val, fn) => `<div class="line"><span>${label}</span><button class="toggle ${val ? "on" : ""}" role="switch" aria-checked="${!!val}" aria-label="${label}" ${on(() => { fn(val ? 0 : 1); commit(); panel(); })}></button></div>`;
// scale lets a 0..1 value show as a percent
const slider = (label, val, min, max, step, fn, scale = 1) => {
  const show = (v) => +(v * scale).toFixed(1);
  const h = on((el, type) => {
    let v = +el.value; if (el.type === "number") { if (type === "input" || el.value === "") return; v = Math.min(max, Math.max(min, v / scale)); }
    fn(v); const box = el.closest(".ctl"), [r, t] = box.querySelectorAll("input"); if (el !== r) r.value = v; if (el !== t || type === "change") t.value = show(v);
    draw(); if (type === "change") commit();
  });
  return `<div class="ctl"><span>${label}</span><input type="range" aria-label="${label}" min="${min}" max="${max}" step="${step}" value="${val}" ${h}><input type="number" inputmode="decimal" aria-label="${label} value" value="${show(val)}" ${h}></div>`;
};
const pct = (label, val, min, max, fn) => slider(label, val, min, max, 0.005, fn, 100);
const swatch = (c, fn, none, label = "color") => `<button class="sw ${c === "none" ? "none" : ""}" style="--c:${c}" aria-label="${label}" ${on(() => picker(c, fn, none))}></button>`;
const colorLine = (label, c, fn, none) => `<div class="line"><span>${label}</span>${swatch(c, fn, none, label)}</div>`;

// ---------- sheets ----------
let onClose = null;
const sheet = (html, { clear, closed } = {}) => { const fresh = $("#sheet").hidden; if (!fresh) onClose?.(); onClose = closed; render($("#sheet"), html); $("#scrim").className = clear ? "clear" : ""; $("#scrim").hidden = $("#sheet").hidden = false; $("#sheet").scrollTop = 0; };
const close = () => { if ($("#sheet").hidden) return false; document.activeElement?.blur?.(); $("#scrim").hidden = $("#sheet").hidden = true; const f = onClose; onClose = null; f?.(); return true; };
$("#scrim").addEventListener("click", close);
const head = (t, extra = "") => `<div class="hd"><b>${t}</b><div>${extra}${ib("x", "close", close)}</div></div>`;
const item = (icon, label, fn, small = "", cls = "") => `<button class="item ${cls}" ${on(fn)}>${ic(icon)}<span>${label}${small ? `<small>${small}</small>` : ""}</span></button>`;
const ask = (title, yes, fn) => sheet(() => head(title) + `<div class="btns">${btn("keep it", "", close)}${btn(yes, "trash", () => { close(); fn(); }, "bad")}</div>`);

// ---------- color picker ----------
const toHsl = (hex) => { const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255), a = Math.max(r, g, b), z = Math.min(r, g, b), l = (a + z) / 2, d = a - z; if (!d) return [0, 0, l * 100]; const s = d / (1 - Math.abs(2 * l - 1)), h = a === r ? ((g - b) / d + 6) % 6 : a === g ? (b - r) / d + 2 : (r - g) / d + 4; return [h * 60, s * 100, l * 100]; };
const toHex = (h, s, l) => { s /= 100; l /= 100; const a = s * Math.min(l, 1 - l), q = (n) => { const k = (n + h / 30) % 12; return Math.round(255 * (l - a * Math.max(-1, Math.min(k - 3, 9 - k, 1)))).toString(16).padStart(2, "0"); }; return "#" + q(0) + q(8) + q(4); };
const picker = (cur, fn, none) => {
  let c = cur, hsl = toHsl(C.isHex(cur) ? cur : "#ffffff");
  const set = (v, keep) => { c = v; if (!keep && v !== "none") hsl = toHsl(v); fn(v); draw(); paint(keep); };
  const tracks = () => { const [h, s, l] = hsl; return ["linear-gradient(90deg,red,#ff0,#0f0,#0ff,#00f,#f0f,red)", `linear-gradient(90deg,${toHex(h, 0, l)},${toHex(h, 100, l)})`, `linear-gradient(90deg,#000,${toHex(h, s, 50)},#fff)`]; };
  const paint = (keep) => {
    const root = $("#sheet"); $("#pv", root).style.setProperty("--c", c); $("#pv", root).classList.toggle("none", c === "none");
    if (document.activeElement !== $("#hex", root)) $("#hex", root).value = c === "none" ? "" : c;
    root.querySelectorAll("[data-sw]").forEach((b) => b.classList.toggle("on", b.dataset.sw === c));
    const t = tracks(); root.querySelectorAll("input[type=range]").forEach((r, i) => { r.style.setProperty("--trk", t[i]); if (!keep) r.value = hsl[i]; });
  };
  const all = [...new Set([...C.usedColors(S.n.flag), ...C.SWATCHES])];
  sheet(() => head("color") + `<div class="sws">${none ? `<button class="sw none" data-sw="none" aria-label="see-through" ${on(() => set("none"))}></button>` : ""}${all.map((x) => `<button class="sw" data-sw="${x}" style="--c:${x}" aria-label="${x}" ${on(() => set(x))}></button>`).join("")}</div>
    <div style="margin-top:12px">${["hue", "strength", "light"].map((l, i) => `<div class="ctl" style="grid-template-columns:70px 1fr"><span>${l}</span><input type="range" aria-label="${l}" min="0" max="${i ? 100 : 359}" ${on((el) => { hsl[i] = +el.value; set(toHex(...hsl), true); })}></div>`).join("")}</div>
    <div class="line" style="margin-top:6px"><div class="sw" id="pv"></div><input class="txt" id="hex" aria-label="hex color" maxlength="7" autocapitalize="off" autocomplete="off" spellcheck="false" ${on((el) => { const v = el.value.trim().replace(/^#?/, "#").toLowerCase(); if (C.isHex(v)) set(v); })}></div>`,
  { clear: true, closed: () => { commit(); panel(); } });
  paint();
};

// ---------- home ----------
const home = () => {
  saveNow(); Land.stop(); S.n = null; S.sel = null; S.world = false; stopWave();
  const items = [...list].sort((a, b) => b.at - a.at), v = $("#view");
  render(v, () => `<div class="home scroll"><header><h1>MicroCreator</h1><div class="hdl">${ib("globe", "world", () => People.world())}${ib("ellipsis-vertical", "menu", menu)}</div></header>
    ${items.length ? "" : `<p class="empty">every nation starts with a flag. grab one of these or make your own.</p>`}
    <div class="grid">${items.length ? items.map((n) => `<div class="nat"><button class="open" ${on(() => open(n))}><span class="pic">${C.flagSvg(n, 300)}</span><span class="nm">${esc(n.name || "unnamed")}</span><span class="sub">${esc(n.info.motto || n.info.capital || "no motto yet")}</span></button>${ib("ellipsis-vertical", "options for " + esc(n.name || "unnamed"), () => natMenu(n))}</div>`).join("")
      : Array.from({ length: 6 }, () => { const n = randomNation(); return `<div class="nat"><button class="open" ${on(() => create(n))}><span class="pic">${C.flagSvg(n, 300)}</span><span class="nm">${esc(n.name)}</span><span class="sub">${esc(n.info.motto)}</span></button></div>`; }).join("")}</div>
    ${btn("new nation", "plus", newSheet, "main fab")}</div>`);
};
const randomNation = () => { const n = C.nation(C.randomName(), C.randomFlag()); n.info = C.randomInfo(n.name); n.arms = A.randomArms(n.flag); n.map.terrain = C.pick(C.TERRAINS); n.card.theme = C.pick(C.THEMES); return n; };
const create = async (n) => { close(); try { await put(n); } catch { return toast("couldn't save, storage may be full"); } open(n); };
const newSheet = () => sheet(() => head("new nation") + item("plus", "blank flag", () => create(C.nation())) + item("dices", "random nation", () => create(randomNation()), "flag, name, motto, the lot") + item("star", "remix a real flag", templates) + item("download", "paste a share code", pasteSheet) + item("upload", "open a backup file", importFile));
const templates = () => sheet(() => head("remix a real flag") + `<div class="tiles">${C.TEMPLATES.map((t) => { const n = C.nation("", { ratio: t.ratio, layers: t.layers() }); return `<button class="tile" ${on(() => create(n))}>${C.flagSvg(n)}${t.name}</button>`; }).join("")}</div>`);
const pasteSheet = () => sheet(() => head("paste a share code") + `<textarea class="txt" id="code" placeholder="mc1.…" aria-label="share code" autocapitalize="off" spellcheck="false" ${on(() => {})}></textarea><div class="btns" style="margin-top:12px">${btn("open it", "check", async () => { let n; try { n = await C.decode($("#code").value); } catch { return toast("that code doesn't work. copy the whole thing and try again"); } create(n); }, "main")}</div>`);
const natMenu = (n) => sheet(() => head(esc(n.name || "unnamed")) + item("copy", "duplicate", async () => { const c = C.clean(n); if (n.place) c.place = structuredClone(n.place); c.name = (n.name || "unnamed") + " copy"; c.at = Date.now(); await put(c); close(); home(); }) + item("share-2", "share code", () => shareCode(n)) + item("trash", "delete", () => ask(`delete ${esc(n.name || "this nation")}?`, "delete", async () => { await tx("readwrite", (s) => s.delete(n.id)); list = list.filter((x) => x !== n); home(); }), "", "bad"));
const menu = () => sheet(() => head("MicroCreator") + item("download", "back up everything", () => { if (!list.length) return toast("nothing to back up yet"); deliver("save", "microcreator-backup.json", "application/json", new Blob([JSON.stringify({ microcreator: 1, nations: list })])); }, "one file with all your nations") + item("upload", "open a backup file", importFile) + item("info", "about", () => sheet(() => head("about") + `<p class="note">your nations live on this phone. the internet is only used for the world map and for things you put online yourself.<br><br>maps: openfreemap, © openmaptiles, data © openstreetmap contributors. place search: nominatim. map engine: maplibre, bsd license.<br><br>symbols are from game-icons.net by lorc, delapouite and contributors, cc by 3.0. buttons use lucide icons, isc license.</p>`)));
const pickFile = (accept, fn) => { const i = Object.assign(document.createElement("input"), { type: "file", accept }); i.onchange = () => i.files[0] && fn(i.files[0]); i.click(); };
const importFile = () => pickFile("application/json,.json", async (file) => {
  let done = 0, all = [];
  try { const j = JSON.parse(await file.text()); all = Array.isArray(j.nations) ? j.nations : [j]; } catch { return toast("that isn't a MicroCreator backup"); }
  for (const r of all) try { await put(C.clean(r)); done++; } catch { /* counted below */ }
  close(); home(); toast(done === all.length ? `added ${done} nation${done === 1 ? "" : "s"}` : `added ${done}, skipped ${all.length - done} broken`);
});

// ---------- editor shell ----------
const PANELS = [["layout", "layout-template"], ["symbols", "shapes"], ["colors", "palette"], ["layers", "layers"], ["size", "scaling"]];
const open = (n) => { C.upgrade(n); Object.assign(S, { n, tab: "flag", np: "about", panel: "layout", sel: null, pen: null, hi: 0 }); S.hist = [snap()]; S.real = null; shell(); };
const snap = () => JSON.stringify({ flag: S.n.flag, arms: S.n.arms ?? null }); // one undo step
const shell = () => {
  stopWave(); Land.stop(); const solo = S.tab !== "flag";
  render($("#view"), () => `<div class="ed ${solo ? "solo" : ""}"><div class="top">${ib("arrow-left", "back", home)}<div class="seg">${["flag", "arms", "nation", "card"].map((t) => `<button class="${S.tab === t ? "on" : ""}" aria-pressed="${S.tab === t}" ${on(() => { saveNow(); S.tab = t; S.sel = S.pen = null; shell(); })}>${t}</button>`).join("")}</div>${ib("share-2", "save or share", exportSheet)}</div>
    ${solo ? `<div class="body scroll" id="body"></div>` : `<div class="stage" id="stage"><div class="fit" id="fit"><svg id="flag"></svg><svg id="over"></svg></div><canvas id="wave" hidden></canvas><div class="tools" id="tools"></div></div><div class="panel scroll" id="side"></div><div class="panel scroll" id="panel"></div><div class="tabs" id="tabs"></div>`}</div>`);
  if (S.tab === "flag") { stageEvents(); new ResizeObserver(() => { fit(); draw(); }).observe($("#stage")); fit(); refresh(); }
  if (S.tab === "arms") armsTab();
  if (S.tab === "nation") nationTab();
  if (S.tab === "card") cardTab();
};
const refresh = () => { tools(); tabs(); panel(); draw(); };
const tools = () => { const el = $("#tools"); if (el) render(el, () => `<div>${ib("undo-2", "undo", () => step(-1), "", S.hi === 0)}${ib("redo-2", "redo", () => step(1), "", S.hi >= S.hist.length - 1)}</div><div>${ib("dices", "random flag", () => { const f = C.randomFlag(); S.n.flag.layers = f.layers; S.n.flag.ratio = f.ratio; S.sel = null; commit(); fit(); refresh(); })}${ib("wind", "wave", () => { S.wave = !S.wave; tools(); draw(); }, S.wave ? "on" : "")}</div>`); };
const tabs = () => { const el = $("#tabs"); if (el) render(el, () => PANELS.map(([p, i]) => `<button class="${!S.sel && !S.pen && S.panel === p ? "on" : ""}" ${on(() => { S.panel = p; S.sel = S.pen = null; $("#panel").scrollTop = 0; refresh(); })}>${ic(i)}${p}</button>`).join("")); };
const commit = () => {
  if (!S.n) return; const j = snap();
  if (j !== S.hist[S.hi]) { S.hist.length = S.hi + 1; S.hist.push(j); if (S.hist.length > 80) S.hist.shift(); S.hi = S.hist.length - 1; save(); if (S.tab === "arms") armsTab(); tools(); side(); }
  draw();
};
const step = (d) => { S.hi += d; Object.assign(S.n, JSON.parse(S.hist[S.hi])); if (!sel()) S.sel = null; save(); if (S.tab === "arms") return armsTab(); fit(); refresh(); };
const select = (id) => { if (S.sel === id) return; S.sel = id; const p = $("#panel"); if (p) p.scrollTop = 0; refresh(); };

// ---------- stage ----------
let scale = 1;
const fit = () => {
  const st = $("#stage"), el = $("#fit"); if (!st || !st.clientWidth) return;
  const W = C.flagW(S.n.flag), pad = 22, bottom = 48; scale = Math.min((st.clientWidth - pad * 2) / W, (st.clientHeight - pad - bottom) / H);
  Object.assign(el.style, { width: W * scale + "px", height: H * scale + "px", left: (st.clientWidth - W * scale) / 2 + "px", top: (st.clientHeight - bottom + pad - H * scale) / 2 + "px" });
  for (const s of el.children) s.setAttribute("viewBox", `0 0 ${W} ${H}`);
};
let guides = [];
const draw = () => {
  const el = $("#flag"); if (!el || !S.n) return;
  el.innerHTML = C.flagInner(S.n);
  const l = sel(), over = $("#over"), W = C.flagW(S.n.flag), u = 1 / scale; let o = "";
  for (const [ax, v] of guides) o += `<path d="${ax === "x" ? `M${v * W} 0V${H}` : `M0 ${v * H}H${W}`}" stroke="#ff4fa3" stroke-width="${1.5 * u}"/>`;
  if (l && l.t !== "field" && !l.hide) {
    const g = $(`[data-id="${l.id}"]`, el), b = g.getBBox(), p = 5 * u, x = b.x - p, y = b.y - p, w = b.width + 2 * p, h = b.height + 2 * p;
    const hd = (n, cx, cy) => `<g data-hd="${n}" transform="translate(${cx} ${cy})"><circle r="${22 * u}" fill="transparent"/><circle r="${8 * u}" fill="${n === "rot" ? "#58a6ff" : "#fff"}" stroke="${n === "rot" ? "#fff" : "#58a6ff"}" stroke-width="${2.5 * u}"/></g>`;
    o += `<g transform="${g.getAttribute("transform")}"><rect x="${x}" y="${y}" width="${w}" height="${h}" fill="none" stroke="#58a6ff" stroke-width="${2 * u}"/>${l.lock ? "" : `<path d="M${x + w / 2} ${y}v${-24 * u}" stroke="#58a6ff" stroke-width="${2 * u}"/>${hd("rot", x + w / 2, y - 24 * u)}${hd("size", x + w, y + h)}`}</g>`;
  } else if (l?.box) o += `<rect x="${l.box.x * W}" y="${l.box.y * H}" width="${l.box.w * W}" height="${l.box.h * H}" fill="none" stroke="#58a6ff" stroke-width="${2 * u}"/>`;
  over.innerHTML = o;
  waveSync();
};
const stageEvents = () => {
  const st = $("#stage"), P = new Map(); let g = null;
  const at = (e) => { const r = $("#flag").getBoundingClientRect(); return [(e.clientX - r.left) / scale, (e.clientY - r.top) / scale]; };
  const start = () => { // (re)anchor the gesture to the fingers that are down now
    const l = sel(), pts = [...P.values()]; if (!l || !pts.length || l.t === "field" || l.lock) { g = null; return; }
    g = { mode: pts.length > 1 ? "pinch" : g?.mode && g.mode !== "pinch" ? g.mode : "move", pts, x: l.x, y: l.y, size: l.size, rot: l.rot };
  };
  st.addEventListener("pointerdown", (e) => {
    if (e.target.closest(".tools")) return;
    try { st.setPointerCapture(e.pointerId); } catch { /* pointer already gone */ }
    P.set(e.pointerId, at(e));
    if (S.pen) { if (P.size === 1) penDown(at(e)); return; }
    if (P.size === 1) {
      const hd = e.target.closest("[data-hd]")?.dataset.hd; g = null;
      if (hd) { start(); if (g) g.mode = hd; return; }
      const hit = e.target.closest("[data-item]"), l = S.n.flag.layers.find((x) => x.id === hit?.dataset.id);
      if (l && !l.lock) select(l.id);
      else { // small symbols are hard to hit, so near the selected one still counts
        const cur = sel(), W = C.flagW(S.n.flag), [x, y] = at(e), near = cur && cur.t !== "field" && Math.hypot(x - cur.x * W, y - cur.y * H) < Math.max(cur.size * H * 0.5, 30 / scale);
        if (!near) { select(null); return; }
      }
    }
    start();
  });
  st.addEventListener("pointermove", (e) => {
    if (!P.has(e.pointerId)) return; if (S.pen) { if (P.keys().next().value === e.pointerId) for (const q of e.getCoalescedEvents?.().length ? e.getCoalescedEvents() : [e]) penMove(at(q)); return draw(); } P.set(e.pointerId, at(e)); const l = sel(); if (!g || !l) return;
    const W = C.flagW(S.n.flag), now = [...P.values()], [a] = g.pts, [b] = now, ox = g.x * W, oy = g.y * H; guides = [];
    const ang = (p, q) => Math.atan2(q[1] - p[1], q[0] - p[0]) * 180 / Math.PI, dist = (p, q) => Math.hypot(q[0] - p[0], q[1] - p[1]) || 1;
    const turn = (d) => { let r = (((g.rot + d + 180) % 360) + 360) % 360 - 180; if (S.snap) { const s = Math.round(r / 15) * 15; if (Math.abs(r - s) < 4) r = s; } l.rot = Math.round(r); };
    const grow = (k) => { l.size = Math.min(4, Math.max(0.02, g.size * k)); };
    if (g.mode === "rot") turn(ang([ox, oy], b) - ang([ox, oy], a));
    else if (g.mode === "size") grow(dist([ox, oy], b) / dist([ox, oy], a));
    else {
      let dx = b[0] - a[0], dy = b[1] - a[1];
      if (g.mode === "pinch" && now[1] && g.pts[1]) { grow(dist(b, now[1]) / dist(a, g.pts[1])); turn(ang(b, now[1]) - ang(a, g.pts[1])); dx = (dx + now[1][0] - g.pts[1][0]) / 2; dy = (dy + now[1][1] - g.pts[1][1]) / 2; }
      else if (!g.moved && Math.hypot(dx, dy) * scale < 5) return;
      g.moved = true;
      const snap = (v, size, ax) => { if (S.snap) { const c = [0, 1 / 4, 1 / 3, 1 / 2, 2 / 3, 3 / 4, 1]; for (const f of S.n.flag.layers) if (f.box && !f.hide) c.push(ax === "x" ? f.box.x + f.box.w / 2 : f.box.y + f.box.h / 2); const near = c.sort((p, q) => Math.abs(p - v) - Math.abs(q - v))[0]; if (Math.abs(near - v) * size * scale < 7) { guides.push([ax, near]); return near; } } return Math.min(1.5, Math.max(-0.5, v)); };
      l.x = snap((ox + dx) / W, W, "x"); l.y = snap((oy + dy) / H, H, "y");
    }
    draw();
  });
  const end = (e) => { if (!P.delete(e.pointerId)) return; if (S.pen) { if (!P.size) penUp(); return; } guides = []; if (P.size) start(); else { if (g) { g = null; commit(); panel(); } else draw(); } };
  st.addEventListener("pointerup", end); st.addEventListener("pointercancel", end);
};

// ---------- waving (off unless you turn it on, pauses while something is selected) ----------
let waveRaf = 0, cloth = null, clothKey = "";
const stopWave = () => { cancelAnimationFrame(waveRaf); waveRaf = 0; };
const waveSync = () => {
  const run = S.wave && !S.sel && !S.pen && S.tab === "flag", st = $("#stage"), cv = $("#wave"); if (!st) return;
  if (!run) { stopWave(); st.classList.remove("waving"); cv.hidden = true; return; }
  const W = C.flagW(S.n.flag), w = Math.round(W * scale * Math.min(2, devicePixelRatio)), key = snap() + w;
  if (key !== clothKey) { clothKey = key; raster(C.flagSvg(S.n), w, Math.round((w * H) / W)).then((c) => { if (key === clothKey) cloth = c; }); }
  if (!waveRaf) { cloth = null; clothKey = ""; waveRaf = requestAnimationFrame(waveFrame); waveSync(); }
};
const waveFrame = (t) => {
  waveRaf = requestAnimationFrame(waveFrame); if (!cloth) return;
  const st = $("#stage"), cv = $("#wave"), fitEl = $("#fit"), k = cloth.width / fitEl.offsetWidth, m = Math.ceil(cloth.height * 0.09);
  if (cv.hidden) { cv.hidden = false; st.classList.add("waving"); }
  const w = cloth.width, h = cloth.height; if (cv.width !== w || cv.height !== h + 2 * m) { cv.width = w; cv.height = h + 2 * m; }
  Object.assign(cv.style, { left: fitEl.offsetLeft + "px", top: fitEl.offsetTop - m / k + "px", width: w / k + "px", height: (h + 2 * m) / k + "px" });
  const c = cv.getContext("2d"), s = t / 1000, q = 2; c.globalCompositeOperation = "source-over"; c.clearRect(0, 0, w, cv.height);
  const ph = (x) => (x / w) * 8.5 - s * 3.6;
  for (let x = 0; x < w; x += q) c.drawImage(cloth, x, 0, q, h, x, m + Math.sin(ph(x)) * m * 0.85 * Math.min(1, (x / w) * 1.6), q, h);
  c.globalCompositeOperation = "source-atop";
  for (let x = 0; x < w; x += q) { const v = Math.cos(ph(x)) * Math.min(1, (x / w) * 1.6); c.fillStyle = v > 0 ? `rgba(0,0,0,${v * 0.26})` : `rgba(255,255,255,${-v * 0.16})`; c.fillRect(x, 0, q, cv.height); }
};

// ---------- panels ----------
const nameOf = (l) => (l.t === "field" ? C.FIELDS[l.kind].name + (l.box ? " (part)" : "") : l.t === "text" ? `“${l.text}”` : l.t === "image" ? "picture" : l.t === "draw" ? "drawing" : l.t === "arms" ? "coat of arms" : l.sym.replace(/-/g, " "));
const panel = () => { if (S.tab === "arms" && S.n) return armsTab(); const el = $("#panel"); if (!el) return; render(el, () => (S.pen ? penPanel() : sel() ? inspector(sel()) : { layout, symbols, colors, layers, size }[S.panel]())); side(); };
const side = () => { const el = $("#side"); if (el && S.tab === "flag") render(el, () => "<h2>layers</h2>" + layerList()); };
const paletteNow = () => { const u = C.usedColors(S.n.flag), out = [...u]; for (const c of ["#0039a6", "#ffffff", "#c8102e"]) if (out.length < 3 && !out.includes(c)) out.push(c); return out; };
const layout = () => {
  const pal = paletteNow(), tile = (name, layers, fn) => `<button class="tile" ${on(fn)}>${C.flagSvg({ images: {}, flag: { ratio: [2, 3], cut: "rect", layers } })}${name}</button>`;
  return chips([[false, "replace layout"], [true, "add on top"]], S.stack, (v) => { S.stack = v; panel(); }) +
    (S.stack ? chips(["bars", "shapes", "patterns"], S.over, (v) => { S.over = v; panel(); }) + `<div class="tiles">${C.OVERLAYS.filter((o) => o.group === S.over).map((o) => tile(o.name, [C.field("solid", ["#55585d"]), o.make(pal)], () => {
      if (S.n.flag.layers.length >= 80) return toast("80 layers is the limit");
      const l = o.make(pal), at = S.n.flag.layers.findLastIndex((x) => x.t === "field") + 1; S.n.flag.layers.splice(at, 0, l); commit(); select(l.id);
    })).join("")}</div>`
      : `<div class="tiles">${C.LAYOUTS.map((L) => tile(L.name, L.make(...pal), () => { S.n.flag.layers = [...L.make(...pal), ...S.n.flag.layers.filter((l) => l.t !== "field")]; commit(); draw(); })).join("")}</div>`);
};
const symGrid = (fn, redraw) => chips(C.CATS, S.cat, (c) => { S.cat = c; redraw(); }, "fit") + `<div class="syms">${[...C.SYMBOLS.values()].filter((s) => s.cat === S.cat).map((s) => `<button aria-label="${s.id}" title="${s.id}" ${on(() => fn(s.id))}><svg viewBox="-.5 -.5 1 1" fill="currentColor">${C.symPath(s.id)}</svg></button>`).join("")}</div>`;
const bestFill = () => { const bg = [...new Set(S.n.flag.layers.filter((l) => l.t === "field" && !l.hide).flatMap((l) => l.colors))].filter(C.isHex); return [...C.usedColors(S.n.flag), "#ffffff", "#111111"].map((c) => [c, Math.min(...bg.map((b) => C.contrast(b, c)), 21)]).sort((a, b) => b[1] - a[1])[0][0]; };
const add = (l) => { if (S.n.flag.layers.length >= 80) return toast("80 layers is the limit"); S.n.flag.layers.push(l); commit(); select(l.id); };
const symbols = () => `<div class="btns" style="margin-bottom:12px">${btn("text", "type", () => add(C.text(S.n.name || "text", 0.5, 0.5, 0.18, bestFill())))}${btn("picture", "image", () => pickFile("image/*", addImage))}${btn("draw", "pencil", startPen)}${btn("your arms", "shield", () => { S.n.arms ??= A.randomArms(S.n.flag); add({ id: C.newId(), t: "arms", x: 0.5, y: 0.5, size: 0.6, rot: 0, op: 1, flip: 0 }); })}</div>` + symGrid((id) => add(C.symbol(id, 0.5, 0.5, 0.45, bestFill())), panel);
const addImage = async (file) => {
  const n = S.n, url = URL.createObjectURL(file);
  try {
    const im = await loadImg(url), iw = im.naturalWidth || 512, ih = im.naturalHeight || 512, svg = file.type === "image/svg+xml", k = svg ? 1024 / Math.max(iw, ih) : Math.min(1, 1024 / Math.max(iw, ih));
    const c = Object.assign(document.createElement("canvas"), { width: Math.max(1, Math.round(iw * k)), height: Math.max(1, Math.round(ih * k)) }); c.getContext("2d").drawImage(im, 0, 0, c.width, c.height);
    if (S.n !== n) return; const id = C.newId(); n.images[id] = c.toDataURL(file.type === "image/jpeg" ? "image/jpeg" : "image/png", 0.88);
    add({ id: C.newId(), t: "image", img: id, ar: c.width / c.height, x: 0.5, y: 0.5, size: 0.5, rot: 0, op: 1, flip: 0 });
  } catch { toast("can't open that picture"); } finally { URL.revokeObjectURL(url); }
};
const colors = () => {
  const u = C.usedColors(S.n.flag), swap = (m) => { C.recolor(S.n.flag, m); commit(); panel(); };
  return `<div class="hd"><b>on your flag</b>${u.length > 1 ? btn("shuffle", "shuffle", () => swap(Object.fromEntries(u.map((c, i) => [c, u[(i + 1) % u.length]])))) : ""}</div>
    <div class="sws">${u.map((c) => { const was = JSON.stringify(S.n.flag.layers); return swatch(c, (v) => { S.n.flag.layers = JSON.parse(was); C.recolor(S.n.flag, { [c]: v }); }, false, "change " + c + " everywhere"); }).join("")}</div>
    <p class="note" style="margin-top:9px">tap one to change it everywhere.</p>
    <h2>palettes</h2><div class="pals">${C.PALETTES.map((p) => `<button aria-label="use palette ${p.join(" ")}" ${on(() => swap(Object.fromEntries(u.slice(0, p.length).map((c, i) => [c, p[i]]))))}>${p.map((c) => `<i style="--c:${c}"></i>`).join("")}</button>`).join("")}</div>`;
};
const move = (l, d) => { const a = S.n.flag.layers, i = a.indexOf(l), j = i + d; if (j < 0 || j >= a.length) return; [a[i], a[j]] = [a[j], a[i]]; commit(); panel(); };
const layerList = () => [...S.n.flag.layers].reverse().map((l) => `<div class="lay ${l.hide ? "off" : ""} ${l.id === S.sel ? "on" : ""}"><button class="row" ${on(() => select(l.id))}>${C.flagSvg({ ...S.n, flag: { ...S.n.flag, cut: "rect", layers: [{ ...l, hide: 0 }] } })}<span>${esc(nameOf(l))}</span></button>${ib("chevron-up", "move up", () => move(l, 1))}${ib("chevron-down", "move down", () => move(l, -1))}${ib(l.hide ? "eye-off" : "eye", l.hide ? "show" : "hide", () => { if (l.hide) delete l.hide; else l.hide = 1; commit(); panel(); })}</div>`).join("") || `<p class="note">no layers. pick a layout or add a symbol.</p>`;
const layers = () => layerList();
const RATIOS = [[2, 3], [3, 5], [1, 2], [5, 8], [10, 19], [3, 4], [1, 1], [3, 2]];
const size = () => {
  const fl = S.n.flag, set = (r) => { fl.ratio = r; commit(); fit(); draw(); panel(); }, cur = RATIOS.find((r) => r[0] === fl.ratio[0] && r[1] === fl.ratio[1]);
  const box = (i) => `<input class="txt" type="number" inputmode="decimal" style="width:84px;text-align:center" aria-label="${i ? "width" : "height"}" value="${fl.ratio[i]}" ${on((el, t) => { if (t !== "change") return; const r = [...fl.ratio]; r[i] = Math.min(100, Math.max(1, +el.value || 1)); if (r[1] / r[0] > 4 || r[1] / r[0] < 0.25) { toast("keep one side under 4 times the other"); return panel(); } set(r); })}>`;
  return `<h2>height : width</h2>${chips(RATIOS.map((r) => [r, r.join(":")]), cur, (r) => set([...r]), "wrap")}<div class="line"><span>custom</span><div class="line">${box(0)}:${box(1)}</div></div>
    <h2>cut</h2>${chips(Object.keys(C.CUTS).map((k) => [k, k === "rect" ? "rectangle" : k]), fl.cut, (k) => { fl.cut = k; commit(); panel(); }, "wrap")}
    ${toggle("snap to guides", S.snap, (v) => { S.snap = !!v; })}`;
};
const inspector = (l) => {
  const a = S.n.flag.layers, set = (k) => (v) => { l[k] = v; };
  const dup = () => { const c = { ...structuredClone(l), id: C.newId() }; if (c.t !== "field") { c.x = Math.min(1, c.x + 0.05); c.y = Math.min(1, c.y + 0.05); } a.splice(a.indexOf(l) + 1, 0, c); commit(); select(c.id); };
  const flip = (k) => { if (l[k]) delete l[k]; else l[k] = 1; commit(); panel(); };
  let o = `<div class="hd"><b>${esc(nameOf(l))}</b><div>${l.t === "field" ? "" : ib(l.lock ? "lock" : "lock-open", l.lock ? "unlock" : "lock", () => flip("lock"), l.lock ? "on" : "")}${ib("copy", "duplicate", dup)}${ib("trash", "delete", () => { a.splice(a.indexOf(l), 1); S.sel = null; commit(); refresh(); })}${ib("check", "done", () => select(null))}</div></div>`;
  if (l.t === "field") {
    const F = C.FIELDS[l.kind], many = Array.isArray(F.colors);
    o += `<h2>colors</h2><div class="sws">${l.colors.map((c, i) => (F.p.edge && i === 1 && !l.p.edge ? "" : swatch(c, (v) => { l.colors[i] = v; }, true, `color ${i + 1}`))).join("")}${many && l.colors.length < F.colors[1] ? ib("plus", "add color", () => { l.colors.push(C.SWATCHES[(l.colors.length * 5) % C.SWATCHES.length]); if (l.weights) l.weights.push(1); if (F.bands) l.p.n = Math.max(l.p.n, l.colors.length); commit(); panel(); }) : ""}${many && l.colors.length > F.colors[0] ? ib("x", "remove last color", () => { const was = l.colors.length; l.colors.pop(); l.weights?.pop(); if (F.bands && l.p.n === was) l.p.n--; commit(); panel(); }) : ""}</div>`;
    for (const [k, [label, lo, hi, st]] of Object.entries(F.p)) o += hi === 1 && st === 1 ? toggle(label, l.p[k], (v) => { l.p[k] = v; }) : slider(label, l.p[k], lo, hi, st, (v) => { l.p[k] = v; }, st < 1 ? 100 : 1);
    if (F.p.edge && !l.p.edge) o += `<p class="note">raise edge width to get an outline with its own color.</p>`;
    if (F.bands) o += `<h2>band sizes</h2>` + l.colors.map((c, i) => slider(`<i class="sw" style="--c:${c};display:inline-block;width:18px;height:18px;border-radius:5px;vertical-align:-4px"></i> ${i + 1}`, l.weights?.[i] ?? 1, 0.25, 12, 0.25, (v) => { l.weights ??= l.colors.map(() => 1); l.weights[i] = v; })).join("");
    o += pct("see-through", 1 - (l.op ?? 1), 0, 0.95, (v) => { l.op = 1 - v; });
    o += `<h2>area</h2>` + toggle("only part of the flag", !!l.box, (v) => { if (v) l.box = { x: 0, y: 0, w: 0.4, h: 0.5 }; else delete l.box; });
    if (l.box) for (const [k, n] of [["w", "width"], ["h", "height"], ["x", "from left"], ["y", "from top"]]) o += pct(n, l.box[k], ...C.REGION[k], (v) => { l.box[k] = v; });
    return o;
  }
  if (l.t === "draw") o += `<div class="btns">${btn("keep drawing", "pencil", () => startPen(l))}</div>`;
  if (l.t === "arms") o += `<div class="btns">${btn("change it in the arms tab", "shield", () => { S.tab = "arms"; S.sel = null; shell(); })}</div>`;
  if (l.t === "text") {
    o += `<input class="txt" maxlength="80" aria-label="text" value="${esc(l.text)}" ${on((el, t) => { l.text = el.value; draw(); if (t === "change") commit(); })}><div style="height:12px"></div>` + chips(Object.keys(C.FONTS), l.font, (v) => { l.font = v; commit(); panel(); }) + toggle("bold", l.bold, set("bold")) + pct("spacing", l.gap, -0.1, 1, set("gap"));
  }
  if (l.t === "symbol") o += `<div class="btns">${btn("swap symbol", "shapes", () => { const show = () => sheet(() => head("swap symbol") + symGrid((id) => { l.sym = id; close(); commit(); panel(); }, show)); show(); })}</div>`;
  if (l.t === "symbol" || l.t === "text") o += colorLine("color", l.fill, set("fill")) + colorLine("outline", l.stroke, set("stroke"), true) + (l.stroke !== "none" ? pct("outline width", l.sw, 0, 0.4, set("sw")) : "");
  o += pct("size", l.size, 0.02, 2, set("size")) + slider("turn", l.rot, -180, 180, 1, set("rot")) + pct("left / right", l.x, 0, 1, set("x")) + pct("up / down", l.y, 0, 1, set("y")) + pct("see-through", 1 - l.op, 0, 0.95, (v) => { l.op = 1 - v; }) + toggle("mirror", l.flip, set("flip"));
  o += `<div class="btns" style="margin:8px 0">${btn("center it", "crosshair", () => { l.x = l.y = 0.5; commit(); panel(); })}</div>`;
  if (l.t === "symbol") {
    const r = l.rep, rs = (n, k, st = 1, sc = 1) => slider(n, r[k], ...C.REP[k], st, (v) => { r[k] = v; }, sc);
    o += `<h2>repeat</h2>` + chips([["", "just one"], ["ring", "ring"], ["grid", "grid"]], r?.m ?? "", (m) => {
      if (m === (r?.m ?? "")) return; const base = r?.was ?? l.size;
      if (!m) { l.rep = null; l.size = base; } else { l.size = Math.max(0.02, base * 0.22); l.rep = { ...(m === "ring" ? C.ring(12, 0.3) : C.grid(5, 4, 0.16, 0.16)), was: base }; } commit(); panel();
    });
    if (r?.m === "ring") o += rs("how many", "n") + rs("radius", "r", 0.005, 100) + toggle("keep upright", r.up, (v) => { r.up = v; });
    if (r?.m === "grid") o += rs("columns", "cols") + rs("rows", "rows") + rs("gap across", "gx", 0.005, 100) + rs("gap down", "gy", 0.005, 100) + toggle("stagger rows", r.stag, (v) => { r.stag = v; });
  }
  return o;
};

// ---------- free drawing ----------
const startPen = (l) => { const col = l?.strokes?.at(-1)?.c ?? bestFill(); S.pen = { c: col, w: 0.03, id: l?.id ?? null, stroke: null }; S.sel = null; if (S.wave) S.wave = false; refresh(); };
const penLayer = () => S.n.flag.layers.find((l) => l.id === S.pen.id);
// flag units -> the drawing's own space, so you can keep drawing after moving or turning it
const penPoint = ([x, y]) => { const l = penLayer(), W = C.flagW(S.n.flag), a = (-l.rot * Math.PI) / 180, dx = x - l.x * W, dy = y - l.y * H, k = 1 / (l.size * H), q = (v) => +v.toFixed(4); return [q((dx * Math.cos(a) - dy * Math.sin(a)) * k * (l.flip ? -1 : 1)), q((dx * Math.sin(a) + dy * Math.cos(a)) * k)]; };
const penDown = (p) => {
  let l = penLayer(); if (!l) { if (S.n.flag.layers.length >= 80) return toast("80 layers is the limit"); l = C.drawing([]); S.pen.id = l.id; S.n.flag.layers.push(l); }
  if (l.strokes.length >= 400) return toast("this drawing is full, start a new one");
  S.pen.stroke = { c: S.pen.c, w: S.pen.w / l.size, p: penPoint(p) }; l.strokes.push(S.pen.stroke); draw();
};
const penMove = (p) => { const k = S.pen.stroke; if (!k || k.p.length >= 4000) return; const [x, y] = penPoint(p), d = Math.hypot(x - k.p.at(-2), y - k.p.at(-1)); if (d > 0.004) k.p.push(x, y); };
const penUp = () => { if (!S.pen.stroke) return; S.pen.stroke = null; commit(); };
const penPanel = () => `<div class="hd"><b>draw on the flag</b><div>${ib("check", "done", () => { S.pen = null; refresh(); })}</div></div>${colorLine("pen color", S.pen.c, (v) => { if (v !== "none") S.pen.c = v; })}${pct("pen size", S.pen.w, 0.005, 0.25, (v) => { S.pen.w = v; })}<p class="note">undo takes back one line at a time. when you're done you can move and resize the drawing like any symbol.</p>`;

// ---------- coat of arms ----------
const armsTab = () => {
  const n = S.n, body = $("#body"); if (!n.arms) { n.arms = A.randomArms(n.flag); S.hist[S.hi] = snap(); save(); }
  const a = n.arms, old = $("#armsp")?.scrollTop ?? 0, set = (k) => (v) => { a[k] = v; commit(); };
  const live = () => { const p = $("#armspic"); if (p) p.innerHTML = A.armsSvg(n); };
  const opt = (k, v, label, patch) => `<button class="opt ${a[k] === v ? "on" : ""}" aria-pressed="${a[k] === v}" aria-label="${label}" title="${label}" ${on(() => set(k)(v))}><svg viewBox="${patch.crop ?? "46 34 108 126"}">${A.armsInner({ ...a, side: "none", top: "none", ...patch, [k]: v }, "")}</svg></button>`;
  const color = (label, get, put) => colorLine(label, get(), (v) => { if (v !== "none") { put(v); live(); } });
  const pages = {
    shield: () => `<h2>shape</h2><div class="opts4">${Object.keys(A.SHIELDS).map((k) => opt("shield", k, k, {})).join("")}</div><h2>pattern</h2><div class="opts4">${Object.keys(A.PATTERNS).map((k) => opt("pattern", k, k, { sym: "none" })).join("")}</div>`,
    symbol: () => `<h2>how many</h2>${chips([[1, "one"], [2, "two"], [3, "three"], [4, "four"], [0, "no symbol"]], a.sym === "none" ? 0 : a.count, (v) => { if (v) { a.count = v; if (a.sym === "none") a.sym = "star"; } else a.sym = "none"; commit(); })}<div class="ctl"><span>size</span><input type="range" aria-label="symbol size" min="0.4" max="1.6" step="0.05" value="${a.scale}" ${on((el, t) => { a.scale = +el.value; live(); if (t === "change") commit(); })}></div><h2>symbol</h2>${symGrid(set("sym"), armsTab)}`,
    colors: () => color("shield", () => a.colors[0], (v) => { a.colors[0] = v; }) + color("pattern", () => a.colors[1], (v) => { a.colors[1] = v; }) + color("symbol", () => a.ink, (v) => { a.ink = v; }) + color("metal", () => a.metal, (v) => { a.metal = v; }) + color("ribbon", () => a.ribbon, (v) => { a.ribbon = v; }) + `<div class="btns" style="margin-top:8px">${btn("match my flag", "palette", () => { const r = A.randomArms(n.flag); a.colors = r.colors; a.ink = r.ink; commit(); })}</div>`,
    extras: () => toggle("ribbon", a.ribbonOn, (v) => { a.ribbonOn = v; }) + (a.ribbonOn ? `<input class="txt" maxlength="60" aria-label="ribbon motto" placeholder="${esc(n.info.motto || n.name || "motto")}" value="${esc(a.motto)}" ${on((el, t) => { a.motto = el.value; live(); if (t === "change") commit(); })}><p class="note" style="margin-top:7px">leave it empty to use your nation's motto.</p>` : "") +
      `<h2>on top</h2><div class="opts4">${Object.keys(A.TOPS).map((k) => opt("top", k, k, { crop: "46 -4 108 126" })).join("")}</div><h2>around it</h2><div class="opts4">${A.SIDES.map((k) => opt("side", k, k, { crop: "-2 0 204 212" })).join("")}</div>`,
  };
  render(body, () => `<div class="cardv arms"><div class="pic"><div id="armspic">${A.armsSvg(n)}</div><div class="tools">${`<div>${ib("undo-2", "undo", () => step(-1), "", S.hi === 0)}${ib("redo-2", "redo", () => step(1), "", S.hi >= S.hist.length - 1)}</div>`}${`<div>${ib("dices", "random coat of arms", () => { const m = a.motto; n.arms = { ...A.randomArms(n.flag), motto: m }; commit(); })}</div>`}</div></div>
    <div class="opts scroll" id="armsp">${chips([["shield", "shield"], ["symbol", "symbol"], ["colors", "colors"], ["extras", "motto + extras"]], S.ap, (v) => { S.ap = v; $("#armsp").scrollTop = 0; armsTab(); }, "fit")}${pages[S.ap]()}</div></div>`);
  $("#armsp").scrollTop = old;
};

// ---------- nation ----------
const NP = [["about", "about"], ["map", "map"], ["citizens", "citizens"], ["website", "website"]];
const nationTab = () => {
  Land.stop();
  render($("#body"), () => `<div class="np"><div class="subnav">${chips(NP, S.np, (v) => { S.np = v; nationTab(); }, "fit")}</div><div class="npb scroll" id="npb"></div></div>`);
  ({ about: aboutPage, map: mapPage, citizens: () => People.citizens(S.n), website: sitePage })[S.np]();
};
const inp = (get, set, cls = "", max = 120, extra = "") => `<input class="txt ${cls}" maxlength="${max}" value="${esc(get)}" ${extra} ${on((el) => { set(el.value); save(); })}>`;
const area = (label, get, set, max, hint = "") => `<label class="fld"><span>${label}</span><textarea class="txt" maxlength="${max}" rows="6" placeholder="${hint}" ${on((el) => { set(el.value); save(); })}>${esc(get)}</textarea></label>`;
const aboutPage = () => {
  const n = S.n;
  render($("#npb"), () => `<div class="form"><label class="fld"><span>name</span>${inp(n.name, (v) => { n.name = v.trimStart(); }, "big", 60)}</label>
    <div class="btns" style="margin-top:12px">${btn("random name", "dices", () => { n.name = C.randomName(); save(); aboutPage(); })}${btn("fill the blanks", "plus", () => { if (!n.name) n.name = C.randomName(); n.info = { ...C.randomInfo(n.name), ...Object.fromEntries(Object.entries(n.info).filter(([, v]) => v)) }; save(); aboutPage(); })}</div>
    <div class="two">${C.FACTS.map(([k, l]) => `<label class="fld ${k === "official" || k === "motto" ? "wide" : ""}"><span>${l}</span>${inp(n.info[k] ?? "", (v) => { if (v) n.info[k] = v; else delete n.info[k]; })}</label>`).join("")}</div>
    ${area("history", n.lore, (v) => { n.lore = v; }, 2000, "how did it all begin?")}</div>`);
};
const mapPage = () => {
  const n = S.n, el = $("#npb"), real = S.real ?? (n.map.terrain === "real" || !!n.place?.areas.length), kind = () => chips([[false, "made up"], [true, "real place"]], real, (v) => { S.real = v; if (v && n.map.shape) n.map.terrain = "real"; if (!v && n.map.terrain === "real") n.map.terrain = "island"; save(); nationTab(); });
  render(el, () => `<div class="mp"><div class="subnav">${kind()}</div><div id="mpb" class="scroll"></div></div>`);
  if (real) return Land.show($("#mpb"), ui);
  render($("#mpb"), () => `<div class="form" style="padding-top:0">${chips(C.TERRAINS, n.map.terrain, (t) => { n.map.terrain = t; save(); mapPage(); })}<div class="map" id="map">${mapSvg(n)}</div>
    <div class="line"><span>tap the map to move the capital</span>${btn("new shape", "dices", () => { n.map.seed = C.rnd(1e6); save(); $("#map").innerHTML = mapSvg(n); })}</div></div>`);
  $("#map").addEventListener("click", (e) => { const r = $("#map").getBoundingClientRect(); n.map.x = Math.min(0.97, Math.max(0.03, (e.clientX - r.left) / r.width)); n.map.y = Math.min(0.97, Math.max(0.12, (e.clientY - r.top) / r.height)); save(); $("#map").innerHTML = mapSvg(n); });
};

// ---------- website ----------
let sitePg = "index.html";
const siteFiles = () => Site.buildSite(S.n, S.n.online);
const sitePage = () => {
  const n = S.n, st = n.site, entry = (key, one, icon) => `<h2>${key}</h2>${n[key].map((x) => `<button class="item" ${on(() => entrySheet(key, one, x))}>${ic(icon)}<span>${esc(x.t || "untitled")}<small class="cut">${esc(x.b || "empty")}</small></span></button>`).join("")}<div class="btns" style="margin-top:6px">${btn("add " + one, "plus", () => { if (n[key].length >= 100) return toast("100 is the limit"); entrySheet(key, one, null); })}</div>`;
  render($("#npb"), () => `<div class="form"><div class="frame" id="frame"></div>
    ${chips(C.SITES.map((k) => [k, k]), st.style, (v) => { st.style = v; save(); sitePage(); }, "fit")}
    <div class="btns">${btn("save zip", "download", () => outSite("save"))}${btn("share zip", "share-2", () => outSite("share"), "main")}</div><div style="height:6px"></div>${item("info", "how to put it on the internet", siteHelp)}
    ${area("welcome text", st.intro, (v) => { st.intro = v; livePreview(); }, 1000, "say hi to your visitors")}
    ${entry("laws", "a law", "scroll-text")}${entry("news", "news", "newspaper")}
    <h2>pages</h2>${C.SITE_PAGES.map((k) => toggle(k === "people" ? "citizens, with names" : k, !st.off.includes(k), (v) => { st.off = v ? st.off.filter((x) => x !== k) : [...st.off, k]; save(); sitePage(); })).join("")}
    <p class="note">empty pages are left out. facts, history and map come from the other tabs. photos are never on the website.${n.place?.share ? " <b>the map page shows the real place</b>, you turned that on in the map." : ""}</p></div>`);
  preview();
};
let liveT = 0; const livePreview = () => { clearTimeout(liveT); liveT = setTimeout(() => { if ($("#frame")) preview(); }, 500); };
const preview = () => {
  const files = siteFiles(); if (!files.some(([f]) => f === sitePg)) sitePg = "index.html";
  // no scripts in there: it's only for looking
  const f = Object.assign(document.createElement("iframe"), { title: "website preview" }); f.setAttribute("sandbox", "allow-same-origin");
  f.onload = () => { f.contentDocument.addEventListener("click", (e) => { const a = e.target.closest("a"); if (a || e.target.closest("button")) e.preventDefault(); const h = a?.getAttribute("href"); if (h && /^[a-z]+\.html$/.test(h)) { sitePg = h; preview(); } }); f.contentDocument.addEventListener("submit", (e) => e.preventDefault()); };
  f.srcdoc = Site.previewPage(files, sitePg); $("#frame").replaceChildren(f);
};
const entrySheet = (key, one, x) => {
  const n = S.n, v = x ? { ...x } : { t: "", b: "", ...(key === "news" ? { d: new Date().toISOString().slice(0, 10) } : {}) }, inS = (label, k, tag) => `<label class="fld"><span>${label}</span>${tag === "area" ? `<textarea class="txt" maxlength="2000" rows="6" ${on((el) => { v[k] = el.value; })}>${esc(v[k])}</textarea>` : `<input class="txt" type="${tag}" maxlength="120" value="${esc(v[k])}" ${on((el) => { v[k] = el.value; })}>`}</label>`;
  const done = () => { save(); close(); sitePage(); };
  sheet(() => head(x ? "change " + one.replace(/^a /, "") : "add " + one) + inS("title", "t", "text") + (key === "news" ? inS("date", "d", "date") : "") + inS("text", "b", "area") + `<div class="btns" style="margin-top:14px">${x ? btn("delete", "trash", () => { n[key].splice(n[key].indexOf(x), 1); done(); }, "bad") : ""}${btn("save", "check", () => { if (!v.t.trim()) return toast("it needs a title"); if (key === "news" && !v.d) v.d = new Date().toISOString().slice(0, 10); if (x) Object.assign(x, v); else n[key].push(v); done(); }, "main")}</div>`);
};
const siteHelp = () => sheet(() => head("put it on the internet") + `<ol class="steps"><li>save the zip and unpack it.</li><li>make a new public repo on github and upload all the files.</li><li>in the repo, open settings, then pages. pick the main branch and save.</li><li>after a minute your site is at yourname.github.io/reponame.</li></ol><p class="note" style="margin-top:12px">it's plain html, so netlify, neocities or any other host works too. ${S.n.online ? "the citizenship form sends applications straight to your citizens tab." : "the nation isn't online yet, so the citizenship form gives people a code to send you. put the nation online first and applications arrive by themselves."}</p>`);
const outSite = async (how) => {
  const n = S.n, W = C.flagW(n.flag); if (!n.name) return toast("give your nation a name first");
  try { const png = new Uint8Array(await (await toPng(C.flagSvg(n), 1200, (1200 * H) / W)).arrayBuffer()); await deliver(how, slug(n) + "-website.zip", "application/zip", Site.zip([...siteFiles(), ["preview.png", png]])); } catch { toast("couldn't make the website"); }
};

// ---------- card ----------
const cardTab = () => {
  const n = S.n, c = cardSvg(n), set = (k) => (v) => { n.card[k] = v; save(); cardTab(); };
  render($("#body"), () => `<div class="cardv"><div class="pic">${c.svg}</div><div class="opts">${chips(C.CARDS, n.card.kind, set("kind"))}${chips(C.THEMES.map((t) => [t, t === "flag" ? "flag colors" : t]), n.card.theme, set("theme"))}<div class="btns">${btn("save", "download", () => outCard("save"))}${btn("share", "share-2", () => outCard("share"), "main")}</div></div></div>`);
};
const outCard = async (how) => { const n = S.n, c = cardSvg(n); try { deliver(how, `${slug(n)}-${n.card.kind}.png`, "image/png", await toPng(c.svg, c.w * 1.5, c.h * 1.5)); } catch { toast("couldn't make the picture"); } };

// ---------- save + share ----------
const slug = (n) => (n.name || "flag").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, "-").replace(/^-|-$/g, "").slice(0, 40) || "flag";
const loadImg = (src) => new Promise((ok, no) => { const i = new Image(); i.onload = () => ok(i); i.onerror = no; i.src = src; });
const raster = async (svg, w, h) => {
  // explicit size, or some webviews draw it at 150px and scale up
  const url = URL.createObjectURL(new Blob([svg.replace(/^<svg /, `<svg width="${w}" height="${h}" `)], { type: "image/svg+xml" }));
  try { const im = await loadImg(url), c = Object.assign(document.createElement("canvas"), { width: w, height: h }); c.getContext("2d").drawImage(im, 0, 0, w, h); return c; } finally { URL.revokeObjectURL(url); }
};
const toPng = async (svg, w, h) => { const c = await raster(svg, Math.round(w), Math.round(h)); return new Promise((ok, no) => c.toBlob((b) => (b ? ok(b) : no(new Error("too big"))), "image/png")); };
const deliver = async (how, name, mime, blob) => {
  close();
  if (native) { const data = C.b64(new Uint8Array(await blob.arrayBuffer())); if (how === "share") native.share(name, mime, data); else toast(native.save(name, mime, data) ? (mime.startsWith("image/png") ? "saved to pictures/MicroCreator" : "saved to downloads/MicroCreator") : "couldn't save it"); return; }
  const a = Object.assign(document.createElement("a"), { href: URL.createObjectURL(blob), download: name }); a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 9000); toast("saved");
};
let pngW = 2000;
const armsExport = () => {
  const n = S.n, name = slug(n) + "-arms", png = async (how) => { try { deliver(how, name + ".png", "image/png", await toPng(A.armsSvg(n), pngW, (pngW * 222) / 200)); } catch { toast("couldn't make the picture. try a smaller size"); } };
  sheet(() => head("save or share the arms") + `<div style="max-width:150px;margin:0 auto 16px">${A.armsSvg(n)}</div>` + chips([[1000, "1000 px"], [2000, "2000 px"], [4000, "4000 px"]], pngW, (v) => { pngW = v; armsExport(); }) +
    `<div class="btns">${btn("save png", "download", () => png("save"))}${btn("share png", "share-2", () => png("share"), "main")}</div><div style="height:8px"></div>` + item("download", "save svg", () => deliver("save", name + ".svg", "image/svg+xml", new Blob([A.armsSvg(n)], { type: "image/svg+xml" })), "sharp at any size") + item("copy", "share code", () => shareCode(n), "the whole nation, editable"));
};
const exportSheet = () => {
  if (S.tab === "arms") return armsExport();
  const n = S.n, W = C.flagW(n.flag), png = async (how) => { try { deliver(how, slug(n) + ".png", "image/png", await toPng(C.flagSvg(n), pngW, (pngW * H) / W)); } catch { toast("couldn't make the picture. try a smaller size"); } };
  const svg = () => new Blob([C.flagSvg(n, 1200).replace(/ data-(id|item)="[^"]*"/g, "")], { type: "image/svg+xml" });
  sheet(() => head("save or share the flag") + `<div style="max-width:220px;margin:0 auto 16px">${C.flagSvg(n)}</div>` + chips([[1000, "1000 px"], [2000, "2000 px"], [4000, "4000 px"]], pngW, (v) => { pngW = v; exportSheet(); }) +
    `<div class="btns">${btn("save png", "download", () => png("save"))}${btn("share png", "share-2", () => png("share"), "main")}</div><div style="height:8px"></div>` + item("download", "save svg", () => deliver("save", slug(n) + ".svg", "image/svg+xml", svg()), "sharp at any size, opens in inkscape") + item("copy", "share code", () => shareCode(n), "a friend pastes it to get the whole nation, editable"));
};
const shareCode = async (n) => {
  n = C.forShare(n); const code = await C.encode(n), long = code.length > 20000;
  sheet(() => head("share code") + (long ? `<p class="note" style="margin-bottom:12px">this one has pictures in it, so the code is too long for a message. send it as a file instead, it opens with “open a backup file”.</p>` : `<textarea class="txt" readonly aria-label="share code" ${on(() => {})}>${code}</textarea>`) +
    `<div class="btns" style="margin-top:12px">${long ? "" : btn("copy", "copy", async () => { await copy(code); close(); toast("copied"); }, "main")}${btn("send as file", "share-2", () => deliver("share", slug(n) + ".json", "application/json", new Blob([JSON.stringify(n)])), long ? "main" : "")}</div>`);
};

// android's back button: true means we handled it
window.mcBack = () => { if (close()) return true; if (S.world) { home(); return true; } if (Land.back()) return true; if (S.pen) { S.pen = null; refresh(); return true; } if (S.sel) { select(null); return true; } if (S.n) { home(); return true; } return false; };
const copy = async (t) => { if (native) native.copy(t); else await navigator.clipboard.writeText(t).catch(() => {}); };
// what the other modules may use
const ui = { S, on, render, btn, ib, ic, chips, sheet, close, head, item, ask, toast, save, pickFile, deliver, toPng, loadImg, copy, slug, home };
People.init(ui);
home();
