package com.deragade.game

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.deragade.game.logic.Game
import com.deragade.game.logic.Progress
import com.deragade.game.logic.Session
import com.deragade.game.logic.Store

private class PrefsStore(private val p: SharedPreferences) : Store {
    override fun getLong(k: String, def: Long) = p.getLong(k, def)
    override fun putLong(k: String, v: Long) { p.edit().putLong(k, v).apply() }
    override fun getBool(k: String, def: Boolean) = p.getBoolean(k, def)
    override fun putBool(k: String, v: Boolean) { p.edit().putBoolean(k, v).apply() }
}

/**
 * during a run: top part of the screen = drag to move (trackpad style), bottom strip = 4 dash pads.
 * everywhere else touches go to the menus.
 */
@SuppressLint("ViewConstructor")
class GameView(ctx: Context) : SurfaceView(ctx), SurfaceHolder.Callback {
    private val synth = Synth()
    private val haptics = Haptics(ctx)
    private val lock = Any()
    private val game = Game(synth, { e -> synth.sfx(e); haptics.on(e) })
    private val session = Session(game, Progress(PrefsStore(ctx.getSharedPreferences("deragade", Context.MODE_PRIVATE))))
    private val renderer = Renderer(game)
    private val ui = Ui(session, renderer, { synth.pause() }, { synth.resume() })

    @Volatile private var running = false
    private var loop: Thread? = null
    private var surfaceReady = false
    private var resumed = false

    private var dragId = -1
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var downT = 0L
    private var downFrozen = false
    private val tapSlop get() = 14f * resources.displayMetrics.density

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    // ------------------------------------------------------------ lifecycle

    fun resume() {
        resumed = true
        // a paused run stays paused (and silent) until you hit resume
        if (!game.paused) synth.resume()
        maybeStart()
    }

    fun pause() {
        resumed = false
        synchronized(lock) { ui.pause() }
        stopLoop()
        synth.pause()
    }

    fun release() {
        stopLoop()
        synth.release()
    }

    /** android back button. false = let the activity close. */
    fun back(): Boolean = synchronized(lock) { ui.back() }

    override fun surfaceCreated(h: SurfaceHolder) { surfaceReady = true; maybeStart() }
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {
        synchronized(lock) { renderer.layout(w, hh) }
    }
    override fun surfaceDestroyed(h: SurfaceHolder) { surfaceReady = false; stopLoop() }

    private fun maybeStart() {
        if (!surfaceReady || !resumed || running) return
        running = true
        loop = Thread(::run, "deragade-loop").apply { start() }
    }

    private fun stopLoop() {
        running = false
        loop?.join(500)
        loop = null
    }

    private fun run() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = ((now - last) / 1e9).coerceAtMost(0.05)
            last = now
            val c = try { holder.lockHardwareCanvas() } catch (_: Exception) { null } ?: continue
            try {
                synchronized(lock) {
                    session.update(dt)
                    renderer.draw(c, dt, ui.screen == Screen.GAME)
                    ui.draw(c, game.beat)
                }
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }
    }

    // ------------------------------------------------------------ input

    /**
     * first finger drags. any extra finger landing while you drag = dash.
     * a quick tap that barely moves also dashes, toward your last heading.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        synchronized(lock) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val i = e.actionIndex
                    val id = e.getPointerId(i)
                    val x = e.getX(i)
                    val y = e.getY(i)
                    if (ui.down(x, y)) return true
                    val wasFrozen = game.player.frozen
                    game.tap()
                    if (dragId >= 0 && id != dragId) {
                        if (!wasFrozen) game.dash()
                    } else {
                        dragId = id
                        lastX = x; lastY = y
                        downX = x; downY = y
                        downT = System.currentTimeMillis()
                        downFrozen = wasFrozen
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    ui.move(e.getY(0))
                    val i = e.findPointerIndex(dragId)
                    if (i >= 0 && ui.gameInput) {
                        val x = e.getX(i)
                        val y = e.getY(i)
                        val k = 1.5 / width
                        game.drag((x - lastX) * k, (y - lastY) * k)
                        lastX = x
                        lastY = y
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                    val i = e.actionIndex
                    val id = e.getPointerId(i)
                    if (e.actionMasked != MotionEvent.ACTION_POINTER_UP) ui.up()
                    if (id == dragId) {
                        val quick = System.currentTimeMillis() - downT < 180
                        val still = kotlin.math.hypot(e.getX(i) - downX, e.getY(i) - downY) < tapSlop
                        if (quick && still && e.actionMasked != MotionEvent.ACTION_CANCEL && ui.gameInput && !game.player.frozen && !downFrozen) game.dash()
                        dragId = -1
                    }
                    if (e.actionMasked != MotionEvent.ACTION_POINTER_UP) dragId = -1
                }
            }
        }
        return true
    }
}
