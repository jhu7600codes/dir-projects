package com.deragade.game.editor

import com.deragade.game.logic.BeatClock
import com.deragade.game.logic.Game
import com.deragade.game.logic.Hazard
import com.deragade.game.logic.Orb
import com.deragade.game.logic.State

object Fairness {
    /** true when no spot in the whole arena stays clear for the next 0.35s */
    fun noSafeSpot(g: Game, hazards: List<Hazard> = g.hazards): Boolean {
        val bps = g.bpm / 60.0
        val hz = hazards.filter { it !is Orb }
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

    private class StepClock : BeatClock {
        override var beat = 0.0
        override var bpm = 120.0
        private val pending = ArrayList<Pair<Double, Double>>()
        override fun setTempo(bpm: Double, atBeat: Double, slow: Boolean) { pending += atBeat to bpm; pending.sortBy { it.first } }
        fun advance(dt: Double) {
            beat += dt * bpm / 60
            while (pending.isNotEmpty() && beat >= pending[0].first) bpm = pending.removeAt(0).second
        }
    }

    /**
     * plays the level with nobody steering (invincible, parked) and returns the level beats
     * where there was nowhere safe to stand. merged so one bad stretch is one warning.
     */
    fun check(level: CustomLevel, aspect: Double = 1.9): List<Double> {
        val clock = StepClock()
        val g = Game(clock, seed = 1)
        g.aspect = aspect
        g.cheats.invincible = true
        g.startCustom(level, practice = true)
        val out = ArrayList<Double>()
        val dt = 1.0 / 30
        var checkT = 0.0
        var guard = 0
        var lastBad = -99.0
        while (g.state != State.WON && g.state != State.DEAD && guard++ < 200_000) {
            clock.advance(dt)
            g.update(dt)
            checkT -= dt
            if (checkT <= 0 && g.state == State.PLAY) {
                checkT = 0.1
                if (noSafeSpot(g)) {
                    val lb = g.modeBeat - Game.CARD_BEATS
                    if (lb - lastBad > 1.0) out += lb
                    lastBad = lb
                }
            }
        }
        return out
    }
}
