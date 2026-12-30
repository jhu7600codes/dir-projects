// claim a real place: map, search, borders, towns. map data is openstreetmap through openfreemap, search is nominatim.
import * as C from "./core.js";
const $ = (s) => document.querySelector(s), { esc } = C;
const TILES = "https://tiles.openfreemap.org/styles/liberty", GEO = "https://nominatim.openstreetmap.org";
const PAD = { top: 84, bottom: 34, left: 28, right: 28 }; // the search bar covers the top
let G = null, map = null, T = {}, alive = 0;
export const stop = () => { alive++; map?.remove(); map = null; T = {}; };
/** true if the back button had something to cancel */
export const back = () => { if (!map || !T.mode) return false; mode(null); return true; };

const place = () => (U.S.n.place ??= { areas: [], pins: [], share: 0 });
let U; // ui helpers from app.js
const changed = () => { const n = U.S.n, s = C.shapeOf(place()); if (s) { n.map.shape = s; n.map.terrain = "real"; } else { delete n.map.shape; if (n.map.terrain === "real") n.map.terrain = "island"; } if (n.place.pins[0]?.name) n.info.capital = n.place.pins[0].name; U.save(); paint(); panel(); };
const color = () => C.usedColors(U.S.n.flag).filter((c) => C.lum(c) < 0.6).sort((a, b) => C.lum(b) - C.lum(a))[0] ?? "#c8102e";
const poly = (polys) => ({ type: "Feature", properties: {}, geometry: { type: "MultiPolygon", coordinates: polys.map((g) => g.map((r) => [...r, r[0]])) } });
const fc = (features) => ({ type: "FeatureCollection", features });
const all = () => place().areas.flatMap((a) => a.polys);
const draft = () => (T.mode === "circle" && T.at ? [C.circleRing(...T.at, T.r)] : T.mode === "draw" && T.pts.length > 2 ? [T.pts] : null);
let marks = [];
const pinEl = (html, cls, label) => { const e = document.createElement("button"); e.className = cls; e.setAttribute("aria-label", label); e.innerHTML = html; return e; };
const paint = () => {
  if (!map?.getSource("claim")) return;
  map.getSource("claim").setData(fc(all().length ? [poly(all())] : []));
  const d = draft(); map.getSource("draft").setData(fc([...(d ? [poly([d])] : []), ...(T.mode === "draw" && T.pts.length === 2 ? [{ type: "Feature", properties: {}, geometry: { type: "LineString", coordinates: T.pts } }] : [])]));
  marks.forEach((m) => m.remove()); marks = [];
  place().pins.forEach((p, i) => {
    const e = pinEl(`${i ? "<i></i>" : C.flagSvg(U.S.n, 40)}<span>${esc(p.name || "town")}</span>`, i ? "town" : "town cap", p.name || "town");
    e.onclick = (ev) => { ev.stopPropagation(); if (!T.mode) pinSheet(p); };
    const m = new G.Marker({ element: e, anchor: "bottom", draggable: !T.mode }).setLngLat([p.lon, p.lat]).addTo(map);
    m.on("dragend", () => { const q = m.getLngLat().wrap(); p.lon = q.lng; p.lat = q.lat; changed(); }); marks.push(m);
  });
  if (T.mode === "draw") T.pts.forEach((p, i) => { const m = new G.Marker({ element: pinEl("", "dot", "border point"), draggable: true }).setLngLat(p).addTo(map); m.on("drag", () => { const q = m.getLngLat(); T.pts[i] = [q.lng, q.lat]; const s = draft(); if (s) map.getSource("draft").setData(fc([poly([s])])); }); m.on("dragend", () => { paint(); panel(); }); marks.push(m); });
};
const mode = (m) => { T = { mode: m, pts: [], at: null, r: 100, found: null }; if (m === "circle") T.r = Math.max(3, Math.min(5e5, (map.getBounds().getEast() - map.getBounds().getWest()) * 111320 * Math.cos(map.getCenter().lat * Math.PI / 180) * 0.2)); paint(); panel(); };
const addArea = (name, polys) => { if (place().areas.length >= 60) return U.toast("60 pieces is the limit"); place().areas.push({ name, polys }); T = {}; changed(); };
const pinSheet = (p, fresh) => {
  let v = p.name;
  U.sheet(() => U.head(fresh ? "new town" : "town") + `<input class="txt" id="pinname" maxlength="60" placeholder="its name" aria-label="town name" value="${esc(p.name)}" ${U.on((el) => { v = el.value; })}><div class="btns" style="margin-top:12px">${fresh ? "" : U.btn("delete", "trash", () => { place().pins.splice(place().pins.indexOf(p), 1); U.close(); changed(); }, "bad")}${fresh || place().pins[0] === p ? "" : U.btn("make it the capital", "star", () => { const a = place().pins; a.splice(a.indexOf(p), 1); a.unshift(p); U.close(); changed(); })}${U.btn("save", "check", () => { p.name = v.trim() || "town"; if (fresh) { if (place().pins.length >= 60) return U.toast("60 towns is the limit"); place().pins.push(p); } T = {}; U.close(); changed(); }, "main")}</div>`);
  $("#pinname").focus();
};
const tap = (e) => {
  const at = [+e.lngLat.lng.toFixed(7), +e.lngLat.lat.toFixed(7)];
  if (T.mode === "draw") { if (T.pts.length >= 500) return U.toast("that's a lot of corners. finish this piece first"); T.pts.push(at); }
  else if (T.mode === "circle") T.at = at;
  else if (T.mode === "pin") return pinSheet({ name: place().pins.length ? "" : U.S.n.info.capital ?? "", lon: at[0], lat: at[1] }, true);
  else if (T.mode === "house") {
    if (map.getZoom() < 14.5) { U.toast("zoom in until you see single buildings"); return; }
    const p = e.point, f = map.queryRenderedFeatures([[p.x - 4, p.y - 4], [p.x + 4, p.y + 4]]).find((x) => x.sourceLayer === "building");
    if (!f) return U.toast("no building there, or the map doesn't know it. draw it instead");
    const g = f.geometry, cs = g.type === "Polygon" ? [g.coordinates] : g.coordinates, inside = (r) => r.reduce((a, q, i) => { const o = r[(i + 1) % r.length]; return (q[1] > at[1]) !== (o[1] > at[1]) && at[0] < ((o[0] - q[0]) * (at[1] - q[1])) / (o[1] - q[1]) + q[0] ? !a : a; }, false);
    const one = cs.find((x) => inside(x[0])) ?? cs[0]; return addArea("building", [one.map((r) => r.slice(0, -1).map(([a, b]) => [+a.toFixed(7), +b.toFixed(7)]))]);
  } else return;
  paint(); panel();
};
let lastAsk = 0;
const ask = async (path) => { const wait = lastAsk + 1100 - Date.now(); lastAsk = Date.now() + Math.max(0, wait); if (wait > 0) await new Promise((r) => setTimeout(r, wait)); const r = await fetch(GEO + path, { signal: AbortSignal.timeout(15000) }); if (!r.ok) throw 0; return r.json(); }; // nominatim allows one a second
const search = async () => {
  const q = $("#place").value.trim(); if (!q) return; $("#place").blur(); const mine = alive;
  let res; try { res = await ask("/search?format=jsonv2&limit=8&q=" + encodeURIComponent(q)); } catch { return U.toast("search didn't work. check your internet"); }
  if (mine !== alive) return; if (!res.length) return U.toast("found nothing. try another spelling");
  U.sheet(() => U.head("places") + res.map((x) => U.item("map-pin", esc(x.name || x.display_name.split(",")[0]), () => { U.close(); go(x); }, esc(x.display_name))).join(""));
};
const go = (x) => { const [s, n, w, e] = x.boundingbox.map(Number); map.fitBounds([[w, s], [e, n]], { padding: PAD, maxZoom: 18, duration: 1500 }); T = { found: { ...x, span: Math.max(n - s, e - w) } }; paint(); panel(); };
const claimFound = async () => {
  const x = T.found, mine = alive; U.toast("getting its borders");
  let g; try { g = (await ask(`/lookup?format=jsonv2&polygon_geojson=1&polygon_threshold=${(x.span / 700).toFixed(7)}&osm_ids=${x.osm_type[0].toUpperCase()}${x.osm_id}`))[0]?.geojson; } catch { return U.toast("couldn't get the borders. try again"); }
  if (mine !== alive) return;
  const polys = g?.type === "Polygon" ? [g.coordinates] : g?.type === "MultiPolygon" ? g.coordinates : null; if (!polys) return U.toast("this place has no borders on the map. draw them or use a circle");
  // biggest pieces first, so huge coastlines lose rocks and not the mainland
  let left = 6000; const out = []; for (const p of [...polys].sort((a, b) => b[0].length - a[0].length).slice(0, 300)) { const k = p.reduce((a, r) => a + r.length, 0); if (k > left) continue; left -= k; out.push(p.map((r) => r.slice(0, -1)).filter((r) => r.length > 2)); }
  if (!out.length) return U.toast("those borders are too detailed"); addArea((x.name || x.display_name.split(",")[0]).slice(0, 80), out.filter((p) => p.length));
};
const TOOLS = [["draw", "spline", "draw a border"], ["house", "house", "tap a building"], ["circle", "circle", "circle"], ["pin", "map-pin", "add a town"]];
const HELP = { draw: "tap the corners one by one. drag a dot to fix it.", house: "zoom in and tap a building to take it.", circle: "tap where the middle is.", pin: "tap where the town goes. the first one is your capital." };
const panel = () => {
  const el = $("#landp"); if (!el) return; $("#find").hidden = !!T.mode; const p = place(), sum = C.areaOf(all()), d = draft();
  U.render(el, () => {
    if (T.mode) return `<div class="hd"><b>${TOOLS.find((t) => t[0] === T.mode)[2]}</b><div>${U.ib("x", "cancel", () => mode(null))}</div></div><p class="note">${HELP[T.mode]}</p>` +
      (T.mode === "circle" ? `<div class="ctl" style="grid-template-columns:70px 1fr"><span>size</span><input type="range" aria-label="circle size" min="1" max="13.12" step="0.01" value="${Math.log(T.r)}" ${U.on((x) => { T.r = Math.exp(+x.value); paint(); const t = $("#dsize"); if (t && T.at) t.textContent = C.areaText(C.areaOf([draft()])); })}></div>` : "") +
      (d ? `<p id="dsize" style="margin:8px 0">${C.areaText(C.areaOf([d]))}</p>` : "") + `<div class="btns" style="margin-top:10px">${T.mode === "draw" && T.pts.length ? U.btn("undo", "undo-2", () => { T.pts.pop(); paint(); panel(); }) : ""}${d ? U.btn("claim it", "check", () => addArea(T.mode === "circle" ? "circle" : "border", [draft()]), "main") : ""}</div>`;
    return (T.found ? `<div class="hd"><b>${esc(T.found.name || "this place")}</b><div>${U.ib("x", "forget it", () => { T = {}; panel(); })}</div></div><div class="btns" style="margin-bottom:14px">${U.btn("claim all of it", "flag", claimFound, "main")}</div>` : "") +
      `<div class="tools4">${TOOLS.map(([m, i, l]) => `<button ${U.on(() => map && mode(m))}>${U.ic(i)}${l}</button>`).join("")}</div>` +
      (sum ? `<p style="margin-top:14px"><b>${C.areaText(sum)}</b></p><p class="note">${C.areaLike(sum)}</p>` : `<p class="note" style="margin-top:14px">nothing claimed yet. search for a place, or use a tool.</p>`) +
      p.areas.map((a) => `<div class="line"><span>${esc(a.name)}, ${C.areaText(C.areaOf(a.polys))}</span>${U.ib("trash", "give up " + esc(a.name), () => U.ask(`give up ${esc(a.name)}?`, "give up", () => { p.areas.splice(p.areas.indexOf(a), 1); changed(); }))}</div>`).join("") +
      p.pins.map((q, i) => `<div class="line"><span>${esc(q.name)}${i ? "" : ", capital"}</span>${U.ib("ellipsis-vertical", "change " + esc(q.name), () => pinSheet(q))}</div>`).join("") +
      (sum ? `<div class="line" style="margin-top:8px"><span>show the real place when i share this</span><button class="toggle ${p.share ? "on" : ""}" role="switch" aria-checked="${!!p.share}" aria-label="show the real place when i share this" ${U.on(() => { p.share = p.share ? 0 : 1; U.save(); panel(); })}></button></div><p class="note">${p.share ? "anyone you share with can see exactly where it is. turn this off if it's your home." : "people only see the outline and town names, not where it is."}</p>` : "");
  });
};
export const show = async (el, ui) => {
  U = ui; stop(); const mine = alive;
  U.render(el, () => `<div class="land"><div class="mapbox"><div id="gl"></div><form class="find" id="find"><input class="txt" id="place" type="search" enterkeyhint="search" placeholder="search the world" aria-label="search the world" autocomplete="off" ${U.on(() => {})}><button class="ib" aria-label="search" type="submit">${U.ic("search")}</button></form></div><div class="opts scroll" id="landp"></div></div>`);
  $("#find").addEventListener("submit", (e) => { e.preventDefault(); search(); }); panel();
  try {
    if (!G) { const m = await import("./vendor/maplibre-gl.js"); m.setWorkerUrl(new URL("./vendor/maplibre-gl-worker.js", import.meta.url).href); G = m; }
    if (mine !== alive || !$("#gl")) return;
    map = new G.Map({ container: "gl", style: TILES, center: [14, 30], zoom: 0.9, attributionControl: false, dragRotate: false, pitchWithRotate: false, maxPitch: 0 });
  } catch { $("#gl").innerHTML = `<p class="note" style="padding:90px 24px">the map can't start on this phone. updating "android system webview" in the play store usually fixes it.</p>`; return; }
  map.touchZoomRotate.disableRotation(); map.addControl(new G.AttributionControl({ compact: false, customAttribution: "" }));
  let warned = 0; map.on("error", () => { if (!warned++ && !navigator.onLine) U.toast("the map needs internet"); });
  map.on("style.load", () => {
    map.setProjection({ type: "globe" }); const c = color();
    for (const [id, col] of [["claim", c], ["draft", "#1769e0"]]) { map.addSource(id, { type: "geojson", data: fc([]) }); map.addLayer({ id: id + "f", type: "fill", source: id, paint: { "fill-color": col, "fill-opacity": 0.32 } }); map.addLayer({ id: id + "l", type: "line", source: id, layout: { "line-join": "round" }, paint: { "line-color": col, "line-width": 3.5 } }); }
    paint();
  });
  map.on("click", tap);
  const pts = [...all().flatMap((g) => g[0]), ...place().pins.map((p) => [p.lon, p.lat])];
  if (pts.length) { const b = new G.LngLatBounds(pts[0], pts[0]); for (const q of pts) b.extend(q); map.fitBounds(b, { padding: PAD, maxZoom: 18, duration: 0 }); }
  window.mcMap = map; // for tests
};
