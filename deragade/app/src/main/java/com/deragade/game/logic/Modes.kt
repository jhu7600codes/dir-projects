package com.deragade.game.logic

import com.deragade.game.logic.Game.Debris
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** an obstacle phase. [onBeat] gets beats counted from the mode's start, card beats excluded. */
abstract class Mode(val name: String, val tagline: String, val color: Int) {
    /** set when running inside chaos: core attacks fire half as often */
    var inChaos = false
    open fun start(g: Game) {}
    open fun onBeat(g: Game, mb: Int) {}
    open fun update(g: Game, dt: Double) {}
    open fun end(g: Game) {}
    open val names: List<String> get() = listOf(name)
    open val musicStyle: String get() = name
    /** later rounds hit harder */
    protected fun tier(g: Game) = g.modeIndex / 5 + g.tierBoost
    /** core attack cadence, doubled inside chaos */
    protected fun every(n: Int) = if (inChaos) n * 2 else n
    /** beats since the card ended */
    protected fun t(mb: Int) = mb - Game.CARD_BEATS
}

object Modes {
    fun basic(): List<Mode> = listOf(
        SlasherMode(), CrownMode(), InfectionMode(), FreezeMode(), JuggernautMode(),
        HotPotatoMode(), BlackoutMode(), MirrorMode(), SniperMode(),
    )
}

/** stalks your lane, winds up, slashes. two slashes close together kill you no matter your health. */
class SlasherMode : Mode("slasher", "two slashes. you're done.", 0xFFFF2E4A.toInt()) {
    override fun start(g: Game) { g.slasher = Slasher(0.5, 0.1) }

    override fun onBeat(g: Game, mb: Int) {
        val s = g.slasher ?: return
        val hard = tier(g) >= 1
        val warn = if (hard) 1.5 else 2.0
        if (t(mb) % every(if (hard) 2 else 4) == 0) {
            // locks onto your lane and winds up. stepping one lane over is enough
            s.targetLane = g.playerLane
            g.beam(s.targetLane, warn, 0.25, Kind.SLASH)
        }
        // debris never lands in the lane being wound up on, so there's always an exit
        if (mb % 2 == 1 && g.roll()) {
            val free = (0 until LANES).filter { it != s.targetLane && it != g.playerLane }
            if (g.rng.nextBoolean() && free.isNotEmpty()) g.dropBlock(free[g.rng.nextInt(free.size)], 2.4, 0.1)
            else g.slide(g.rng.nextBoolean(), beatsToCross = 2.6)
        }
    }

    override fun update(g: Game, dt: Double) {
        val s = g.slasher ?: return
        if (s.targetLane >= 0) s.x += (laneX(s.targetLane) - s.x) * min(1.0, dt * 12)
    }

    override fun end(g: Game) { g.slasher = null }
}

/** you wear the crown, a swarm hunts you. bait it under the red beams and bands. */
class CrownMode : Mode("crown", "lead them into the red!", 0xFFFFC23A.toInt()) {
    private val maxBits = 4

    override fun start(g: Game) {
        g.crown = true
        g.swarm.clear()
        repeat(4) { spawnBit(g) }
    }

    private fun spawnBit(g: Game) {
        // they come in from any edge, not just the top
        g.swarm += when (g.rng.nextInt(4)) {
            0 -> SwarmBit(g.rng.nextDouble(), -0.05)
            1 -> SwarmBit(g.rng.nextDouble(), g.aspect + 0.05)
            2 -> SwarmBit(-0.05, g.rng.nextDouble() * g.aspect)
            else -> SwarmBit(1.05, g.rng.nextDouble() * g.aspect)
        }
    }

    override fun onBeat(g: Game, mb: Int) {
        if (t(mb) % every(2) == 0) {
            // usually right where you are, so you drag them in and step out
            if (g.rng.nextBoolean()) {
                val lane = if (g.rng.nextDouble() < 0.6) g.playerLane else g.rng.nextInt(LANES)
                g.beam(lane, 2.0, 0.75)
            } else {
                g.band((g.player.y - 0.08).coerceIn(0.0, g.aspect - 0.16), 0.16, 2.0, 0.75)
            }
        }
        if (mb % 2 == 1 && g.swarm.size < maxBits + tier(g) * 2) spawnBit(g)
        if (mb % 8 == 6) g.debris(Debris.RING, Debris.DROP)
    }

