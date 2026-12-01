package com.deragade.game.logic

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** an obstacle phase. [onBeat] gets beats counted from the mode's start, card beats excluded. */
abstract class Mode(val name: String, val tagline: String, val color: Int) {
    open fun start(g: Game) {}
    open fun onBeat(g: Game, mb: Int) {}
    open fun update(g: Game, dt: Double) {}
    open fun end(g: Game) {}
    open val names: List<String> get() = listOf(name)
    /** later rounds hit harder */
    protected fun tier(g: Game) = g.modeIndex / 5
}

object Modes {
    fun basic(): List<Mode> = listOf(
        SlasherMode(), CrownMode(), InfectionMode(), FreezeMode(), JuggernautMode(),
        HotPotatoMode(), BlackoutMode(), MirrorMode(), SniperMode(),
    )
}

/** stalks your lane, slashes on the beat. two slashes kill you no matter your health. */
class SlasherMode : Mode("slasher", "two slashes. you're done.", 0xFFFF2E4A.toInt()) {
    override fun start(g: Game) { g.slasher = Slasher(0.5, 0.1) }

    override fun onBeat(g: Game, mb: Int) {
        val s = g.slasher ?: return
        val hard = tier(g) >= 1
        val every = if (hard) 2 else 4
        val warn = if (hard) 1.5 else 2.0
        if ((mb - Game.CARD_BEATS) % every == 0) {
            // locks onto your lane and winds up for a couple of beats. one dash sideways slips it
            s.targetLane = g.playerLane
            g.beam(s.targetLane, warn, 0.25, Kind.SLASH)
        }
        // debris never lands in the lane being wound up on, so there's always an exit
        if (mb % 2 == 1) {
            val free = (0 until LANES).filter { it != s.targetLane && it != g.playerLane }
            if (free.isNotEmpty()) g.dropBlock(free[g.rng.nextInt(free.size)], 2.4)
        }
    }

    override fun update(g: Game, dt: Double) {
        val s = g.slasher ?: return
        if (s.targetLane >= 0) s.x += (laneX(s.targetLane) - s.x) * min(1.0, dt * 12)
    }

    override fun end(g: Game) { g.slasher = null }
}

/** you wear the crown, a swarm hunts you. bait it under the red beams. */
class CrownMode : Mode("crown", "lead them into the red!", 0xFFFFC23A.toInt()) {
    private val maxBits = 7

    override fun start(g: Game) {
        g.crown = true
        g.swarm.clear()
        repeat(5) { g.swarm += SwarmBit(g.rng.nextDouble(), -0.05 - it * 0.04) }
    }

    override fun onBeat(g: Game, mb: Int) {
        if (mb % 2 == 0) {
            // usually right where you are, so you have to drag them in and dash out
            val lane = if (g.rng.nextDouble() < 0.6) g.playerLane else g.rng.nextInt(LANES)
            g.beam(lane, 2.0, 0.75)
        }
        if (mb % 2 == 1 && g.swarm.size < maxBits + tier(g) * 2) {
            g.swarm += SwarmBit(g.rng.nextDouble(), -0.05)
        }
        if (mb % 4 == 3) g.dropBlock(beatsToCross = 2.5, size = 0.09)
    }

    override fun update(g: Game, dt: Double) {
        val p = g.player
        val maxV = (0.5 + 0.06 * g.modeIndex) * (if (g.slow) Game.SLOW_FACTOR else 1.0)
        val b = g.beat
        val beams = g.hazards.filterIsInstance<Beam>().filter { it.active(b) }
        val it = g.swarm.iterator()
        while (it.hasNext()) {
            val s = it.next()
            val dx = p.x - s.x
            val dy = p.y - s.y
            val d = max(0.001, hypot(dx, dy))
            s.vx += (dx / d * maxV - s.vx) * min(1.0, dt * 2.2)
            s.vy += (dy / d * maxV - s.vy) * min(1.0, dt * 2.2)
            s.x += s.vx * dt
            s.y += s.vy * dt
            if (beams.any { bm -> bm.covers(s.x, 0.02) }) {
                it.remove()
                g.score += 100
                g.stats.kills++
                g.bursts += Burst(s.x, s.y, color, 16, 0.7)
                g.fxKill()
                continue
            }
            if (d < p.r + 0.02 && !p.safe) {
                it.remove()
                g.damage(Kind.NORMAL)
            }
        }
        // keep them from stacking into one blob
        for (i in g.swarm.indices) for (j in i + 1 until g.swarm.size) {
            val a = g.swarm[i]; val c = g.swarm[j]
            val dx = c.x - a.x; val dy = c.y - a.y
            val d = hypot(dx, dy)
            if (d in 0.0001..0.045) {
                val push = (0.045 - d) / d * 0.5
                a.x -= dx * push; a.y -= dy * push
                c.x += dx * push; c.y += dy * push
            }
        }
    }

    override fun end(g: Game) { g.crown = false; g.swarm.clear() }
}

/** lanes rot one by one, standing in a rotten lane eats your health. */
class InfectionMode : Mode("infection", "don't stand in the green.", 0xFF7CFF5A.toInt()) {
    private val turnAt = DoubleArray(LANES)
    private var drainT = 0.0

