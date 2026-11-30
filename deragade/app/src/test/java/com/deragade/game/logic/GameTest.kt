package com.deragade.game.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeClock : BeatClock {
    override var beat = 0.0
    override var bpm = 120.0
    override fun setTempo(bpm: Double, atBeat: Double, slow: Boolean) { this.bpm = bpm }
}

class GameTest {
    private lateinit var clock: FakeClock
    private lateinit var g: Game

    @Before fun setUp() {
        clock = FakeClock()
        g = Game(clock, seed = 42)
        g.aspect = 1.5
    }

    /** start a run and step past the count-in into the first mode's card */
    private fun startRun() {
        g.start()
        clock.beat = g.startBeat
        g.update(0.016)
        assertEquals(State.PLAY, g.state)
    }

    private fun advance(beats: Double, steps: Int = 60) {
        val target = clock.beat + beats
        val dt = beats * 60.0 / clock.bpm / steps
        repeat(steps) {
            clock.beat += beats / steps
            g.update(dt)
        }
        clock.beat = target
    }

    @Test fun dashOnTheBeatIsPerfect() {
        startRun()
        clock.beat = g.startBeat + 1.01
        g.dash(0)
        assertEquals(1, g.combo)
        clock.beat = g.startBeat + 1.5
        g.dash(1)
        assertEquals(0, g.combo)
    }

    @Test fun twoSlashesKillEvenAtFullHealth() {
        startRun()
        g.mode?.end(g)
        g.mode = SlasherMode()
        assertEquals(Game.MAX_HEALTH, g.health)
        g.damage(Kind.SLASH)
        assertEquals(State.PLAY, g.state)
        assertEquals(Game.MAX_HEALTH, g.health)
        g.player.invuln = 0.0
        g.damage(Kind.SLASH)
        assertEquals(State.DEAD, g.state)
    }

    @Test fun shieldOnlySavesTheFirstSlash() {
        startRun()
        g.shield = true
        g.damage(Kind.SLASH)
        assertEquals(0, g.slashHits)
        g.player.invuln = 0.0
        g.damage(Kind.SLASH)
        assertEquals(1, g.slashHits)
    }

    @Test fun swarmDiesInActiveBeam() {
        startRun()
        val crown = CrownMode()
        g.mode = crown
        crown.start(g)
        g.swarm.clear()
        g.swarm += SwarmBit(laneX(2), 0.5)
        g.player.x = laneX(0); g.player.y = 1.4
        g.hazards += Beam(2, clock.beat - 0.1, clock.beat + 0.5)
        val before = g.score
        crown.update(g, 0.016)
        assertTrue(g.swarm.isEmpty())
        assertTrue(g.score > before)
    }

    @Test fun infectionAlwaysLeavesACleanLane() {
        startRun()
        val inf = InfectionMode()
        inf.start(g)
        g.infected[0] = 2
        repeat(20) { i -> inf.spread(g, i.toDouble()); for (l in 0 until LANES) if (g.infected[l] == 1) g.infected[l] = 2 }
        assertEquals(1, g.infected.count { it == 0 })
    }

    @Test fun iceFreezesAndMashingBreaksOut() {
        startRun()
        g.damage(Kind.ICE)
        assertTrue(g.player.frozen)
        val x = g.player.x
        g.drag(0.2, 0.0)
        assertEquals(x, g.player.x, 1e-9)
        repeat(Game.FREEZE_TAPS) { g.dash(0) }
        assertFalse(g.player.frozen)
    }

    @Test fun hazardsDamageAndIframesProtect() {
        startRun()
        g.player.x = laneX(1)
        g.hazards += Beam(1, clock.beat - 0.1, clock.beat + 1.0)
        g.player.iframes = 0.5
        g.update(0.001)
        assertEquals(Game.MAX_HEALTH, g.health)
        g.player.iframes = 0.0
        g.update(0.001)
        assertEquals(Game.MAX_HEALTH - 1, g.health)
    }

    @Test fun modesRotateAndTempoRamps() {
        startRun()
        val first = g.mode
        val startBpm = clock.bpm
        g.player.invuln = 1e9 // can't die, just watch the rotation
        advance(Game.MODE_BEATS.toDouble() + 1, 2000)
        assertTrue(g.mode !== first)
        assertEquals(1, g.modeIndex)
        assertTrue(clock.bpm > startBpm)
    }

    @Test fun fullRunNeverCrashesAcrossAllModes() {
        startRun()
        g.player.invuln = 1e9
        // 6 modes covers every basic mode plus a chaos round
        advance(Game.MODE_BEATS * 6.0 + 2, 20000)
        assertEquals(State.PLAY, g.state)
        assertEquals(6, g.modeIndex)
    }
}
