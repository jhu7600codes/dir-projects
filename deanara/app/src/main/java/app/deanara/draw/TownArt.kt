package app.deanara.draw

import android.graphics.*
import app.deanara.core.*
import kotlin.math.*

/** how towns look: ground, houses, trees, flags in the wind */
class TownArt(val g: Gx) {
    var time = 0f; private val dst = RectF()
    companion object { val INK = Design.INK; val CREAM = Design.CREAM
        fun ground(b: Biome) = when (b) { Biome.plains -> hex("b9cf8e") to hex("aec682"); Biome.forest -> hex("9fc088") to hex("94b67d"); Biome.desert -> hex("ead7a4") to hex("e2cd96"); Biome.mountain -> hex("c3c2ae") to hex("b8b7a2"); Biome.snow -> hex("eaf0f0") to hex("dfe8e9") } }

    fun bake(t: Town, S: Int = 32): Bitmap {
        val n = t.n; val bm = Bitmap.createBitmap(n * S, n * S, Bitmap.Config.RGB_565); val old = g.c; g.c = Canvas(bm); val s = S.toFloat(); val r = Rng(t.id + 1); val (a, b) = ground(t.biome); g.c.drawColor(a)
        repeat(260) { g.ell(r.f(0f, n * s), r.f(0f, n * s), r.f(14f, 60f), r.f(8f, 26f), b) }
        val round = FloatArray(8); val rect = RectF()
        fun blob(col: Int, o: Float, vararg ks: Tile) { fun on(x: Int, y: Int) = t.inside(x, y) && t.t[t.at(x, y)] in ks
            for (y in 0 until n) for (x in 0 until n) if (on(x, y)) { var i = 0; for ((p, q) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)) { val z = if (on(x + p, y) || on(x, y + q) || on(x + p, y + q)) 0f else s * .42f; round[i++] = z; round[i++] = z }; rect.set(x * s - o, y * s - o, x * s + s + o, y * s + s + o); g.path(col) { addRoundRect(rect, round, Path.Direction.CW) } } }
        blob(hex("ecdcae"), 5f, Tile.sand, Tile.water, Tile.pier); blob(hex("a9d3dc"), 3f, Tile.water, Tile.pier); blob(hex("7fb4c6"), .3f, Tile.water, Tile.pier); blob(hex("beac8a"), 2f, Tile.path); blob(hex("d3c09a"), .3f, Tile.path); blob(hex("bfb298"), 3f, Tile.road, Tile.plaza); blob(hex("d9cdb6"), .3f, Tile.road, Tile.plaza); blob(hex("e2d8c4"), .3f, Tile.plaza)
        for (y in 0 until n) for (x in 0 until n) { val X = x * s; val Y = y * s; when (t.t[t.at(x, y)]) {
            Tile.plaza -> { g.s.color = 0x3378684c; g.s.strokeWidth = 1f; g.c.drawRect(X, Y, X + s, Y + s, g.s) }
            Tile.crop -> { g.rect(X, Y, s, s, hex("a57f56")); g.rect(X, Y + 10, s, 3f, 0x38462d19); g.rect(X, Y + 24, s, 3f, 0x38462d19) }
            Tile.pier -> { g.rect(X, Y, s, s, hex("a98358")); var q = 7f; while (q < s) { if (t.water == 'N' || t.water == 'S') g.rect(X, Y + q, s, 1.5f, 0x473c2814) else g.rect(X + q, Y, 1.5f, s, 0x473c2814); q += 8 } }
            else -> {} } }
        g.c = old; return bm
    }

    private val mesh = FloatArray(13 * 2 * 2)
    fun wave(f: FlagSpec, x: Float, y: Float, w: Float) { val n = 12; val h = w * 2 / 3
        for (i in 0..n) { val a = i / n.toFloat(); val o = sin(time * 4.5f - a * 5) * a * h * .13f; mesh[i * 2] = x + a * w; mesh[i * 2 + 1] = y + o; mesh[(n + 1 + i) * 2] = x + a * w; mesh[(n + 1 + i) * 2 + 1] = y + o + h }
        g.c.drawBitmapMesh(Heraldry.pic(f), n, 1, mesh, 0, null, 0, g.b)
        for (i in 0 until n) { val a = (i + .5f) / n; val s = cos(time * 4.5f - a * 5) * a * .17f; val k = (n + 1 + i) * 2; g.poly(if (s > 0) alpha(Color.BLACK, s) else alpha(Color.WHITE, -s), mesh[i * 2], mesh[i * 2 + 1], mesh[i * 2 + 2], mesh[i * 2 + 3], mesh[k + 2], mesh[k + 3], mesh[k], mesh[k + 1]) } }
    fun pic(b: Bitmap, x: Float, y: Float, w: Float, h: Float) { dst.set(x, y, x + w, y + h); g.c.drawBitmap(b, null, dst, g.b) }

    fun crop(x: Float, y: Float, s: Float) { for (o in floatArrayOf(-.22f, 0f, .22f)) { g.line(x + o * s, y, x + o * s * 1.25f, y - s * .42f, s * .05f, hex("c99a35")); g.ell(x + o * s * 1.28f, y - s * .5f, s * .065f, s * .13f, Design.GOLD, o * 57) } }
    fun boat(x: Float, y: Float, s: Float) = g.at(x, y + sin(time * 1.6f) * 2, 0f, s) { g.path(hex("8f1f2b")) { moveTo(-1f, -.45f); lineTo(1.1f, -.45f); quadTo(.95f, .15f, .55f, .2f); lineTo(-.6f, .2f); quadTo(-.95f, .1f, -1f, -.45f) }; g.rect(-1f, -.45f, 2.08f, .12f, CREAM); g.rr(-.6f, -1.05f, .95f, .6f, .08f, CREAM); for (i in floatArrayOf(-.5f, -.2f, .1f)) g.rect(i, -.9f, .18f, .2f, hex("3c5a78")); g.rect(.45f, -1.3f, .22f, .85f, INK); g.rect(.45f, -1.3f, .22f, .2f, Design.RED) }

    /** x,y = where it stands. home = whose flag it carries */
    fun obj(o: Obj, x: Float, y: Float, s0: Float, home: Country?) {
        val s = s0 * o.s; if (o.t == "flower") { for ((a, b) in listOf(-.05f to 0f, .05f to 0f, 0f to -.05f, 0f to .05f)) g.ell(x + a * s, y + b * s, .04f * s, .04f * s, o.c); return }
        g.ell(x + .05f * s, y, (if (o.t == "lamp") .15f else .42f) * s, .13f * s, 0x2b1e2b4a)
        fun tri(top: Float, a: Float, b: Float, c: Int) = g.poly(c, x, y - top * s, x + a * s, y - b * s, x - a * s, y - b * s)
        when (o.t) {
            "tree" -> { g.rect(x - s * .08f, y - s * .6f, s * .16f, s * .6f, hex("7a5a40")); g.ell(x, y - .95f * s, .5f * s, .46f * s, hex("5f9159")); g.ell(x - .1f * s, y - 1.08f * s, .34f * s, .29f * s, hex("74a568")) }
            "pine", "snowpine" -> { val c = if (o.t == "pine") listOf("3f7050", "4a7f5b", "578e68") else listOf("5d8378", "7fa197", "f4f8f8"); g.rect(x - s * .07f, y - s * .35f, s * .14f, s * .35f, hex("6d5039")); tri(1.1f, .48f, .28f, hex(c[0])); tri(1.45f, .4f, .65f, hex(c[1])); tri(1.75f, .29f, 1.05f, hex(c[2])) }
            "cactus" -> { val c = hex("6a9565"); g.line(x, y - s * .08f, x, y - s, s * .22f, c); g.curve(c, s * .14f) { moveTo(x, y - s * .45f); lineTo(x + s * .3f, y - s * .45f); lineTo(x + s * .3f, y - s * .75f); moveTo(x, y - s * .35f); lineTo(x - s * .28f, y - s * .35f); lineTo(x - s * .28f, y - s * .6f) } }
            "rock" -> { g.poly(hex("918f88"), x - s * .45f, y, x - s * .32f, y - s * .42f, x + s * .05f, y - s * .6f, x + s * .4f, y - s * .32f, x + s * .46f, y); g.poly(hex("aeaca4"), x - s * .32f, y - s * .42f, x + s * .05f, y - s * .6f, x + s * .1f, y - s * .25f, x - s * .2f, y - s * .2f) }
            "bags" -> for ((a, b, c) in listOf(Triple(-.25f, 0f, "b89f6c"), Triple(.25f, 0f, "c4ab78"), Triple(0f, -.26f, "ceb786"))) g.rr(x + (a - .27f) * s, y + (b - .28f) * s, s * .54f, s * .3f, s * .12f, hex(c))
            "lamp" -> { val c = hex("3b4356"); g.rect(x - s * .04f, y - s * 1.3f, s * .08f, s * 1.3f, c); g.rr(x - s * .13f, y - s * 1.55f, s * .26f, s * .3f, s * .07f, hex("ffe2a0")); g.rect(x - s * .17f, y - s * 1.6f, s * .34f, s * .08f, c) }
            "pole" -> { g.rr(x - s * .5f, y - s * .25f, s, s * .35f, 4f, hex("b8ad97")); g.rr(x - s * .35f, y - s * .42f, s * .7f, s * .25f, 3f, hex("d2c8b3")); g.rect(x - s * .05f, y - s * 3.3f, s * .1f, s * 3, hex("6d7480")); g.ell(x, y - 3.35f * s, .1f * s, .1f * s, Design.GOLD); home?.let { wave(it.flag, x + s * .05f, y - s * 3.2f, s * 1.7f) } }
            "booth" -> { val c = hex("35588c"); g.rect(x - s * .85f, y - s * 1.5f, s * 1.7f, s * 1.5f, hex("f4ead4")); g.rect(x - s, y - s * 1.95f, s * 2, s * .5f, c); g.rect(x - s * .85f, y - s * .35f, s * 1.7f, s * .35f, c); g.rect(x - s * .6f, y - s * 1.25f, s * 1.2f, s * .6f, hex("49657d")); home?.let { pic(Heraldry.pic(it.flag), x - s * .27f, y - s * 1.88f, s * .54f, s * .36f) } }
            "fire" -> { for (a in listOf(-20f, 20f)) g.at(x, y - s * .1f, a) { g.rect(-s * .4f, -s * .07f, s * .8f, s * .14f, hex("6d5039")) }; for ((c, k) in listOf("e2703a" to 1f, "f3c14f" to .6f)) { val h = (.75f + sin(time * 11 + k * 4) * .08f) * k * s * 1.25f; g.path(hex(c)) { moveTo(x, y - h); quadTo(x + s * .42f * k, y - s * .35f, x, y - s * .1f); quadTo(x - s * .42f * k, y - s * .35f, x, y - h) } } }
            "tent" -> { g.poly(o.c, x, y - s * 1.7f, x + s * 1.1f, y, x - s * 1.1f, y); g.poly(shade(o.c, -.45f), x, y - s * 1.15f, x + s * .35f, y, x - s * .35f, y) }
        }
    }

    private fun bar(x: Float, y: Float, w: Float, h: Float) { g.rect(x, y, w, h, CREAM); for (i in 0 until 7 step 2) g.rect(x + w * i / 7, y, w / 7, h, Design.RED) }
    fun gate(e: Exit, x: Float, y: Float, s: Float, name: String, other: Country?) {
        val steel = hex("4b5364"); val sx = if (e.vert) x - s * 1.75f else x + s * if (e.side == 'W') 1.6f else -1.6f; val sy = if (e.vert) y + s * (if (e.side == 'N') 1.7f else -1.2f) else y + 1.9f * s; val tw = max(g.width(name, s * .25f) + s * .3f, s)
        g.rect(sx - s * .05f, sy - s * .7f, s * .1f, s * .75f, hex("7a5236")); g.rr(sx - tw / 2, sy - s * 1.12f, tw, s * .46f, 4f, INK); g.rr(sx - tw / 2 + 1.5f, sy - s * 1.12f + 1.5f, tw - 3, s * .46f - 3, 3f, CREAM); g.text(name, sx, sy - s * .89f, s * .25f, INK)
        if (!e.border || other == null) return
        if (e.vert) { g.rect(x - s * 1.12f, y - s * .62f, s * .2f, s * .85f, steel); bar(x - s * 1.02f, y - s * .54f, s * 2.1f, s * .18f) } else { g.rect(x - s * .1f, y - s * 1.5f, s * .2f, s * .75f, steel); g.rect(x - s * .1f, y + s * .55f, s * .2f, s * .75f, steel); g.at(x, y - s * 1.3f, 90f) { bar(0f, -s * .09f, s * 2.2f, s * .18f) } }
        val fx = if (e.vert) x + s * 1.05f else x; val fy = if (e.vert) y else y - s * 1.3f; g.rect(fx, fy - s * 1.7f, s * .07f, s * 1.8f, steel); wave(other.flag, fx + s * .07f, fy - s * 1.68f, s * .95f)
    }

    /** x,y = top left of the footprint in px */
    fun building(b: Bld, x: Float, y: Float, s: Float, c: Country?, mine: Boolean, lit: Boolean) {
        val w = b.w * s; val bot = y + b.h * s; val fh = (if (b.k == Kind.palace) 2.3f else 1.65f) * s; val top = y - .55f * s; val dx = x + w / 2; val ry = bot - fh; val ov = s * .18f
        val wall = when (b.k) { Kind.palace -> hex("f6ecd6"); Kind.hall -> hex("ece0c8"); Kind.barracks -> hex("cfd0b4"); Kind.market -> hex("f3e4c8"); Kind.post -> hex("f2dcc0"); Kind.farm -> hex("b9674f"); else -> b.wall }
        val roof = when (b.k) { Kind.palace -> shade(c?.tint ?: b.col, -.18f); Kind.hall -> hex("5b7089"); Kind.barracks -> hex("66724c"); Kind.market -> Design.RED; Kind.post -> hex("c98a3c"); Kind.farm -> hex("7a4334"); else -> b.col }
        g.rect(x + s * .1f, bot - s * .1f, w, s * .28f, 0x291e2b4a); g.rect(x, ry, w, fh, wall); g.rect(x, ry, w, s * .16f, 0x1a1e2b4a); g.rect(x, bot - s * .16f, w, s * .16f, 0x1a1e2b4a)
        val pitched = b.k == Kind.house || b.k == Kind.farm; val inset = if (pitched) s * .45f else -ov * .6f; val eave = if (pitched) ov else ov * .6f
        g.poly(roof, x - eave, ry, x + inset, top, x + w - inset, top, x + w + eave, ry); val hh = (ry - top) * .42f; val sl = if (pitched) (inset + eave) * .42f else 0f; g.poly(0x1fffffff, x + inset - sl, top + hh, x + inset, top, x + w - inset, top, x + w - inset + sl, top + hh)
        var q = top + s * .28f; while (q < ry) { val k = if (pitched) (inset + eave) * (q - top) / (ry - top) else 0f; g.rect(x + inset - k, q, w - 2 * inset + 2 * k, 1.2f, 0x21141428); q += s * .28f }
        if (b.k == Kind.market) for (i in 0 until b.w * 2 step 2) g.rect(x + i * s / 2, ry - s * .55f, s / 2, s * .55f, CREAM); g.rect(x - ov, ry - s * .07f, w + ov * 2, s * .1f, shade(roof, -.25f))
        val dw = (if (b.k == Kind.palace) 1f else .7f) * s; val dh = (if (b.k == Kind.palace) 1.35f else 1.05f) * s; g.rr2(dx - dw / 2, bot - dh, dw, dh, dw * .3f, 0f, if (b.k == Kind.farm) hex("f3e4c8") else hex("6d4a34")); g.ell(dx + dw * .27f, bot - dh * .45f, s * .045f, s * .045f, Design.GOLD)
        var i = .55f; while (i < b.w) { val X = x + i * s; if (abs(X - dx) >= dw * .95f) { g.rect(X - s * .25f, bot - fh * .76f, s * .5f, fh * .4f, CREAM); g.rect(X - s * .2f, bot - fh * .73f, s * .4f, fh * .34f, if (lit) hex("ffd98a") else hex("8fb3c4")); g.rect(X - s * .02f, bot - fh * .73f, s * .04f, fh * .34f, CREAM) }; i += if (b.k == Kind.palace) .98f else 1.1f }
        if (b.k == Kind.palace) { for (k in 0..3) g.rect(dx + (k - 1.5f) * s * .95f + (if (k < 2) -s * .22f else s * .22f) - s * .09f, ry, s * .18f, fh, shade(wall, -.12f)); g.poly(wall, dx - s * 2.1f, ry, dx, ry - s * 1.05f, dx + s * 2.1f, ry); if (c != null) { pic(Heraldry.coatPic(c.coat), dx - s * .45f, ry - s * .85f, s * .9f, s * .99f); g.rect(dx - s * .04f, top - s * 1.6f, s * .08f, s * 1.65f, hex("6d7480")); wave(c.flag, dx + s * .04f, top - s * 1.55f, s * 1.3f) } }
        if (b.k == Kind.hall && c != null) { g.rect(x + s * .4f, top - s * .9f, s * .06f, s, hex("6d7480")); wave(c.flag, x + s * .46f, top - s * .88f, s * .8f) }
        if (b.k != Kind.house || mine) { val t = if (mine) "my home" else b.k.label; val tw = g.width(t, s * .27f) + s * .35f; val sy = if (b.k == Kind.palace) ry + s * .12f else ry; g.rr(dx - tw / 2, sy - s * .22f, tw, s * .44f, s * .08f, INK); g.text(t, dx, sy, s * .27f, CREAM) }
    }
}
