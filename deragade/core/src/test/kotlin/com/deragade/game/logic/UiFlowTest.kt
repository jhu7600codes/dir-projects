package com.deragade.game.logic

import com.deragade.game.AudioOut
import com.deragade.game.GameHost
import com.deragade.game.Platform
import com.deragade.game.Screen
import com.deragade.game.editor.EvType
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Paint
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** draws nothing, just lets the ui lay itself out so we can tap its buttons */
class NullGfx(override val width: Float, override val height: Float) : Gfx {
    val texts = ArrayList<Triple<String, Float, Float>>()
    override fun clear(color: Int) { texts.clear() }
    override fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) {}
    override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, p: Paint) {}
    override fun drawCircle(x: Float, y: Float, r: Float, p: Paint) {}
    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) {}
    override fun drawArc(rect: RectF, startDeg: Float, sweepDeg: Float, p: Paint) {}
    override fun drawPath(path: Path, p: Paint) {}
    override fun drawText(s: String, x: Float, y: Float, p: Paint) { texts += Triple(s, x, y) }
    override fun measureText(s: String, p: Paint) = s.length * p.textSize * 0.55f
    override fun darkness(x: Float, y: Float, r: Float, alpha: Float) {}
    override fun save() {}
    override fun restore() {}
    override fun translate(dx: Float, dy: Float) {}
    override fun rotate(deg: Float, px: Float, py: Float) {}
    override fun scale(sx: Float, sy: Float, px: Float, py: Float) {}
    override fun clipRect(l: Float, t: Float, r: Float, b: Float) {}
}

class SilentOut : AudioOut {
    override val sampleRate = 44100
    private var frames = 0L
    override fun write(buf: ShortArray, n: Int): Int { Thread.sleep(5); frames += n; return n }
    override fun playedFrames() = frames
    override val playing = true
    override fun start() {}
    override fun pause() {}
    override fun resume() {}
    override fun release() {}
}

class UiFlowTest {
    private val gfx = NullGfx(540f, 960f)
    private val host = GameHost(object : Platform {
        override val audio = SilentOut()
        override val store = MemStore()
        override val files = MemFiles()
        override val density = 1f
        override var hapticsOn = false
    }).also { it.layout(540, 960) }

    private fun frame() { host.frame(gfx, 1 / 60.0) }

    /** tap the middle of the text [label] as drawn last frame */
    private fun tapText(label: String) {
        val t = gfx.texts.firstOrNull { it.first == label } ?: error("no '$label' on screen: ${gfx.texts.map { it.first }}")
        host.pointerDown(0, t.second + 2, t.third - 6); host.pointerUp(0, t.second + 2, t.third - 6, last = true)
        frame()
    }

    @Test fun storyFromTheMenuThroughTheSceneIntoTheRun() {
        repeat(60) { frame() }
        tapText("story"); repeat(15) { frame() }
        assertEquals(Screen.STORY, host.ui.screen)
        tapText("start"); repeat(15) { frame() }
        assertEquals(Screen.STORY_SCENE, host.ui.screen)
        // tap through every line of the prologue
        repeat(Story.before(0)!!.lines.size * 2) { host.pointerDown(0, 270f, 500f); host.pointerUp(0, 270f, 500f, last = true); frame() }
        assertEquals(Screen.GAME, host.ui.screen)
        assertTrue(host.session.storyRun)
        assertEquals(0, host.game.level?.id)
    }

    @Test fun createALevelPlaceAnEventAndUndo() {
        repeat(60) { frame() }   // let the title bars slide in
        tapText("create"); repeat(15) { frame() }
        assertEquals(Screen.CREATE, host.ui.screen)
        tapText("new level"); repeat(15) { frame() }
        assertEquals(Screen.EDITOR, host.ui.screen)
        val level = host.ui.editor.level!!
        val before = level.events.size

        tapText("laser"); frame()
        // tap in the middle of the arena preview
        host.pointerDown(0, 270f, 300f); host.pointerUp(0, 270f, 300f, last = true); frame()
        assertEquals(before + 1, level.events.size)
        assertTrue(level.events.any { it.type == EvType.LASER })

        // a second tap places another one (tool stays selected)
        host.pointerDown(0, 200f, 250f); host.pointerUp(0, 200f, 250f, last = true); frame()
        assertEquals(before + 2, host.ui.editor.level!!.events.size)

        host.key(com.deragade.game.Key.UNDO); frame()
        assertEquals(before + 1, host.ui.editor.level!!.events.size)

        // it was saved to disk
        assertEquals(before + 1, host.session.levels.load(level.id)!!.events.size)
    }
}
