package app.foreverbeats.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * the whole player simulation. pure kotlin, fixed step, deterministic, so the
 * game and the level-checking bot in the tests run the exact same physics.
 * coordinates are in tiles, y goes up, [x],[y] is the hitbox centre.
 */
class Player(
    var x: Double = 2.0,
    var y: Double = 0.4,
    var vy: Double = 0.0,
    var g: Int = 1,              // +1 falls down, -1 falls up
    var mode: Mode = Mode.HOP,
    var speed: Int = 1,
    var grounded: Boolean = true,
    var dead: Boolean = false,
    var won: Boolean = false,
    var prevHold: Boolean = false,
    var stompT: Double = -1.0,   // >=0 while a stomp jump is still boosting
    var pressBuf: Double = 0.0,  // a tap stays "fresh" this long for orbs
    var lastOrb: Int = -1,
    var lastPad: Int = -1,
    var portalCol: Int = -1,     // last column whose triggers were applied
    var rot: Double = 0.0,       // visual only
) {
    fun copy() = Player(x, y, vy, g, mode, speed, grounded, dead, won, prevHold,
        stompT, pressBuf, lastOrb, lastPad, portalCol, rot)

    val half: Double get() = if (mode == Mode.ZIG) 0.2 else 0.4
    val bottom get() = y - half
    val top get() = y + half
}

object Sim {
    const val DT = 1.0 / 240.0

    // tuning (tiles, seconds)
    private const val G_HOP = 92.0
    private const val V_HOP = 19.6
    private const val G_STOMP = 92.0
    private const val V_STOMP = 13.0
    private const val STOMP_MAX = 0.24
    private const val A_GLIDE = 60.0
    private const val V_GLIDE = 11.0
    private const val G_ROLL = 115.0
    private const val G_BOUNCE = 52.0
    private const val V_BOUNCE = 11.5
    private const val G_SNAP = 92.0
    private const val G_SWING = 48.0
    private const val V_SWING = 10.0
    private const val V_ORB = 18.5
    private const val V_PAD = 27.0
    private const val V_FALL = 26.0
    private const val TOL = 0.3

    private fun flies(m: Mode) = m == Mode.GLIDE || m == Mode.BOUNCE || m == Mode.SWING || m == Mode.ZIG

    fun reset(p: Player, lvl: LevelData) {
        p.x = 2.0; p.y = World.FLOOR + 0.4; p.vy = 0.0; p.g = 1
        p.mode = lvl.startMode; p.speed = lvl.startSpeed
        p.y = World.FLOOR + p.half
        p.grounded = true; p.dead = false; p.won = false; p.prevHold = false
        p.stompT = -1.0; p.pressBuf = 0.0; p.lastOrb = -1; p.lastPad = -1
        p.portalCol = -1; p.rot = 0.0
    }

