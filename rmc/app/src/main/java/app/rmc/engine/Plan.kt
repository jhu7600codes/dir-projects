package app.rmc.engine

import app.rmc.macro.Macro
import kotlin.random.Random

/** one sound to play, [atNs] from the start of the level (frame 0) */
data class ClickEvent(val atNs: Long, val down: Boolean, val player2: Boolean)

object Schedule {
    /**
     * turns macro inputs into click events. a press that's already held (or a release that isn't)
     * is dropped, so a messy macro never plays two downs in a row.
     * all buttons click, since on a phone every input is a tap anyway.
     */
    fun build(m: Macro, includeP2: Boolean = true): LongArrayEvents {
        val heldButtons = Array(2) { HashSet<Int>() }
        val out = ArrayList<ClickEvent>(m.inputs.size)
        for (i in m.inputs) {
            if (i.player2 && !includeP2) continue
            val pl = if (i.player2) 1 else 0
            val set = heldButtons[pl]
            if (i.down) {
                // a second button while one is already held is still a new finger, so it clicks
                if (!set.add(i.button)) continue
            } else {
                if (!set.remove(i.button)) continue
            }
            val ns = (i.frame / m.fps * 1e9).toLong()
            out += ClickEvent(ns, i.down, i.player2)
        }
        return LongArrayEvents.of(out)
    }
}

/** packed events for the hot loop: no allocation while playing */
class LongArrayEvents(val atNs: LongArray, val flags: IntArray) {
    val size get() = atNs.size
    fun down(i: Int) = flags[i] and 1 != 0
    fun p2(i: Int) = flags[i] and 2 != 0

    /** index of the first event at or after [ns] */
    fun firstAtOrAfter(ns: Long): Int {
        var lo = 0
        var hi = atNs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (atNs[mid] < ns) lo = mid + 1 else hi = mid
        }
        return lo
    }

    companion object {
        fun of(list: List<ClickEvent>): LongArrayEvents {
            val s = list.sortedBy { it.atNs }
            return LongArrayEvents(
                LongArray(s.size) { s[it].atNs },
                IntArray(s.size) { (if (s[it].down) 1 else 0) or (if (s[it].player2) 2 else 0) },
            )
        }
    }
}

data class RealisticConfig(
    val enabled: Boolean,
    /** 0..1, chance that an attempt gets a fake death */
    val chance: Float,
    val randomRange: Boolean,
    /** death point in percent of the macro, used when !randomRange */
    val fixedPercent: Float,
    val minPercent: Float,
    val maxPercent: Float,
    val maxFakeDeaths: Int,
)

/** what one attempt does: null deathAtNs = clean run (no tap) */
data class AttemptPlan(val attempt: Int, val deathAtNs: Long?, val percent: Float?)

/**
 * decides per attempt whether to inject a death tap and where.
 * once an attempt is clean the run is over (the bot finishes), and the final attempt never gets a tap.
 */
class AttemptPlanner(private val cfg: RealisticConfig, private val lengthNs: Long, private val rnd: Random = Random.Default) {
    var fakeDeaths = 0
        private set
    var attempt = 0
        private set

    fun next(): AttemptPlan {
        attempt++
        if (!cfg.enabled || fakeDeaths >= cfg.maxFakeDeaths || lengthNs <= 0) return AttemptPlan(attempt, null, null)
        if (rnd.nextFloat() >= cfg.chance) return AttemptPlan(attempt, null, null)
        val pct = if (cfg.randomRange) {
            val lo = minOf(cfg.minPercent, cfg.maxPercent)
            val hi = maxOf(cfg.minPercent, cfg.maxPercent)
            lo + rnd.nextFloat() * (hi - lo)
        } else cfg.fixedPercent
        val p = pct.coerceIn(0.5f, 99.5f)
        return AttemptPlan(attempt, (lengthNs * (p / 100.0)).toLong(), p)
    }

    /** the tap really killed the player */
    fun confirmDeath() { fakeDeaths++ }
}
