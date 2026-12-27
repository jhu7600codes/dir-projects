package app.deanara.draw

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import app.deanara.core.*
import kotlin.math.*

/** the world map: smooth vector borders, sharp at any zoom. drag, pinch, tap */
class MapView(ctx: Context) : View(ctx) {
    var sim: Sim? = null; set(v) { if (field !== v) { field = v; key = 0; fitted = false }; invalidate() }
    var night = false; set(v) { field = v; invalidate() }
    var sel: Int? = null; set(v) { field = v; invalidate() }
    var terrain = false; set(v) { field = v; invalidate() }
    var me: Int? = null
    var onTap: ((Int) -> Unit)? = null
    var still = false
    var padTop = 0f; var padBottom = 0f

    private val g = Gx(); private val dp = resources.displayMetrics.density
    private var z = 1f; private var ox = 0f; private var oy = 0f; private var min = 1f; private var fitted = false; private var key = 0
    private class Art(val paths: List<Path>, val coast: Path)
    private var fills = listOf<Pair<Int, Path>>(); private var inner = Path(); private var outer = Path(); private var war = Path()
    private class Lbl(val c: Country, val x: Float, val y: Float, val a: Float); private var labels = listOf<Lbl>()

    private fun join(a: List<Arc>) = Path().apply { for (q in a) { moveTo(q.x[0], q.y[0]); for (i in 1 until q.x.size) lineTo(q.x[i], q.y[i]) } }
    private fun art(geo: Geo) = geo.art as? Art ?: Art(geo.rings().map { rs -> Path().apply { fillType = Path.FillType.EVEN_ODD; for (r in rs) { moveTo(r[0], r[1]); for (i in 2 until r.size step 2) lineTo(r[i], r[i + 1]); close() } } }, join(geo.arcs.filter { it.l < 0 || it.r < 0 })).also { geo.art = it }

    private fun fit(geo: Geo) { val h = height - padTop - padBottom; min = min(width / geo.w.toFloat(), h / geo.h); z = min; ox = (width - geo.w * z) / 2; oy = padTop + (h - geo.h * z) / 2; fitted = true }
    fun center(i: Int, zoom: Float = 2.6f) { val s = sim ?: return; if (width == 0) { post { center(i, zoom) }; return }; if (!fitted) fit(s.geo); val p = s.geo.lands[i]; z = max(z, min * zoom); ox = width / 2 - p.x * z; oy = height * .42f - p.y * z; clamp(); invalidate() }
    private fun clamp() { val geo = sim?.geo ?: return; val mx = width * .6f; val my = height * .5f; ox = ox.coerceIn(width - geo.w * z - mx, mx.coerceAtLeast(width - geo.w * z - mx)); oy = oy.coerceIn(height - geo.h * z - my, my.coerceAtLeast(height - geo.h * z - my)) }
    override fun onSizeChanged(w: Int, h: Int, a: Int, b: Int) { if (a == 0 || still) fitted = false }

