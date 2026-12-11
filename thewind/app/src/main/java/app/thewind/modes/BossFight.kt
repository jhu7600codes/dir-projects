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
 * a story boss fight, geometry dash style: the arena scrolls on its own, portals turn theBAG into
 * a dart, a bouncy ball, a fan or a leaf, and flying through god's light (the orbs) hurts the boss.
 * the boss throws its own attacks on top. three hearts; a knockout sends you back to the last
 * portal, the boss keeps its damage. all x values here live in the fight's own space, starting at 0.
 */
class BossFight(val n: Int, seed: Long) {
    private val rnd = Random(seed)
    val speed = if (n == 4) Physics.FIGHT_SPEED_FINAL else Physics.FIGHT_SPEED
    val name = listOf("chronophage", "the null", "stalemate", "society")[n - 1]
    val maxHp = intArrayOf(6, 8, 10, 14)[n - 1]
    var hp = maxHp

    private val plan: List<Vehicle> = when (n) {
        1 -> listOf(Vehicle.FAN, Vehicle.DART, Vehicle.FAN, Vehicle.LEAF, Vehicle.BALL)
        2 -> listOf(Vehicle.DART, Vehicle.BALL, Vehicle.LEAF, Vehicle.DART, Vehicle.FAN, Vehicle.BALL)
        3 -> listOf(Vehicle.BALL, Vehicle.LEAF, Vehicle.DART, Vehicle.FAN, Vehicle.BALL, Vehicle.LEAF)
        else -> listOf(Vehicle.FAN, Vehicle.DART, Vehicle.BALL, Vehicle.LEAF, Vehicle.DART, Vehicle.FAN, Vehicle.BALL, Vehicle.LEAF)
    }
    private val segLen = if (n == 4) 3000f else 3600f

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

    class Haz(
        val kind: Int, var x: Float, var y: Float, val w: Float, val h: Float,
        var vx: Float = 0f, var vy: Float = 0f, var warn: Float = 0f, var life: Float = Float.MAX_VALUE,
        val up: Boolean = false, val y0: Float = 0f, var age: Float = 0f,
    ) {
        val active get() = warn <= 0f
        val static get() = kind == BLOCK || kind == SPIKE
    }
    class Orb(val x: Float, val y: Float) { var taken = false }
    class Portal(val x: Float, val mode: Vehicle) { var used = false }
    class Gate(val x: Float, val c: Float, val gap: Float)
    class Beam(val x: Float, val y: Float) { var t = 0f }

    val haz = ArrayList<Haz>()
    val orbs = ArrayList<Orb>()
    val portals = ArrayList<Portal>()
    private val gates = ArrayList<Gate>()
    val beams = ArrayList<Beam>()
    val trail = FloatArray(2 * 28)
    var trailN = 0
    private var trailT = 0f

    private var genX = 0f
    private var segI = 0
    private var lastC = (Physics.FIGHT_TOP + Physics.FIGHT_BOTTOM) / 2
    private var checkpointX = 0f
    private var checkpointMode = plan[0]
    private var attackT = 2.5f
    private var attackK = 0
    private val seen = HashSet<Long>()
    private var lastTap = -9f

    companion object {
        const val BLOCK = 0
        const val SPIKE = 1
        const val BULLET = 2
        const val LASER = 3
        const val VOID = 4
        const val PAWN = 5
        const val SINE = 6
    }

    val bossX get() = camX + viewW - 230f
    val hpFrac get() = hp.toFloat() / maxHp

    init {
        rider.x = 0f; rider.y = 500f
        portals += Portal(-1f, plan[0]).also { it.used = true }
        generateUntil(4000f)
    }

    // ------------------------------------------------------------------ level

    private fun generateUntil(until: Float) {
        while (genX < until) {
            val mode = plan[segI % plan.size]
            val start = genX
            if (segI > 0) portals += Portal(start, mode)
            val d = ((n - 1) / 3f * 0.7f + min(segI.toFloat() / plan.size, 1f) * 0.3f).coerceIn(0f, 1f)
            val from = start + if (segI == 0) 1100f else 520f
            val to = start + segLen
            when (mode) {
                Vehicle.DART -> gates(from, to, gap = 230f - 60f * d, spacing = 470f, slope = 1f)
                Vehicle.FAN -> gates(from, to, gap = 280f - 70f * d, spacing = 560f, slope = 1f)
                Vehicle.LEAF -> gates(from, to, gap = 300f - 70f * d, spacing = 600f, slope = 0.75f)
                Vehicle.BALL -> spikes(from, to, d)
            }
            genX = to
            segI++
        }
    }

