package com.deragade.game.logic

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
        if (mb % 2 == 0) g.dropBlock(beatsToCross = 2.4, size = 0.09)
        if (mb % 8 == 4) g.dropBar(g.rng.nextInt(LANES), 2.6)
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
        g.dropBlock(beatsToCross = 2.0, size = 0.1)
        if (mb % 4 == 2) g.beam(g.rng.nextInt(LANES), 2.0, 0.5)
        if (mb % 8 == 7) g.dropBar(g.rng.nextInt(LANES), 2.6)
    }

    override fun end(g: Game) { g.dark = false }
}

/** left is right now. and every 2 bars the pads swap sides. */
class MirrorMode : Mode("mirror", "left is right. sometimes.", 0xFF4AF2C8.toInt()) {
    override fun start(g: Game) { g.mirrorDrag = true; g.padsFlipped = false }

    override fun onBeat(g: Game, mb: Int) {
        if (mb % 8 == 0) { g.padsFlipped = !g.padsFlipped; g.shake += 5.0; g.fx(Fx.MODE) }
        if (mb % 2 == 0) g.beam(g.playerLane, 2.0, 0.4)
        else g.dropBlock(beatsToCross = 2.2)
    }

    override fun end(g: Game) { g.mirrorDrag = false; g.padsFlipped = false }
}

/** laser sights lock on where you stand and fire two beats later. */
class SniperMode : Mode("sniper", "don't stand still.", 0xFFFF4AD8.toInt()) {
    override fun onBeat(g: Game, mb: Int) {
        val every = if (tier(g) >= 1) 1 else 2
        if (mb % every == 0) {
            val p = g.player
            val (ax, ay) = when (g.rng.nextInt(3)) {
                0 -> g.rng.nextDouble() to 0.0
                1 -> 0.0 to g.rng.nextDouble() * g.aspect * 0.6
                else -> 1.0 to g.rng.nextDouble() * g.aspect * 0.6
            }
            val dx = p.x - ax
            val dy = p.y - ay
            val d = hypot(dx, dy).coerceAtLeast(0.001)
            g.hazards += Laser(ax, ay, dx / d, dy / d, g.curBeat + 2.0, g.curBeat + 2.25, 2.0)
        }
        if (mb % 4 == 1) g.dropBlock(beatsToCross = 2.4, size = 0.09)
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
        "drag anywhere up here to move",
        "tap the pads at the bottom to dash",
        "now dash ON the beat. watch the pads pulse",
        "red beams hurt. dash out before they fire",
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
            2 -> g.stats.perfects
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
            2 -> if (g.stats.perfects - baseline >= 4) setStep(g, 3)
            3 -> if (beams >= 6 && g.hazards.isEmpty()) setStep(g, 4)
            4 -> if (g.pickups.isEmpty()) setStep(g, 5)
            5 -> if (g.beat - stepBeat > 8) g.win()
        }
    }

    override fun onBeat(g: Game, mb: Int) {
        if (step == 3 && mb % 2 == 0 && beams < 6) {
            g.beam(g.playerLane, 2.0, 0.5)
            beams++
        }
    }
}
