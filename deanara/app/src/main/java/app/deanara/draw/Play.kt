package app.deanara.draw

import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import app.deanara.core.*
import kotlin.math.*

/** touch stick, frame clock and camera shared by towns and battles */
abstract class PlayView(ctx: Context) : View(ctx) {
    protected val g = Gx(); protected val art = TownArt(g); protected val dp = resources.displayMetrics.density
    protected var sid = -1; private var bx = 0f; private var by = 0f; protected var jx = 0f; protected var jy = 0f; protected var dragging = false; private var last = 0L
    var running = false; set(v) { field = v; last = 0; if (v) postInvalidateOnAnimation() else { sid = -1; jx = 0f; jy = 0f } }
    open fun tap(x: Float, y: Float) {}
    abstract fun update(dt: Float); abstract fun paint()
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> if (sid < 0) { sid = e.getPointerId(i); bx = e.getX(i); by = e.getY(i); dragging = false }
            MotionEvent.ACTION_MOVE -> { val k = e.findPointerIndex(sid); if (k >= 0) { val r = 52 * dp; var x = e.getX(k) - bx; var y = e.getY(k) - by; val d = hypot(x, y); if (d > 10 * dp) dragging = true; if (d > r) { bx += x * (1 - r / d); by += y * (1 - r / d); x *= r / d; y *= r / d }; if (dragging) { jx = x / r; jy = y / r } } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> if (e.actionMasked == MotionEvent.ACTION_CANCEL || e.getPointerId(i) == sid) { if (!dragging && e.actionMasked != MotionEvent.ACTION_CANCEL) tap(e.getX(i), e.getY(i)); sid = -1; jx = 0f; jy = 0f; dragging = false }
        }
        return true
    }
    override fun onDraw(c: Canvas) { g.c = c; c.clipRect(0, 0, width, height); val now = System.nanoTime(); val dt = if (last == 0L) 0f else min(.05f, (now - last) / 1e9f); last = now; if (running) { art.time += dt; update(dt) }; paint(); if (sid >= 0 && dragging) { val r = 52 * dp; g.ell(bx, by, r, r, 0x291e2b4a); g.ell(bx + jx * r, by + jy * r, 24 * dp, 24 * dp, 0xd9fffaf0.toInt()) }; if (running) postInvalidateOnAnimation() }
    protected fun face(x: Float, y: Float) = if (abs(x) > abs(y)) (if (x < 0) 2 else 3) else if (y < 0) 1 else 0
    /** draws things back to front */
    protected class Layered { private val l = ArrayList<Pair<Float, () -> Unit>>(); fun add(y: Float, f: () -> Unit) { l += y to f }; fun draw() { l.sortBy { it.first }; for (q in l) q.second(); l.clear() } }
    protected val deep = Layered()
}

/** something the big red button can do right now */
class Action(val label: String, val x: Float, val y: Float, val d: Float, val run: () -> Unit)
interface TownHost {
    fun enter(b: Bld); fun cross(e: Exit); fun talk(n: Npc); fun work(); fun petIt(p: Pet); fun boats(); fun campfire(); fun harvest(c: Crop); fun deliver(); fun leave(to: Int); fun newDay(); fun step()
    fun inspect(o: Any); fun action(a: Action?)
}

/** walking around a town */
class SceneView(ctx: Context, val host: TownHost) : PlayView(ctx) {
    lateinit var sim: Sim; lateinit var town: Town; private var floor: android.graphics.Bitmap? = null; private var sig = 0
    private var dir = 0; private var ph = -1f; private var px = 0f; private var py = 0f; private var pph = -1f; private var pflip = false; private var best: Action? = null
    private var S = 48f; private var cx = 0f; private var cy = 0f; private val me get() = sim.me!!