    private fun gates(from: Float, to: Float, gap: Float, spacing: Float, slope: Float) {
        val top = Physics.FIGHT_TOP; val bottom = Physics.FIGHT_BOTTOM
        var x = from
        var c = lastC
        var k = 0
        while (x < to - 150f) {
            val maxD = spacing * slope * 0.75f
            val lo = max(top + gap / 2 + 30f, c - maxD)
            val hi = min(bottom - gap / 2 - 30f, c + maxD)
            c = lo + rnd.nextFloat() * (hi - lo).coerceAtLeast(0f)
            haz += Haz(BLOCK, x, top - 400f, 70f, (c - gap / 2) - (top - 400f))
            haz += Haz(BLOCK, x, c + gap / 2, 70f, bottom + 400f - (c + gap / 2))
            gates += Gate(x, c, gap)
            if (k % 2 == 1) orbs += Orb(x + 35f, c)
            x += spacing; k++
        }
        lastC = c
    }

    private fun spikes(from: Float, to: Float, d: Float) {
        val top = Physics.FIGHT_TOP; val bottom = Physics.FIGHT_BOTTOM
        var x = from
        var floor = true   // which side theBAG is expected to be rolling on
        var k = 0
        fun spike(at: Float, onFloor: Boolean) {
            haz += if (onFloor) Haz(SPIKE, at, bottom, 60f, 60f) else Haz(SPIKE, at, top, 60f, 60f, up = true)
        }
        while (x < to - 300f) {
            if (rnd.nextFloat() < 0.3f && x < to - 900f) {
                // a strip too long to jump: double tap to flip to the other side first
                for (i in 0 until 9) spike(x + i * 60f, floor)
                floor = !floor
                orbs += Orb(x + 270f, if (floor) bottom - 70f else top + 70f)
                x += 540f + 520f
            } else {
                val count = 1 + rnd.nextInt(1 + (d * 2.2f).toInt())
                for (i in 0 until count) spike(x + i * 60f, floor)
                if (k % 2 == 0) orbs += Orb(x + count * 30f, if (floor) bottom - 170f else top + 170f)
                x += count * 60f + 500f - 80f * d
            }
            k++
        }
        lastC = (top + bottom) / 2
    }

    // ------------------------------------------------------------------ update