    /** one fixed step. [hold] is whether the screen is held this step. */
    fun step(p: Player, lvl: LevelData, hold: Boolean) {
        if (p.dead || p.won) return
        val dt = DT
        val press = hold && !p.prevHold
        p.prevHold = hold
        if (press) p.pressBuf = 0.12 else p.pressBuf = max(0.0, p.pressBuf - dt)
        val g = p.g.toDouble()
        val spd = World.SPEEDS[p.speed]
        val wasGrounded = p.grounded

        when (p.mode) {
            Mode.HOP -> {
                if (wasGrounded && hold) { p.vy = g * V_HOP; p.grounded = false }
                p.vy -= g * G_HOP * dt
            }
            Mode.STOMP -> {
                if (wasGrounded && hold) { p.vy = g * V_STOMP; p.stompT = 0.0; p.grounded = false }
                if (p.stompT >= 0) {
                    if (hold && p.stompT < STOMP_MAX) { p.vy = g * V_STOMP; p.stompT += dt }
                    else p.stompT = -1.0
                }
                p.vy -= g * G_STOMP * dt
            }
            Mode.GLIDE -> {
                p.vy += g * (if (hold) A_GLIDE else -A_GLIDE) * dt
                p.vy = p.vy.coerceIn(-V_GLIDE, V_GLIDE)
            }
            Mode.ROLL -> {
                if (wasGrounded && press) { p.g = -p.g; p.vy = -p.g * 3.0; p.grounded = false; p.pressBuf = 0.0 }
                p.vy -= p.g * G_ROLL * dt
            }
            Mode.BOUNCE -> {
                if (press) { p.vy = g * V_BOUNCE; p.pressBuf = 0.0 }
                p.vy -= g * G_BOUNCE * dt
            }
            Mode.ZIG -> {
                p.vy = (if (hold) g else -g) * spd
            }
            Mode.SNAP -> {
                if (wasGrounded && press) { snap(p, lvl); p.pressBuf = 0.0 }
                p.vy -= p.g * G_SNAP * dt
            }
            Mode.SWING -> {
                if (press) { p.g = -p.g; p.pressBuf = 0.0 }
                p.vy -= p.g * G_SWING * dt
                p.vy = p.vy.coerceIn(-V_SWING, V_SWING)
            }
        }
        p.vy = p.vy.coerceIn(-V_FALL, V_FALL)

        val prevBottom = p.bottom
        val prevTop = p.top
        p.x += spd * dt
        p.y += p.vy * dt
        p.grounded = false

        // world floor / ceiling: always solid, never deadly
        if (p.bottom < World.FLOOR) {
            p.y = World.FLOOR + p.half
            if (p.vy < 0) p.vy = 0.0
            if (p.g == 1) p.grounded = true
        }
        if (p.top > World.CEIL) {
            p.y = World.CEIL - p.half
            if (p.vy > 0) p.vy = 0.0
            if (p.g == -1) p.grounded = true
        }

        val h = p.half
        val c0 = floor(p.x - h).toInt() - 1
        val c1 = floor(p.x + h).toInt() + 1
        // blocks first so standing on one settles before hazards are checked
        for (c in max(0, c0)..min(lvl.byCol.size - 1, c1)) {
            for (id in lvl.byCol[c]) {
                val o = lvl.objs[id]
                if (o.kind != Kind.BLOCK) continue
                val bl = o.x.toDouble(); val br = bl + 1; val bb = o.y.toDouble(); val bt = bb + 1
                if (p.x + h <= bl + 0.001 || p.x - h >= br - 0.001) continue
                if (p.top <= bb + 0.001 || p.bottom >= bt - 0.001) continue
                if (p.g == 1 && p.vy <= 0 && prevBottom >= bt - TOL) {
                    p.y = bt + h; p.vy = 0.0; p.grounded = true
                } else if (p.g == -1 && p.vy >= 0 && prevTop <= bb + TOL) {
                    p.y = bb - h; p.vy = 0.0; p.grounded = true
                } else if (flies(p.mode) && p.g == 1 && p.vy >= 0 && prevTop <= bb + TOL) {
                    p.y = bb - h; p.vy = 0.0
                } else if (flies(p.mode) && p.g == -1 && p.vy <= 0 && prevBottom >= bt - TOL) {
                    p.y = bt + h; p.vy = 0.0
                } else {
                    p.dead = true; return
                }
            }
        }
        // zig slides along surfaces but only counts as grounded for visuals
        if (p.mode == Mode.ZIG) p.grounded = false

        for (c in max(0, c0)..min(lvl.byCol.size - 1, c1)) {
            for (id in lvl.byCol[c]) {
                val o = lvl.objs[id]
                val ox = o.x.toDouble(); val oy = o.y.toDouble()
                when (o.kind) {
                    Kind.SPIKE_UP -> if (hit(p, ox + 0.32, oy, ox + 0.68, oy + 0.5)) { p.dead = true; return }
                    Kind.SPIKE_DOWN -> if (hit(p, ox + 0.32, oy + 0.5, ox + 0.68, oy + 1.0)) { p.dead = true; return }
                    Kind.ORB, Kind.FLIP_ORB -> {
                        if (p.lastOrb != o.id && p.pressBuf > 0 && hit(p, ox - 0.1, oy - 0.1, ox + 1.1, oy + 1.1)) {
                            p.lastOrb = o.id; p.pressBuf = 0.0
                            if (o.kind == Kind.ORB) {
                                p.vy = p.g * V_ORB
                            } else {
                                p.g = -p.g; p.vy = -p.g * 6.0
                            }
                            p.grounded = false; p.stompT = -1.0
                        }
                    }
                    Kind.PAD -> {
                        val padY = if (p.g == 1) oy else oy + 0.75
                        if (p.lastPad != o.id && hit(p, ox, padY, ox + 1, padY + 0.25)) {
                            p.lastPad = o.id
                            p.vy = p.g * V_PAD; p.grounded = false; p.stompT = -1.0
                        }
                    }
                    else -> {}
                }
            }
        }

        // triggers: everything in a column fires once the centre passes it
        val col = floor(p.x).toInt()
        while (p.portalCol < col) {
            p.portalCol++
            if (p.portalCol !in lvl.byCol.indices) break
            for (id in lvl.byCol[p.portalCol]) {
                val o = lvl.objs[id]
                when (o.kind) {
                    Kind.PORTAL -> if (o.mode != null && o.mode != p.mode) {
                        // keep the box centred when the hitbox size changes
                        p.mode = o.mode; p.stompT = -1.0
                        if (p.mode == Mode.GLIDE || p.mode == Mode.SWING) p.vy = p.vy.coerceIn(-4.0, 4.0)
                    }
                    Kind.GRAV_UP -> p.g = -1
                    Kind.GRAV_DOWN -> p.g = 1
                    Kind.SPEED -> p.speed = o.speed.coerceIn(0, World.SPEEDS.size - 1)
                    Kind.END -> p.won = true
                    else -> {}
                }
            }
        }
        if (p.x >= lvl.endX) p.won = true

        // visual spin
        when (p.mode) {
            Mode.HOP, Mode.STOMP -> {
                if (p.grounded) p.rot = Math.round(p.rot / 90.0) * 90.0
                else p.rot -= p.g * 400.0 * dt
            }
            Mode.ROLL -> p.rot -= p.g * spd * 60.0 * dt
            Mode.SNAP, Mode.BOUNCE -> if (p.grounded) p.rot = 0.0
            else -> p.rot = 0.0
        }
    }

