package app.deanara.draw

import android.graphics.*
import androidx.core.graphics.PathParser
import app.deanara.core.*
import kotlin.math.*

private class Part(val path: Path, val stroke: Float)

object Heraldry {
    private const val TAU = (PI * 2).toFloat()
    private fun star(n: Int, inner: Float) = buildString { for (i in 0 until n * 2) { val a = (-90 + i * 180.0 / n) * PI / 180; val r = if (i % 2 == 1) 48 * inner else 48f; append(if (i > 0) "L" else "M").append((cos(a) * r).toFloat()).append(",").append((sin(a) * r).toFloat()) }; append("Z") }
    private fun circ(x: Float, y: Float, r: Float) = "M${x - r},${y}a$r,$r 0 1 0 ${2 * r},0a$r,$r 0 1 0 ${-2 * r},0Z"
    private fun ell(x: Float, y: Float, rx: Float, ry: Float, rot: Float): String { val a = rot * PI / 180; val dx = (cos(a) * rx).toFloat(); val dy = (sin(a) * rx).toFloat(); return "M${x - dx},${y - dy}A$rx,$ry $rot 1 0 ${x + dx},${y + dy}A$rx,$ry $rot 1 0 ${x - dx},${y - dy}Z" }
    private fun f(vararg d: String) = d.map { Part(PathParser.createPathFromPathData(it).apply { fillType = Path.FillType.EVEN_ODD }, 0f) }
    private fun s(w: Float, d: String) = listOf(Part(PathParser.createPathFromPathData(d), w))
    private val parts = HashMap<String, List<Part>>()
    private fun make(k: String): List<Part> = when (k) {
        "star" -> f(star(5, .39f)); "star4" -> f(star(4, .3f)); "star6" -> f(star(6, .577f)); "star8" -> f(star(8, .55f)); "sun" -> f(star(16, .68f))
        "circle" -> f(circ(0f, 0f, 46f)); "ring" -> s(11f, circ(0f, 0f, 40f)); "crescent" -> f("M18,-44A46,46 0 1 0 18,44A48,48 0 0 1 18,-44Z")
        "heart" -> f("M0,42C-66,0 -40,-48 0,-18C40,-48 66,0 0,42Z"); "cross" -> f("M-14,-46H14V-14H46V14H14V46H-14V14H-46V-14H-14Z"); "diamond" -> f("M0,-48L34,0L0,48L-34,0Z")
        "tree" -> f("M-6,10H6V46H-6Z", circ(0f, -22f, 23f), circ(-20f, -2f, 19f), circ(20f, -2f, 19f)); "pine" -> f("M0,-48L20,-18H10L27,8H14L34,32H6V46H-6V32H-34L-14,8H-27L-10,-18H-20Z")
        "leaf" -> f("M0,-48C34,-22 34,14 4,30V46H-4V30C-34,14 -34,-22 0,-48Z"); "flower" -> f(*Array(6) { val a = it * 60f - 90; ell(cos(a * PI / 180).toFloat() * 27, sin(a * PI / 180).toFloat() * 27, 20f, 12f, a) }, circ(0f, 0f, 11f))
        "wheat" -> s(5f, "M0,-20V46") + f(ell(0f, -36f, 13f, 7f, 90f)) + listOf(-20f, -2f, 16f).flatMap { f(ell(-13f, it, 13f, 6.5f, 48f), ell(13f, it, 13f, 6.5f, -48f)) }
        "mountain" -> f("M-48,34L-17,-32L-2,-3L14,-24L48,34Z"); "wave" -> s(9f, listOf(-22, 0, 22).joinToString("") { "M-46,${it}q11.5,-16 23,0q11.5,16 23,0q11.5,-16 23,0q11.5,16 23,0" })
        "anchor" -> s(7f, circ(0f, -35f, 9f)) + s(8f, "M0,-25V40M-19,-12H19M-38,10C-36,34 -16,42 0,42C16,42 36,34 38,10"); "sword" -> f("M0,-50L7,-39V14H-7V-39Z", "M-21,14H21V22H-21Z", "M-4,22H4V39H-4Z", circ(0f, 43f, 6f))
        "axe" -> f("M-4,-46H4V46H-4Z", "M4,-36C14,-37 22,-42 27,-47C36,-32 36,-10 27,5C22,0 14,-5 4,-6Z", "M-4,-36C-14,-37 -22,-42 -27,-47C-36,-32 -36,-10 -27,5C-22,0 -14,-5 -4,-6Z"); "hammer" -> f("M-5,-16H5V46H-5Z", "M-30,-42H22L32,-29L22,-16H-30Z")
        "gear" -> f(buildString { for (i in 0 until 9) for ((o, r) in listOf(-.3 to 36, -.2 to 48, .2 to 48, .3 to 36)) { val a = (i + o) * PI * 2 / 9; append(if (isEmpty()) "M" else "L").append((cos(a) * r).toFloat()).append(",").append((sin(a) * r).toFloat()) }; append("Z") } + circ(0f, 0f, 15f))
        "key" -> s(9f, circ(0f, -26f, 16f)) + f("M-5,-10H5V46H-5Z", "M5,28H20V38H5Z", "M5,12H15V21H5Z"); "crown" -> f("M-38,18L-46,-24L-22,0L0,-36L22,0L46,-24L38,18Z", "M-38,24H38V34H-38Z", circ(0f, -40f, 5f), circ(-46f, -28f, 5f), circ(46f, -28f, 5f))
        "tower" -> f("M-30,46V-20H-36V-46H-20V-36H-8V-46H8V-36H20V-46H36V-20H30V46H10V22A10,10 0 0 0 -10,22V46Z")
        "eagle" -> f("M0,-42C7,-42 10,-36 9,-30L16,-26L9,-23C9,-17 11,-15 15,-18L30,-34L48,-40L45,-24L40,-17L41,-8L33,-5L33,5L25,5L22,13L12,11L10,20L19,40L7,34L0,47L-7,34L-19,40L-10,20L-12,11L-22,13L-25,5L-33,5L-33,-5L-41,-8L-40,-17L-45,-24L-48,-40L-30,-34L-15,-18C-11,-15 -9,-17 -9,-23C-9,-35 -7,-42 0,-42Z")
        "cat" -> f("M-38,-42L-17,-27C-6,-31 6,-31 17,-27L38,-42L40,4C40,28 20,42 0,42C-20,42 -40,28 -40,4Z" + circ(-15f, 0f, 6f) + circ(15f, 0f, 6f) + "M-6,15H6L0,22Z"); "paw" -> f("M0,2C16,2 28,18 26,31C24,44 10,38 0,38C-10,38 -24,44 -26,31C-28,18 -16,2 0,2Z", ell(-34f, -4f, 9f, 12f, -25f), ell(34f, -4f, 9f, 12f, 25f), ell(-13f, -26f, 9f, 14f, -8f), ell(13f, -26f, 9f, 14f, 8f))
        "fish" -> f("M-46,-22L-26,-4C-10,-28 26,-26 46,0C26,26 -10,28 -26,4L-46,22C-40,8 -40,-8 -46,-22Z" + circ(28f, -5f, 4f)); "bolt" -> f("M10,-48L-28,8H-4L-12,48L28,-10H4Z"); "book" -> f("M-3,-26C-16,-36 -32,-36 -46,-32V28C-32,24 -16,24 -3,34Z", "M3,-26C16,-36 32,-36 46,-32V28C32,24 16,24 3,34Z")
        "snow" -> s(6f, listOf(0, 60, 120).joinToString("") { d -> val a = d * PI / 180; fun q(r: Int, o: Double) = "${(cos(a + o) * r).toFloat()},${(sin(a + o) * r).toFloat()}"
            "M${q(-46, .0)}L${q(46, .0)}M${q(44, .3)}L${q(26, .0)}L${q(44, -.3)}M${q(-44, .3)}L${q(-26, .0)}L${q(-44, -.3)}" })
        else -> emptyList()
    }
    /** symbol centred on x,y with radius r */
    fun symbol(g: Gx, k: String, x: Float, y: Float, r: Float, col: Int, rot: Float = 0f) { val ps = parts.getOrPut(k) { make(k) }; g.at(x, y, rot, r / 50) { for (q in ps) if (q.stroke == 0f) g.c.drawPath(q.path, g.fill(col)) else { g.s.color = col; g.s.strokeWidth = q.stroke; g.c.drawPath(q.path, g.s) } } }

