package app.thewind.modes

import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.Rider
import app.thewind.game.Vehicle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * a story boss fight, geometry dash style: the arena scrolls on its own, mode lines turn theBAG into
 * a dart (wave), a bouncy ball (robot), a volley (ball), a fan (ship) or a leaf (swing), and flying
 * through god's light (the orbs) hurts the boss. each mode gets its own kind of level: zigzag
 * corridors for the dart, up/down/straight corridors for the leaf, pillars for the fan, spikes for
 * the balls. gravity carries over a plain mode line; a split line (half blue) puts it back to normal,
 * blue and yellow gravity lines set it on their own. three hearts; a knockout sends you back to the
 * last line, the boss keeps its damage. all x values here live in the fight's own space, starting at 0.
 */
class BossFight(val n: Int, seed: Long) {
    private val rnd = Random(seed)
    /** n = 0: endless fight. no boss, the level just keeps going and slowly speeds up */
    val endless get() = n == 0
    var speed = when (n) { 0 -> Physics.ENDLESS_SPEED; 4 -> Physics.FIGHT_SPEED_FINAL; else -> Physics.FIGHT_SPEED }
    val name = if (n == 0) "endless fight" else listOf("chronophage", "the null", "stalemate", "society")[n - 1]
    val maxHp = if (n == 0) 1 else intArrayOf(12, 15, 19, 27)[n - 1]
    /** endless: orbs of light collected */
    var orbsTaken = 0
    var hp = maxHp

    private val plan: List<Vehicle> = when (n) {
        0 -> listOf(Vehicle.FAN)  // endless picks the rest at random
        1 -> listOf(Vehicle.FAN, Vehicle.DART, Vehicle.BOUNCY, Vehicle.LEAF, Vehicle.VOLLEY, Vehicle.FAN, Vehicle.DART, Vehicle.LEAF)
        2 -> listOf(Vehicle.DART, Vehicle.VOLLEY, Vehicle.LEAF, Vehicle.BOUNCY, Vehicle.FAN, Vehicle.DART, Vehicle.VOLLEY, Vehicle.LEAF)
        3 -> listOf(Vehicle.BOUNCY, Vehicle.LEAF, Vehicle.DART, Vehicle.FAN, Vehicle.VOLLEY, Vehicle.DART, Vehicle.LEAF, Vehicle.BOUNCY, Vehicle.FAN)
        else -> listOf(Vehicle.FAN, Vehicle.DART, Vehicle.VOLLEY, Vehicle.LEAF, Vehicle.BOUNCY, Vehicle.DART, Vehicle.FAN,
            Vehicle.VOLLEY, Vehicle.LEAF, Vehicle.DART, Vehicle.BOUNCY)
    }
    private val segLen = if (n == 4) 4400f else 5000f

    val rider = Rider(plan[0])
    var camX = 0f
    var viewW = 1777f
    var t = 0f
    var hearts = Physics.FIGHT_HEARTS
    var invuln = 0f
    var hurtFlash = 0f
    var bossY = 500f
    var bossFlash = 0f
    var done = false

    // what happened this frame, for sound / haptics / lines
    var hitEvent = false
    var hurtEvent = false
    var knockoutEvent = false
    var orbEvent = false
    var portalEvent: Vehicle? = null
    var gravEvent = false

    class Haz(
        val kind: Int, var x: Float, var y: Float, val w: Float, val h: Float,
        var vx: Float = 0f, var vy: Float = 0f, var warn: Float = 0f, var life: Float = Float.MAX_VALUE,
        val up: Boolean = false, val y0: Float = 0f, var age: Float = 0f,
    ) {
        val active get() = warn <= 0f
        val static get() = kind == BLOCK || kind == SPIKE
    }
    class Orb(val x: Float, val y: Float) { var taken = false }
    /** a line across the whole arena. [mode]: becomes that shape. [grav]: sets gravity (1 normal, -1 upside down). both = a split line */
    class Portal(val x: Float, val mode: Vehicle?, val grav: Float?) { var used = false }
    class Gate(val x: Float, val c: Float, val gap: Float)
    /** one straight piece of a corridor: walls above and below a center line, from x0 to x1 */
    class Lane(val x0: Float, val c0: Float, val g0: Float, val x1: Float, val c1: Float, val g1: Float) {
        fun k(x: Float) = ((x - x0) / (x1 - x0)).coerceIn(0f, 1f)
        fun c(x: Float) = c0 + (c1 - c0) * k(x)
        fun g(x: Float) = g0 + (g1 - g0) * k(x)
        val slope get() = (c1 - c0) / (x1 - x0)
    }
    class Beam(val x: Float, val y: Float) { var t = 0f }

