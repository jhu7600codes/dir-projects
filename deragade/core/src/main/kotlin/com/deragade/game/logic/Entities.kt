package com.deragade.game.logic

import kotlin.math.max
import kotlin.math.min

// world units: x is 0..1 across the screen, y is 0..aspect down the arena.
// anything hostile is timed in beats so slow-mo and tempo ramps move it for free.

const val LANES = 4
const val LANE_W = 1.0 / LANES

fun laneX(lane: Int) = (lane + 0.5) * LANE_W
fun laneOf(x: Double) = (x / LANE_W).toInt().coerceIn(0, LANES - 1)

enum class Kind { NORMAL, SLASH, ICE, RAM }

sealed class Hazard(val kind: Kind) {
    /** beat this hazard was first seen by the game loop (for reaction-time fairness) */
    var born = Double.NaN
    var touched = false   // hit you or already counted as a near miss
    var grazing = false
    abstract fun hits(px: Double, py: Double, pr: Double, beat: Double): Boolean
    abstract fun gone(beat: Double, aspect: Double): Boolean
    /** stateful hazards (homing orbs) move here. pure ones ignore it. */
    open fun step(dt: Double, beatsPerSec: Double, px: Double, py: Double) {}
    /** true while the hazard is only a telegraph and can't hurt yet */
    open fun warning(beat: Double) = false
}

/** lane-wide column: warns for [warn] beats, then is deadly from [start] to [end]. */
class Beam(val lane: Int, val start: Double, val end: Double, val warn: Double = 1.0, kind: Kind = Kind.NORMAL) : Hazard(kind) {
    fun active(beat: Double) = beat in start..end
    override fun warning(beat: Double) = beat >= start - warn && beat < start
    fun covers(x: Double, r: Double): Boolean {
        val l = lane * LANE_W
        return x + r * 0.6 > l && x - r * 0.6 < l + LANE_W
    }
    override fun hits(px: Double, py: Double, pr: Double, beat: Double) = active(beat) && covers(px, pr)
    override fun gone(beat: Double, aspect: Double) = beat > end
}

/** horizontal band across the whole arena, the sideways version of a beam. */
class Band(val y0: Double, val h: Double, val start: Double, val end: Double, val warn: Double) : Hazard(Kind.NORMAL) {
    fun active(beat: Double) = beat in start..end
    override fun warning(beat: Double) = beat >= start - warn && beat < start
    fun covers(y: Double, r: Double) = y + r * 0.6 > y0 && y - r * 0.6 < y0 + h
    override fun hits(px: Double, py: Double, pr: Double, beat: Double) = active(beat) && covers(py, pr)
    override fun gone(beat: Double, aspect: Double) = beat > end
}

/** rect sliding in a straight line from off-screen. velocity in units per beat. */
class Box(val x0: Double, val y0: Double, val w: Double, val h: Double, val vx: Double, val vy: Double,
          val spawn: Double, kind: Kind = Kind.NORMAL) : Hazard(kind) {
    fun x(beat: Double) = x0 + (beat - spawn) * vx
    fun y(beat: Double) = y0 + (beat - spawn) * vy
    override fun hits(px: Double, py: Double, pr: Double, beat: Double): Boolean {
        val x = x(beat); val y = y(beat)
        val cx = px.coerceIn(x, x + w)
        val cy = py.coerceIn(y, y + h)
        val dx = px - cx
        val dy = py - cy
        return dx * dx + dy * dy < pr * pr * 0.8
    }
    override fun gone(beat: Double, aspect: Double): Boolean {
        val x = x(beat); val y = y(beat)
        return (vy > 0 && y > aspect + 0.05) || (vy < 0 && y + h < -0.05) ||
            (vx > 0 && x > 1.05) || (vx < 0 && x + w < -0.05)
    }
}