    fun load(s: Sim, id: Int, from: Int? = null, boat: Boolean = false) {
        sim = s; town = Town(s, id); val t = town; val m = me; val fresh = m.prov != id || m.x < 0; m.prov = id; val e = from?.let { f -> t.exits.firstOrNull { it.to == f } }
        if (e != null) { m.x = e.ix; m.y = e.iy } else if (boat && t.hasPier) { m.x = t.pierX; m.y = t.pierY } else if (fresh || hit(m.x, m.y) != 0) { m.x = t.mid + 1.5f; m.y = t.mid + 2.5f }
        dir = 0; ph = -1f; px = m.x - .8f; py = m.y; floor = null; best = null; sig = sign(); host.action(null); invalidate()
    }
    private fun sign(): Int { val i = me.prov; val w = sim.w; return (listOf(w.provs[i].o, if (sim.ownerOf(i)?.cap == i) 1 else 0) + sim.geo.lands[i].nbs.map { w.provs[it].o }).hashCode() }
    fun reload() = load(sim, me.prov)
    /** land may change hands while you stand on it */
    fun recheck() { if (sig != sign()) { val x = me.x; val y = me.y; load(sim, me.prov); if (hit(x, y) == 0) { me.x = x; me.y = y } } }
    /** 0 free, 1 wall, 2 edge of town */
    private fun hit(x: Float, y: Float): Int { val t = town; for (a in floatArrayOf(-.26f, .26f)) for (b in floatArrayOf(-.2f, .12f)) { val X = floor(x + a).toInt(); val Y = floor(y + b).toInt(); if (!t.inside(X, Y)) return 2; if (t.solid[t.at(X, Y)]) return 1 }; return 0 }

    override fun update(dt: Float) {
        val m = me; val t = town; val d = hypot(jx, jy)
        if (d > .16f) { val v = 4.6f * min(1f, d * 1.25f) * dt; val a = jx / d * v; val b = jy / d * v; dir = face(jx, jy); var ok = false; if (hit(m.x + a, m.y) == 0) { m.x += a; ok = abs(a) > .001f }; if (hit(m.x, m.y + b) == 0) { m.y += b; ok = ok || abs(b) > .001f }
            val old = ph; ph = if (ok) max(0f, ph) + dt * 11 else -1f; if (ok && old >= 0 && floor(old / PI) != floor(ph / PI)) host.step()
            if (hit(m.x + a * 2, m.y + b * 2) == 2) t.exits.firstOrNull { !it.border && when (it.side) { 'N' -> m.y < 1.2f; 'S' -> m.y > t.n - 1.2f; 'W' -> m.x < 1.2f; else -> m.x > t.n - 1.2f } && abs((if (it.vert) m.x else m.y) - it.pos - 1) < 1.6f }?.let { host.leave(it.to); return }
        } else ph = -1f
        for (n in t.npcs) wander(n, dt)
        if (m.pet != null) { val q = hypot(m.x - px, m.y - py); if (q > 1.1f) { val v = min(q - 1, dt * if (q > 5) 12f else 4.4f); pflip = m.x < px; px += (m.x - px) / q * v; py += (m.y - py) / q * v; pph = max(0f, pph) + dt * 13 } else pph = -1f }
        m.t += dt / 110; if (m.t >= 1) { m.t = 0f; host.newDay() }
        val b = find(); if (b?.label != best?.label) host.action(b); best = b
    }
    private val rnd = java.util.Random()
    private fun wander(n: Npc, dt: Float) {
        if (n.still) return; if (n.wait > 0) { n.wait -= dt; n.ph = -1f; return }
        if (n.left <= 0) { val h = n.hx >= 0; val x = if (h) n.hx else town.mid.toFloat(); val y = if (h) n.hy else town.mid.toFloat(); val a = if (hypot(n.x - x, n.y - y) > if (h) 3.5f else 15f) atan2(y - n.y, x - n.x) else rnd.nextInt(4) * (PI / 2).toFloat(); n.gx = cos(a); n.gy = sin(a); n.left = 1 + rnd.nextFloat() * 3 }
        if (n.p != null && hypot(me.x - n.x, me.y - n.y) < 1.25f) { n.ph = -1f; n.dir = face(me.x - n.x, me.y - n.y); return }
        val v = (if (n.pet != null) 1.7f else 1.35f) * dt; var ok = false; if (abs(n.gx) > .01f && hit(n.x + n.gx * v, n.y) == 0) { n.x += n.gx * v; ok = true }; if (abs(n.gy) > .01f && hit(n.x, n.y + n.gy * v) == 0) { n.y += n.gy * v; ok = true }
        if (ok) { n.dir = face(n.gx, n.gy); n.flip = n.gx < 0; n.ph = max(0f, n.ph) + dt * 9 } else n.left = 0f; n.left -= dt; if (n.left <= 0) { n.wait = rnd.nextFloat() * 3.5f; n.ph = -1f }
    }

