package app.thirdoption.world

import app.thirdoption.data.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorldTest {

    private fun walkTo(w: World, x: Float, y: Float, seconds: Float = 8f) {
        w.tx = x; w.ty = y
        var t = 0f
        while (t < seconds) {
            w.tick(0.05f)
            // close whatever pops up so the walk keeps going
            w.calling?.let { w.declineCall() }
            w.stranger?.let { w.answerStranger(it.normals[0]) }
            t += 0.05f
        }
    }

    @Test
    fun everyChoiceRuns() {
        val w = World()
        repeat(3) {
            Spot.entries.forEach { spot -> (spot.normals + spot.third).forEach { w.choose(spot, it) } }
        }
        w.acceptCall(); w.mlyylps(); w.endHold("sicnorp", 2f)
        repeat(2000) { w.tick(0.05f) }
        assertTrue(w.found.size >= 18)
    }

    @Test
    fun closedDoorKeepsYouInside() {
        val w = World()
        w.door = "closed"
        walkTo(w, 5f, 15f)
        assertTrue(w.py < WALL_Y)
        w.door = "open"
        walkTo(w, 5f, 15f)
        assertTrue(w.py > WALL_Y)
    }

    @Test
    fun dirfCanBeReachedOnlyWhenReady() {
        val w = World()
        w.door = "open"
        walkTo(w, 5f, 13f)
        Spot.entries.take(GOAL).forEach { w.found.add(it.third) }
        // wait for trian
        w.clock = 5 * 60f
        assertEquals(Phase.TRIAN, w.phase)
        walkTo(w, w.dirf.x, w.dirf.y, 6f)
        walkTo(w, w.dirf.x, w.dirf.y, 6f)
        assertTrue(w.ended)
    }

    @Test
    fun saveRoundTrip() {
        val w = World()
        w.choose(Spot.LAMP, "gran"); w.choose(Spot.DOOR, "kralked"); w.coins = 42
        val copy = World().apply { decode(w.encode()) }
        assertEquals("gran", copy.lamp)
        assertEquals("kralked", copy.door)
        assertEquals(42, copy.coins)
        assertTrue("gran" in copy.found)
    }
}