    val haz = ArrayList<Haz>()
    val orbs = ArrayList<Orb>()
    val portals = ArrayList<Portal>()
    val lanes = ArrayList<Lane>()
    private val gates = ArrayList<Gate>()
    val beams = ArrayList<Beam>()
    val trail = FloatArray(2 * 28)
    var trailN = 0
    private var trailT = 0f

    private var genX = 0f
    private var segI = 0
    private var lastC = (Physics.FIGHT_TOP + Physics.FIGHT_BOTTOM) / 2
    /** the gravity theBAG will have at genX, when the level can know it */
    private var genGrav: Float? = 1f
    private var checkpointX = 0f
    private var checkpointMode = plan[0]
    private var checkpointGrav = 1f
    private var attackT = 2.2f
    private var lastMode = plan[0]
    private var attackK = 0
    private val seen = HashSet<Long>()

    companion object {
        const val BLOCK = 0
        const val SPIKE = 1
        const val BULLET = 2
        const val LASER = 3
        const val VOID = 4
        const val PAWN = 5
        const val SINE = 6
        const val MID = (Physics.FIGHT_TOP + Physics.FIGHT_BOTTOM) / 2
    }

    val bossX get() = camX + viewW - 230f
    val hpFrac get() = hp.toFloat() / maxHp

    init {
        rider.x = 0f; rider.y = 500f
        portals += Portal(-1f, plan[0], 1f).also { it.used = true }
        generateUntil(4000f)
    }

    // ------------------------------------------------------------------ level

    private fun generateUntil(until: Float) {
        while (genX < until) {
            val mode = if (endless && segI > 0) Vehicle.entries.filter { it != lastMode }.random(rnd) else plan[segI % plan.size]
            lastMode = mode
            val start = genX
            // the balls need to know which side they start on: a split line resets gravity first
            val split = segI > 0 && (mode == Vehicle.BOUNCY || mode == Vehicle.VOLLEY) && genGrav != 1f
            if (segI > 0) portals += Portal(start, mode, if (split) 1f else null)
            if (split) genGrav = 1f
            val d = if (endless) min(segI / 16f, 1f)
            else ((n - 1) / 3f * 0.7f + min(segI.toFloat() / plan.size, 1f) * 0.3f).coerceIn(0f, 1f)
            val from = start + if (segI == 0) 1100f else 480f
            val to = start + segLen
            when (mode) {
                Vehicle.DART -> waveLanes(from, to, d)
                Vehicle.LEAF -> { swingLanes(from, to, d); genGrav = null }
                Vehicle.FAN -> fanGates(from, to, d)
                Vehicle.BOUNCY -> bouncySpikes(from, to, d)
                Vehicle.VOLLEY -> { volleyStrips(from, to, d); genGrav = null }
            }
            genX = to
            segI++
        }
    }

    private fun lo(g: Float) = Physics.FIGHT_TOP + g / 2 + 20f
    private fun hi(g: Float) = Physics.FIGHT_BOTTOM - g / 2 - 20f

    /** a corridor opens wide, narrows into [g], and opens again at the end */
    private fun funnelIn(x: Float, c: Float, g: Float) { lanes += Lane(x, c, 900f, x + 280f, c, g) }
    private fun funnelOut(x: Float, c: Float, g: Float) { lanes += Lane(x, c, g, x + 280f, c, 900f) }

    /** gd wave: a zigzag at exactly 45 degrees, with the odd flat stretch where you zigzag in place */
    private fun waveLanes(from: Float, to: Float, d: Float) {
        val g = 275f - 60f * d
        var c = lastC.coerceIn(lo(g), hi(g))
        funnelIn(from, c, g)
        var x = from + 280f
        var dir = if (rnd.nextBoolean()) 1f else -1f
        var k = 0
        while (x < to - 500f) {
            val flat = k > 0 && rnd.nextFloat() < 0.18f
            var len = 130f + rnd.nextFloat() * (330f - 130f * d)
            var c1 = c
            if (!flat) {
                val room = if (dir > 0) hi(g) - c else c - lo(g)
                if (room < 90f) dir = -dir
                val room2 = if (dir > 0) hi(g) - c else c - lo(g)
                len = min(len, room2)
                c1 = c + dir * len * Physics.DART_SLOPE
            }
            lanes += Lane(x, c, g, x + len, c1, g)
            if (k % 4 == 2) orbs += Orb(x + len / 2, (c + c1) / 2)
            x += len; c = c1; k++
            if (!flat && rnd.nextFloat() < 0.8f) dir = -dir
        }
        funnelOut(x, c, g)
        lastC = c
    }

