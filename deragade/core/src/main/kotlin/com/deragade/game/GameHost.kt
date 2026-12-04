package com.deragade.game

import com.deragade.game.gfx.Gfx
import com.deragade.game.logic.Fx
import com.deragade.game.logic.Game
import com.deragade.game.logic.Progress
import com.deragade.game.logic.Session
import com.deragade.game.logic.Skins
import com.deragade.game.logic.Store
import kotlin.math.hypot

/** what a platform shell gives the game. */
interface Platform {
    val audio: AudioOut
    val store: Store
    val files: com.deragade.game.logic.Files
    /** px per dp-ish unit, for touch slop */
    val density: Float
    fun haptic(e: Fx) {}
    var hapticsOn: Boolean
}

/**
 * everything both shells share: the game, menus, music, settings and input handling.
 * android's SurfaceView and the linux window just call layout / frame / pointer* / back.
 * all public calls are synchronized on the host, so input and the render thread never race.
 */
class GameHost(private val platform: Platform) {
    val synth = Synth(platform.audio)
    val game = Game(synth, { e -> synth.sfx(e); platform.haptic(e) })
    val session = Session(game, Progress(platform.store), platform.files)
    val renderer = Renderer(game)
    val ui = Ui(session, renderer, { synth.pause() }, { synth.resume() }, ::applySettings)

    private var dragId = -1
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L
    private var downFrozen = false
    private var lastTapUpT = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private var fingerX = -1f
    private var fingerY = -1f
    private val tapSlop get() = 14f * platform.density

    private var sensitivity = 1.5
    private var follow = false
    /** linux build: the mouse steers by hovering, no button needed */
    var mouseMode = false
    private var keyDx = 0.0
    private var keyDy = 0.0

    init { applySettings() }

    fun applySettings() {
        val p = session.progress
        sensitivity = p.sensitivity
        follow = p.controlStyle == 1
        platform.hapticsOn = p.haptics
        synth.musicVol = p.musicVol / 10.0
        synth.sfxVol = p.sfxVol / 10.0
        renderer.skin = Skins.all.getOrElse(p.skin) { Skins.all[0] }
    }

    @Synchronized fun layout(w: Int, h: Int) = renderer.layout(w, h)

    @Synchronized fun frame(g: Gfx, dt: Double) {
        followStep(dt)
        if ((keyDx != 0.0 || keyDy != 0.0) && ui.gameInput) {
            val v = 1.15 * sensitivity / 1.5 * dt
            worldDrag(keyDx * v, keyDy * v)
        }
        session.update(dt)
        renderer.draw(g, dt, ui.screen == Screen.GAME, idleShard = ui.screen == Screen.TITLE && ui.entry == null)
        ui.draw(g, game.beat, dt)
    }

    /** follow-finger style: the shard chases a point a little above your finger, speed capped */
    private fun followStep(dt: Double) {
        if (!(follow || mouseMode) || fingerX < 0 || !ui.gameInput || renderer.w <= 1f) return
        val p = game.player
        val u = renderer.s.toDouble()
        // finger in world units (the arena is turned on landscape), aimed a bit above the finger on screen
        val lift = if (mouseMode) 0.0 else 0.12
        var tx: Double
        var ty: Double
        if (renderer.rotated) { tx = fingerY / u - lift; ty = (renderer.w - fingerX) / u }
        else { tx = fingerX / u; ty = fingerY / u - lift }
        if (game.mirrorDrag) tx = 1 - tx
        if (game.flipY) ty = game.aspect - ty
        var dx = tx - p.x
        var dy = ty - p.y
        val d = hypot(dx, dy)
        val max = 2.2 * sensitivity / 1.5 * dt
        if (d > max) { dx = dx / d * max; dy = dy / d * max }
        // drag() applies the mirror flips itself, so hand it the pre-flipped delta
        game.drag(if (game.mirrorDrag) -dx else dx, if (game.flipY) -dy else dy)
    }

