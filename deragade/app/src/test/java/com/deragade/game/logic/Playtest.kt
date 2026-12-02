package com.deragade.game.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** clock that applies tempo changes at the beat they were asked for, like the synth does. */
class SimClock : BeatClock {
    override var beat = 0.0
    override var bpm = 118.0
    private val pending = ArrayList<Pair<Double, Double>>()
    override fun setTempo(bpm: Double, atBeat: Double, slow: Boolean) {
        pending += atBeat to bpm
        pending.sortBy { it.first }
    }
    fun advance(dt: Double) {
        beat += dt * bpm / 60.0
        while (pending.isNotEmpty() && beat >= pending[0].first) bpm = pending.removeAt(0).second
    }
}

/**
 * plays like a decent human who never dashes: capped finger speed, a reaction delay
 * (it can't see hazards younger than that), short lookahead, re-plans a few times a second.
 */
class Bot(private val g: Game, seed: Long, private val speed: Double = 1.3, private val reaction: Double = 0.2) {
    private val rng = Random(seed)
    private var tx = g.player.x
    private var ty = g.player.y
    private var replan = 0.0
    private var mashT = 0.0
    private val horizon = 0.8
    var debug = false
    // dense near "now" so it never steps into something that's already firing
    private val samples = doubleArrayOf(0.017, 0.04, 0.07, 0.1, 0.15, 0.2, 0.27, 0.35, 0.45, 0.55, 0.67, 0.8)

    fun frame(dt: Double) {
        val p = g.player
        if (p.frozen) {
            mashT -= dt
            if (mashT <= 0) { g.tap(); mashT = 0.11 }
            return
        }
        replan -= dt
        if (replan <= 0) { plan(); replan = 0.1 + rng.nextDouble() * 0.05 }
        val dx = tx - p.x
        val dy = ty - p.y
        val d = hypot(dx, dy)
        if (d < 1e-4) return
        val step = minOf(d, speed * dt)
        var mx = dx / d * step
        var my = dy / d * step
        if (g.mirrorDrag) mx = -mx
        if (g.flipY) my = -my
        g.drag(mx, my)
    }

    private fun plan() {
        val p = g.player
        val now = g.beat
        val bps = g.bpm / 60.0
        val seen = g.hazards.filter { !it.born.isNaN() && it.born <= now - reaction * bps }
        var best = Double.NEGATIVE_INFINITY
        for (k in 0..48) {
            val (ox, oy) = if (k == 0) 0.0 to 0.0 else {
                val ring = (k - 1) / 16
                val a = ((k - 1) % 16) * Math.PI / 8
                val r = doubleArrayOf(0.08, 0.18, 0.32)[ring]
                cos(a) * r to sin(a) * r
            }
            val cx = (p.x + ox).coerceIn(p.r, 1 - p.r)
            val cy = (p.y + oy).coerceIn(p.r, g.aspect - p.r)
            val v = score(cx, cy, seen, now, bps) + rng.nextDouble() * 0.01
            if (v > best) { best = v; tx = cx; ty = cy }
            if (debug && k == 0) println("  beat %.2f stay score %.2f seen %d of %d".format(now, v, seen.size, g.hazards.size))
        }
        if (debug) println("  -> target (%.2f,%.2f) from (%.2f,%.2f) best %.2f".format(tx, ty, p.x, p.y, best))
    }