    /** gd swing: up, down, straight, up, down, straight... */
    private fun swingLanes(from: Float, to: Float, d: Float) {
        val g = 365f - 70f * d
        val slope = 0.45f + 0.15f * d
        var c = lastC.coerceIn(lo(g), hi(g))
        funnelIn(from, c, g)
        var x = from + 280f
        var k = 0
        var up = c > MID
        while (x < to - 500f) {
            val piece = k % 3   // 0: one way, 1: the other way, 2: straight
            var len: Float
            var c1: Float
            if (piece == 2) { len = 220f + rnd.nextFloat() * 160f; c1 = c }
            else {
                val dir = if (up) -1f else 1f
                len = 300f + rnd.nextFloat() * 160f
                val room = if (dir > 0) hi(g) - c else c - lo(g)
                len = min(len, room / slope).coerceAtLeast(120f)
                c1 = (c + dir * len * slope).coerceIn(lo(g), hi(g))
                up = !up
            }
            lanes += Lane(x, c, g, x + len, c1, g)
            if (k % 3 == 2) orbs += Orb(x + len / 2, c1)
            x += len; c = c1; k++
            if (piece == 2) up = c > MID
        }
        funnelOut(x, c, g)
        lastC = c
    }

    /** gd ship: pillars with gaps. sometimes a gravity line flips the whole thing upside down */
    private fun fanGates(from: Float, to: Float, d: Float) {
        val gap = 295f - 60f * d
        val spacing = 540f - 60f * d
        val top = Physics.FIGHT_TOP; val bottom = Physics.FIGHT_BOTTOM
        val flipAt = if (rnd.nextFloat() < 0.55f) from + (to - from) * (0.35f + rnd.nextFloat() * 0.25f) else Float.MAX_VALUE
        var x = from
        var c = lastC
        var k = 0
        var flipped = false
        while (x < to - 150f) {
            if (!flipped && x > flipAt) {
                flipped = true
                val g = if (genGrav == -1f) 1f else -1f
                portals += Portal(x - spacing / 2, null, g)
                genGrav = g
            }
            val maxD = spacing * 0.75f
            val lo = max(top + gap / 2 + 30f, c - maxD)
            val hi = min(bottom - gap / 2 - 30f, c + maxD)
            c = lo + rnd.nextFloat() * (hi - lo).coerceAtLeast(0f)
            haz += Haz(BLOCK, x, top - 400f, 70f, (c - gap / 2) - (top - 400f))
            haz += Haz(BLOCK, x, c + gap / 2, 70f, bottom + 400f - (c + gap / 2))
            gates += Gate(x, c, gap)
            if (k % 3 == 1) orbs += Orb(x + 35f, c)
            x += spacing; k++
        }
        lastC = c
    }

    private fun spike(at: Float, side: Float) {
        haz += if (side > 0) Haz(SPIKE, at, Physics.FIGHT_BOTTOM, 60f, 60f) else Haz(SPIKE, at, Physics.FIGHT_TOP, 60f, 60f, up = true)
    }

    /** gd robot: spike clusters to jump over. a yellow line can send it to the ceiling for a while */
    private fun bouncySpikes(from: Float, to: Float, d: Float) {
        var side = genGrav ?: 1f
        var x = from
        var k = 0
        val flipAt = if (rnd.nextFloat() < 0.6f) from + (to - from) * (0.3f + rnd.nextFloat() * 0.3f) else Float.MAX_VALUE
        var flipped = false
        while (x < to - 300f) {
            if (!flipped && x > flipAt) {
                flipped = true
                side = -side
                portals += Portal(x - 120f, null, side)
                x += 420f
            }
            val count = 1 + rnd.nextInt(1 + (d * 2.4f).toInt()).coerceAtMost(2)
            for (i in 0 until count) spike(x + i * 60f, side)
            if (k % 3 == 1) orbs += Orb(x + count * 30f, if (side > 0) Physics.FIGHT_BOTTOM - 190f else Physics.FIGHT_TOP + 190f)
            x += count * 60f + 520f - 90f * d + rnd.nextFloat() * 120f
            k++
        }
        genGrav = side
        lastC = MID
    }

