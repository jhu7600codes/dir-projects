package app.rmc

import app.rmc.engine.AttemptPlanner
import app.rmc.engine.RawFrame
import app.rmc.engine.RealisticConfig
import app.rmc.engine.Schedule
import app.rmc.engine.Vision
import app.rmc.macro.Gdr2
import app.rmc.macro.Gdr2Writer
import app.rmc.macro.Macro
import app.rmc.macro.MacroFormatException
import app.rmc.macro.MacroInput
import app.rmc.root.GeteventParser
import app.rmc.root.TapEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LogicTest {
    private fun macro(inputs: List<MacroInput>, platformer: Boolean = false, fps: Double = 240.0) = Macro(
        "jhu", "desc", 12.5f, 22074, fps, 1337, 3, false, platformer, "Eclipse", 7, 7324, "Sea of Death",
        listOf(100, 250, 900), inputs,
    )

    @Test fun gdr2RoundTrip() {
        val ins = listOf(
            MacroInput(10, 1, false, true), MacroInput(40, 1, false, false),
            MacroInput(12, 1, true, true), MacroInput(300, 1, false, true),
            MacroInput(301, 1, true, false), MacroInput(100_000, 1, false, false),
        )
        val m = macro(ins)
        val back = Gdr2.parse(Gdr2Writer.write(m))
        assertEquals("Sea of Death", back.levelName)
        assertEquals(7324L, back.levelId)
        assertEquals(240.0, back.fps, 0.0)
        assertEquals(12.5f, back.durationSec)
        assertEquals("Eclipse", back.botName)
        assertEquals(listOf(100L, 250L, 900L), back.deaths)
        assertEquals(ins.sortedBy { it.frame }, back.inputs)
    }

    @Test fun platformerKeepsButtons() {
        val ins = listOf(MacroInput(5, 2, false, true), MacroInput(9, 3, false, true), MacroInput(20, 2, false, false))
        val back = Gdr2.parse(Gdr2Writer.write(macro(ins, platformer = true)))
        assertEquals(ins, back.inputs)
    }

    @Test fun skipsTaggedInputExtensions() {
        val ins = listOf(MacroInput(5, 1, false, true), MacroInput(9, 1, false, false), MacroInput(7, 1, true, true))
        val bytes = Gdr2Writer.write(macro(ins), inputTag = "physics", inputExt = ByteArray(17) { it.toByte() })
        assertEquals(ins.sortedBy { it.frame }, Gdr2.parse(bytes).inputs)
    }

    @Test fun rejectsJunk() {
        try { Gdr2.parse("hello world".toByteArray()); error("should fail") } catch (_: MacroFormatException) {}
        val v1 = Gdr2Writer.write(macro(emptyList())).also { it[3] = 1 }
        try { Gdr2.parse(v1); error("should fail") } catch (_: MacroFormatException) {}
    }

    @Test fun scheduleDropsDuplicatePresses() {
        val ins = listOf(
            MacroInput(0, 1, false, true), MacroInput(1, 1, false, true), // duplicate down
            MacroInput(24, 1, false, false), MacroInput(25, 1, false, false), // duplicate up
            MacroInput(48, 1, true, true),
        )
        val ev = Schedule.build(macro(ins))
        assertEquals(3, ev.size)
        assertEquals(100_000_000L, ev.atNs[1]) // frame 24 at 240 fps
        assertTrue(ev.p2(2))
        assertEquals(2, Schedule.build(macro(ins), includeP2 = false).size)
        assertEquals(1, ev.firstAtOrAfter(1L))
    }

    @Test fun plannerRespectsMaxAndFinal() {
        val cfg = RealisticConfig(true, 1f, false, 40f, 0f, 0f, 2)
        val p = AttemptPlanner(cfg, 10_000_000_000L, Random(1))
        val a = p.next(); assertEquals(4_000_000_000L, a.deathAtNs); p.confirmDeath()
        val b = p.next(); assertNotNull(b.deathAtNs); p.confirmDeath()
        assertNull(p.next().deathAtNs) // max reached: clean
    }

    @Test fun plannerSurvivedTapDoesNotCount() {
        val p = AttemptPlanner(RealisticConfig(true, 1f, true, 0f, 20f, 30f, 1), 1_000_000_000L, Random(3))
        val a = p.next()
        assertTrue(a.percent!! in 20f..30f)
        // no confirmDeath: still allowed a fake death next attempt
        assertNotNull(p.next().deathAtNs)
        val off = AttemptPlanner(RealisticConfig(false, 1f, false, 50f, 0f, 0f, 5), 1_000_000_000L)
        assertNull(off.next().deathAtNs)
    }

    /** a landscape frame whose pattern is scrolled by [scroll] px */
    private fun frame(scroll: Int, w: Int = 600, h: Int = 300, bright: Int = 0, t: Long = 0, sc: Int = 2): RawFrame {
        val buf = ByteArray(w * h * 4)
        val rnd = Random(42)
        // blocks of 8-40 px with soft edges, like level geometry; plain noise at sc 1-2 for old tests
        val pattern = if (sc <= 2) IntArray(w + 400) { rnd.nextInt(256) } else {
            val raw = IntArray(w + 400)
            var x = 0
            while (x < raw.size) {
                val len = 8 + rnd.nextInt(33)
                val v = rnd.nextInt(256)
                for (k in x until minOf(raw.size, x + len)) raw[k] = v
                x += len
            }
            IntArray(raw.size) { i -> (raw[maxOf(0, i - 1)] + raw[i] + raw[minOf(raw.size - 1, i + 1)]) / 3 }
        }
        for (y in 0 until h) for (x in 0 until w) {
            val v = (pattern[(x + scroll + 200).coerceIn(0, pattern.size - 1)] + bright).coerceIn(0, 255)
            val i = (y * w + x) * 4
            buf[i] = v.toByte(); buf[i + 1] = v.toByte(); buf[i + 2] = v.toByte(); buf[i + 3] = -1
        }
        return RawFrame.fromRgba(buf, 0, w, h, t, sc)
    }

    @Test fun smallFramesSeeSlowScroll() {
        // 60 fps capture: ~4-5 px per block, the level moves ~10 px a frame
        val a = Vision.strips(frame(0, w = 1920, h = 880, sc = 4))
        val b = Vision.strips(frame(10, w = 1920, h = 880, sc = 4))
        assertTrue(Vision.motion(a, b).moving)
        assertFalse(Vision.motion(a, Vision.strips(frame(0, w = 1920, h = 880, sc = 4))).moving)
        // same spot of the level, just scrolled a bit = close; another spot = far
        val near = Vision.distance(a, b)
        val far = Vision.distance(a, Vision.strips(frame(300, w = 1920, h = 880, sc = 4)))
        println("near $near far $far")
        assertTrue(near < app.rmc.engine.Session.SAME_PLACE)
        assertTrue(far > app.rmc.engine.Session.SAME_PLACE)
    }

    @Test fun motionSeesScrollNotFade() {
        val a = Vision.strips(frame(0))
        assertTrue(Vision.motion(a, Vision.strips(frame(30))).moving)
        assertFalse(Vision.motion(a, Vision.strips(frame(0))).moving)
        val fade = Vision.motion(a, Vision.strips(frame(0, bright = 40)))
        assertFalse(fade.moving)
        assertFalse(fade.local)
    }

    @Test fun localMotionSeesSmallThing() {
        val w = 600; val h = 300
        fun still(boxX: Int): RawFrame {
            val buf = ByteArray(w * h * 4)
            for (y in 0 until h) for (x in 0 until w) {
                val inBox = x in boxX until boxX + 30 && y in 60 until 260
                val v = if (inBox) 250 else 40
                val i = (y * w + x) * 4
                buf[i] = v.toByte(); buf[i + 1] = v.toByte(); buf[i + 2] = v.toByte(); buf[i + 3] = -1
            }
            return RawFrame.fromRgba(buf, 0, w, h, 0)
        }
        val m = Vision.motion(Vision.strips(still(100)), Vision.strips(still(160)))
        assertTrue(m.local)
        assertFalse(Vision.motion(Vision.strips(still(100)), Vision.strips(still(100))).local)
    }

    @Test fun limiterStaysInRange() {
        for (x in listOf(-5f, -1f, -0.3f, 0f, 0.5f, 0.9f, 3f, 40f)) {
            val y = app.rmc.audio.SampleProc.limit(x)
            assertTrue(y in -1f..1f)
        }
        assertEquals(0.5f, app.rmc.audio.SampleProc.limit(0.5f))
    }

    @Test fun geteventParse() {
        val txt = """
add device 1: /dev/input/event3
  name:     "gpio-keys"
  events:
    KEY (0001): KEY_VOLUMEDOWN KEY_VOLUMEUP
add device 2: /dev/input/event2
  name:     "fts_ts"
  events:
    KEY (0001): BTN_TOUCH
    ABS (0003): ABS_MT_SLOT           : value 0, min 0, max 9, fuzz 0, flat 0, resolution 0
                ABS_MT_TOUCH_MAJOR    : value 0, min 0, max 255, fuzz 0, flat 0, resolution 0
                ABS_MT_POSITION_X     : value 0, min 0, max 1079, fuzz 0, flat 0, resolution 0
                ABS_MT_POSITION_Y     : value 0, min 0, max 2219, fuzz 0, flat 0, resolution 0
                ABS_MT_TRACKING_ID    : value 0, min 0, max 65535, fuzz 0, flat 0, resolution 0
                ABS_MT_PRESSURE       : value 0, min 0, max 127, fuzz 0, flat 0, resolution 0
"""
        val d = GeteventParser.parse(txt)!!
        assertEquals("/dev/input/event2", d.path)
        assertEquals(1079, d.maxX); assertEquals(2219, d.maxY); assertEquals(9, d.maxSlot)
        assertEquals(127, d.maxPressure)
        val down = TapEvents.down(d, 540, 1110, 5)
        assertEquals(24 * down.size, TapEvents.pack(down, true).size)
        assertEquals(16 * down.size, TapEvents.pack(down, false).size)
        assertTrue(TapEvents.up(d).any { it.code == 0x39 && it.value == -1 })
    }
}