    private fun Gx.seg(col: Int, w: Float, vararg v: Float) { s.strokeCap = Paint.Cap.BUTT; for (i in v.indices step 4) line(v[i], v[i + 1], v[i + 2], v[i + 3], w, col); s.strokeCap = Paint.Cap.ROUND }
    private fun layout(g: Gx, l: String, c: List<Int>) { when (l) {
        "h2" -> g.rect(0f, 50f, 150f, 50f, c[1]); "h3" -> { g.rect(0f, 33.4f, 150f, 33.3f, c[1]); g.rect(0f, 66.7f, 150f, 33.3f, c[2]) }; "band" -> g.rect(0f, 25f, 150f, 50f, c[1]); "v2" -> g.rect(75f, 0f, 75f, 100f, c[1]); "v3" -> { g.rect(50f, 0f, 50f, 100f, c[1]); g.rect(100f, 0f, 50f, 100f, c[2]) }; "pale" -> g.rect(37.5f, 0f, 75f, 100f, c[1])
        "nordic" -> { g.rect(42f, 0f, 26f, 100f, c[1]); g.rect(0f, 37f, 150f, 26f, c[1]); g.rect(49f, 0f, 12f, 100f, c[2]); g.rect(0f, 44f, 150f, 12f, c[2]) }; "cross" -> { g.rect(64f, 0f, 22f, 100f, c[1]); g.rect(0f, 39f, 150f, 22f, c[1]) }; "saltire" -> g.seg(c[1], 20f, -10f, -6.7f, 160f, 106.7f, -10f, 106.7f, 160f, -6.7f)
        "diag" -> g.poly(c[1], 150f, 0f, 150f, 100f, 0f, 100f); "slash" -> { g.poly(c[2], 150f, 0f, 150f, 100f, 0f, 100f); g.seg(c[1], 24f, -15f, 110f, 165f, -10f) }; "hoist" -> { g.rect(0f, 50f, 150f, 50f, c[1]); g.poly(c[2], 0f, 0f, 66f, 50f, 0f, 100f) }; "chevron" -> { g.poly(c[1], 0f, 0f, 40f, 0f, 100f, 50f, 40f, 100f, 0f, 100f); g.poly(c[2], 0f, 0f, 14f, 0f, 72f, 50f, 14f, 100f, 0f, 100f) }
        "canton" -> g.rect(0f, 0f, 66f, 50f, c[1]); "stripes" -> { for (i in 1..7 step 2) g.rect(0f, i * 100 / 9f, 150f, 100 / 9f, c[1]); g.rect(0f, 0f, 62f, 500 / 9f, c[2]) }; "quarters" -> { g.rect(75f, 0f, 75f, 50f, c[1]); g.rect(0f, 50f, 75f, 50f, c[1]) }
        "rays" -> for (i in 0 until 12) { val a = i * TAU / 12; val b = a + TAU / 24; g.poly(c[1], 75f, 50f, 75 + cos(a) * 130, 50 + sin(a) * 130, 75 + cos(b) * 130, 50 + sin(b) * 130) }; "border" -> g.rect(13f, 13f, 124f, 74f, c[1]); "side" -> { g.rect(0f, 50f, 150f, 50f, c[1]); g.rect(0f, 0f, 46f, 100f, c[2]) }; "disc" -> g.ell(75f, 50f, 30f, 30f, c[1])
    } }
    fun flag(g: Gx, f: FlagSpec, w: Float) { g.at(0f, 0f, 0f, w / 150) {
        g.c.clipRect(0f, 0f, 150f, 100f); g.rect(0f, 0f, 150f, 100f, f.c[0]); layout(g, f.layout, f.c)
        for (s in f.s) if (s.n <= 1) symbol(g, s.k, s.x, s.y, s.r, s.c, s.rot) else for (i in 0 until s.n) { val a = i * TAU / s.n - TAU / 4; symbol(g, s.k, s.x + cos(a) * s.r, s.y + sin(a) * s.r, s.r * min(.42f, 1.9f / s.n), s.c, s.rot) }
        for (d in f.d) g.curve(d.c, d.w) { moveTo(d.p[0], d.p[1]); if (d.p.size == 2) lineTo(d.p[0] + .1f, d.p[1]); for (i in 2 until d.p.size step 2) lineTo(d.p[i], d.p[i + 1]) }
    } }
    /** flag as a ready bitmap, kept on the spec itself */
    fun pic(f: FlagSpec): Bitmap = f.pic as? Bitmap ?: Bitmap.createBitmap(180, 120, Bitmap.Config.ARGB_8888).also { flag(Gx(Canvas(it)), f, 180f); f.pic = it }

