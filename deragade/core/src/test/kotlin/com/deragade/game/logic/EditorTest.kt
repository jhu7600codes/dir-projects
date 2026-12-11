package com.deragade.game.logic

import com.deragade.game.editor.CustomLevel
import com.deragade.game.editor.Ev
import com.deragade.game.editor.EvType
import com.deragade.game.editor.Fairness
import com.deragade.game.editor.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorTest {
    private fun level() = CustomLevel(name = "test \"quotes\"", creator = "jhu", bpm = 120.0, bars = 4).apply {
        events += Ev(EvType.BEAM, 4.0, x = 0.1)
        events += Ev(EvType.LASER, 6.0, x = 0.5, y = 0.5, angle = 30.0)
        events += Ev(EvType.SHIELD, 2.0, x = 0.3, y = 0.4)
    }

    private fun run(l: CustomLevel, clock: SimClock, g: Game, until: Double, each: (Game) -> Unit = {}) {
        while (g.state != State.WON && g.state != State.DEAD && clock.beat < until) {
            clock.advance(1.0 / 60); g.update(1.0 / 60); each(g)
        }
    }

    @Test fun jsonRoundTrip() {
        val l = level()
        val back = CustomLevel.fromJson(l.toJson())
        assertNotNull(back)
        assertEquals(l.toJson(), back!!.toJson())
        assertEquals("test \"quotes\"", back.name)
        assertEquals(3, back.events.size)
        assertEquals(30.0, back.events[1].angle, 1e-9)
    }

    @Test fun jsonHandlesNesting() {
        val v = Json.parse("""{"a":[1,2.5,{"b":null}],"c":"x\ny","d":true}""") as Map<*, *>
        assertEquals("x\ny", v["c"])
        assertEquals(2.5, ((v["a"] as List<*>)[1] as Double), 1e-9)
    }

    @Test fun badJsonIsRejected() {
        assertEquals(null, CustomLevel.fromJson("{not json"))
    }

    @Test fun eventsHitOnTheirBeat() {
        val clock = SimClock()
        val g = Game(clock, seed = 1)
        g.cheats.invincible = true
        val l = level()
        g.startCustom(l)
        clock.beat = g.startBeat
        g.update(0.01)
        val zero = g.modeStart + Game.CARD_BEATS
        var beamSeenActive = -1.0
        var pickupSeen = -1.0
        run(l, clock, g, zero + 20) { gg ->
            val b = gg.hazards.filterIsInstance<Beam>().firstOrNull()
            if (b != null && beamSeenActive < 0 && b.active(gg.beat)) beamSeenActive = gg.beat - zero
            if (gg.pickups.isNotEmpty() && pickupSeen < 0) pickupSeen = gg.beat - zero
        }
        assertEquals(4.0, beamSeenActive, 0.05)
        assertEquals(2.0, pickupSeen, 0.05)
        assertEquals(State.WON, g.state)
    }

    @Test fun chunkRunsAModeForItsBars() {
        val clock = SimClock()
        val g = Game(clock, seed = 1)
        g.cheats.invincible = true
        val l = CustomLevel(bars = 8).apply { events += Ev(EvType.CHUNK, 0.0, count = 1, len = 4.0) } // crown for 4 bars
        g.startCustom(l)
        clock.beat = g.startBeat
        g.update(0.01)
        val zero = g.modeStart + Game.CARD_BEATS
        var sawCrown = false
        run(l, clock, g, zero + 8) { if (it.crown) sawCrown = true }
        assertTrue(sawCrown)
        run(l, clock, g, zero + 20)
        assertFalse(g.crown)
    }

    @Test fun beatingALevelVerifiesItButPracticeDoesNot() {
        val clock = SimClock()
        val g = Game(clock, seed = 1)
        val session = Session(g, Progress(MemStore()), MemFiles())
        val l = CustomLevel(bars = 2)
        session.levels.save(l)

        session.startCustom(l, practice = true)
        clock.beat = g.startBeat; session.update(0.01)
        while (g.state == State.PLAY) { clock.advance(1.0 / 60); session.update(1.0 / 60) }
        assertEquals(State.WON, g.state)
        assertFalse(session.levels.load(l.id)!!.verified)

        session.startCustom(l)
        clock.beat = g.startBeat; session.update(0.01)
        while (g.state == State.PLAY) { clock.advance(1.0 / 60); session.update(1.0 / 60) }
        assertTrue(session.levels.load(l.id)!!.verified)
        assertTrue(session.justVerified)
    }

    @Test fun editedLevelDoesNotVerifyFromAnOldRun() {
        val clock = SimClock()
        val g = Game(clock, seed = 1)
        val session = Session(g, Progress(MemStore()), MemFiles())
        val l = CustomLevel(bars = 2)
        session.levels.save(l)
        session.startCustom(l)
        // edit and save while the run is going
        val edited = l.copy().also { it.events += Ev(EvType.SHAKE, 1.0) }
        session.levels.save(edited)
        clock.beat = g.startBeat; session.update(0.01)
        while (g.state == State.PLAY) { clock.advance(1.0 / 60); session.update(1.0 / 60) }
        assertFalse(session.levels.load(l.id)!!.verified)
    }

    @Test fun fairnessFlagsAWallOfBeams() {
        val l = CustomLevel(bars = 4).apply { for (lane in 0..3) events += Ev(EvType.BEAM, 8.0, x = 0.125 + lane * 0.25, len = 1.0) }
        val bad = Fairness.check(l)
        assertEquals(1, bad.size)
        assertEquals(8.0, bad[0], 1.0) // flagged a little early: it looks 0.35s ahead
        val ok = CustomLevel(bars = 4).apply { for (lane in 0..2) events += Ev(EvType.BEAM, 8.0, x = 0.125 + lane * 0.25, len = 1.0) }
        assertTrue(Fairness.check(ok).isEmpty())
    }
}