    override fun start(g: Game) {
        g.infected.fill(0)
        drainT = 0.0
    }

    override fun onBeat(g: Game, mb: Int) {
        val b = g.curBeat
        // warned lanes turn after 2 beats
        for (l in 0 until LANES) if (g.infected[l] == 1 && b >= turnAt[l]) g.infected[l] = 2

        if (mb == Game.CARD_BEATS) {
            val l = (g.playerLane + 2) % LANES
            g.infected[l] = 1; turnAt[l] = b + 2
        }
        val spreadEvery = if (tier(g) >= 1) 3 else 4
        if (mb > Game.CARD_BEATS && mb % spreadEvery == 0) spread(g, b)

        if (mb % 6 == 0) {
            val rotten = (0 until LANES).filter { g.infected[it] == 2 }
            if (rotten.isNotEmpty()) {
                val l = rotten[g.rng.nextInt(rotten.size)]
                g.pickups += Pickup(Power.CURE, laneX(l), g.aspect * (0.3 + g.rng.nextDouble() * 0.5), b, 6.0)
            }
        }
        if (mb % 2 == 1) {
            val clean = (0 until LANES).filter { g.infected[it] == 0 }
            if (clean.isNotEmpty()) g.dropBlock(clean[g.rng.nextInt(clean.size)], 2.0, 0.1)
        }
    }

    /** infect a neighbour of a rotten lane, but always leave one clean lane. */
    fun spread(g: Game, b: Double) {
        val clean = (0 until LANES).count { g.infected[it] == 0 }
        if (clean <= 1) return
        val candidates = (0 until LANES).filter { l ->
            g.infected[l] == 0 && ((l > 0 && g.infected[l - 1] != 0) || (l < LANES - 1 && g.infected[l + 1] != 0))
        }.ifEmpty { (0 until LANES).filter { g.infected[it] == 0 } }
        val l = candidates[g.rng.nextInt(candidates.size)]
        g.infected[l] = 1
        turnAt[l] = b + 2
    }

    override fun update(g: Game, dt: Double) {
        if (g.infected[g.playerLane] == 2 && g.player.invuln <= 0) {
            drainT += dt
            if (drainT > 60.0 / g.bpm) { drainT = 0.0; g.damage(Kind.NORMAL) }
        } else drainT = 0.0
    }

    override fun end(g: Game) {
        g.infected.fill(0)
        g.pickups.removeAll { it.type == Power.CURE }
    }
}

/** ice shots on the beat. get tagged and you're stuck until you mash out. */
class FreezeMode : Mode("freeze", "tagged? mash to break out.", 0xFF9FE8FF.toInt()) {
    override fun onBeat(g: Game, mb: Int) {
        val p = g.player
        val spread = mb % 4 == 0
        val n = if (spread) 3 + tier(g) * 2 else 1
        val x0 = 0.1 + g.rng.nextDouble() * 0.8
        val y0 = -0.03
        val beats = 1.6
        for (i in 0 until n) {
            val off = (i - (n - 1) / 2.0) * 0.18
            val tx = p.x + off
            val ty = p.y
            g.hazards += Shot(x0, y0, (tx - x0) / beats, (ty - y0) / beats, g.curBeat, 0.022, Kind.ICE)
        }
        if (mb % 2 == 0) g.dropBlock(beatsToCross = 2.0)
        if (mb % 8 == 4) g.dropBar(g.rng.nextInt(LANES), 2.5)
    }
}

/** something huge, two lanes wide, charges every two bars. */
class JuggernautMode : Mode("juggernaut", "it's coming. move.", 0xFFFF7A2E.toInt()) {
    private var pendingLane = -1

    override fun onBeat(g: Game, mb: Int) {
        val cycle = if (tier(g) >= 1) 6 else 8
        val phase = mb % cycle
        if (phase == 0) {
            pendingLane = g.rng.nextInt(LANES - 1)
            g.jugWarnLane = pendingLane
            g.jugWarnUntil = g.curBeat + 2
            g.shake += 4.0
        }
        if (phase == 2 && pendingLane >= 0) {
            val h = 0.42
            g.hazards += Box(pendingLane * LANE_W, 2 * LANE_W, h, g.curBeat, (g.aspect + h) / 0.8, Kind.RAM)
            g.shake += 16.0
            g.jugWarnLane = -1
            pendingLane = -1
        }
        g.dropBlock(beatsToCross = 2.2, size = 0.07)
        if (mb % 4 == 3) g.dropBar(g.rng.nextInt(LANES), 2.4)
    }

    override fun end(g: Game) { g.jugWarnLane = -1 }
}

/** two modes stacked. */
class ChaosMode(private val a: Mode, private val b: Mode) :
    Mode("chaos", "${a.name} + ${b.name}", 0xFFE040FF.toInt()) {
    override fun start(g: Game) { a.start(g); b.start(g) }
    override fun onBeat(g: Game, mb: Int) { a.onBeat(g, mb); b.onBeat(g, mb) }
    override fun update(g: Game, dt: Double) { a.update(g, dt); b.update(g, dt) }
    override fun end(g: Game) { a.end(g); b.end(g) }
    override val names get() = listOf(name) + a.names + b.names
}
