package com.deragade.game.logic

import com.deragade.game.logic.Game.Debris
import kotlin.math.cos
import kotlin.math.sin

/** the big thing at the top of the screen during a boss level. */
class Boss(val name: String, val color: Int, val phases: Int) {
    var x = 0.5
    var y = 0.16
    var phase = 0
    var hurtT = 0.0          // flash when a phase breaks
    var life = 1.0           // 0..1, drains over the fight (it's a survival fight)
    var dead = false
}

/**
 * survive [phases] phases of [barsPerPhase] bars each. every phase break the boss cracks and
 * gets meaner. attacks reuse the normal modes plus boss-only patterns.
 */
abstract class BossMode(name: String, tagline: String, color: Int, val phases: Int = 3, val barsPerPhase: Int = 8) :
    Mode(name, tagline, color) {
    val beatsPerPhase get() = barsPerPhase * 4
    override val musicStyle get() = "boss"

    override fun start(g: Game) {
        g.boss = Boss(name, color, phases)
        g.fx(Fx.BOSS)
    }

    final override fun onBeat(g: Game, mb: Int) {
        val boss = g.boss ?: return
        val fight = mb - Game.CARD_BEATS
        val phase = (fight / beatsPerPhase).coerceIn(0, phases - 1)
        if (phase != boss.phase) {
            boss.phase = phase
            boss.hurtT = 0.8
            g.shake += 18.0
            g.bursts += Burst(boss.x, boss.y, color, 50, 1.3)
            g.hazards.clear()               // a breather between phases
            onPhase(g, phase)
            g.fx(Fx.BOSS)
            return
        }
        attack(g, mb, fight, phase)
    }

    open fun onPhase(g: Game, phase: Int) {}
    abstract fun attack(g: Game, mb: Int, fight: Int, phase: Int)

    override fun update(g: Game, dt: Double) {
        val boss = g.boss ?: return
        boss.hurtT = (boss.hurtT - dt).coerceAtLeast(0.0)
        val total = (phases * beatsPerPhase).toDouble()
        boss.life = (1.0 - (g.modeBeat - Game.CARD_BEATS) / total).coerceIn(0.0, 1.0)
        // drifts over you, slowly, at the top
        boss.x += (g.player.x - boss.x) * (dt * 0.6).coerceAtMost(1.0)
        boss.x = boss.x.coerceIn(0.18, 0.82)
        boss.y = 0.16 + sin(g.beat * Math.PI / 4) * 0.03
    }

    override fun end(g: Game) {
        g.boss?.let { it.dead = true; g.bursts += Burst(it.x, it.y, color, 120, 2.0) }
        g.boss = null
    }
}

/** level 4. a giant slasher. */
class ButcherBoss : BossMode("the butcher", "it sharpened everything.", 0xFFFF2E4A.toInt()) {
    private val slasher = SlasherMode()

    override fun start(g: Game) { super.start(g); g.slasher = Slasher(0.5, 0.1) }

    override fun attack(g: Game, mb: Int, fight: Int, phase: Int) {
        when (phase) {
            0 -> {
                if (fight % 4 == 0) slash(g, g.playerLane, 2.0)
                if (fight % 2 == 1) g.debris(Debris.SIDE)
            }
            1 -> {
                if (fight % 4 == 0) slash(g, g.playerLane, 2.0)
                if (fight % 8 == 2) g.boss?.let { g.spokes(it.x, it.y + 0.1, 2, 0.55, 2.0, 6.0) }
                if (fight % 2 == 1) g.debris(Debris.SIDE, Debris.DROP)
            }
            else -> {
                if (fight % 4 == 0) {
                    // two lanes at once: yours and one next to it. the other two are always clear
                    val l = g.playerLane
                    slash(g, l, 2.0)
                    slash(g, if (l == 0) 1 else if (l == LANES - 1) LANES - 2 else l + if (g.rng.nextBoolean()) 1 else -1, 2.0)
                }
                if (fight % 4 == 2) g.band((g.player.y - 0.08).coerceIn(0.0, g.aspect - 0.16), 0.16, 2.0, 0.4)
            }
        }
    }

    private fun slash(g: Game, lane: Int, warn: Double) {
        g.slasher?.targetLane = lane
        g.beam(lane, warn, 0.25, Kind.SLASH)
    }

    override fun update(g: Game, dt: Double) {
        super.update(g, dt)
        slasher.update(g, dt)
        g.slasher?.let { s -> g.boss?.let { s.y = it.y + 0.08 } }
    }

    override fun end(g: Game) { super.end(g); g.slasher = null }
}

/** level 8. lays swarm, you bait them into the red. */
class QueenBoss : BossMode("swarm queen", "her children want the crown.", 0xFFFFC23A.toInt()) {
    private val crown = CrownMode()

    override fun start(g: Game) {
        super.start(g)
        crown.start(g)
    }

    override fun attack(g: Game, mb: Int, fight: Int, phase: Int) {
        val boss = g.boss ?: return
        // she lays swarm from where she floats
        val cap = 5 + phase * 2
        if (fight % 2 == 1 && g.swarm.size < cap) g.swarm += SwarmBit(boss.x + (g.rng.nextDouble() - 0.5) * 0.2, boss.y)
        if (fight % 2 == 0) {
            if (g.rng.nextBoolean()) g.beam(if (g.rng.nextDouble() < 0.6) g.playerLane else g.rng.nextInt(LANES), 2.0, 0.75)
            else g.band((g.player.y - 0.08).coerceIn(0.0, g.aspect - 0.16), 0.16, 2.0, 0.75)
        }
        if (phase >= 1 && fight % 8 == 4) g.ring(boss.x, boss.y, 0.3)
        if (phase >= 2 && fight % 6 == 3) g.debris(Debris.ORB)
    }

    override fun update(g: Game, dt: Double) {
        super.update(g, dt)
        crown.update(g, dt)
    }

    override fun end(g: Game) { super.end(g); crown.end(g) }
}

/** level 12. everything. */
class FinalBoss : BossMode("deragade", "all of it. at once.", 0xFFE040FF.toInt(), phases = 3, barsPerPhase = 10) {
    private val jugg = JuggernautMode().also { it.inChaos = true }

    override fun attack(g: Game, mb: Int, fight: Int, phase: Int) {
        val boss = g.boss ?: return
        when (phase) {
            0 -> {
                if (fight % 3 == 0) laser(g, boss)
                if (fight % 8 == 4) g.ring(boss.x, boss.y, 0.3)
                if (fight % 2 == 1) g.debris(Debris.SIDE, Debris.RISE)
            }
            1 -> {
                jugg.onBeat(g, mb)
                if (fight % 4 == 2) g.band(g.rng.nextDouble() * (g.aspect - 0.16), 0.16, 2.0, 0.4)
            }
            else -> {
                if (fight % 8 == 0) g.spokes(0.5, g.aspect * 0.5, 3, 0.6, 2.0, 6.0)
                if (fight % 4 == 1) laser(g, boss)
                if (fight % 4 == 3) g.debris(Debris.SIDE, Debris.ORB)
            }
        }
    }

    private fun laser(g: Game, boss: Boss) {
        val p = g.player
        val a = kotlin.math.atan2(p.y - boss.y, p.x - boss.x)
        g.hazards += Laser(boss.x, boss.y, cos(a), sin(a), g.curBeat + 2.0, g.curBeat + 2.25, 2.0)
    }

    override fun end(g: Game) { super.end(g); jugg.end(g) }
}
