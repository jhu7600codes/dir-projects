package app.foreverbeats.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * a bot plays each generated level with a depth-first search over "hold or
 * not" every [STEPS] physics steps. if it can't finish, the level is unfair.
 */
class LevelsTest {

    companion object {
        const val STEPS = 12 // decision every 1/20 s
        val DURATIONS = mapOf("romashki" to 206.9, "polkovniku" to 296.3, "apoplexy" to 140.1, "society" to 214.1)
    }

    /** returns the furthest x reached, or -1 if it finished */
    private fun solve(lvl: LevelData): Double {
        data class Frame(val p: Player, var tried: Int)
        val start = Player(); Sim.reset(start, lvl)
        val stack = ArrayDeque<Frame>()
        stack.addLast(Frame(start, 0))
        val seen = HashSet<Long>()
        var best = 0.0
        var budget = 3_000_000
        while (stack.isNotEmpty() && budget-- > 0) {
            val f = stack.last()
            if (f.tried >= 2) { stack.removeLast(); continue }
            // try keeping the current input first, then the other one
            val hold = if (f.tried == 0) f.p.prevHold else !f.p.prevHold
            f.tried++
            val p = f.p.copy()
            for (i in 0 until STEPS) { Sim.step(p, lvl, hold); if (p.dead || p.won) break }
            if (p.won) return -1.0
            if (p.dead) continue
            if (p.x > best) best = p.x
            val key = (Math.round(p.x * 4)) * 1_000_000L +
                Math.round(p.y * 8) * 10_000L + Math.round(p.vy / 2 + 50) * 10L +
                (if (p.g == 1) 1 else 0) * 2 + (if (p.prevHold) 1 else 0) +
                p.mode.ordinal * 100_000_000_000L
            if (!seen.add(key)) continue
            stack.addLast(Frame(p, 0))
        }
        return best
    }

    private fun check(name: String, lvl: LevelData) {
        val r = solve(lvl)
        assertTrue("$name not beatable, bot got stuck at x=${"%.1f".format(r)} of ${lvl.endX}", r < 0)
    }

    @Test fun mainLevelsAreBeatable() {
        for (def in Levels.MAIN) check(def.name, Levels.build(def, DURATIONS.getValue(def.id)))
    }

    @Test fun dailyAndHourlyAreBeatable() {
        val keys = listOf(Endless.dailyKey(2026, 12, 30), Endless.dailyKey(2027, 1, 1), Endless.dailyKey(2027, 3, 14))
        for (k in keys) for (i in 0 until Endless.DAILY) { val s = Endless.daily(k, i); check("${s.name} $k", Endless.build(s)) }
        for (h in listOf(0, 7, 13, 23)) {
            val k = Endless.hourlyKey(2026, 12, 30, h)
            for (i in 0 until Endless.HOURLY) { val s = Endless.hourly(k, i); check("${s.name} $k", Endless.build(s)) }
        }
    }

    @Test fun sameSeedSameLevel() {
        val a = Endless.build(Endless.daily(20261230, 2))
        val b = Endless.build(Endless.daily(20261230, 2))
        assertEquals(a.objs.size, b.objs.size)
        assertEquals(a.objs.map { "${it.kind}${it.x},${it.y}" }, b.objs.map { "${it.kind}${it.x},${it.y}" })
    }

    @Test fun mainLevelsMatchSongLength() {
        for (def in Levels.MAIN) {
            val dur = DURATIONS.getValue(def.id)
            val secs = Levels.build(def, dur).endX / World.SPEEDS[def.speed]
            assertTrue("${def.name}: $secs s vs song $dur s", secs in dur - 8..dur + 4)
        }
    }
}