    /** gd ball: long spike strips on the side you're rolling on, so you have to flip over and over */
    private fun volleyStrips(from: Float, to: Float, d: Float) {
        var side = 1f
        var x = from + 200f
        var k = 0
        while (x < to - 900f) {
            val count = 5 + rnd.nextInt(5)
            for (i in 0 until count) spike(x + i * 60f, side)
            // you're on the other side while this strip goes by
            if (k % 2 == 1) orbs += Orb(x + count * 30f, if (side > 0) Physics.FIGHT_TOP + 75f else Physics.FIGHT_BOTTOM - 75f)
            x += count * 60f + 420f - 140f * d + rnd.nextFloat() * 100f
            side = -side
            k++
        }
        lastC = MID
    }

    // ------------------------------------------------------------------ update

    fun update(dt: Float, strokes: List<Input.Stroke>) {
        hitEvent = false; hurtEvent = false; knockoutEvent = false; orbEvent = false; portalEvent = null; gravEvent = false
        t += dt
        var tap = false
        for (s in strokes) if (s.id !in seen) { seen += s.id; tap = true }
        val held = strokes.any { it.down }

        if (endless) speed = min(Physics.ENDLESS_SPEED_MAX, Physics.ENDLESS_SPEED + rider.x * Physics.ENDLESS_RAMP)
        rider.step(dt, speed, held, tap)
        camX = rider.x - viewW * 0.3f
        bossY = 500f + sin(t * 0.8f) * 170f
        if (bossFlash > 0) bossFlash -= dt * 2.5f
        if (invuln > 0) invuln -= dt
        if (hurtFlash > 0) hurtFlash -= dt * 2f
        generateUntil(rider.x + viewW + 2000f)

        trailT -= dt
        if (trailT <= 0f) {
            trailT = 0.025f
            System.arraycopy(trail, 0, trail, 2, trail.size - 2)
            trail[0] = rider.x; trail[1] = rider.y
            if (trailN < trail.size / 2) trailN++
        }

        for (p in portals) if (!p.used && rider.x >= p.x) {
            p.used = true
            p.mode?.let { if (it != rider.mode) { rider.switchTo(it); portalEvent = it } }
            p.grav?.let { if (it != rider.grav) { rider.gravTo(it); gravEvent = true } }
            if (p.mode != null) { checkpointX = p.x; checkpointMode = rider.mode; checkpointGrav = rider.grav }
        }

        // the boss's own attacks
        attackT -= dt
        if (attackT <= 0f) attack()

        // hazards
        var hit = false
        val it = haz.iterator()
        while (it.hasNext()) {
            val h = it.next()
            h.age += dt
            if (h.warn > 0f) h.warn -= dt
            if (!h.static) {
                h.life -= dt
                when (h.kind) {
                    BULLET -> if (h.active) { h.x += h.vx * dt; h.y += h.vy * dt }
                    SINE -> if (h.active) { h.x += h.vx * dt; h.y = h.y0 + sin(h.age * 3f) * 120f }
                    PAWN -> if (h.active) { h.vy += 2400f * dt; h.y += h.vy * dt }
                    LASER -> h.x = camX
                }
                if (h.life <= 0f || h.x < camX - 500f || h.y > Physics.FIGHT_BOTTOM + 200f) { it.remove(); continue }
            } else if (h.x + h.w < min(camX - 300f, checkpointX - 300f)) { it.remove(); continue }
            if (invuln <= 0f && h.active && touches(h)) hit = true
        }
        if (invuln <= 0f && !hit && inWall()) hit = true
        if (hit) hurt()  // after the loop: a knockout clears the hazard list
        val cull = min(camX - 300f, checkpointX - 300f)
        gates.removeAll { it.x < cull }
        lanes.removeAll { it.x1 < cull }

        // god's light
        for (o in orbs) if (!o.taken && hypot(o.x - rider.x, o.y - rider.y) < rider.r + Physics.ORB_RADIUS) {
            o.taken = true; orbEvent = true
            if (endless) orbsTaken++ else beams += Beam(o.x, o.y)
        }
        val bi = beams.iterator()
        while (bi.hasNext()) {
            val b = bi.next()
            b.t += dt / 0.4f
            if (b.t >= 1f) {
                bi.remove()
                if (hp > 0) { hp--; bossFlash = 1f; hitEvent = true }
                if (hp <= 0) done = true
            }
        }
        orbs.removeAll { it.x < min(camX - 400f, checkpointX - 400f) }
    }

