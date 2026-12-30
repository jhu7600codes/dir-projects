package app.foreverbeats.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** small deterministic rng so a seed gives the same level everywhere */
class Rng(seed: Long) {
    private var s = seed xor 0x5DEECE66DL
    init { if (s == 0L) s = 0x9E3779B97F4A7C15uL.toLong(); repeat(4) { next() } }
    fun next(): Long { s = s xor (s shl 13); s = s xor (s ushr 7); s = s xor (s shl 17); return s }
    fun int(n: Int): Int = ((next() ushr 1) % n).toInt()
    fun range(a: Int, b: Int): Int = a + int(b - a + 1)
    fun chance(p: Double): Boolean = (next() ushr 11).toDouble() / (1L shl 53).toDouble() < p
    fun <T> pick(xs: List<T>): T = xs[int(xs.size)]
}

/** one stretch of a level: a mode, a length, how hard, how fast */
data class Section(val mode: Mode, val tiles: Int, val diff: Double, val speed: Int)

object Generator {

    fun build(plan: List<Section>, seed: Long): LevelData {
        val r = Rng(seed)
        val out = ArrayList<Obj>()
        val first = plan.first()
        var x = 16
        var curMode = first.mode
        var curSpeed = first.speed
        var prevFlying = false
        for ((i, s) in plan.withIndex()) {
            val end = x + s.tiles
            if (i > 0) {
                if (s.mode != curMode) out += Obj(Kind.PORTAL, x, 0, mode = s.mode)
                if (s.speed != curSpeed) out += Obj(Kind.SPEED, x, 0, speed = s.speed)
                if (!sideAgnostic(s.mode)) out += Obj(Kind.GRAV_DOWN, x, 0)
                x += if (prevFlying || flying(s.mode)) 12 else 9
            }
            curMode = s.mode; curSpeed = s.speed
            val d = s.diff.coerceIn(1.0, 10.0)
            var lastGap = -1
            var lastSide = r.int(2)
            while (x < end - 8) {
                x = when (s.mode) {
                    Mode.HOP -> hop(r, out, x, d, s.speed)
                    Mode.STOMP -> stomp(r, out, x, d)
                    Mode.GLIDE, Mode.BOUNCE, Mode.SWING, Mode.ZIG -> {
                        val res = pillars(r, out, x, d, s.mode, lastGap); lastGap = res.second; res.first
                    }
                    Mode.ROLL, Mode.SNAP -> {
                        val side = if (r.chance(0.7)) 1 - lastSide else lastSide
                        lastSide = side
                        sides(r, out, x, d, s.mode, side)
                    }
                }
            }
            x = max(x, end)
            prevFlying = flying(s.mode)
        }
        x += 10
        out += Obj(Kind.END, x, 0)
        return LevelData(out, x + 2, first.mode, first.speed)
    }

    private fun flying(m: Mode) = m == Mode.GLIDE || m == Mode.BOUNCE || m == Mode.SWING || m == Mode.ZIG
    private fun sideAgnostic(m: Mode) = m == Mode.ROLL || m == Mode.SNAP || m == Mode.SWING

    private fun gapAfter(r: Rng, d: Double, min: Double = 3.0): Int =
        max(min, 9.0 - d * 0.55).roundToInt() + r.int(3)

    private fun column(out: MutableList<Obj>, x: Int, h: Int) {
        for (y in 0 until h) out += Obj(Kind.BLOCK, x, y)
    }

    // ---------- ground modes ----------