    private fun score(cx: Double, cy: Double, seen: List<Hazard>, now: Double, bps: Double): Double {
        val p = g.player
        val dist = hypot(cx - p.x, cy - p.y)
        var hitAt = horizon + 0.2
        loop@ for (t in samples) {
            val f = minOf(1.0, speed * t / dist.coerceAtLeast(1e-6))
            val x = p.x + (cx - p.x) * f
            val y = p.y + (cy - p.y) * f
            val b = now + t * bps
            val pr = p.r * 1.3
            for (h in seen) {
                val hit = if (h is Orb) hypot(x - (h.x + h.vx * t), y - (h.y + h.vy * t)) < pr + h.r
                else h.hits(x, y, pr, b)
                if (hit) { hitAt = t; break@loop }
            }
            for (s in g.swarm) if (hypot(x - (s.x + s.vx * t), y - (s.y + s.vy * t)) < pr + 0.035) { hitAt = t; break@loop }
        }
        var v = hitAt * 10
        val lane = laneOf(cx)
        if (g.infected[lane] == 2) v -= 3.0 else if (g.infected[lane] == 1) v -= 1.0
        // stay off the walls and away from the middle of crowds
        v -= hypot(cx - 0.5, cy - g.aspect * 0.6) * 0.6
        v -= dist * 0.3
        // hot potato: get rid of the bomb before it blows
        if (g.bombHolder == -1 && g.bombFuse - now < 5 && g.decoys.isNotEmpty()) {
            val dd = g.decoys.minOf { hypot(it.x - cx, it.y - cy) }
            v -= dd * 6
        }
        // stay away from a decoy that's about to blow
        if (g.bombHolder >= 0) g.decoys.getOrNull(g.bombHolder)?.let { if (hypot(it.x - cx, it.y - cy) < 0.2) v -= 4 }
        for (k in g.pickups) {
            val w = if (k.type == Power.CURE) 2.0 else 0.6
            v -= hypot(k.x - cx, k.y - cy) * w * 0.3
        }
        return v
    }
}

class Result(val won: Boolean, val hits: Int, val impossibleFrames: Int, val diedAt: String, val hitBy: Map<String, Int>)

object Sim {
    /** run one level-like thing with the bot until it wins, dies, or [maxBeats] pass. */
    fun run(level: LevelDef, seed: Long, difficulty: Difficulty = Difficulty.NORMAL, tierBoost: Int = 0,
            maxBeats: Double = 10_000.0): Result {
        val clock = SimClock()
        val g = Game(clock, seed = seed)
        g.aspect = 1.9            // tall phone, full-height arena
        g.difficulty = difficulty
        g.tierBoost = tierBoost
        g.startLevel(level)
        val bot = Bot(g, seed * 13 + 1)
        val dt = 1.0 / 60
        var impossible = 0
        var checkT = 0.0
        val hitBy = HashMap<String, Int>()
        var lastHits = 0
        var lastSlash = 0
        val end = clock.beat + maxBeats
        while (g.state != State.DEAD && g.state != State.WON && clock.beat < end) {
            clock.advance(dt)
            bot.frame(dt)
            val modeName = g.mode?.name ?: "-"
            g.update(dt)
            if (g.stats.hitsTaken > lastHits || g.slashHits > lastSlash) {
                val key = "$modeName/${g.lastHitBy}"
                hitBy[key] = (hitBy[key] ?: 0) + 1
            }
            lastHits = g.stats.hitsTaken; lastSlash = g.slashHits
            checkT -= dt
            if (checkT <= 0 && g.state == State.PLAY) { checkT = 0.1; if (noSafeSpot(g)) impossible++ }
        }
        val where = "${g.mode?.name ?: "-"} beat ${"%.1f".format(g.modeBeat)}"
        return Result(g.state == State.WON, g.stats.hitsTaken, impossible, where, hitBy)
    }

    /** true when no spot in the whole arena stays clear for the next 0.35s: a design-level unfair moment. */
    fun noSafeSpot(g: Game): Boolean {
        val bps = g.bpm / 60.0
        val hz = g.hazards.filter { it !is Orb }
        if (hz.isEmpty()) return false
        for (i in 0..10) for (j in 0..15) {
            val x = 0.04 + i * 0.092
            val y = 0.04 + j * (g.aspect - 0.08) / 15
            var ok = true
            for (k in 0..4) {
                val b = g.beat + k * 0.35 / 4 * bps
                if (hz.any { it.hits(x, y, g.player.r, b) }) { ok = false; break }
            }
            if (ok) return false
        }
        return true
    }

    fun single(make: () -> Mode, bars: Int = 16, bpm: Double = 134.0, seed: Long) =
        LevelDef(99, "test", "", bpm, 0.0, seed, listOf(Segment(bars, make)))
}