    /** house numbers survive a growing town, list positions don't */
    private fun door(q: Quest) = town.blds.firstOrNull { it.n == q.b } ?: town.bld(Kind.post)
    /** the nearest thing you can use */
    private fun find(): Action? {
        val m = me; val t = town; val w = sim.w; var out: Action? = null; fun add(x: Float, y: Float, r: Float, label: String, prio: Float = 0f, run: () -> Unit) { val d = hypot(m.x - x, m.y - y); if (d < r && (out == null || d - prio < out!!.d)) out = Action(label, x, y, d - prio, run) }
        m.quest?.let { q -> if (q.prov == m.prov) door(q)?.let { b -> add(b.dx, b.dy, 1.5f, "deliver", 1f) { host.deliver() } } }
        for (b in t.blds) add(b.dx, b.dy, 1.35f, if (b.k != Kind.house) b.k.label else if ("${m.prov}:${b.n}" in m.homes) "go home" else "knock") { host.enter(b) }
        for (e in t.exits) if (e.border) add(e.gx, e.gy, 2.1f, "cross to ${sim.ownerOf(e.to)?.name}", .2f) { host.cross(e) }
        val desk = m.role == Role.border && m.cit == t.owner
        for (n in t.npcs) if (n.p != null) { if (desk && n.p.job == Role.border.label) add(n.x, n.y, 1.5f, "work here", .1f) { host.work() } else add(n.x, n.y, 1.4f, "talk") { host.talk(n) } } else add(n.x, n.y, 1.1f, "pet ${n.pet!!.name}", -.4f) { host.petIt(n.pet) }
        if (t.hasPier) add(t.pierX, t.pierY, 2f, "boats", .3f) { host.boats() }; if (t.owner == 0) add(t.mid + .5f, t.mid + .6f, 2f, "campfire") { host.campfire() }
        val done = if (m.pickDay == w.day) m.picked else emptyList(); for (c in t.crops) if (m.prov * 100 + c.id !in done) add(c.x, c.y, .95f, "harvest", -.2f) { host.harvest(c) }
        return out
    }
    fun fire() { best?.let { sid = -1; jx = 0f; jy = 0f; best = null; it.run() } }

    override fun tap(x: Float, y: Float) {
        val a = (x - cx) / S; val b = (y - cy) / S; var hit: Any? = null; var bd = .9f; fun near(X: Float, Y: Float, o: Any) { val d = hypot(a - X, b - Y); if (d < bd) { bd = d; hit = o } }
        near(me.x, me.y - .6f, me); for (n in town.npcs) near(n.x, n.y - if (n.pet != null) .25f else .6f, n); me.pet?.let { near(px, py - .25f, it) }
        if (hit == null) for (o in town.objs) if (o.t != "flower") near(o.x, o.y - .7f, o); if (hit == null) hit = town.blds.firstOrNull { a > it.x && a < it.x + it.w && b > it.y - 1 && b < it.y + it.h }
        hit?.let { host.inspect(it) }
    }