    private fun hit(p: Player, l: Double, b: Double, r: Double, t: Double): Boolean {
        val h = p.half
        return p.x + h > l && p.x - h < r && p.y + h > b && p.y - h < t
    }

    /** teleport to the nearest surface in the other direction and flip gravity */
    private fun snap(p: Player, lvl: LevelData) {
        val h = p.half
        var target = if (p.g == 1) World.CEIL else World.FLOOR
        val c0 = floor(p.x - h).toInt()
        val c1 = floor(p.x + h).toInt()
        for (c in max(0, c0)..min(lvl.byCol.size - 1, c1)) {
            for (id in lvl.byCol[c]) {
                val o = lvl.objs[id]
                if (o.kind != Kind.BLOCK) continue
                if (p.x + h <= o.x || p.x - h >= o.x + 1) continue
                if (p.g == 1 && o.y >= p.top - 0.01) target = min(target, o.y.toDouble())
                if (p.g == -1 && o.y + 1 <= p.bottom + 0.01) target = max(target, o.y + 1.0)
            }
        }
        if (p.g == 1) { p.y = target - h; p.g = -1 } else { p.y = target + h; p.g = 1 }
        p.vy = 0.0
        p.grounded = true
    }

    fun approx(a: Double, b: Double) = abs(a - b) < 1e-9
}
