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
        g.startEndless()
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
        // 10 modes covers all 9 basic modes plus chaos rounds
        advance(Game.MODE_BEATS * 10.0 + 2, 40000)
        assertEquals(State.PLAY, g.state)
        assertEquals(10, g.modeIndex)
    }

    @Test fun everyLevelCanBeFinished() {
        g.cheats.invincible = true
        for (l in Levels.all) {
            g.startLevel(l)
            clock.beat = g.startBeat
            g.update(0.016)
            val beats = l.segments.sumOf { it.bars * 4 } + 2.0
            advance(beats, (beats * 30).toInt())
            assertEquals("level ${l.name}", State.WON, g.state)
            assertEquals(l.segments.size, g.stats.modesCleared)
        }
    }

    @Test fun tutorialWalksThroughAndNeverKills() {
        g.startTutorial()
        clock.beat = g.startBeat
        g.update(0.016)
        val tut = g.mode as TutorialMode
        repeat(6) { g.drag(0.1, 0.0); g.drag(-0.1, 0.0) }
        g.update(0.001)
        assertEquals(1, tut.step)
        repeat(4) { clock.beat += 0.5; g.dash(it % 4) }
        g.update(0.001)
        assertEquals(2, tut.step)
        repeat(4) { clock.beat = kotlin.math.floor(clock.beat) + 1.0; g.update(0.001); g.dash(it % 4) }
        g.update(0.001)
        assertEquals(3, tut.step)
        // stand still and eat the beams: health bottoms out at 1, never dies
        advance(30.0, 3000)
        assertEquals(State.PLAY, g.state)
        assertTrue(g.health >= 1)
        assertEquals(4, tut.step)
        val pk = g.pickups.first()
        g.player.x = pk.x; g.player.y = pk.y
        g.update(0.001)
        g.update(0.001)
        assertEquals(5, tut.step)
        advance(10.0, 500)
        assertEquals(State.WON, g.state)
    }

    @Test fun hotPotatoBlowsUpOnYouIfYouHoldIt() {
        startRun()
        val hp = HotPotatoMode()
        g.mode = hp
        hp.start(g)
        g.decoys.clear()
        assertEquals(-1, g.bombHolder)
        clock.beat = g.bombFuse + 0.01
        hp.update(g, 0.016)
        assertEquals(Game.MAX_HEALTH - 1, g.health)
    }

    @Test fun passingTheBombArmsABlastOnTheDecoy() {
        startRun()
        val hp = HotPotatoMode()
        g.mode = hp
        hp.start(g)
        clock.beat = g.modeStart + Game.CARD_BEATS + 1
        val d = g.decoys[0]
        g.player.x = d.x; g.player.y = d.y
        hp.update(g, 0.0)
        assertEquals(0, g.bombHolder)
        assertEquals(1, g.stats.bombPasses)
        assertTrue(g.hazards.any { it is Blast })
    }

    @Test fun mirrorFlipsPads() {
        startRun()
        g.padsFlipped = true
        g.dashPad(0)
        assertEquals(laneX(LANES - 1), g.player.dashTo, 1e-9)
    }

    @Test fun laserHitsOnlyAlongItsLine() {
        val l = Laser(0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 1.0)
        assertTrue(l.hits(0.5, 0.01, 0.028, 0.5))
        assertFalse(l.hits(0.5, 0.2, 0.028, 0.5))
        assertFalse(l.hits(0.5, 0.01, 0.028, 2.0))
    }

    @Test fun cheatsTurnOffProgression() {
        val progress = Progress(MemStore())
        val session = Session(g, progress)
        g.cheats.invincible = true
        session.startEndless()
        clock.beat = g.startBeat
        session.update(0.016)
        g.score = 999_999
        g.stats.perfects = 50
        session.update(0.016)
        assertTrue(session.toasts.isEmpty())
        assertTrue(Achievements.all.none { progress.has(it) })
    }

    @Test fun beatingALevelUnlocksTheNextAndAchievements() {
        val progress = Progress(MemStore())
        val session = Session(g, progress)
        assertFalse(session.levelOpen(1))
        session.startLevel(0)
        clock.beat = g.startBeat
        session.update(0.016)
        g.player.invuln = 1e9
        val beats = Levels.all[0].segments.sumOf { it.bars * 4 } + 2.0
        val steps = (beats * 30).toInt()
        repeat(steps) { clock.beat += beats / steps; session.update(beats * 60 / clock.bpm / steps) }
        assertEquals(State.WON, g.state)
        assertEquals(1, progress.levelsCleared)
        assertTrue(session.levelOpen(1))
        assertTrue(progress.has(Achievements.all.first { it.id == "level1" }))
        assertTrue(progress.levelFlawless(0))
    }
}