    /** where the red arrow points */
    private fun target(): Pair<Float, Float>? {
        val m = me; val t = town; val w = sim.w; fun bld(k: Kind) = t.bld(k)?.let { it.dx to it.dy }
        fun way(ok: (Int) -> Boolean): Pair<Float, Float>? { val h = sim.nextHop(m.prov, ok) ?: return null; return t.exits.firstOrNull { it.to == h }?.let { it.gx to it.gy } ?: if (t.hasPier) t.pierX to t.pierY else null }
        m.quest?.let { q -> return if (q.prov == m.prov) door(q)?.let { it.dx to it.dy } else way { it == q.prov } }
        return when (m.role) {
            Role.president -> { val c = sim.c(m.cit)?.cap ?: return null; if (c == m.prov) bld(Kind.palace) else way { it == c } }
            Role.soldier -> if (t.owner == m.cit) bld(Kind.barracks) else way { w.provs[it].o == m.cit }
            Role.border -> t.exits.firstOrNull { it.booth }?.takeIf { t.owner == m.cit }?.let { it.bx to it.by } ?: way { w.provs[it].o == m.cit && sim.isBorder(it) }
            Role.nomad -> if (t.owner == 0) t.mid + .5f to t.mid + 1f else way { w.provs[it].o == 0 }
            else -> if (t.owner != 0) bld(if (m.role == Role.trader) Kind.market else Kind.post) else way { w.provs[it].o != 0 }
        }
    }
    private val light by lazy { android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888).also { Canvas(it).drawCircle(64f, 64f, 64f, android.graphics.Paint().apply { shader = android.graphics.RadialGradient(64f, 64f, 64f, 0x70ffc46e, 0x00ffc46e, android.graphics.Shader.TileMode.CLAMP) }) } }
    private var arrow: Pair<Float, Float>? = null; private var arrowAt = -9f; private var arrowKey = 0

    override fun paint() {
        if (!::town.isInitialized) return; val t = town; val m = me; val W = width.toFloat(); val H = height.toFloat(); val n = t.n; S = min(W / 9, H / 13).coerceIn(36 * dp, 64 * dp); val s = S
        fun cam(v: Float, view: Float) = if (n * s < view) (view - n * s) / 2 else v.coerceIn(view - n * s, 0f)
            cx = cam(W / 2 - m.x * s, W); cy = cam(H * .5f - (m.y - .5f) * s, H)
        val fl = floor ?: art.bake(t).also { floor = it }; art.pic(fl, cx, cy, n * s, n * s); fun X(v: Float) = cx + v * s
             fun Y(v: Float) = cy + v * s
        fun see(x: Float, y: Float, r: Float = 4f) = X(x + r) > 0 && X(x - r) < W && Y(y + r) > 0 && Y(y - r) < H
        t.water?.let { k -> for (i in 0 until 60) { val a = (i * 7.3f) % n; val b = (i * 1.7f) % 4.5f; val x = when (k) { 'W' -> b; 'E' -> n - b - .6f; else -> a }; val y = when (k) { 'N' -> b; 'S' -> n - b; else -> a }; if (see(x, y, 1f)) { val q = X(x) + sin(art.time + i) * 5; g.curve(0x66ffffff, 1.6f * dp) { moveTo(q, Y(y)); rQuadTo(5 * dp, -4 * dp, 10 * dp, 0f) } } } }
        val home = sim.ownerOf(m.prov); val lit = m.t > .72f || m.t < .1f; val done = if (m.pickDay == sim.w.day) m.picked else emptyList()
        for (o in t.objs) if (o.t == "flower" && see(o.x, o.y, 1f)) art.obj(o, X(o.x), Y(o.y), s, null)
        for (c in t.crops) if (m.prov * 100 + c.id !in done && see(c.x, c.y, 1f)) deep.add(c.y) { art.crop(X(c.x), Y(c.y), s) }
        for (b in t.blds) if (see(b.x + b.w / 2f, b.y + b.h / 2f, 7f)) deep.add(b.y + b.h - .1f) { art.building(b, X(b.x.toFloat()), Y(b.y.toFloat()), s, home, b.k == Kind.house && "${m.prov}:${b.n}" in m.homes, lit) }
        for (o in t.objs) if (o.t != "flower" && see(o.x, o.y)) deep.add(o.y) { art.obj(o, X(o.x), Y(o.y), s, home) }
        for (e in t.exits) if (see(e.gx, e.gy)) deep.add(e.gy + if (e.vert) .3f else 1f) { art.gate(e, X(e.gx), Y(e.gy), s, sim.geo.lands[e.to].name, sim.ownerOf(e.to)) }
        for (q in t.npcs) if (see(q.x, q.y, 2f)) deep.add(q.y) { if (q.pet != null) PeopleArt.animal(g, X(q.x), Y(q.y), s, q.pet, q.flip, q.ph) else PeopleArt.sprite(g, X(q.x), Y(q.y), s, q.p!!.look, q.dir, q.ph, q.p.hat, q.p.uniform) }
        if (t.hasPier) { val v = t.water == 'N' || t.water == 'S'; val y = t.pierY + if (v) 0f else 1.9f; deep.add(y) { art.boat(X(t.pierX + if (v) 2.1f else 0f), Y(y), s) } }
        m.pet?.let { p -> deep.add(py - .01f) { PeopleArt.animal(g, X(px), Y(py), s, p, pflip, pph) } }
        deep.add(m.y) { PeopleArt.sprite(g, X(m.x), Y(m.y), s, m.look, dir, ph, when (m.role) { Role.soldier -> "helmet"; Role.border -> "guard"; else -> null }, when (m.role) { Role.soldier -> hex("6b7a4e"); Role.border -> hex("35588c"); else -> null }) }; deep.draw()
        val dark = ((cos((m.t - .95f) * 6.2832f) - .45f) * 1.7f).coerceIn(0f, 1f)
        if (dark > 0) { g.rect(0f, 0f, W, H, alpha(hex("161c42"), dark * .46f)); fun glow(x: Float, y: Float, r: Float) { g.b.alpha = (dark * 255).toInt(); art.pic(light, x - r, y - r, r * 2, r * 2); g.b.alpha = 255 }; for (o in t.objs) if ((o.t == "lamp" || o.t == "fire" || o.t == "booth") && see(o.x, o.y)) glow(X(o.x), Y(o.y - 1.2f), s * 2); for (b in t.blds) if (see(b.dx, b.dy, 5f)) glow(X(b.dx), Y(b.y + b.h - .6f), s * 1.4f) }
        if (running) best?.let { b -> val x = X(b.x); val y = Y(b.y) - s * 1.65f + sin(art.time * 5) * 3 * dp; for ((c, k) in listOf(Design.CREAM to 2f, Design.RED to 0f)) g.poly(c, x - (7 + k) * dp, y - (8 + k * .7f) * dp, x + (7 + k) * dp, y - (8 + k * .7f) * dp, x, y + (2 + k) * dp) }
        val k = m.prov * 31 + m.role.ordinal + (m.quest?.hashCode() ?: 0); if (art.time - arrowAt > .5f || art.time < arrowAt || k != arrowKey) { arrow = target(); arrowAt = art.time; arrowKey = k }
        arrow?.let { (tx, ty) -> val a = tx - m.x; val b = ty - m.y; val d = hypot(a, b); if (d > 3) g.at(X(m.x) + a / d * s * 1.5f, Y(m.y - .5f) + b / d * s * 1.5f, atan2(b, a) * 57.2958f, dp) { g.poly(Design.CREAM, 14f, 0f, -9f, -11.5f, -5f, 0f, -9f, 11.5f); g.poly(Design.RED, 10f, 0f, -6f, -8f, -2f, 0f, -6f, 8f) } }
    }
}