    private fun laneAt(x: Float) = lanes.firstOrNull { x >= it.x0 && x < it.x1 }

    /** touching a corridor wall. checks a few points across theBAG so the zigzag corners count too */
    private fun inWall(): Boolean {
        val r = rider.r * 0.8f
        for (dx in floatArrayOf(-r * 0.7f, 0f, r * 0.7f)) {
            val x = rider.x + dx
            val l = laneAt(x) ?: continue
            val c = l.c(x); val g = l.g(x)
            val rr = r * kotlin.math.sqrt(1f + l.slope * l.slope) * 0.85f
            if (rider.y - rr < c - g / 2 || rider.y + rr > c + g / 2) return true
        }
        return false
    }

    private fun touches(h: Haz): Boolean {
        val cx = rider.x; val cy = rider.y; val r = rider.r * 0.85f
        return when (h.kind) {
            BLOCK, VOID, PAWN -> circleRect(cx, cy, r, h.x, h.y, h.w, h.h)
            SPIKE -> {
                val x0 = h.x + h.w * 0.3f; val w = h.w * 0.4f
                if (h.up) circleRect(cx, cy, r, x0, h.y, w, h.h * 0.6f) else circleRect(cx, cy, r, x0, h.y - h.h * 0.6f, w, h.h * 0.6f)
            }
            BULLET, SINE -> hypot(cx - h.x, cy - h.y) < h.w + r * 0.8f
            LASER -> abs(cy - h.y) < h.h / 2 + r * 0.6f
            else -> false
        }
    }

    private fun circleRect(cx: Float, cy: Float, r: Float, x: Float, y: Float, w: Float, h: Float): Boolean {
        val nx = cx.coerceIn(x, x + w); val ny = cy.coerceIn(y, y + h)
        return hypot(cx - nx, cy - ny) < r
    }

    private fun hurt() {
        invuln = Physics.FIGHT_INVULN; hurtFlash = 1f
        hearts--
        hurtEvent = true
        if (hearts <= 0) knockout()
    }

    private fun knockout() {
        knockoutEvent = true
        hearts = Physics.FIGHT_HEARTS
        haz.removeAll { !it.static }
        for (p in portals) if (p.x > checkpointX + 1f) p.used = false
        rider.x = checkpointX + 30f
        rider.mode = checkpointMode
        rider.grav = checkpointGrav
        rider.vy = 0f; rider.holdLeft = 0f
        // start in the middle of a corridor if there is one, else mid air
        rider.y = laneAt(rider.x + 300f)?.let { it.c(rider.x + 300f) } ?: MID
        camX = rider.x - viewW * 0.3f
        trailN = 0
        attackT = 2f
    }

    // ------------------------------------------------------------------ boss attacks
    // every attack checks the way ahead first and only lands where it still leaves you a way through.
    // the volley and the corridors get no attacks at all: their own timing is tight enough.

    private val corridor get() = rider.mode == Vehicle.DART || rider.mode == Vehicle.LEAF

    /** gates you'll reach while an attack is still around */
    private fun gatesAhead() = gates.filter { it.x > rider.x - 50f && it.x < rider.x + speed * 3f }

    /** a height for something that crosses the whole arena: clear of every gap ahead by [margin], inside [a]..[b] */
    private fun safeY(a: Float, b: Float, margin: Float): Float? {
        val near = gatesAhead()
        repeat(12) {
            val y = a + rnd.nextFloat() * (b - a)
            if (near.none { abs(y - it.c) < it.gap / 2 + margin }) return y
        }
        return null
    }

    /** the band where horizontal attacks can't reach a bouncy ball's jumps, on the floor or the ceiling */
    private fun band(): Pair<Float, Float> = when (rider.mode) {
        Vehicle.BOUNCY -> 410f to 590f
        else -> Physics.FIGHT_TOP + 60f to Physics.FIGHT_BOTTOM - 60f
    }