class Playtest {
    private val modes: List<Pair<String, () -> Mode>> = listOf(
        "slasher" to ::SlasherMode, "crown" to ::CrownMode, "infection" to ::InfectionMode,
        "freeze" to ::FreezeMode, "juggernaut" to ::JuggernautMode, "hot potato" to ::HotPotatoMode,
        "blackout" to ::BlackoutMode, "mirror" to ::MirrorMode, "sniper" to ::SniperMode,
    )

    private fun rate(runs: List<Result>) = runs.count { it.won } * 100 / runs.size
    private fun hitSummary(runs: List<Result>): String {
        val m = HashMap<String, Int>()
        for (r in runs) for ((k, v) in r.hitBy) m[k] = (m[k] ?: 0) + v
        return m.entries.sortedByDescending { it.value }.take(4).joinToString(", ") { "${it.key} ${it.value}" }
    }

    @Test fun everyModeIsSurvivableWithoutDashing() {
        val report = StringBuilder("\nmode survival (normal, no dashes, 20 runs)\n")
        var impossible = 0
        val failures = ArrayList<String>()
        for ((name, make) in modes) for (tier in 0..1) {
            val runs = (1..20).map { Sim.run(Sim.single(make, seed = it * 7919L + tier), it.toLong(), tierBoost = tier) }
            val r = rate(runs)
            impossible += runs.sumOf { it.impossibleFrames }
            report.append("  %-11s tier %d  %3d%%  avg hits %.1f  impossible %d  hit by %s\n".format(
                name, tier, r, runs.map { it.hits }.average(), runs.sumOf { it.impossibleFrames }, hitSummary(runs)))
            val target = if (tier == 0) 90 else 60
            if (r < target) failures += "$name tier $tier: $r% < $target%"
        }
        println(report)
        assertEquals("impossible frames", 0, impossible)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun everyAllowedChaosPairIsSurvivable() {
        val report = StringBuilder("\nchaos survival (normal, no dashes, 8 runs)\n")
        val failures = ArrayList<String>()
        var impossible = 0
        for (i in modes.indices) for (j in i + 1 until modes.size) {
            val (an, a) = modes[i]; val (bn, b) = modes[j]
            if (!ChaosRules.allowed(a(), b())) continue
            val runs = (1..8).map { Sim.run(Sim.single({ ChaosMode(a(), b()) }, seed = it * 31L + i * 7 + j), it.toLong()) }
            val r = rate(runs)
            impossible += runs.sumOf { it.impossibleFrames }
            report.append("  %-22s %3d%%  hit by %s\n".format("$an+$bn", r, hitSummary(runs)))
            if (r < 50) failures += "$an+$bn: $r%"
        }
        println(report)
        assertEquals("impossible frames", 0, impossible)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun levelsAreBeatable() {
        val report = StringBuilder("\nlevel clear rate (normal, no dashes, 8 runs)\n")
        val failures = ArrayList<String>()
        var impossible = 0
        for (l in Levels.all) {
            val runs = (1..8).map { Sim.run(l, it * 101L) }
            val r = rate(runs)
            impossible += runs.sumOf { it.impossibleFrames }
            report.append("  %2d %-12s %3d%%  avg hits %.1f  hit by %s\n".format(l.id + 1, l.name, r, runs.map { it.hits }.average(), hitSummary(runs)))
            val target = if (l.id < 4) 80 else 50
            if (r < target) failures += "${l.name}: $r% < $target%"
        }
        println(report)
        assertEquals("impossible frames", 0, impossible)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun chillIsEasierThanHard() {
        val l = Levels.all[5]
        val chill = (1..6).map { Sim.run(l, it * 3L, Difficulty.CHILL) }.count { it.won }
        val hard = (1..6).map { Sim.run(l, it * 3L, Difficulty.HARD, tierBoost = 1) }.count { it.won }
        println("\nlights out: chill $chill/6, hard $hard/6")
        assertTrue(chill >= hard)
    }
}