    /** a movement in screen directions, turned into the arena's directions */
    private fun worldDrag(sx: Double, sy: Double) {
        if (renderer.rotated) game.drag(sy, -sx) else game.drag(sx, sy)
    }

    // ------------------------------------------------------------ input

    /**
     * one finger moves. a second finger landing while you move = dash.
     * a double-tap also dashes. menus get everything else.
     */
    @Synchronized fun pointerDown(id: Int, x: Float, y: Float) {
        if (ui.down(x, y)) return
        val wasFrozen = game.player.frozen
        game.tap()
        val now = System.currentTimeMillis()
        if (dragId >= 0 && id != dragId) {
            if (!wasFrozen) game.dash()
        } else {
            val dbl = now - lastTapUpT < 260 && hypot(x - lastTapX, y - lastTapY) < tapSlop * 5
            if (dbl && !wasFrozen) { game.dash(); lastTapUpT = 0 }
            dragId = id
            lastX = x; lastY = y
            downX = x; downY = y
            fingerX = x; fingerY = y
            downT = now
            downFrozen = wasFrozen
        }
    }

    @Synchronized fun pointerMove(id: Int, x: Float, y: Float) {
        ui.move(x, y)
        if (id != dragId || !ui.gameInput) return
        fingerX = x; fingerY = y
        if (!follow) {
            val k = sensitivity / renderer.s
            worldDrag((x - lastX) * k.toDouble(), (y - lastY) * k.toDouble())
        }
        lastX = x
        lastY = y
    }

    /** [last] = no fingers left on screen */
    @Synchronized fun pointerUp(id: Int, x: Float, y: Float, last: Boolean, cancel: Boolean = false) {
        if (last) ui.up(x, y)
        if (id == dragId) {
            val quick = System.currentTimeMillis() - downT < 200
            val still = hypot(x - downX, y - downY) < tapSlop
            if (quick && still && !downFrozen && !cancel) {
                lastTapUpT = System.currentTimeMillis(); lastTapX = x; lastTapY = y
            }
            dragId = -1
            fingerX = -1f
        }
        if (last) { dragId = -1; fingerX = -1f }
    }

    // ------------------------------------------------------------ mouse + keyboard (linux)

    @Synchronized fun mouseDown(x: Float, y: Float) {
        if (ui.down(x, y)) return
        if (ui.gameInput) { if (game.player.frozen) game.tap() else game.dash() }
    }
    @Synchronized fun mouseMove(x: Float, y: Float, pressed: Boolean) {
        if (pressed) ui.move(x, y)
        if (ui.gameInput) { fingerX = x; fingerY = y }
    }
    @Synchronized fun mouseUp(x: Float, y: Float) = ui.up(x, y)
    @Synchronized fun keyDir(dx: Double, dy: Double) {
        if (dx != 0.0 || dy != 0.0) fingerX = -1f   // keys take over from the mouse
        keyDx = dx; keyDy = dy
    }

    /** keyboard / mouse-button dash for the linux build */
    @Synchronized fun dashKey() { if (ui.gameInput) { if (game.player.frozen) game.tap() else game.dash() } }

    @Synchronized fun scroll(amount: Float) = ui.wheel(amount)
    @Synchronized fun key(k: Key) = ui.key(k)
    /** typed text (linux keyboard) for text boxes */
    @Synchronized fun typed(ch: Char) = ui.typed(ch)
    /** true while a text box is open, so the shell stops treating keys as game controls */
    val typing get() = ui.entry != null

    /** back button / escape. false = nothing left to go back to */
    @Synchronized fun back(): Boolean = ui.back()

    @Synchronized fun appPaused() { ui.pause(); synth.pause() }
    @Synchronized fun appResumed() { if (!game.paused) synth.resume() }
    fun release() = synth.release()
}

enum class Key { UP, DOWN, LEFT, RIGHT, SPACE, DELETE, UNDO, REDO, COPY, PASTE, PLAY, ENTER }
