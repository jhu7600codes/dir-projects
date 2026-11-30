package com.deragade.game

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.deragade.game.logic.Fx
import com.deragade.game.logic.Game
import com.deragade.game.logic.LANES
import com.deragade.game.logic.State

/**
 * top part of the screen = drag to move (trackpad style), bottom strip = 4 dash pads.
 */
@SuppressLint("ViewConstructor")
class GameView(ctx: Context) : SurfaceView(ctx), SurfaceHolder.Callback {
    private val synth = Synth()
    private val haptics = Haptics(ctx)
    private val prefs = ctx.getSharedPreferences("deragade", Context.MODE_PRIVATE)
    private val lock = Any()
    val game = Game(synth, { e -> synth.sfx(e); haptics.on(e); if (e == Fx.DEATH) saveBest() })
    private val renderer = Renderer(game)

    @Volatile private var running = false
    private var loop: Thread? = null
    private var surfaceReady = false
    private var resumed = false

    private var dragId = -1
    private var lastX = 0f
    private var lastY = 0f
    private val padDown = BooleanArray(LANES)
    private val padPointer = IntArray(LANES) { -1 }

    init {
        holder.addCallback(this)
        game.best = prefs.getLong("best", 0)
        isFocusable = true
    }

    private fun saveBest() {
        prefs.edit().putLong("best", game.best).apply()
    }

    // ------------------------------------------------------------ lifecycle

    fun resume() {
        resumed = true
        synth.resume()
        synchronized(lock) { if (game.state == State.PLAY) game.player.invuln = 1.0 }
        maybeStart()
    }

    fun pause() {
        resumed = false
        stopLoop()
        synth.pause()
    }

    fun release() {
        stopLoop()
        synth.release()
    }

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
                    game.update(dt)
                    renderer.draw(c, dt, padDown)
                }
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }
    }

    // ------------------------------------------------------------ input

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        synchronized(lock) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val i = e.actionIndex
                    val id = e.getPointerId(i)
                    val x = e.getX(i)
                    val y = e.getY(i)
                    if (y >= renderer.padTop) {
                        val lane = (x / width * LANES).toInt().coerceIn(0, LANES - 1)
                        padDown[lane] = true
                        padPointer[lane] = id
                        game.dash(lane)
                    } else {
                        game.tap()
                        dragId = id
                        lastX = x
                        lastY = y
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val i = e.findPointerIndex(dragId)
                    if (i >= 0) {
                        val x = e.getX(i)
                        val y = e.getY(i)
                        val s = 1.5 / width
                        game.drag((x - lastX) * s.toDouble(), (y - lastY) * s.toDouble())
                        lastX = x
                        lastY = y
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                    val id = e.getPointerId(e.actionIndex)
                    if (id == dragId || e.actionMasked == MotionEvent.ACTION_CANCEL) dragId = -1
                    for (l in 0 until LANES) if (padPointer[l] == id || e.actionMasked != MotionEvent.ACTION_POINTER_UP) {
                        padDown[l] = false; padPointer[l] = -1
                    }
                }
            }
        }
        return true
    }
}