    private val shieldPaths = HashMap<String, Path>()
    fun shield(k: String) = shieldPaths.getOrPut(k) { PathParser.createPathFromPathData(when (k) { "french" -> "M4,4H96V92C96,104 88,106 76,106C62,106 54,109 50,117C46,109 38,106 24,106C12,106 4,104 4,92Z"; "swiss" -> "M4,6C20,12 36,10 50,3C64,10 80,12 96,6C93,40 98,54 95,72C91,96 70,108 50,117C30,108 9,96 5,72C2,54 7,40 4,6Z"; "round" -> "M4,4H96V68A46,46 0 0 1 4,68Z"; "oval" -> "M50,3C82,3 96,28 96,60C96,92 82,117 50,117C18,117 4,92 4,60C4,28 18,3 50,3Z"; "disc" -> "M50,14A46,46 0 1 1 49.9,14Z"; "lozenge" -> "M50,2L96,60L50,118L4,60Z"; else -> "M4,4H96V56C96,88 72,106 50,117C28,106 4,88 4,56Z" }) }
    private fun field(g: Gx, k: String, c: Int) { when (k) {
        "pale" -> g.rect(50f, 0f, 50f, 120f, c); "fess" -> g.rect(0f, 58f, 100f, 62f, c); "bend" -> g.poly(c, 100f, 0f, 100f, 120f, 0f, 120f); "quarter" -> { g.rect(50f, 0f, 50f, 56f, c); g.rect(0f, 56f, 50f, 64f, c) }; "chief" -> g.rect(0f, 0f, 100f, 34f, c)
        "chevron" -> { g.s.strokeJoin = Paint.Join.MITER; g.curve(c, 17f) { moveTo(-6f, 100f); lineTo(50f, 50f); lineTo(106f, 100f) }; g.s.strokeJoin = Paint.Join.ROUND }; "crossf" -> { g.rect(41f, 0f, 18f, 120f, c); g.rect(0f, 44f, 100f, 18f, c) }; "saltire" -> g.seg(c, 16f, -4f, -4f, 104f, 116f, 104f, -4f, -4f, 116f)
        "bars" -> for (y in listOf(22f, 62f, 102f)) g.rect(0f, y, 100f, 20f, c); "pales" -> for (x in listOf(20f, 60f)) g.rect(x, 0f, 20f, 120f, c); "waves" -> for (y in listOf(78f, 93f, 108f)) g.curve(c, 7f) { moveTo(-4f, y); for (i in 0..6) { rQuadTo(4.5f, -9f, 9f, 0f); rQuadTo(4.5f, 9f, 9f, 0f) } }
    } }
    private val eraser = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    /** coat of arms on a 200x220 sheet scaled to width w. mono = one colour print for passport covers */
    fun coat(g: Gx, a: CoatSpec, w: Float, mono: Int = 0) { g.at(0f, 0f, 0f, w / 200) {
        val m = mono != 0; fun col(c: Int) = if (m) mono else c
             val gold = col(hex("c9a24b")); if (m) g.c.saveLayer(0f, 0f, 200f, 222f, null)
        when (a.side) {
            "laurel", "wheat" -> g.mirror(200f) { val c = col(hex(if (a.side == "laurel") "5d8a54" else "d3a640")); g.s.color = c; g.s.strokeWidth = 3f; g.c.drawArc(24f, 24f, 176f, 176f, 100f, 115f, false, g.s); for (i in 0 until 9) { val t = 1.9f + i * .22f; for (o in listOf(-.65f, .65f)) g.ell(100 + cos(t) * (76 + o * 9), 100 + sin(t) * (76 + o * 9), 10f, 4.3f, c, (t + 1.57f + o) * 57.3f) } }
            "swords" -> g.mirror(200f) { symbol(g, "sword", 100f, 100f, 92f, col(hex("aab3bd")), -42f) }
            "wings" -> g.mirror(200f) { for (i in 0 until 6) g.ell(46f - i * 4, 62f + i * 13, 38f - i * 3, if (m) 5.5f else 7.5f, gold, (.55f - i * .13f) * 57.3f) }
            "flags" -> g.mirror(200f) { g.line(128f, 172f, 34f, 26f, 4f, col(hex("7a5a3a"))); for (i in 0..1) g.path(alpha(col(a.c.getOrElse(i) { a.kc }), if (m) .55f + i * .4f else 1f)) { moveTo(36f + i * 15, 30f + i * 23); quadTo(14f + i * 6, 44f + i * 24, 6f + i * 8, 74f + i * 22); lineTo(24f + i * 8, 92f + i * 14); quadTo(34f + i * 8, 64f + i * 22, 51f + i * 15, 53f + i * 23); close() } }
        }
        g.at(50f, 38f) { val sh = shield(a.shield); if (m) g.c.drawPath(sh, eraser); val k = g.c.save(); g.c.clipPath(sh)
            if (!m) g.rect(0f, 0f, 100f, 120f, a.c[0]); if (a.field != "plain") field(g, a.field, if (m) alpha(mono, .28f) else a.c[1])
            if (a.k != "none") when (a.n) { 2 -> { symbol(g, a.k, 29f, 56f, 19f, col(a.kc)); symbol(g, a.k, 71f, 56f, 19f, col(a.kc)) }; 3 -> { symbol(g, a.k, 29f, 36f, 17f, col(a.kc)); symbol(g, a.k, 71f, 36f, 17f, col(a.kc)); symbol(g, a.k, 50f, 78f, 17f, col(a.kc)) }; else -> symbol(g, a.k, 50f, 56f, 31f, col(a.kc)) }
            g.c.restoreToCount(k); g.s.color = gold; g.s.strokeWidth = 5f; g.c.drawPath(sh, g.s); if (!m) { g.s.color = Design.INK; g.s.strokeWidth = 1.4f; g.c.drawPath(sh, g.s) } }
        if (a.top != "none") symbol(g, a.top, 100f, if (a.top == "eagle") 18f else 20f, if (a.top == "star") 17f else 21f, gold)
        if (a.motto.isNotBlank()) {
            val rc = col(a.rc); val back = if (m) mono else shade(rc, -.3f); g.mirror(200f) { g.poly(back, 38f, 172f, 3f, 166f, 12f, 178f, 3f, 192f, 38f, 194f) }
            val rb = Path().apply { moveTo(22f, 176f); quadTo(100f, 196f, 178f, 176f); lineTo(178f, 197f); quadTo(100f, 217f, 22f, 197f); close() }; if (m) { g.c.drawPath(rb, eraser); g.s.color = mono; g.s.strokeWidth = 2f; g.c.drawPath(rb, g.s) } else { g.c.drawPath(rb, g.fill(rc)); g.s.color = 0x401e2b4a; g.s.strokeWidth = 1f; g.c.drawPath(rb, g.s) }
            var fs = 13f; while (fs > 5 && g.width(a.motto, fs, Fonts.disp) > 142) fs -= .5f; val arc = Path().apply { moveTo(22f, 187f); quadTo(100f, 207f, 178f, 187f) }
            g.t.typeface = Fonts.disp; g.t.textSize = fs; g.t.color = if (m) mono else inkOn(rc); g.c.drawTextOnPath(a.motto, arc, 0f, fs * .3f, g.t)
        }
        if (m) g.c.restore()
    } }
    /** small coat without the ribbon, for the palace front */
    fun coatPic(a: CoatSpec): Bitmap = a.pic as? Bitmap ?: Bitmap.createBitmap(120, 132, Bitmap.Config.ARGB_8888).also { coat(Gx(Canvas(it)), a.copy(motto = ""), 120f); a.pic = it }
}
