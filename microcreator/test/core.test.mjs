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
