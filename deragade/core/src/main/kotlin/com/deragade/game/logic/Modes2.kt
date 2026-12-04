package com.deragade.game.logic

import com.deragade.game.logic.Game.Debris
import kotlin.math.hypot

/** you're holding a lit bomb. tag a decoy to hand it off, then get away from it. */
class HotPotatoMode : Mode("hot potato", "pass the bomb before it blows.", 0xFFFF9F1C.toInt()) {
    private val fuseBeats = 8.0
    private val blastR = 0.14

    override fun start(g: Game) {
        g.decoys.clear()
        repeat(3) { g.decoys += randomDecoy(g) }
        g.bombHolder = -1
        g.bombFuse = g.modeStart + Game.CARD_BEATS + fuseBeats
    }

    private fun randomDecoy(g: Game): Decoy {
        val a = g.rng.nextDouble() * Math.PI * 2
        return Decoy(0.15 + g.rng.nextDouble() * 0.7, g.aspect * (0.15 + g.rng.nextDouble() * 0.5),
            kotlin.math.cos(a) * 0.12, kotlin.math.sin(a) * 0.12)
    }

    override fun update(g: Game, dt: Double) {
        val p = g.player
        val b = g.beat
        for ((i, d) in g.decoys.withIndex()) {
            if (i == g.bombHolder) continue
            d.x += d.vx * dt; d.y += d.vy * dt
            if (d.x < 0.06 || d.x > 0.94) d.vx = -d.vx
            if (d.y < 0.06 || d.y > g.aspect * 0.8) d.vy = -d.vy
            d.x = d.x.coerceIn(0.06, 0.94); d.y = d.y.coerceIn(0.06, g.aspect * 0.8)
        }
        if (g.modeBeat < Game.CARD_BEATS) return
        if (g.bombHolder == -1) {
            for ((i, d) in g.decoys.withIndex()) {
                if (hypot(d.x - p.x, d.y - p.y) < p.r + 0.04) {
                    g.bombHolder = i
                    g.bombFuse = b + 2.0
                    g.hazards += Blast(d.x, d.y, blastR, b + 2.0, b + 2.35, 2.0)
                    g.stats.bombPasses++
                    g.score += 150
                    g.fx(Fx.BOMB)
                    return
                }
            }
            if (b >= g.bombFuse) {
                g.bursts += Burst(p.x, p.y, color, 40, 1.2)
                g.shake += 12.0
                if (!p.safe) g.lastHitBy = "bomb"
                g.damage(Kind.NORMAL)
                g.bombFuse = b + fuseBeats
            }
        } else if (g.bombHolder >= 0 && b >= g.bombFuse + 0.35) {
            val d = g.decoys[g.bombHolder]
            g.bursts += Burst(d.x, d.y, color, 40, 1.2)
            g.shake += 8.0
            g.decoys[g.bombHolder] = randomDecoy(g)
            g.bombHolder = -1
            g.bombFuse = b + fuseBeats - 1
        }
    }

    override fun onBeat(g: Game, mb: Int) {
        if (mb % 2 == 0) g.debris(Debris.DROP, Debris.SIDE, Debris.ORB)
    }

    override fun end(g: Game) {
        g.decoys.clear()
        g.bombHolder = -2
    }
}

/** lights out. you only see what's coming when the beat hits. */
class BlackoutMode : Mode("blackout", "trust the beat.", 0xFF8A7CFF.toInt()) {
    override fun start(g: Game) { g.dark = true }

    override fun onBeat(g: Game, mb: Int) {
        // hazards that matter (beams, bands) stay lit even in the dark. the debris is what you feel out
        if (mb % 2 == 0) g.debris(Debris.DROP, Debris.SIDE, Debris.RISE)
        if (t(mb) % every(4) == 2) {
            if (g.rng.nextBoolean()) g.beam(g.rng.nextInt(LANES), 2.0, 0.5)
            else g.band(g.rng.nextDouble() * (g.aspect - 0.16), 0.16, 2.0, 0.5)
        }
    }

    override fun end(g: Game) { g.dark = false }
}