/** a fight for one province: hold the flag, make them run out of people */
class BattleView(ctx: Context, private val o: Setup) : PlayView(ctx) {
    class Setup(val us: FlagSpec, val usTint: Int, val them: FlagSpec, val themTint: Int, val biome: Biome, val ratio: Double, val look: Look, val sound: (String) -> Unit, val score: (Int, Int, Int) -> Unit, val health: (Float) -> Unit, val end: (Boolean, Int) -> Unit)
    private class U(val team: Int, val look: Look, val max: Float, val me: Boolean) { var x = 0f; var y = 0f; var hp = max; var cd = 1f; var dead = 0f; var dir = 0; var ph = -1f; var ox = 0f; var oy = 0f; var hurt = 9f; var flash = 0f; var side = 0f; var sx = 0f }
    private class Shot(var x: Float, var y: Float, val a: Float, val team: Int, val me: Boolean) { var left = 9f }
    private class Fx(val x: Float, val y: Float, var t: Float, val c: Int, val r: Float)
    private val N = 20; private val M = 30; private val r = Rng(System.nanoTime().toInt()); private val solid = BooleanArray(N * M); private val objs = mutableListOf<Obj>(); private val us = mutableListOf<U>(); private val shots = mutableListOf<Shot>(); private val fx = mutableListOf<Fx>()
    private val res = intArrayOf((9 + o.ratio * 13).roundToInt(), (9 + (1 - o.ratio) * 13).roundToInt()); private var hold = 0f; private var drain = 0f; private var t = 0f; private var over = false; private var kos = 0; private var aim: U? = null; private var last = -1; private var firing = false; private var fid = -1; private val me: U
    init {
        fun put(x: Int, y: Int, k: String) { for ((a, b) in listOf(x to y, N - 1 - x to M - 1 - y)) if (!solid[b * N + a]) { solid[b * N + a] = true; objs += Obj(k, a + .5f, b + .85f) } }
        val tree = when (o.biome) { Biome.plains -> "tree"; Biome.forest -> "pine"; Biome.desert -> "cactus"; Biome.mountain -> "rock"; Biome.snow -> "snowpine" }
        repeat(5) { val x = r.int(2, 14); val y = r.int(5, 12); for (k in 0..2) put(x + k, y, "bags") }; repeat(9) { val x = r.int(1, 18); val y = r.int(4, 13); if (hypot(x - 10f, y - 15f) > 3) put(x, y, tree) }; put(7, 13, "bags"); put(8, 13, "bags"); put(12, 13, "bags")
        for (k in 0..1) repeat(if (k == 0) (3.5 + o.ratio * 6).roundToInt() else (5.5 + (1 - o.ratio) * 6).roundToInt()) { us += U(k, Design.look(r), 3f, false) }; me = U(0, o.look, 7f, true); us += me; us.forEach(::spawn); o.score(res[0], res[1], 0)
    }
    private fun spawn(u: U) { do { u.x = r.f(3f, N - 3f); u.y = if (u.team == 1) r.f(1.3f, 3.5f) else r.f(M - 3.5f, M - 1.3f) } while (hit(u.x, u.y)); u.hp = u.max; u.cd = r.f(.4f, 1.5f); u.dead = 0f; u.dir = 1 - u.team; u.ox = r.f(-3f, 3f); u.oy = r.f(-2.6f, 2.6f); u.hurt = 9f }
    private fun hit(x: Float, y: Float): Boolean { for (a in floatArrayOf(-.26f, .26f)) for (b in floatArrayOf(-.18f, .12f)) { val X = floor(x + a).toInt(); val Y = floor(y + b).toInt(); if (X < 0 || Y < 0 || X >= N || Y >= M || solid[Y * N + X]) return true }; return false }
    private fun sees(a: U, b: U): Boolean { val n = ceil(hypot(b.x - a.x, b.y - a.y) * 3).toInt(); for (i in 1 until n) { val k = i / n.toFloat(); if (k > .12f) { val X = floor(a.x + (b.x - a.x) * k).toInt(); val Y = floor(a.y + (b.y - a.y) * k - .3f).toInt(); if (Y >= 0 && solid[Y * N + X]) return false } }; return true }
    private fun foe(u: U, range: Float) = us.filter { it.team != u.team && it.dead <= 0 && hypot(it.x - u.x, it.y - u.y) < range && sees(u, it) }.minByOrNull { hypot(it.x - u.x, it.y - u.y) }
    private fun move(u: U, dx: Float, dy: Float, v: Float, dt: Float): Boolean { val m = hypot(dx, dy); if (m < .01f) { u.ph = -1f; return true }; val a = dx / m * v * dt; val b = dy / m * v * dt; var ok = false; if (!hit(u.x + a, u.y)) { u.x += a; ok = abs(a) > .001f }; if (!hit(u.x, u.y + b)) { u.y += b; ok = ok || abs(b) > .001f }; u.ph = max(0f, u.ph) + dt * 11; u.dir = face(dx, dy); return ok }
    private fun shoot(u: U, x: Float, y: Float, spread: Float) { val a = atan2(y - u.y, x - u.x) + r.f(-spread, spread); shots += Shot(u.x + cos(a) * .4f, u.y - .45f + sin(a) * .3f, a, u.team, u.me); u.dir = face(x - u.x, y - u.y); u.flash = .06f; o.sound(if (u.me) "shot" else "far") }
    private val fx1 get() = width - 74 * dp; private val fy1 get() = height - 100 * dp; private val fr get() = 46 * dp
    /** the fire button lives in here, so holding it and steering at once always works */
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> if (fid < 0 && hypot(e.getX(i) - fx1, e.getY(i) - fy1) < fr * 1.35f) { fid = e.getPointerId(i); firing = true; return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == fid) { fid = -1; firing = false; return true }
            MotionEvent.ACTION_CANCEL -> { fid = -1; firing = false }
        }
        return super.onTouchEvent(e)
    }
    override fun update(dt: Float) {
        if (over) return; t += dt; val fx0 = N / 2f; val fy0 = M / 2f
        for (u in us) {
            u.hurt += dt; u.flash = max(0f, u.flash - dt); if (u.dead > 0) { u.dead -= dt; if (u.dead <= 0) { if (u.me || res[u.team] > 0) spawn(u) else u.dead = 1f }; continue }
            if (u.hurt > 4 && u.hp < u.max) u.hp = min(u.max, u.hp + dt * if (u.me) 1.6f else .4f); u.cd -= dt
            if (u.me) { if (hypot(jx, jy) > .16f) move(u, jx, jy, 4.3f, dt) else u.ph = -1f; aim = foe(u, 8.5f); if (firing && u.cd <= 0) { u.cd = .27f; val a = aim; if (a != null) shoot(u, a.x, a.y, .05f) else shoot(u, u.x + floatArrayOf(0f, 0f, -1f, 1f)[u.dir], u.y + floatArrayOf(1f, -1f, 0f, 0f)[u.dir], .05f) }; continue }
            val e = foe(u, 7f); val gx = fx0 + u.ox - u.x; val gy = fy0 + u.oy - u.y; val close = e != null && hypot(e.x - u.x, e.y - u.y) < 5
            if (u.side > 0) { u.side -= dt; move(u, u.sx, if (u.team == 1) .2f else -.2f, 2.6f, dt) } else if (hypot(gx, gy) > .7f && !(close && u.cd < .35f)) { if (!move(u, gx, gy, 2.5f, dt)) { u.side = .6f; u.sx = if (r.chance(.5)) 1f else -1f } } else u.ph = -1f
            if (r.chance(dt * .25)) { u.ox = r.f(-3.4f, 3.4f); u.oy = r.f(-3f, 3f) }; if (e != null && u.cd <= 0) { u.cd = r.f(.8f, 1.6f); shoot(u, e.x, e.y, .17f) }
        }
        for (s in shots) for (k in 0..2) { if (s.left <= 0) break; s.x += cos(s.a) * 5 * dt; s.y += sin(s.a) * 5 * dt; s.left -= 5 * dt; val X = floor(s.x).toInt(); val Y = floor(s.y + .4f).toInt(); if (X < 0 || Y < 0 || X >= N || Y >= M) { s.left = 0f; break }; if (solid[Y * N + X]) { s.left = 0f; fx += Fx(s.x, s.y, .2f, hex("cdb98a"), .1f); break }
            for (u in us) if (u.dead <= 0 && u.team != s.team && abs(u.x - s.x) < .36f && abs(u.y - .45f - s.y) < .55f) { s.left = 0f; u.hp -= 1; u.hurt = 0f; fx += Fx(s.x, s.y, .25f, Design.CREAM, .1f); if (u.me) o.sound("hit"); if (u.hp <= 0) { u.dead = if (u.me) 3f else r.f(3f, 5f); res[u.team] = max(0, res[u.team] - 1); repeat(6) { fx += Fx(u.x + r.f(-.3f, .3f), u.y - r.f(0f, .8f), .5f, hex("e9e2d2"), .2f) }; if (s.me) kos++ }; break } }
        shots.removeAll { it.left <= 0 }; fx.forEach { it.t -= dt }; fx.removeAll { it.t <= 0 }
        val q = us.sumOf { u -> if (u.dead > 0 || hypot(u.x - fx0, u.y - fy0) > 3.2f) 0 else (if (u.team == 1) -1 else if (u.me) 2 else 1).toInt() }; hold = (hold + q.coerceIn(-3, 3) * dt * .33f).coerceIn(-1f, 1f); drain += dt
        if (drain > 4f) { drain = 0f; if (hold > .5f) res[1] = max(0, res[1] - 1); if (hold < -.5f) res[0] = max(0, res[0] - 1) }
        val h = if (hold > .5f) 1 else if (hold < -.5f) -1 else 0; val key = res[0] * 10000 + res[1] * 10 + h + 1; if (key != last) { last = key; o.score(res[0], res[1], h) }; o.health((me.hp / me.max).coerceIn(0f, 1f))
        if (res[0] == 0 || res[1] == 0 || t > 170) { over = true; o.end(if (res[1] == 0) true else if (res[0] == 0) false else res[0] > res[1], kos) }
    }
    override fun paint() {
        val W = width.toFloat(); val H = height.toFloat(); val s = min(W / 9.5f, H / 14).coerceIn(34 * dp, 60 * dp); fun cam(v: Float, view: Float, size: Float) = if (size < view) (view - size) / 2 else v.coerceIn(view - size, 0f)
        val cx = cam(W / 2 - me.x * s, W, N * s); val cy = cam(H * .52f - me.y * s, H, M * s); fun X(v: Float) = cx + v * s
             fun Y(v: Float) = cy + v * s
                  val (a, b) = TownArt.ground(o.biome); g.c.drawColor(a); val q = Rng(5); repeat(40) { g.ell(cx + q.f(0f, N * s), cy + q.f(0f, M * s), q.f(20f, 70f) * dp, q.f(9f, 26f) * dp, b) }
        val fx0 = N / 2f; val fy0 = M / 2f; val own = if (hold > .5f) 1 else if (hold < -.5f) 2 else 0; val R = 3.2f * s; g.ell(X(fx0), Y(fy0), R, R, if (own == 0) 0x59fffaf0 else alpha(if (own == 1) o.usTint else o.themTint, .4f)); g.ring(X(fx0), Y(fy0), R, 2.5f * dp, Design.CREAM)
        if (hold != 0f) { g.s.color = if (hold > 0) hex("3a7549") else Design.RED; g.s.strokeWidth = 5 * dp; g.c.drawArc(X(fx0) - R, Y(fy0) - R, X(fx0) + R, Y(fy0) + R, -90f, 360 * abs(hold), false, g.s) }
        deep.add(fy0) { g.rect(X(fx0) - 2 * dp, Y(fy0) - s * 2.4f, 4 * dp, s * 2.4f, hex("6d7480")); if (own != 0) art.wave(if (own == 1) o.us else o.them, X(fx0) + 2 * dp, Y(fy0) - s * 2.4f, s * 1.3f) }; for (k in objs) deep.add(k.y) { art.obj(k, X(k.x), Y(k.y), s, null) }
        for (u in us) if (u.dead <= 0) deep.add(u.y) { val x = X(u.x); val y = Y(u.y); if (u.me) { g.s.color = Design.CREAM; g.s.strokeWidth = 2.5f * dp; g.c.drawOval(x - s * .38f, y - s * .15f, x + s * .38f, y + s * .15f, g.s) }; PeopleArt.sprite(g, x, y, s, u.look, u.dir, u.ph, "helmet", if (u.team == 1) hex("8c4a44") else hex("4d6b8c"), true)
            val v = when (u.dir) { 0 -> floatArrayOf(.2f, -.3f, .1f, .34f); 1 -> floatArrayOf(-.28f, -.62f, .08f, .3f); 2 -> floatArrayOf(-.62f, -.42f, .5f, .09f); else -> floatArrayOf(.12f, -.42f, .5f, .09f) }; g.rect(x + v[0] * s, y + v[1] * s, v[2] * s, v[3] * s, hex("2b2f3a")); if (u.flash > 0) g.ell(x + floatArrayOf(.25f, -.24f, -.68f, .68f)[u.dir] * s, y + floatArrayOf(.1f, -.68f, -.38f, -.38f)[u.dir] * s, s * .12f, s * .12f, hex("ffd98a"))
            if (!u.me && u.hp < u.max) { g.rect(x - s * .3f, y - s * 1.42f, s * .6f, 4 * dp, Design.INK); g.rect(x - s * .3f, y - s * 1.42f, s * .6f * u.hp / u.max, 4 * dp, if (u.team == 1) Design.RED else hex("3a7549")) } }; deep.draw()
        for (k in shots) g.line(X(k.x), Y(k.y), X(k.x - cos(k.a) * .35f), Y(k.y - sin(k.a) * .35f), 3 * dp, hex("ffeab0")); for (k in fx) g.ell(X(k.x), Y(k.y), s * (k.r + (.5f - k.t) * .2f), s * (k.r + (.5f - k.t) * .2f), alpha(k.c, k.t * 4)); aim?.takeIf { me.dead <= 0 }?.let { g.ring(X(it.x), Y(it.y - .5f), s * .5f, 2 * dp, Design.RED) }
        g.ell(fx1, fy1, fr, fr, alpha(Design.RED, if (firing) 1f else .85f)); g.ring(fx1, fy1, fr, 2.5f * dp, Design.CREAM); g.text("fire", fx1, fy1, 18 * dp, Design.CREAM)
        if (me.dead > 0 && !over) { g.rect(0f, 0f, W, H, 0x73101626); g.text("back in ${ceil(me.dead).toInt()}", W / 2, H * .45f, 28 * dp, Design.CREAM, Fonts.disp) }
    }
}