/** expanding ring with a gap you slip through. */
class Ring(val cx: Double, val cy: Double, val spawn: Double, val speed: Double, val thick: Double,
           val gapAngle: Double, val gapWidth: Double) : Hazard(Kind.NORMAL) {
    fun radius(beat: Double) = (beat - spawn) * speed
    fun inGap(px: Double, py: Double): Boolean {
        var d = kotlin.math.atan2(py - cy, px - cx) - gapAngle
        while (d > Math.PI) d -= 2 * Math.PI
        while (d < -Math.PI) d += 2 * Math.PI
        return kotlin.math.abs(d) < gapWidth / 2
    }
    override fun hits(px: Double, py: Double, pr: Double, beat: Double): Boolean {
        val r = radius(beat)
        if (r <= 0) return false
        val d = kotlin.math.hypot(px - cx, py - cy)
        return kotlin.math.abs(d - r) < thick / 2 + pr * 0.6 && !inGap(px, py)
    }
    override fun gone(beat: Double, aspect: Double) = radius(beat) > 2.2
}

/** arms spinning around a center. warns first, then sweeps for a while. */
class Spokes(val cx: Double, val cy: Double, val arms: Int, val len: Double, val angle0: Double,
             val spin: Double /* radians per beat */, val start: Double, val end: Double, val warn: Double) : Hazard(Kind.NORMAL) {
    fun active(beat: Double) = beat in start..end
    override fun warning(beat: Double) = beat >= start - warn && beat < start
    fun angle(beat: Double) = angle0 + (beat - start).coerceAtLeast(0.0) * spin
    override fun hits(px: Double, py: Double, pr: Double, beat: Double): Boolean {
        if (!active(beat)) return false
        val dx = px - cx; val dy = py - cy
        val d = kotlin.math.hypot(dx, dy)
        if (d > len + pr || d < 0.03) return false
        val a = kotlin.math.atan2(dy, dx)
        for (k in 0 until arms) {
            var diff = a - (angle(beat) + k * 2 * Math.PI / arms)
            while (diff > Math.PI) diff -= 2 * Math.PI
            while (diff < -Math.PI) diff += 2 * Math.PI
            if (kotlin.math.abs(diff) * d < 0.014 + pr * 0.6) return true
        }
        return false
    }
    override fun gone(beat: Double, aspect: Double) = beat > end
}

/** slow orb that drifts after you for a few beats, then fizzles. */
class Orb(var x: Double, var y: Double, val spawn: Double, val life: Double, val speed: Double /* units per sec */) : Hazard(Kind.NORMAL) {
    var vx = 0.0
    var vy = 0.0
    val r = 0.026
    override fun step(dt: Double, beatsPerSec: Double, px: Double, py: Double) {
        val dx = px - x; val dy = py - y
        val d = kotlin.math.hypot(dx, dy).coerceAtLeast(0.001)
        // turns slowly, so a sharp sidestep always shakes it
        vx += (dx / d * speed - vx) * min(1.0, dt * 1.4)
        vy += (dy / d * speed - vy) * min(1.0, dt * 1.4)
        x += vx * dt; y += vy * dt
    }
    override fun hits(px: Double, py: Double, pr: Double, beat: Double): Boolean {
        if (beat < spawn + 0.75) return false // spawns harmless, fades in
        val rr = (pr + r) * 0.85
        return (px - x) * (px - x) + (py - y) * (py - y) < rr * rr
    }
    override fun warning(beat: Double) = beat < spawn + 0.75
    override fun gone(beat: Double, aspect: Double) = beat > spawn + life
}