    override fun update(g: Game, dt: Double) {
        val p = g.player
        val maxV = (0.3 + 0.03 * (g.modeIndex + g.tierBoost * 3)) * (if (g.slow) Game.SLOW_FACTOR else 1.0)
        val b = g.beat
        val beams = g.hazards.filterIsInstance<Beam>().filter { it.active(b) }
        val bands = g.hazards.filterIsInstance<Band>().filter { it.active(b) }
        val it = g.swarm.iterator()
        while (it.hasNext()) {
            val s = it.next()
            val dx = p.x - s.x
            val dy = p.y - s.y
            val d = max(0.001, hypot(dx, dy))
            s.vx += (dx / d * maxV - s.vx) * min(1.0, dt * 1.5)
            s.vy += (dy / d * maxV - s.vy) * min(1.0, dt * 1.5)
            s.x += s.vx * dt
            s.y += s.vy * dt
            if (beams.any { bm -> bm.covers(s.x, 0.02) } || bands.any { bd -> bd.covers(s.y, 0.02) }) {
                it.remove()
                g.score += 100
                g.stats.kills++
                g.bursts += Burst(s.x, s.y, color, 16, 0.7)
                g.fxKill()
                continue
            }
            if (d < p.r + 0.02 && !p.safe) {
                it.remove()
                g.lastHitBy = "swarm"
                g.damage(Kind.NORMAL)
            }
        }
        // keep them from stacking into one blob
        for (i in g.swarm.indices) for (j in i + 1 until g.swarm.size) {
            val a = g.swarm[i]; val c = g.swarm[j]
            val dx = c.x - a.x; val dy = c.y - a.y
            val d = hypot(dx, dy)
            if (d in 0.0001..0.05) {
                val push = (0.05 - d) / d * 0.5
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
        val spreadEvery = every(if (tier(g) >= 1) 4 else 6)
        if (t(mb) > 0 && t(mb) % spreadEvery == 0) spread(g, b)

        if (mb % 6 == 0) {
            val rotten = (0 until LANES).filter { g.infected[it] == 2 }
            if (rotten.isNotEmpty()) {
                val l = rotten[g.rng.nextInt(rotten.size)]
                g.pickups += Pickup(Power.CURE, laneX(l), g.aspect * (0.3 + g.rng.nextDouble() * 0.5), b, 6.0)
            }
        }
        if (mb % 2 == 1 && g.roll()) {
            val clean = (0 until LANES).filter { g.infected[it] == 0 }
            if (g.rng.nextBoolean() && clean.isNotEmpty()) g.dropBlock(clean[g.rng.nextInt(clean.size)], 2.4, 0.09)
            else g.slide(g.rng.nextBoolean(), beatsToCross = 2.6, size = 0.08)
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
            // a full beat and a half of standing in it before it bites
            if (drainT > 90.0 / g.bpm) { drainT = 0.0; g.lastHitBy = "infection"; g.damage(Kind.NORMAL) }
        } else drainT = 0.0
    }

    override fun end(g: Game) {
        g.infected.fill(0)
        g.pickups.removeAll { it.type == Power.CURE }
    }
}

/** ice shots from every edge on the beat. get tagged and you're stuck until you mash out. */
class FreezeMode : Mode("freeze", "tagged? mash to break out.", 0xFF9FE8FF.toInt()) {
    override fun onBeat(g: Game, mb: Int) {
        val p = g.player
        val volley = t(mb) % every(8) == 0
        val single = t(mb) % every(2) == 1 && g.roll(1.2)
        if (volley || single) {
            val n = if (volley) 2 + tier(g) else 1
            val (x0, y0) = edgePoint(g)
            val beats = 1.8
            for (i in 0 until n) {
                val off = (i - (n - 1) / 2.0) * 0.2
                val tx = p.x + off
                val ty = p.y + off * 0.3
                g.hazards += Shot(x0, y0, (tx - x0) / beats, (ty - y0) / beats, g.curBeat, 0.022, Kind.ICE)
            }
        }
        if (mb % 2 == 0) g.debris(Debris.DROP, Debris.SIDE, Debris.RISE)
    }

    private fun edgePoint(g: Game): Pair<Double, Double> = when (g.rng.nextInt(4)) {
        0 -> g.rng.nextDouble() to -0.03
        1 -> g.rng.nextDouble() to g.aspect + 0.03
        2 -> -0.03 to g.rng.nextDouble() * g.aspect
        else -> 1.03 to g.rng.nextDouble() * g.aspect
    }
}

/** something huge charges every two bars, from the top or from the side. */
class JuggernautMode : Mode("juggernaut", "it's coming. move.", 0xFFFF7A2E.toInt()) {

    override fun onBeat(g: Game, mb: Int) {
        val cycle = every(if (tier(g) >= 1) 6 else 8)
        val phase = t(mb) % cycle
        if (phase == 0) {
            // the charge is created now but starts off-screen 2 beats away, so anything
            // reading the field (the warning stripe, a careful player) sees it coming
            val at = g.curBeat + 2
            if (g.rng.nextBoolean()) {
                val lane = g.rng.nextInt(LANES - 1)
                val h = 0.42
                g.hazards += Box(lane * LANE_W, -h, 2 * LANE_W, h, 0.0, (g.aspect + h) / 1.6, at, Kind.RAM)
                g.jugWarnLane = lane
            } else {
                val band = (g.player.y - 0.15 + (g.rng.nextDouble() - 0.5) * 0.2).coerceIn(0.0, g.aspect - 0.3)
                val left = g.rng.nextBoolean()
                val w = 0.45
                g.hazards += Box(if (left) -w else 1.0, band, w, 0.3, if (left) (1 + w) / 1.6 else -(1 + w) / 1.6, 0.0, at, Kind.RAM)
                g.jugWarnBand = band
            }
            g.jugWarnUntil = at
            g.shake += 4.0
        }
        if (phase == 2) {
            g.shake += 16.0
            g.jugWarnLane = -1; g.jugWarnBand = -1.0
        }
        // lighter debris in the beats right before a charge so the dodge is the focus
        if (mb % 2 == 1 && phase !in 0..2) g.debris(Debris.DROP, Debris.SIDE, Debris.BAR)
    }

    override fun end(g: Game) { g.jugWarnLane = -1; g.jugWarnBand = -1.0 }
}

/** two modes stacked, each at reduced intensity. */
class ChaosMode(private val a: Mode, private val b: Mode) :
    Mode("chaos", "${a.name} + ${b.name}", 0xFFE040FF.toInt()) {
    override fun start(g: Game) {
        a.inChaos = true; b.inChaos = true
        g.chaosFactor = 0.6
        a.start(g); b.start(g)
    }
    override fun onBeat(g: Game, mb: Int) { a.onBeat(g, mb); b.onBeat(g, mb) }
    override fun update(g: Game, dt: Double) { a.update(g, dt); b.update(g, dt) }
    override fun end(g: Game) { a.end(g); b.end(g); g.chaosFactor = 1.0 }
    override val names get() = listOf(name) + a.names + b.names
    override val musicStyle get() = "chaos"
}