    fun update(dt: Float, strokes: List<Input.Stroke>) {
        hitEvent = false; hurtEvent = false; knockoutEvent = false; orbEvent = false; portalEvent = null
        t += dt
        var tap = false
        for (s in strokes) if (s.id !in seen) { seen += s.id; tap = true }
        val held = strokes.any { it.down }
        val doubleTap = tap && t - lastTap < Physics.DOUBLE_TAP
        if (tap) lastTap = if (doubleTap) -9f else t

        rider.step(dt, speed, held, tap && !doubleTap, doubleTap)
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
            rider.switchTo(p.mode)
            checkpointX = p.x; checkpointMode = p.mode
            portalEvent = p.mode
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
                    BULLET -> { h.x += h.vx * dt; h.y += h.vy * dt }
                    SINE -> { h.x += h.vx * dt; h.y = h.y0 + sin(h.age * 3f) * 120f }
                    PAWN -> if (h.active) { h.vy += 2400f * dt; h.y += h.vy * dt }
                    LASER -> h.x = camX
                }
                if (h.life <= 0f || h.x < camX - 500f || h.y > Physics.FIGHT_BOTTOM + 200f) { it.remove(); continue }
            } else if (h.x + h.w < min(camX - 300f, checkpointX - 300f)) { it.remove(); continue }
            if (invuln <= 0f && h.active && touches(h)) hit = true
        }
        if (hit) hurt()  // after the loop: a knockout clears the hazard list
        gates.removeAll { it.x < min(camX - 300f, checkpointX - 300f) }

        // god's light
        for (o in orbs) if (!o.taken && hypot(o.x - rider.x, o.y - rider.y) < rider.r + Physics.ORB_RADIUS) {
            o.taken = true; orbEvent = true
            beams += Beam(o.x, o.y)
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
        rider.y = 500f; rider.vy = 0f; rider.grav = 1f
        rider.mode = checkpointMode
        camX = rider.x - viewW * 0.3f
        trailN = 0
        attackT = 2f
    }

    // ------------------------------------------------------------------ boss attacks

    /** a y for a horizontal laser that doesn't seal off the path through the gates coming up */
    private fun laserY(warn: Float): Float? {
        val x0 = rider.x; val x1 = rider.x + (warn + 0.6f) * speed + 300f
        val near = gates.filter { it.x in x0..x1 }
        val ball = rider.mode == Vehicle.BALL
        repeat(10) {
            val y = if (ball) Physics.FIGHT_TOP + 230f + rnd.nextFloat() * (Physics.FIGHT_BOTTOM - Physics.FIGHT_TOP - 460f)
            else Physics.FIGHT_TOP + 60f + rnd.nextFloat() * (Physics.FIGHT_BOTTOM - Physics.FIGHT_TOP - 120f)
            if (near.none { abs(y - it.c) < it.gap / 2 + 50f }) return y
        }
        return null
    }

    /** a spot ahead for a void / pawn that isn't sitting in a gate's gap or on the rolling lane */
    private fun aheadSpot(size: Float): Pair<Float, Float>? {
        repeat(10) {
            val x = camX + viewW * (0.5f + rnd.nextFloat() * 0.35f)
            val ball = rider.mode == Vehicle.BALL
            val y = Physics.FIGHT_TOP + (if (ball) 170f else 40f) + rnd.nextFloat() * (Physics.FIGHT_BOTTOM - Physics.FIGHT_TOP - (if (ball) 340f else 80f) - size)
            val ok = gates.none { abs(it.x - x) < 220f + size && y < it.c + it.gap / 2 + 40f && y + size > it.c - it.gap / 2 - 40f }
            if (ok) return x to y
        }
        return null
    }

    private fun laser(warn: Float) { laserY(warn)?.let { haz += Haz(LASER, camX, it, viewW, 46f, warn = warn, life = warn + 0.45f) } }
    private fun bullet(y: Float, vx: Float, vy: Float = 0f, r: Float = 22f) { haz += Haz(BULLET, bossX - 60f, y, r, r, vx = vx, vy = vy, life = 8f) }

    private fun attack() {
        val angry = hpFrac < 0.5f
        attackK++
        when (n) {
            1 -> { // chronophage: clock-hand lasers, flying gears
                attackT = if (angry) 1.8f else 2.4f
                if (attackK % 2 == 0) { laser(1.1f); if (angry) laser(1.1f) }
                else repeat(if (angry) 4 else 3) { bullet(Physics.FIGHT_TOP + 80f + rnd.nextFloat() * 580f, -160f - rnd.nextFloat() * 120f, r = 26f) }
            }
            2 -> { // the null: holes of nothing, glitching orbs
                attackT = if (angry) 1.6f else 2.1f
                if (attackK % 3 != 0) repeat(if (angry) 2 else 1) { aheadSpot(120f)?.let { (x, y) -> haz += Haz(VOID, x, y, 120f, 120f, warn = 1.1f, life = 2.4f) } }
                else repeat(2) { val y0 = 260f + rnd.nextFloat() * 480f; haz += Haz(SINE, bossX - 60f, y0, 20f, 20f, vx = -200f, y0 = y0, life = 9f) }
            }
            3 -> { // stalemate: falling pawns, rook lines, bishop diagonals
                attackT = if (angry) 1.5f else 1.9f
                when (attackK % 3) {
                    0 -> repeat(if (angry) 3 else 2) { aheadSpot(90f)?.let { (x, _) -> haz += Haz(PAWN, x, Physics.FIGHT_TOP - 100f, 90f, 90f, warn = 0.9f, life = 4f) } }
                    1 -> laser(1.0f)
                    else -> { bullet(bossY, -260f, -240f); bullet(bossY, -260f, 240f) }
                }
            }
            else -> { // society: everything, faster, plus notifications aimed right at you
                attackT = when { hpFrac < 0.3f -> 0.95f; angry -> 1.15f; else -> 1.4f }
                when (attackK % 5) {
                    0 -> { // a fan of notifications at you
                        val dx = rider.x - bossX; val dy = rider.y - bossY
                        val d = hypot(dx, dy).coerceAtLeast(1f)
                        for (a in listOf(-0.18f, 0f, 0.18f)) {
                            val c = kotlin.math.cos(a); val s = sin(a)
                            val ux = (dx * c - dy * s) / d; val uy = (dx * s + dy * c) / d
                            bullet(bossY, ux * 520f, uy * 520f, r = 20f)
                        }
                    }
                    1 -> { laser(0.85f); if (angry) laser(0.85f) }
                    2 -> repeat(2) { aheadSpot(120f)?.let { (x, y) -> haz += Haz(VOID, x, y, 120f, 120f, warn = 0.95f, life = 2.2f) } }
                    3 -> repeat(if (angry) 3 else 2) { aheadSpot(90f)?.let { (x, _) -> haz += Haz(PAWN, x, Physics.FIGHT_TOP - 100f, 90f, 90f, warn = 0.8f, life = 4f) } }
                    else -> repeat(3) { val y0 = 240f + rnd.nextFloat() * 520f; haz += Haz(SINE, bossX - 60f, y0, 20f, 20f, vx = -240f, y0 = y0, life = 9f) }
                }
            }
        }
    }
}