/** circle flying in a straight line, velocity in units per beat. */
class Shot(val x0: Double, val y0: Double, val vx: Double, val vy: Double, val spawn: Double, val r: Double, kind: Kind = Kind.NORMAL) : Hazard(kind) {
    fun x(beat: Double) = x0 + (beat - spawn) * vx
    fun y(beat: Double) = y0 + (beat - spawn) * vy
    override fun hits(px: Double, py: Double, pr: Double, beat: Double): Boolean {
        val dx = px - x(beat)
        val dy = py - y(beat)
        val rr = (pr + r) * 0.85
        return dx * dx + dy * dy < rr * rr
    }
    override fun gone(beat: Double, aspect: Double): Boolean {
        val x = x(beat)
        val y = y(beat)
        return x < -0.2 || x > 1.2 || y < -0.5 || y > aspect + 0.2
    }
}

/** straight line through the arena from (ax, ay) along (dx, dy). warns, then fires. */
class Laser(val ax: Double, val ay: Double, val dx: Double, val dy: Double, val start: Double, val end: Double, val warn: Double) : Hazard(Kind.NORMAL) {
    fun active(beat: Double) = beat in start..end
    override fun warning(beat: Double) = beat >= start - warn && beat < start
    fun dist(px: Double, py: Double): Double {
        val t = ((px - ax) * dx + (py - ay) * dy).coerceAtLeast(0.0)
        val cx = ax + dx * t
        val cy = ay + dy * t
        return kotlin.math.hypot(px - cx, py - cy)
    }
    override fun hits(px: Double, py: Double, pr: Double, beat: Double) = active(beat) && dist(px, py) < pr * 0.8 + 0.012
    override fun gone(beat: Double, aspect: Double) = beat > end
}

/** round explosion at a fixed spot. */
class Blast(val x: Double, val y: Double, val r: Double, val start: Double, val end: Double, val warn: Double) : Hazard(Kind.NORMAL) {
    fun active(beat: Double) = beat in start..end
    override fun warning(beat: Double) = beat >= start - warn && beat < start
    override fun hits(px: Double, py: Double, pr: Double, beat: Double) =
        active(beat) && kotlin.math.hypot(px - x, py - y) < r + pr * 0.6
    override fun gone(beat: Double, aspect: Double) = beat > end
}

enum class Power { SHIELD, SLOWMO, MAGNET, CURE }

class Pickup(val type: Power, val x: Double, val y: Double, val spawn: Double, val life: Double = 8.0)

class Player {
    var x = 0.5
    var y = 1.0
    val r = 0.028
    var dashFrom = 0.5
    var dashTo = 0.5
    var dashFromY = 1.0
    var dashToY = 1.0
    var dashAnim = 1.0   // 0..1 progress of the dash slide
    var iframes = 0.0    // seconds left of dash invulnerability
    var invuln = 0.0     // seconds left of post-hit invulnerability
    var frozenTaps = 0   // taps still needed to break free, 0 = not frozen
    val frozen get() = frozenTaps > 0
    val safe get() = iframes > 0 || invuln > 0
}

class Slasher(var x: Double, var y: Double) {
    var targetLane = -1
}

class Decoy(var x: Double, var y: Double, var vx: Double, var vy: Double)

class SwarmBit(var x: Double, var y: Double) {
    var vx = 0.0
    var vy = 0.0
}

/** fx bursts the renderer turns into particles. color is an argb int. */
class Burst(val x: Double, val y: Double, val color: Int, val count: Int, val power: Double)

fun clamp01(v: Double) = max(0.0, min(1.0, v))

/** per-run numbers, used by achievements and the results screen. */
class Stats {
    var perfects = 0      // unused since the dash lost its beat timing; kept so old saves/tests read
    var phased = 0        // hazards dashed straight through
    var maxCombo = 0
    var dashes = 0
    var dragDist = 0.0
    var kills = 0
    var thaws = 0
    var powerups = 0
    var bombPasses = 0
    var hitsTaken = 0
    var modesCleared = 0
    var cleanModes = 0          // modes finished without taking a hit
    var maxBpm = 0.0
    var nearMisses = 0
    val cleared = HashSet<String>()      // names of modes cleared this run
    val clearedClean = HashSet<String>() // ...and cleared without a hit
}
