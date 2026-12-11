package com.deragade.game

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.deragade.game.logic.Fx
import com.deragade.game.logic.Store

private class PrefsStore(private val p: SharedPreferences) : Store {
    override fun getLong(k: String, def: Long) = p.getLong(k, def)
    override fun putLong(k: String, v: Long) { p.edit().putLong(k, v).apply() }
    override fun getBool(k: String, def: Boolean) = p.getBoolean(k, def)
    override fun putBool(k: String, v: Boolean) { p.edit().putBoolean(k, v).apply() }
    override fun getString(k: String, def: String) = p.getString(k, def) ?: def
    override fun putString(k: String, v: String) { p.edit().putString(k, v).apply() }
}

/** the android shell: a SurfaceView that feeds touches to [GameHost] and draws it every frame. */
@SuppressLint("ViewConstructor")
class GameView(ctx: Context) : SurfaceView(ctx), SurfaceHolder.Callback {
    private val haptics = Haptics(ctx)
    private val display: Typeface? = try { Typeface.createFromAsset(ctx.assets, "fonts/display.ttf") } catch (_: Exception) { null }
    private val gfx = AndroidGfx(display)

    private val platform = object : Platform {
        override val audio = AndroidAudioOut()
        override val store: Store = PrefsStore(ctx.getSharedPreferences("deragade", Context.MODE_PRIVATE))
        override val density = ctx.resources.displayMetrics.density
        override fun haptic(e: Fx) = haptics.on(e)
        override var hapticsOn: Boolean
            get() = haptics.enabled
            set(v) { haptics.enabled = v }
        override val files = AndroidFiles(ctx)
    }
    private val host = GameHost(platform)

    @Volatile private var running = false
    private var loop: Thread? = null
    private var surfaceReady = false
    private var resumed = false

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    fun resume() { resumed = true; host.appResumed(); maybeStart() }
    fun pause() { resumed = false; host.appPaused(); stopLoop() }
    fun release() { stopLoop(); host.release() }
    fun back(): Boolean = host.back()

    override fun surfaceCreated(h: SurfaceHolder) { surfaceReady = true; maybeStart() }
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = host.layout(w, hh)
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
                gfx.canvas = c
                host.frame(gfx, dt)
            } finally {
                holder.unlockCanvasAndPost(c)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                host.pointerDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) host.pointerMove(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val i = e.actionIndex
                host.pointerUp(e.getPointerId(i), e.getX(i), e.getY(i),
                    last = e.actionMasked != MotionEvent.ACTION_POINTER_UP, cancel = e.actionMasked == MotionEvent.ACTION_CANCEL)
            }
        }
        return true
    }
}