/** left is right. and every 2 bars up becomes down too. */
class MirrorMode : Mode("mirror", "left is right. up is... sometimes down.", 0xFF4AF2C8.toInt()) {
    override fun start(g: Game) { g.mirrorDrag = true; g.flipY = false }

    override fun onBeat(g: Game, mb: Int) {
        if (t(mb) % 8 == 0 && t(mb) > 0) { g.flipY = !g.flipY; g.shake += 5.0; g.fx(Fx.MODE) }
        if (t(mb) % every(4) == 0) g.beam(g.playerLane, 2.0, 0.4)
        if (mb % 2 == 1) g.debris(Debris.DROP, Debris.SIDE, Debris.RING)
    }

    override fun end(g: Game) { g.mirrorDrag = false; g.flipY = false }
}

/** laser sights lock on where you stand and fire two beats later. */
class SniperMode : Mode("sniper", "don't stand still.", 0xFFFF4AD8.toInt()) {
    override fun onBeat(g: Game, mb: Int) {
        val cadence = every(if (tier(g) >= 1) 2 else 3)
        if (t(mb) % cadence == 0) {
            val p = g.player
            // sights come from any edge, always 2 beats of warning
            val (ax, ay) = when (g.rng.nextInt(4)) {
                0 -> g.rng.nextDouble() to 0.0
                1 -> g.rng.nextDouble() to g.aspect
                2 -> 0.0 to g.rng.nextDouble() * g.aspect
                else -> 1.0 to g.rng.nextDouble() * g.aspect
            }
            val dx = p.x - ax
            val dy = p.y - ay
            val d = hypot(dx, dy).coerceAtLeast(0.001)
            g.hazards += Laser(ax, ay, dx / d, dy / d, g.curBeat + 2.0, g.curBeat + 2.25, 2.0)
        }
        if (mb % 4 == 1) g.debris(Debris.DROP, Debris.ORB)
    }
}

/** guided first run. never kills you, moves on when you've done each thing. */
class TutorialMode : Mode("tutorial", "", 0xFF22E5FF.toInt()) {
    var step = 0
        private set
    private var baseline = 0
    private var stepBeat = 0.0
    private var beams = 0

    private val hints = listOf(
        "drag anywhere to move",
        "dash: tap with a second finger or double-tap (space / click on pc, a button on vita). short burst, then a quick cooldown",
        "while dashing you're invincible. dash straight through the red beam",
        "red hurts when you're not dashing. step out of the beams before they fire",
        "grab the power-up",
        "that's it. modes swap every 16 bars and it keeps speeding up",
    )

    override fun start(g: Game) = setStep(g, 0)

    private fun setStep(g: Game, s: Int) {
        step = s
        stepBeat = g.beat
        g.hint = hints[s]
        baseline = when (s) {
            1 -> g.stats.dashes
            2 -> g.stats.phased
            else -> 0
        }
        beams = 0
        if (s == 4) g.spawnPickup(Power.SHIELD, 0.5, g.aspect * 0.4, 1e6)
        if (s > 0) g.fx(Fx.PICKUP)
    }

    override fun update(g: Game, dt: Double) {
        when (step) {
            0 -> if (g.stats.dragDist > 0.8) setStep(g, 1)
            1 -> if (g.stats.dashes - baseline >= 4) setStep(g, 2)
            2 -> if (g.stats.phased - baseline >= 1) setStep(g, 3)
            3 -> if (beams >= 6 && g.hazards.isEmpty()) setStep(g, 4)
            4 -> if (g.pickups.isEmpty()) setStep(g, 5)
            5 -> if (g.beat - stepBeat > 8) g.win()
        }
    }

    override fun onBeat(g: Game, mb: Int) {
        // step 2: a beam right on you every 4 beats until you dash through one
        if (step == 2 && mb % 4 == 0) g.beam(g.playerLane, 2.0, 1.0)
        if (step == 3 && mb % 2 == 0 && beams < 6) {
            g.beam(g.playerLane, 2.0, 0.5)
            beams++
        }
    }
}