    private fun hop(r: Rng, out: MutableList<Obj>, x0: Int, d: Double, speed: Int): Int {
        var x = x0
        val opts = ArrayList<Int>()
        opts += 0; opts += 0; opts += 1
        if (d >= 2) opts += 2
        if (d >= 3) opts += 3
        if (d >= 4) opts += 4
        if (d >= 5) { opts += 5; opts += 0 }
        when (r.pick(opts)) {
            0 -> { // spikes on the floor
                val n = when { d < 2 -> 1; d < 5 -> r.range(1, 2); else -> r.range(1, 3) }
                repeat(n) { out += Obj(Kind.SPIKE_UP, x + it, 0) }
                x += n
            }
            1 -> { // a platform, maybe with a spike on it
                val len = r.range(4, 7)
                for (i in 0 until len) out += Obj(Kind.BLOCK, x + i, 0)
                if (d >= 3 && len >= 6) out += Obj(Kind.SPIKE_UP, x + len / 2, 1)
                x += len
            }
            2 -> { // stairs up, then a drop
                // faster = longer steps, or there's no time to land and jump again
                val steps = if (d >= 4) 3 else 2
                val w = if (speed >= 2) 5 else 3
                for (s in 1..steps) for (i in 0 until w) column(out, x + (s - 1) * w + i, s)
                x += steps * w
            }
            3 -> { // jump pad into a high wall
                out += Obj(Kind.PAD, x, 0)
                for (i in 0 until 3) column(out, x + 5 + i, 3)
                x += 8
            }
            4 -> { // spike pit with an orb over it
                val n = 5
                repeat(n) { out += Obj(Kind.SPIKE_UP, x + it, 0) }
                out += Obj(Kind.ORB, x + 2, 2)
                x += n
            }
            5 -> { // block, spike right after it
                column(out, x, 1)
                out += Obj(Kind.SPIKE_UP, x + 1, 0)
                out += Obj(Kind.SPIKE_UP, x + 2, 0)
                x += 3
            }
        }
        return x + gapAfter(r, d, 4.0)
    }

    private fun stomp(r: Rng, out: MutableList<Obj>, x0: Int, d: Double): Int {
        var x = x0
        if (r.chance(0.55)) {
            val h = when { d < 3 -> r.range(1, 2); d < 6 -> r.range(2, 3); else -> 3 }
            val w = r.range(1, 3)
            for (i in 0 until w) column(out, x + i, h)
            if (d >= 5 && w == 3) out += Obj(Kind.SPIKE_UP, x + 1, h)
            x += w
        } else {
            val n = if (d < 4) r.range(1, 2) else r.range(2, 3)
            repeat(n) { out += Obj(Kind.SPIKE_UP, x + it, 0) }
            x += n
        }
        return x + gapAfter(r, d, 4.0)
    }

    // ---------- flying modes: pairs of pillars with a gap ----------

    private fun pillars(r: Rng, out: MutableList<Obj>, x: Int, d: Double, m: Mode, lastGap: Int): Pair<Int, Int> {
        val ceil = World.CEIL.toInt()
        val minGap = if (m == Mode.ZIG) 3 else 4
        val gap = max(minGap.toDouble(), 7.0 - d * 0.35).roundToInt()
        val spacing = max(if (m == Mode.ZIG) 6.0 else 7.0, 12.0 - d * 0.55).roundToInt() + r.int(2)
        val maxShift = when (m) {
            Mode.ZIG -> spacing - 2
            Mode.BOUNCE -> 3
            else -> max(2, spacing / 2)
        }
        val lo = 1
        val hi = ceil - gap - 1
        var b = if (lastGap < 0) r.range(lo, min(hi, 3)) else lastGap + r.range(-maxShift, maxShift)
        b = b.coerceIn(lo, hi)
        if (lastGap >= 0 && abs(b - lastGap) > maxShift) b = lastGap + maxShift * Integer.signum(b - lastGap)
        val w = if (d >= 6) 1 else r.range(1, 2)
        for (i in 0 until w) {
            for (y in 0 until b) out += Obj(Kind.BLOCK, x + i, y)
            for (y in b + gap until ceil) out += Obj(Kind.BLOCK, x + i, y)
        }
        return Pair(x + w + spacing, b)
    }

    // ---------- flip modes: spikes on the floor or the ceiling ----------

    private fun sides(r: Rng, out: MutableList<Obj>, x0: Int, d: Double, m: Mode, side: Int): Int {
        var x = x0
        val n = when { d < 3 -> 1; d < 6 -> r.range(1, 2); else -> r.range(1, 3) }
        repeat(n) {
            if (side == 0) out += Obj(Kind.SPIKE_UP, x + it, 0)
            else out += Obj(Kind.SPIKE_DOWN, x + it, World.CEIL.toInt() - 1)
        }
        x += n
        val base = if (m == Mode.SNAP) max(4.0, 9.0 - d * 0.5) else max(7.0, 12.0 - d * 0.5)
        return x + base.roundToInt() + r.int(2)
    }
}
