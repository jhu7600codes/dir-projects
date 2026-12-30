import test from "node:test";
import assert from "node:assert/strict";
import * as c from "../app/src/main/assets/www/core.js";

const ok = (n) => { const s = c.flagSvg(n); assert.doesNotMatch(s, /NaN|undefined|Infinity|\[object/); return s; };

test("every template, layout and field renders", () => {
  for (const t of c.TEMPLATES) ok(c.nation(t.name, { ratio: t.ratio, layers: t.layers() }));
  for (const l of c.LAYOUTS) ok(c.nation("x", { layers: l.make("#111111", "#ffffff", "#ff0000") }));
  for (const k in c.FIELDS) for (const cut in c.CUTS) ok(c.nation("x", { cut, layers: [c.field(k, Array(4).fill("#123456"))] }));
});
test("random nations render and survive a share code", async () => {
  for (let i = 0; i < 200; i++) {
    const n = c.nation(c.randomName(), c.randomFlag()); n.info = c.randomInfo(n.name);
    const back = await c.decode("look: " + (await c.encode(n)));
    const strip = (s) => s.replace(/ (id|data-id)="[^"]*"/g, "").replace(/#u\d+/g, "");
    assert.equal(strip(ok(back)), strip(ok(n)));
    assert.deepEqual(back.info, n.info);
    assert.notEqual(back.id, n.id);
  }
});
test("clean() lets nothing hostile through", () => {
  const bad = '"/><script>alert(1)</script>';
  const n = c.clean({ name: bad, images: { a: "data:image/svg+xml,<svg onload=alert(1)>", b: "https://x.y/z.png" }, flag: { ratio: [bad, 1e99], cut: "constructor", layers: [
    { t: "field", kind: "constructor" }, { t: "field", kind: "solid", colors: [bad] }, { t: "symbol", sym: "star", fill: bad, x: bad, size: 1e9, rep: { m: "ring", n: 1e9 } },
    { t: "text", text: bad, font: bad }, { t: "image", img: "a" }, { t: bad }, null ] } });
  const s = ok(n);
  assert.doesNotMatch(s, /<script|onload|https:\/\/x/);
  assert.deepEqual(n.images, {});
  assert.equal(n.flag.layers.length, 3);
  assert.equal(n.flag.layers[1].rep.n, 60);
  assert.throws(() => c.clean({}));
});
test("recolor and used colors", () => {
  const fl = { layers: [c.field("cross", ["#ff0000", "#00ff00"]), c.symbol("star", 0.5, 0.5, 0.3, "#0000ff")] };
  assert.deepEqual(c.usedColors(fl), ["#ff0000", "#0000ff"]); // edge is 0 wide, so its color doesn't count
  c.recolor(fl, { "#ff0000": "#0000ff", "#0000ff": "#ff0000" });
  assert.deepEqual(c.usedColors(fl), ["#0000ff", "#ff0000"]);
});
test("deanara symbols are in, unique and survive a share code", async () => {
  const ids = [...c.SYMBOLS.values()].filter((s) => s.cat === "deanara").map((s) => s.id);
  assert.equal(ids.length, 29);
  assert.equal(c.SYMBOLS.size, 143);
  const n = c.nation("x", { layers: ids.map((id) => c.symbol(id, 0.5, 0.5, 0.3, "#112233")) }); ok(n);
  assert.deepEqual((await c.decode(await c.encode(n))).flag.layers.map((l) => l.sym), ids);
});
test("overlays render and never hide the whole flag with solid color", () => {
  const pal = ["#ffffff", "#ff0000", "#0000ff"];
  for (const o of c.OVERLAYS) { const n = c.nation("x", { layers: [o.make(pal)] }); ok(n); ok(c.clean(n)); }
  for (const k in c.FIELDS) for (const w of ["min", "max"]) { const l = c.field(k, Array(6).fill("#123456")); for (const q in l.p) l.p[q] = c.FIELDS[k].p[q][w === "min" ? 1 : 2]; ok(c.nation("x", { layers: [l] })); }
});
test("coats of arms: every part renders, survives a share code, and gets cleaned", async () => {
  const a = await import("../app/src/main/assets/www/arms.js"), good = (s) => assert.doesNotMatch(s, /NaN|undefined|\[object|"@"/);
  const n = c.nation("x", c.randomFlag()); n.arms = a.randomArms(n.flag);
  for (const [k, list] of [["shield", Object.keys(a.SHIELDS)], ["pattern", Object.keys(a.PATTERNS)], ["top", Object.keys(a.TOPS)], ["side", a.SIDES], ["count", [1, 2, 3, 4]]]) for (const v of list) for (const mono of [null, { ink: "#dcb965", bg: "#111111" }]) good(a.armsInner({ ...n.arms, [k]: v }, "hi", mono));
  for (const t of Object.values(a.TOPS)) if (t) assert.ok(c.SYMBOLS.has(t), t);
  for (let i = 0; i < 100; i++) { const x = a.randomArms(c.randomFlag()); assert.ok(c.SYMBOLS.has(x.sym), x.sym); assert.deepEqual(c.clean({ flag: n.flag, arms: x }).arms, x); }
  n.flag.layers.push({ id: "q", t: "arms", x: 0.5, y: 0.5, size: 0.5, rot: 0, op: 1, flip: 0 }, c.drawing([{ c: "#ff0000", w: 0.03, p: [0, 0, 0.1, 0.1] }]));
  const back = await c.decode(await c.encode(n)); assert.deepEqual(back.arms, n.arms); assert.equal(back.flag.layers.length, n.flag.layers.length); ok(back);
  const bad = '"/><script>', evil = c.clean({ flag: { layers: [{ t: "arms" }, { t: "draw", strokes: [{ c: bad, w: bad, p: [bad, 1e9, 3] }] }] }, arms: { shield: "constructor", pattern: bad, colors: [bad], sym: bad, count: bad, motto: bad, ribbonOn: 1, ribbon: bad, metal: bad, top: "__proto__", side: bad } });
  assert.doesNotMatch(ok(evil), /<script/);
});

test("real land: area, outline, sharing", async () => {
  const sq = [[[-0.001, -0.001], [0.001, -0.001], [0.001, 0.001], [-0.001, 0.001]]], hole = [[-0.0005, -0.0005], [0.0005, -0.0005], [0.0005, 0.0005], [-0.0005, 0.0005]];
  const a = c.areaOf([sq]); assert.ok(Math.abs(a - 222.39 ** 2) < 60, a);
  assert.ok(Math.abs(c.areaOf([[...sq, hole]]) / a - 0.75) < 1e-6);
  for (const m of [3, 400, 300000]) assert.ok(Math.abs(c.areaOf([[c.circleRing(37.6, 55.7, m)]]) / (Math.PI * m * m) - 1) < 0.01);
  const place = { share: 0, areas: [{ name: "x", polys: [[[[37.6, 55.7], [37.7, 55.7], [37.7, 55.8]]]] }], pins: [{ name: "cap", lon: 37.65, lat: 55.72 }] };
  const n = c.nation("t"); n.place = place; n.map.shape = c.shapeOf(place); n.map.terrain = "real"; n.people = [{ name: "sam", role: "king", no: 1, since: "2026-01-02" }]; n.online = { code: "AAAAAAAA" };
  const back = await c.decode(await c.encode(c.forShare(n)));
  assert.equal(back.place, null); assert.deepEqual(back.people, []); assert.equal(back.online, undefined); assert.equal(back.map.terrain, "real"); assert.ok(!JSON.stringify(back).includes("37.6"));
  n.place.share = 1; assert.deepEqual((await c.decode(await c.encode(c.forShare(n)))).place.areas, place.areas);
  assert.equal(c.clean(n).people[0].role, "king"); // backups keep everything
  const wide = c.shapeOf({ areas: [{ polys: [[[[170, 60], [179, 60], [179, 70]]], [[[-179, 60], [-170, 60], [-170, 70]]]] }], pins: [] }); // across the date line
  assert.ok(wide.h > 0.5);
  const bad = c.clean({ ...n, map: { terrain: "real", shape: { w: "x", rings: [["<b>", 9, 1, 1, 0, 0]], pins: [{ name: 5 }] } }, laws: [{ t: {}, b: 1 }], people: [null, { photo: "javascript:1", no: "x" }], site: { style: "nope", off: "x" }, place: { areas: [{ polys: [[["a"]]] }] } });
  assert.equal(bad.people[1].photo, undefined); assert.equal(bad.site.style, "ministry"); assert.deepEqual(bad.place.areas, []);
});

test("citizenship codes", async () => {
  const n = c.nation("Привет"); const a = c.readAsk(c.askCode("Оля <b>", "why", "Привет")); assert.deepEqual(a, { name: "Оля <b>", why: "why", to: "Привет" });
  const r = await c.readPass(await c.passCode(n, { name: "Оля", role: "duke", no: 7, since: "2026-05-05" }));
  assert.equal(r.nation.name, "Привет"); assert.equal(r.person.no, 7); assert.equal(r.person.since, "2026-05-05");
  assert.throws(() => c.readAsk("mca1.xxxx")); await assert.rejects(c.readPass("mcp1.e30"));
});