    /** a spot ahead for a void / pawn: not in a gap, not where a ball needs to be, not right in your face */
    private fun aheadSpot(size: Float): Pair<Float, Float>? {
        repeat(10) {
            val x = max(camX + viewW * (0.5f + rnd.nextFloat() * 0.35f), rider.x + speed * 0.7f)
            val y = if (rider.mode == Vehicle.BOUNCY) 500f - size / 2 + (rnd.nextFloat() - 0.5f) * 40f
            else Physics.FIGHT_TOP + 40f + rnd.nextFloat() * (Physics.FIGHT_BOTTOM - Physics.FIGHT_TOP - 80f - size)
            val ok = gates.none { abs(it.x - x) < 240f + size && y < it.c + it.gap / 2 + 50f && y + size > it.c - it.gap / 2 - 50f }
            if (ok) return x to y
        }
        return null
    }

    private fun laser(warn: Float) {
        val (a, b) = band()
        safeY(a, b, 60f)?.let { haz += Haz(LASER, camX, it, viewW, 46f, warn = warn, life = warn + 0.45f) }
    }
    /** bullets flash a line at their height first, then fly */
    private fun bullets(count: Int, vx: Float, r: Float = 22f) {
        val (a, b) = band()
        val used = ArrayList<Float>()
        repeat(count) {
            val y = safeY(a, b, r + 45f) ?: return@repeat
            if (used.any { abs(it - y) < 70f }) return@repeat
            used += y
            haz += Haz(BULLET, bossX - 60f, y, r, r, vx = vx * (0.85f + rnd.nextFloat() * 0.3f), warn = 0.5f, life = 8.5f)
        }
    }
    private fun voids(count: Int, warn: Float) = repeat(count) { aheadSpot(120f)?.let { (x, y) -> haz += Haz(VOID, x, y, 120f, 120f, warn = warn, life = 2.4f) } }
    private fun pawns(count: Int, warn: Float) = repeat(count) { aheadSpot(90f)?.let { (x, _) -> haz += Haz(PAWN, x, Physics.FIGHT_TOP - 100f, 90f, 90f, warn = warn, life = 4f) } }
    /** wobbly bullets: their whole wobble has to stay clear of the gaps */
    private fun sines(count: Int, vx: Float) = repeat(count) {
        safeY(Physics.FIGHT_TOP + 180f, Physics.FIGHT_BOTTOM - 180f, 120f + 60f)?.let { y0 ->
            haz += Haz(SINE, bossX - 60f, y0, 20f, 20f, vx = vx, y0 = y0, warn = 0.5f, life = 9f)
        }
    }

    private fun attack() {
        val angry = hpFrac < 0.5f
        val desperate = hpFrac < 0.25f
        attackK++
        val base = floatArrayOf(2.2f, 1.9f, 1.7f, 1.35f)[(n - 1).coerceAtLeast(0)]
        attackT = base * (if (angry) 0.8f else 1f) * (if (desperate) 0.85f else 1f)
        if (endless || corridor || rider.mode == Vehicle.VOLLEY) return
        val more = (if (angry) 1 else 0) + (if (desperate) 1 else 0)
        val fan = rider.mode == Vehicle.FAN
        when (n) {
            1 -> when (attackK % 3) { // chronophage: clock-hand lasers, flying gears
                0 -> repeat(1 + more / 2) { laser(1.0f) }
                1 -> bullets(3 + more, -240f, r = 26f)
                else -> { laser(1.0f); bullets(1, -260f, r = 26f) }
            }
            2 -> when (attackK % 3) { // the null: holes of nothing, glitching orbs
                0, 1 -> voids(1 + more, 1.05f)
                else -> if (fan) sines(1 + more, -220f) else bullets(2, -220f)
            }
            3 -> when (attackK % 3) { // stalemate: falling pawns, rook lines, bishops
                0 -> if (fan) pawns(1 + more, 0.9f) else voids(1, 1.0f)
                1 -> repeat(1 + more / 2) { laser(0.95f) }
                else -> bullets(2 + more, -280f)
            }
            else -> when (attackK % 5) { // society: all of it, faster
                0 -> bullets(3 + more, -320f, r = 20f)
                1 -> repeat(1 + more / 2) { laser(0.8f) }
                2 -> voids(1 + more, 0.95f)
                3 -> if (fan) pawns(1 + more, 0.8f) else laser(0.85f)
                else -> if (fan) sines(1 + more, -240f) else bullets(2, -260f)
            }
        }
    }
}