    private var lx = 0f; private var ly = 0f; private var ld = 0f; private var moved = false; private var fingers = 0
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (still) return false; val geo = sim?.geo ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); lx = e.x; ly = e.y; moved = false; fingers = 1 }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> { moved = true; fingers = 0 }
            MotionEvent.ACTION_MOVE -> if (e.pointerCount >= 2) { val x = (e.getX(0) + e.getX(1)) / 2; val y = (e.getY(0) + e.getY(1)) / 2; val d = max(1f, hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))); if (fingers == 2) { val nz = (z * d / ld).coerceIn(min * .9f, min * 9); ox = x - (lx - ox) * nz / z; oy = y - (ly - oy) * nz / z; z = nz; clamp(); invalidate() }; lx = x; ly = y; ld = d; fingers = 2 }
                else { if (fingers != 1) { lx = e.x; ly = e.y; fingers = 1 }; if (!moved && hypot(e.x - lx, e.y - ly) > 9 * dp) { moved = true; lx = e.x; ly = e.y }; if (moved) { ox += e.x - lx; oy += e.y - ly; lx = e.x; ly = e.y; clamp(); invalidate() } }
            MotionEvent.ACTION_UP -> if (!moved && e.eventTime - e.downTime < 500) { val x = floor((e.x - ox) / z).toInt(); val y = floor((e.y - oy) / z).toInt(); onTap?.invoke(if (x < 0 || y < 0 || x >= geo.w || y >= geo.h) -1 else geo.prov[y * geo.w + x]) }
        }
        return true
    }

    private fun prepare(s: Sim) {
        var k = 17; for (p in s.w.provs) k = k * 31 + p.o; k = k * 31 + s.w.wars.size; k = k * 31 + s.w.countries.size; k = k * 31 + (if (terrain) 1 else 0); k = k * 31 + s.w.countries.values.sumOf { it.tint }; if (k == key) return; key = k
        val a = art(s.geo); val by = LinkedHashMap<Int, Path>()
        for (l in s.geo.lands) { val c = s.ownerOf(l.id); val col = if (terrain) l.biome.color else c?.tint ?: shade(l.biome.color, .35f); by.getOrPut(col) { Path().apply { fillType = Path.FillType.EVEN_ODD } }.addPath(a.paths[l.id]) }; fills = by.toList()
        val i = mutableListOf<Arc>(); val o = mutableListOf<Arc>(); val h = mutableListOf<Arc>()
        for (q in s.geo.arcs) if (q.l >= 0 && q.r >= 0) { val x = s.w.provs[q.l].o; val y = s.w.provs[q.r].o; if (x == y) i += q else { o += q; if (x != 0 && y != 0 && s.atWar(x, y)) h += q } }; inner = join(i); outer = join(o); war = join(h)
        labels = s.alive.map { c -> val m = s.geo.lands[c.cap].mass; val ps = s.provsOf(c.id).map { s.geo.lands[it] }.filter { it.mass == m }; val t = ps.sumOf { it.area }.toFloat(); Lbl(c, ps.fold(0f) { v, p -> v + p.x * p.area } / t, ps.fold(0f) { v, p -> v + p.y * p.area } / t, t) }.sortedByDescending { it.a }
    }

    override fun onDraw(c: Canvas) {
        val s = sim ?: return; val geo = s.geo; if (!fitted) fit(geo); prepare(s); g.c = c; c.clipRect(0, 0, width, height); val a = art(geo); val ink = if (night) hex("f0e8d6") else Design.INK; val halo = if (night) hex("151b2a") else Design.CREAM
        c.drawColor(if (night) hex("25394b") else hex("a9cbd3")); for (i in 0..8) { val x = ox + geo.w * z * i / 8; val y = oy + geo.h * z * i / 8; g.line(x, 0f, x, height.toFloat(), dp, alpha(ink, .08f)); g.line(0f, y, width.toFloat(), y, dp, alpha(ink, .08f)) }
        val px = dp / z; val save = c.save(); c.translate(ox, oy); c.scale(z, z); fun stroke(p: Path, w: Float, col: Int) { g.s.color = col; g.s.strokeWidth = w; c.drawPath(p, g.s) }
        // coast rings like on an old atlas
        for ((w, k) in listOf(13f to .13f, 8f to .16f, 3.6f to .22f)) stroke(a.coast, w * min(px * 3, .6f), if (night) alpha(hex("78a0b9"), k) else alpha(Design.CREAM, k * 1.9f))
        for ((col, p) in fills) { val q = if (night) shade(col, -.42f) else col; c.drawPath(p, g.fill(q)); stroke(p, px * .7f, q) }
        stroke(inner, px, alpha(ink, .2f)); stroke(outer, px * 1.8f, alpha(ink, .85f)); stroke(a.coast, px * 1.4f, alpha(ink, .85f))
        g.s.pathEffect = DashPathEffect(floatArrayOf(px * 7, px * 6), 0f); stroke(war, px * 3.6f, Design.RED); g.s.pathEffect = null; sel?.let { stroke(a.paths[it], px * 3.4f, Design.RED) }; c.restoreToCount(save)
        // labels and flags stay the same size on screen
        val zd = z / dp; val boxes = ArrayList<RectF>(); fun free(x: Float, y: Float, w: Float, h: Float): Boolean { val r = RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2); if (boxes.any { RectF.intersects(it, r) }) return false; boxes += r; return true }
        fun vis(x: Float, y: Float) = x > -40 * dp && y > -40 * dp && x < width + 40 * dp && y < height + 40 * dp
        val caps = s.alive.associateBy { it.cap }
        if (zd > 5) for (p in geo.lands) if (p.biome != Biome.plains) { val x = ox + (p.x + 1.8f) * z; val y = oy + (p.y - 1.7f) * z; if (vis(x, y)) Heraldry.symbol(g, p.biome.symbol, x, y, (zd * .75f).coerceIn(4f, 11f) * dp, alpha(ink, .27f)) }
        for ((i, k) in caps) { val x = ox + geo.lands[i].x * z; val y = oy + geo.lands[i].y * z; if (!vis(x, y)) continue; val w = (zd * 3.4f).coerceIn(17f, 34f) * dp; g.rect(x - dp, y - w * .9f, 1.6f * dp, w * .95f, ink); g.rect(x - .5f * dp, y - w * .9f - .7f * dp, w + 1.4f * dp, w * 2 / 3 + 1.4f * dp, alpha(Design.INK, .6f)); c.drawBitmap(Heraldry.pic(k.flag), null, RectF(x, y - w * .9f, x + w, y - w * .9f + w * 2 / 3), g.b); free(x + w / 2, y - w * .5f, w + 4 * dp, w * .9f) }
        me?.let { val x = ox + geo.lands[it].x * z; val y = oy + geo.lands[it].y * z; fun d(v: Float) = v * dp
             for ((col, k) in listOf(Design.CREAM to 2.5f, Design.RED to 0f)) { g.path(col) { moveTo(x, y + d(2 + k)); cubicTo(x - d(15 + k), y - d(14f), x - d(9 + k), y - d(27 + k), x, y - d(27 + k)); cubicTo(x + d(9 + k), y - d(27 + k), x + d(15 + k), y - d(14f), x, y + d(2 + k)) } }; g.ell(x, y - d(16.5f), d(3.6f), d(3.6f), Design.CREAM); free(x, y - d(13f), d(24f), d(30f)) }
        if (z > min * 1.9f) for (p in geo.lands) if (p.id !in caps) { val x = ox + p.x * z; val y = oy + p.y * z; if (vis(x, y)) g.ell(x, y, 2.2f * dp, 2.2f * dp, ink) }
        for (l in labels) { val fs = (sqrt(l.a) * zd * .17f).coerceAtMost(30f); val x = ox + l.x * z; val y = oy + l.y * z; if (fs < 8.5f || !vis(x, y)) continue; val f = max(11.5f, fs) * dp; val w = g.width(l.c.name, f, Fonts.disp); for (dy in listOf(0, 16, -20, 32)) if (free(x, y + dy * dp, w, f)) { g.text(l.c.name, x, y + dy * dp, f, ink, Fonts.disp, halo); break } }
        if (z > min * 1.9f) for (p in geo.lands) { val x = ox + p.x * z; val y = oy + p.y * z; val q = s.w.provs[p.id]; if (!vis(x, y)) continue
            if (z > min * 2.6f && free(x, y + 11 * dp, g.width(p.name, 11 * dp), 13 * dp)) g.text(p.name, x, y + 11 * dp, 11 * dp, ink, Fonts.semi, halo)
            if (q.o != 0 && q.army > 0 && free(x, y + 27 * dp, 26 * dp, 16 * dp)) { val dark = q.fort > 0; g.rr(x - 13 * dp, y + 19 * dp, 26 * dp, 16 * dp, 4 * dp, Design.INK); if (!dark) g.rr(x - 12 * dp, y + 20 * dp, 24 * dp, 14 * dp, 3 * dp, Design.CREAM); g.text(q.army.toString(), x, y + 27 * dp, 11 * dp, if (dark) Design.CREAM else Design.INK) } }
        else if (s.w.countries.isEmpty()) for (k in geo.continents) g.text(k.name, ox + k.x * z, oy + k.y * z, 19 * dp, ink, Fonts.disp, halo)
    }
}
