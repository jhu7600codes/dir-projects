package app.foreverbeats

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import app.foreverbeats.core.Endless
import app.foreverbeats.core.Kind
import app.foreverbeats.core.LevelData
import app.foreverbeats.core.LevelDef
import app.foreverbeats.core.Levels
import app.foreverbeats.core.Mode
import app.foreverbeats.core.Player
import app.foreverbeats.core.Sim
import app.foreverbeats.core.World
import java.util.Calendar
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** the whole game: one surface, a loop thread, and screens drawn by hand. */
@SuppressLint("ViewConstructor")
class GameView(ctx: Context) : SurfaceView(ctx), SurfaceHolder.Callback, Runnable {

    private enum class Screen { MENU, LEVELS, DAILY, HOURLY, SKINS, PLAY, RESULT }

    /** what is being played */
    private sealed class Run {
        abstract val id: String
        abstract val name: String
        abstract val song: String
        abstract val bg: Int
        abstract val accent: Int
        class Main(val def: LevelDef) : Run() {
            override val id get() = def.id; override val name get() = def.name
            override val song get() = def.song; override val bg get() = def.bg; override val accent get() = def.accent
        }
        class End(val kind: String, val key: Long, val i: Int, val spec: Endless.Spec) : Run() {
            override val id get() = "${kind}_${key}_$i"; override val name get() = spec.name
            override val song get() = spec.song; override val bg get() = spec.bg; override val accent get() = spec.accent
        }
    }

    private val prog = Progress(ctx)
    private val music = Music(ctx)
    private val skins = Skins(ctx)

    @Volatile private var running = false
    private var thread: Thread? = null

    // input, written by the ui thread
    @Volatile private var touching = 0
    private val presses = AtomicInteger(0)
    private val taps = ConcurrentLinkedQueue<FloatArray>()
    @Volatile private var backRequested = false
    @Volatile private var appPaused = false

    // ---------- state ----------
    private var screen = Screen.MENU
    private var levelIndex = 0
    private var run: Run? = null
    private var level: LevelData? = null
    private val player = Player()
    private var simTime = 0.0
    private var acc = 0.0
    private var attempt = 1
    private var deadT = -1.0
    private var winT = -1.0
    private var paused = false
    private var practice = false
    private val checkpoints = ArrayList<Pair<Player, Double>>()
    private var pendingCp: Pair<Player, Double>? = null
    private var pendingCpAt = 0.0
    private var lastCpTime = 0.0
    private var resultMsg: String? = null
    private var resultNew = false
    private var toast: String? = null
    private var toastT = 0.0
    private var menuT = 0.0
    private var bestThisRun = 0

    // trail + death bits
    private val trail = ArrayDeque<FloatArray>()
    private val shards = ArrayList<FloatArray>() // x,y,vx,vy,life

    // ---------- drawing ----------
    private var W = 1f
    private var H = 1f
    private var s = 1f // pixels per tile
    private var camX = 0.0
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val bmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val rect = RectF()

    private class Button(val r: RectF, val action: () -> Unit)
    private val buttons = ArrayList<Button>()

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    // ================= lifecycle =================

    override fun surfaceCreated(h: SurfaceHolder) {
        running = true
        thread = Thread(this, "game").also { it.start() }
    }

    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}

    override fun surfaceDestroyed(h: SurfaceHolder) {
        running = false
        thread?.join(500)
        thread = null
    }

    fun onAppPause() { appPaused = true }

    fun release() { running = false; music.release() }

    /** returns false if the app should close */
    fun onBack(): Boolean {
        if (screen == Screen.MENU) return false
        backRequested = true
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                touching = e.pointerCount
                presses.incrementAndGet()
                val i = e.actionIndex
                taps.add(floatArrayOf(e.getX(i), e.getY(i)))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = 0
            MotionEvent.ACTION_POINTER_UP -> touching = e.pointerCount - 1
        }
        return true
    }

    override fun run() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = min(0.05, (now - last) / 1e9)
            last = now
            update(dt)
            val c: Canvas? = try { holder.lockHardwareCanvas() } catch (_: Exception) { null }
            if (c == null) { Thread.sleep(8); continue }
            try { draw0(c) } finally { holder.unlockCanvasAndPost(c) }
        }
    }

    // ================= update =================

    private fun update(dt: Double) {
        menuT += dt
        if (toastT > 0) toastT -= dt
        if (appPaused) {
            appPaused = false
            if (screen == Screen.PLAY && !paused && winT < 0) pause()
        }
        if (backRequested) {
            backRequested = false
            when (screen) {
                Screen.PLAY -> if (paused) quitToMenu() else pause()
                Screen.RESULT -> quitToMenu()
                else -> screen = Screen.MENU
            }
        }

        // ui taps go to whatever buttons were drawn last frame
        while (true) {
            val t = taps.poll() ?: break
            val hit = buttons.lastOrNull { it.r.contains(t[0], t[1]) }
            if (hit != null) {
                // a tap on a button must not also count as a jump
                if (screen == Screen.PLAY) presses.set(max(0, presses.get() - 1))
                hit.action()
                break
            }
        }

        if (screen == Screen.PLAY) updatePlay(dt)
        updateShards(dt)
    }

    private fun updatePlay(dt: Double) {
        val lvl = level ?: return
        if (paused) { presses.set(0); return }
        if (winT >= 0) {
            winT += dt
            music.volume(max(0f, 1f - (winT / 2.0).toFloat()))
            if (winT > 2.2) finishRun()
            presses.set(0)
            return
        }
        if (deadT >= 0) {
            deadT += dt
            presses.set(0)
            if (deadT > 0.85) respawn()
            return
        }
        acc += dt
        while (acc >= Sim.DT) {
            acc -= Sim.DT
            var hold = touching > 0
            if (presses.get() > 0) {
                presses.decrementAndGet()
                // a quick tap shorter than a step still counts as one press
                if (player.prevHold && !hold) player.prevHold = false
                hold = true
            }
            Sim.step(player, lvl, hold)
            simTime += Sim.DT
            if (player.dead) { die(); return }
            if (player.won) { win(); return }
            if (practice) practiceTick()
        }
        trail.addLast(floatArrayOf(player.x.toFloat(), player.y.toFloat()))
        while (trail.size > 28) trail.removeFirst()
        val pct = percent()
        if (pct > bestThisRun) bestThisRun = pct
    }

    private fun practiceTick() {
        val pc = pendingCp
        if (pc != null && simTime - pendingCpAt > 0.5) {
            checkpoints += pc; pendingCp = null
        }
        if (pendingCp == null && simTime - lastCpTime > 2.2) {
            pendingCp = player.copy() to simTime
            pendingCpAt = simTime
            lastCpTime = simTime
        }
    }

    private fun percent(): Int {
        val lvl = level ?: return 0
        return (player.x / lvl.endX * 100).toInt().coerceIn(0, 100)
    }

    private fun die() {
        deadT = 0.0
        music.pause()
        val r = run!!
        val pct = percent()
        if (!practice) {
            prog.record(r.id, pct, false)
            if (r is Run.End) prog.endlessResult(r.kind, r.key, r.i, pct)
        }
        prog.addAttempt(r.id)
        for (i in 0 until 14) {
            val a = i / 14.0 * Math.PI * 2
            val v = 4 + (i % 3) * 2.5
            shards += floatArrayOf(player.x.toFloat(), player.y.toFloat(), (cos(a) * v).toFloat(), (sin(a) * v).toFloat(), 0.7f)
        }
    }

    private fun respawn() {
        val lvl = level ?: return
        deadT = -1.0
        acc = 0.0
        trail.clear()
        pendingCp = null
        presses.set(0)
        val cp = checkpoints.lastOrNull()
        if (practice && cp != null) {
            val p = cp.first.copy()
            copyInto(p, player)
            simTime = cp.second
            lastCpTime = simTime
        } else {
            Sim.reset(player, lvl)
            simTime = 0.0
            lastCpTime = 0.0
            attempt++
        }
        music.volume(1f)
        music.play(simTime)
    }

    private fun copyInto(a: Player, b: Player) {
        b.x = a.x; b.y = a.y; b.vy = a.vy; b.g = a.g; b.mode = a.mode; b.speed = a.speed
        b.grounded = a.grounded; b.dead = false; b.won = false; b.prevHold = touching > 0
        b.stompT = -1.0; b.pressBuf = 0.0; b.lastOrb = a.lastOrb; b.lastPad = a.lastPad
        b.portalCol = a.portalCol; b.rot = a.rot
    }

    private fun win() {
        winT = 0.0
        val r = run!!
        if (practice) {
            prog.record(r.id, 100, true)
            resultMsg = "practice complete"
            resultNew = false
        } else {
            resultNew = prog.record(r.id, 100, false)
            resultMsg = when (r) {
                is Run.End -> prog.endlessResult(r.kind, r.key, r.i, 100)
                is Run.Main -> if (resultNew) { val gain = r.def.stars * 15; prog.beats += gain; "+$gain beats" } else null
            }
        }
    }

    private fun finishRun() {
        music.pause()
        winT = -1.0
        screen = Screen.RESULT
    }

    private fun pause() { paused = true; music.pause() }
    private fun resume() { paused = false; acc = 0.0; presses.set(0); if (deadT < 0) music.resume() }

    private fun quitToMenu() {
        music.pause()
        paused = false
        screen = when (run) { is Run.End -> if ((run as Run.End).kind == "daily") Screen.DAILY else Screen.HOURLY; else -> Screen.LEVELS }
    }

    private fun start(r: Run, practiceMode: Boolean) {
        val dur = try { music.load(r.song) } catch (e: Exception) { showToast("couldn't load the song"); return }
        level = when (r) {
            is Run.Main -> Levels.build(r.def, if (dur > 10) dur else 120.0)
            is Run.End -> Endless.build(r.spec)
        }
        run = r
        practice = practiceMode
        checkpoints.clear(); pendingCp = null
        attempt = 1
        bestThisRun = 0
        deadT = -1.0; winT = -1.0; paused = false
        Sim.reset(player, level!!)
        simTime = 0.0; lastCpTime = 0.0; acc = 0.0
        trail.clear(); shards.clear()
        presses.set(0)
        prog.addAttempt(r.id)
        screen = Screen.PLAY
        music.volume(1f)
        music.play(0.0)
    }

    private fun restart() {
        paused = false
        checkpoints.clear(); pendingCp = null
        Sim.reset(player, level ?: return)
        simTime = 0.0; lastCpTime = 0.0; acc = 0.0
        deadT = -1.0
        trail.clear()
        attempt++
        music.volume(1f)
        music.play(0.0)
    }

    private fun showToast(t: String) { toast = t; toastT = 2.2 }

    private fun updateShards(dt: Double) {
        val it = shards.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p[0] += p[2] * dt.toFloat(); p[1] += p[3] * dt.toFloat(); p[4] -= dt.toFloat()
            if (p[4] <= 0) it.remove()
        }
    }

    // ================= drawing =================

    private fun sx(wx: Double) = ((wx - camX) * s).toFloat()
    private fun sy(wy: Double) = (H - (wy + 1.6) * s).toFloat()

    private fun draw0(c: Canvas) {
        W = c.width.toFloat(); H = c.height.toFloat()
        s = H / 15.2f
        buttons.clear()
        when (screen) {
            Screen.MENU -> drawMenu(c)
            Screen.LEVELS -> drawLevels(c)
            Screen.DAILY -> drawEndless(c, "daily")
            Screen.HOURLY -> drawEndless(c, "hourly")
            Screen.SKINS -> drawSkins(c)
            Screen.PLAY -> drawPlay(c)
            Screen.RESULT -> drawResult(c)
        }
        if (toastT > 0 && toast != null) {
            text.textSize = H * 0.045f
            text.textAlign = Paint.Align.CENTER
            text.alpha = (min(1.0, toastT) * 255).toInt()
            c.drawText(toast!!, W / 2, H * 0.93f, text)
            text.alpha = 255
        }
    }

    private fun lighten(c: Int, f: Float): Int {
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        return Color.rgb((r + (255 - r) * f).toInt(), (g + (255 - g) * f).toInt(), (b + (255 - b) * f).toInt())
    }

    private fun alpha(c: Int, a: Int) = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    // ---------- play ----------

    private fun drawPlay(c: Canvas) {
        val lvl = level ?: return
        val r = run ?: return
        val bg = r.bg
        val accent = r.accent
        c.drawColor(bg)
        camX = player.x - (W * 0.3 / s)

        // floor and ceiling bands
        fill.color = lighten(bg, 0.05f)
        c.drawRect(0f, sy(World.FLOOR), W, H, fill)
        c.drawRect(0f, 0f, W, sy(World.CEIL), fill)
        line.color = alpha(Color.WHITE, 200); line.strokeWidth = s * 0.07f
        c.drawLine(0f, sy(World.FLOOR), W, sy(World.FLOOR), line)
        c.drawLine(0f, sy(World.CEIL), W, sy(World.CEIL), line)

        // ground ticks so you can feel the speed
        line.color = alpha(Color.WHITE, 40); line.strokeWidth = s * 0.05f
        var tx = floor(camX / 4) * 4
        while (sx(tx) < W) {
            c.drawLine(sx(tx), sy(World.FLOOR) + s * 0.35f, sx(tx + 1.2), sy(World.FLOOR) + s * 0.35f, line)
            tx += 4
        }

        // attempt label, fixed in the world
        text.textAlign = Paint.Align.LEFT
        text.textSize = s * 0.9f
        text.color = alpha(Color.WHITE, 170)
        c.drawText(if (practice) "practice" else "attempt $attempt", sx(5.0), sy(7.0), text)
        text.color = Color.WHITE

        val c0 = max(0, floor(camX).toInt() - 2)
        val c1 = min(lvl.byCol.size - 1, (camX + W / s).toInt() + 2)
        val blockFill = lighten(bg, 0.12f)
        for (col in c0..c1) for (id in lvl.byCol[col]) {
            val o = lvl.objs[id]
            val x = o.x.toDouble(); val y = o.y.toDouble()
            when (o.kind) {
                Kind.BLOCK -> {
                    rect.set(sx(x), sy(y + 1), sx(x + 1), sy(y))
                    val sk = skins["block"]
                    if (sk != null) c.drawBitmap(sk, null, rect, bmp) else {
                        fill.color = blockFill; c.drawRect(rect, fill)
                        line.color = alpha(Color.WHITE, 110); line.strokeWidth = s * 0.05f
                        c.drawRect(rect, line)
                    }
                }
                Kind.SPIKE_UP, Kind.SPIKE_DOWN -> {
                    val up = o.kind == Kind.SPIKE_UP
                    val sk = skins["spike"]
                    if (sk != null) {
                        c.save()
                        rect.set(sx(x), sy(y + 1), sx(x + 1), sy(y))
                        if (!up) c.rotate(180f, rect.centerX(), rect.centerY())
                        c.drawBitmap(sk, null, rect, bmp)
                        c.restore()
                    } else {
                        path.reset()
                        if (up) { path.moveTo(sx(x + 0.08), sy(y)); path.lineTo(sx(x + 0.5), sy(y + 0.9)); path.lineTo(sx(x + 0.92), sy(y)) }
                        else { path.moveTo(sx(x + 0.08), sy(y + 1)); path.lineTo(sx(x + 0.5), sy(y + 0.1)); path.lineTo(sx(x + 0.92), sy(y + 1)) }
                        path.close()
                        fill.color = Color.WHITE
                        c.drawPath(path, fill)
                    }
                }
                Kind.ORB, Kind.FLIP_ORB -> {
                    val col2 = if (o.kind == Kind.ORB) accent else Color.WHITE
                    val sk = skins["orb"]
                    val pulse = 1f + 0.08f * sin(simTime * 8).toFloat()
                    if (sk != null) { rect.set(sx(x + 0.1), sy(y + 0.9), sx(x + 0.9), sy(y + 0.1)); c.drawBitmap(sk, null, rect, bmp) }
                    else {
                        line.color = col2; line.strokeWidth = s * 0.1f
                        c.drawCircle(sx(x + 0.5), sy(y + 0.5), s * 0.36f * pulse, line)
                        fill.color = col2
                        c.drawCircle(sx(x + 0.5), sy(y + 0.5), s * 0.12f, fill)
                    }
                }
                Kind.PAD -> {
                    val sk = skins["pad"]
                    rect.set(sx(x + 0.1), sy(y + 0.2), sx(x + 0.9), sy(y))
                    if (sk != null) c.drawBitmap(sk, null, rect, bmp)
                    else { fill.color = accent; c.drawRoundRect(rect, s * 0.08f, s * 0.08f, fill) }
                }
                Kind.PORTAL -> {
                    val px = sx(x + 0.5)
                    line.color = alpha(accent, 170); line.strokeWidth = s * 0.12f
                    c.drawLine(px, sy(World.FLOOR), px, sy(World.CEIL), line)
                    line.color = alpha(accent, 60); line.strokeWidth = s * 0.5f
                    c.drawLine(px, sy(World.FLOOR), px, sy(World.CEIL), line)
                    bold.textAlign = Paint.Align.CENTER; bold.textSize = s * 0.55f; bold.color = accent
                    c.drawText(o.mode?.label ?: "", px, sy(World.CEIL) - s * 0.3f, bold)
                    bold.color = Color.WHITE
                }
                Kind.SPEED -> {
                    bold.textAlign = Paint.Align.CENTER; bold.textSize = s * 0.7f; bold.color = alpha(Color.WHITE, 200)
                    val label = when (o.speed) { 0 -> "<"; 1 -> ">"; 2 -> ">>"; else -> ">>>" }
                    c.drawText(label, sx(x + 0.5), sy(1.4), bold)
                    bold.color = Color.WHITE
                }
                Kind.END -> {
                    line.color = Color.WHITE; line.strokeWidth = s * 0.15f
                    c.drawLine(sx(x), sy(World.FLOOR), sx(x), sy(World.CEIL), line)
                }
                else -> {}
            }
        }

        val pc = playerColor()
        // trail
        if (prog.trail || player.mode == Mode.ZIG) {
            var prev: FloatArray? = null
            var i = 0
            for (p in trail) {
                if (prev != null) {
                    line.color = alpha(pc, (i * 255 / trail.size) * 3 / 4)
                    line.strokeWidth = if (player.mode == Mode.ZIG) s * 0.22f else s * 0.12f
                    c.drawLine(sx(prev[0].toDouble()), sy(prev[1].toDouble()), sx(p[0].toDouble()), sy(p[1].toDouble()), line)
                }
                prev = p; i++
            }
        }

        // checkpoints
        if (practice) {
            fill.color = alpha(accent, 200)
            for ((cp, _) in checkpoints) {
                val cx = sx(cp.x); val cy = sy(cp.y)
                path.reset(); path.moveTo(cx, cy - s * 0.3f); path.lineTo(cx + s * 0.2f, cy); path.lineTo(cx, cy + s * 0.3f); path.lineTo(cx - s * 0.2f, cy); path.close()
                c.drawPath(path, fill)
            }
        }

        if (deadT < 0) drawPlayer(c, player, pc)

        // shards
        for (p in shards) {
            fill.color = alpha(pc, (p[4] / 0.7f * 255).toInt())
            val px = sx(p[0].toDouble()); val py = sy(p[1].toDouble()); val hs = s * 0.13f
            c.drawRect(px - hs, py - hs, px + hs, py + hs, fill)
        }

        // hud: progress bar, percent, pause
        val pct = percent()
        val m = H * 0.045f
        line.color = alpha(Color.WHITE, 60); line.strokeWidth = H * 0.012f
        c.drawLine(W * 0.3f, m, W * 0.7f, m, line)
        line.color = Color.WHITE
        c.drawLine(W * 0.3f, m, W * 0.3f + W * 0.4f * pct / 100f, m, line)
        text.textAlign = Paint.Align.LEFT; text.textSize = H * 0.04f
        c.drawText("$pct%", W * 0.71f, m + H * 0.014f, text)

        val pr = RectF(W * 0.03f, H * 0.03f, W * 0.03f + H * 0.11f, H * 0.14f)
        fill.color = alpha(Color.WHITE, 200)
        val bw = pr.width() * 0.16f
        c.drawRect(pr.left + pr.width() * 0.3f, pr.top + pr.height() * 0.25f, pr.left + pr.width() * 0.3f + bw, pr.bottom - pr.height() * 0.25f, fill)
        c.drawRect(pr.right - pr.width() * 0.3f - bw, pr.top + pr.height() * 0.25f, pr.right - pr.width() * 0.3f, pr.bottom - pr.height() * 0.25f, fill)
        if (!paused) buttons += Button(RectF(0f, 0f, pr.right + H * 0.05f, pr.bottom + H * 0.05f)) { pause() }

        if (paused) drawPause(c)
    }

    private fun playerColor() = prog.colors.getOrNull(prog.colorIndex)?.first ?: Color.WHITE

    private fun drawPlayer(c: Canvas, p: Player, col: Int) {
        val cx = sx(p.x); val cy = sy(p.y)
        val hs = (p.half * s).toFloat()
        c.save()
        val sk = skins[p.mode.label]
        when (p.mode) {
            Mode.GLIDE -> c.rotate((-p.vy * 3.5).toFloat() * (if (p.g == 1) 1 else 1), cx, cy)
            Mode.ZIG -> c.rotate(if ((p.vy > 0)) -45f else 45f, cx, cy)
            else -> c.rotate(p.rot.toFloat(), cx, cy)
        }
        if (p.g == -1 && p.mode != Mode.ROLL) c.scale(1f, -1f, cx, cy)
        if (sk != null) {
            rect.set(cx - hs, cy - hs, cx + hs, cy + hs)
            c.drawBitmap(sk, null, rect, bmp)
            c.restore(); return
        }
        fill.color = col; line.color = col
        when (p.mode) {
            Mode.HOP -> c.drawRect(cx - hs, cy - hs, cx + hs, cy + hs, fill)
            Mode.STOMP -> {
                c.drawRect(cx - hs, cy - hs, cx + hs, cy + hs * 0.4f, fill)
                line.strokeWidth = s * 0.1f
                c.drawLine(cx - hs * 0.5f, cy + hs * 0.4f, cx - hs * 0.5f, cy + hs, line)
                c.drawLine(cx + hs * 0.5f, cy + hs * 0.4f, cx + hs * 0.5f, cy + hs, line)
            }
            Mode.GLIDE -> {
                path.reset(); path.moveTo(cx + hs * 1.2f, cy); path.lineTo(cx - hs, cy - hs * 0.8f); path.lineTo(cx - hs * 0.5f, cy); path.lineTo(cx - hs, cy + hs * 0.8f); path.close()
                c.drawPath(path, fill)
            }
            Mode.ROLL -> {
                c.drawCircle(cx, cy, hs, fill)
                line.color = alpha(Color.BLACK, 120); line.strokeWidth = s * 0.08f
                c.drawLine(cx - hs * 0.7f, cy, cx + hs * 0.7f, cy, line)
            }
            Mode.BOUNCE -> {
                line.strokeWidth = s * 0.1f
                rect.set(cx - hs, cy - hs * 0.6f, cx + hs, cy + hs * 0.6f)
                c.drawRoundRect(rect, hs * 0.5f, hs * 0.5f, line)
                c.drawCircle(cx, cy, hs * 0.25f, fill)
            }
            Mode.ZIG -> {
                path.reset(); path.moveTo(cx + hs * 1.6f, cy); path.lineTo(cx - hs, cy - hs); path.lineTo(cx - hs, cy + hs); path.close()
                c.drawPath(path, fill)
            }
            Mode.SNAP -> {
                line.strokeWidth = s * 0.13f
                c.drawRect(cx - hs * 0.85f, cy - hs * 0.85f, cx + hs * 0.85f, cy + hs * 0.85f, line)
                c.drawRect(cx - hs * 0.3f, cy - hs * 0.3f, cx + hs * 0.3f, cy + hs * 0.3f, fill)
            }
            Mode.SWING -> {
                line.strokeWidth = s * 0.12f
                c.drawCircle(cx, cy, hs * 0.85f, line)
                c.drawCircle(cx, cy - hs * 0.35f, hs * 0.22f, fill)
            }
        }
        c.restore()
    }

    private fun drawPause(c: Canvas) {
        fill.color = alpha(Color.BLACK, 170)
        c.drawRect(0f, 0f, W, H, fill)
        val r = run ?: return
        bold.textAlign = Paint.Align.CENTER; bold.textSize = H * 0.08f
        c.drawText(r.name, W / 2, H * 0.24f, bold)
        text.textAlign = Paint.Align.CENTER; text.textSize = H * 0.045f
        val best = prog.best(r.id); val pbest = prog.practiceBest(r.id)
        c.drawText("best $best%   practice $pbest%", W / 2, H * 0.33f, text)
        val bw = W * 0.2f; val bh = H * 0.13f; val y = H * 0.48f
        button(c, W / 2 - bw * 1.6f, y, bw, bh, "resume") { resume() }
        button(c, W / 2 + bw * 0.6f - bw * 0.0f, y, bw, bh, "restart") { restart() }
        button(c, W / 2 - bw * 1.6f, y + bh * 1.35f, bw, bh, if (practice) "practice: on" else "practice: off") {
            practice = !practice
            checkpoints.clear(); pendingCp = null
            restart()
        }
        button(c, W / 2 + bw * 0.6f, y + bh * 1.35f, bw, bh, "quit") { quitToMenu() }
    }

    // ---------- menus ----------

    private fun button(c: Canvas, x: Float, y: Float, w: Float, h: Float, label: String, accent: Int = Color.WHITE, filled: Boolean = false, action: () -> Unit) {
        val r = RectF(x, y, x + w, y + h)
        if (filled) { fill.color = accent; c.drawRoundRect(r, h * 0.18f, h * 0.18f, fill) }
        line.color = accent; line.strokeWidth = H * 0.005f
        c.drawRoundRect(r, h * 0.18f, h * 0.18f, line)
        text.textAlign = Paint.Align.CENTER; text.textSize = h * 0.42f
        text.color = if (filled) Color.BLACK else Color.WHITE
        c.drawText(label, r.centerX(), r.centerY() + h * 0.15f, text)
        text.color = Color.WHITE
        buttons += Button(r, action)
    }

    private fun backButton(c: Canvas) {
        button(c, W * 0.04f, H * 0.05f, W * 0.1f, H * 0.11f, "back") { screen = Screen.MENU }
    }

    private fun beatsLabel(c: Canvas) {
        text.textAlign = Paint.Align.RIGHT; text.textSize = H * 0.05f
        c.drawText("${prog.beats} beats", W * 0.96f, H * 0.12f, text)
    }

    private fun menuBackdrop(c: Canvas, bg: Int, accent: Int) {
        c.drawColor(bg)
        // a slow line of floor and some drifting squares, nothing else
        val gy = H * 0.86f
        line.color = alpha(Color.WHITE, 120); line.strokeWidth = H * 0.004f
        c.drawLine(0f, gy, W, gy, line)
        for (i in 0 until 9) {
            val speed = 0.03f + (i % 4) * 0.015f
            val x = ((i * 0.137f + menuT.toFloat() * speed) % 1.2f - 0.1f) * W
            val y = H * (0.15f + ((i * 37) % 60) / 100f)
            val sz = H * (0.02f + (i % 3) * 0.012f)
            fill.color = alpha(if (i % 3 == 0) accent else Color.WHITE, 40)
            c.save(); c.rotate((menuT * 20 * (if (i % 2 == 0) 1 else -1)).toFloat(), x, y)
            c.drawRect(x - sz, y - sz, x + sz, y + sz, fill)
            c.restore()
        }
        // a little square hopping along the floor
        val t = (menuT % 1.2) / 1.2
        val hop = (sin(t * Math.PI) * H * 0.12).toFloat()
        val px = W * 0.5f + ((menuT * 0.05) % 1.0 - 0.5).toFloat() * 0f
        val sz = H * 0.035f
        fill.color = playerColor()
        c.save(); c.rotate((t * -180).toFloat(), px, gy - sz - hop)
        c.drawRect(px - sz, gy - 2 * sz - hop, px + sz, gy - hop, fill)
        c.restore()
    }

    private fun drawMenu(c: Canvas) {
        menuBackdrop(c, 0xFF101217.toInt(), 0xFFFFE27A.toInt())
        text.textAlign = Paint.Align.CENTER; text.textSize = H * 0.13f
        text.letterSpacing = 0.08f
        c.drawText("forever beats", W / 2, H * 0.26f, text)
        text.letterSpacing = 0f
        beatsLabel(c)
        val bw = W * 0.22f; val bh = H * 0.12f; val gap = W * 0.02f
        val x0 = W / 2 - bw - gap / 2
        button(c, x0, H * 0.38f, bw, bh, "levels") { screen = Screen.LEVELS }
        button(c, x0 + bw + gap, H * 0.38f, bw, bh, "skins") { skins.reload(); screen = Screen.SKINS }
        button(c, x0, H * 0.38f + bh * 1.3f, bw, bh, "daily") { screen = Screen.DAILY }
        button(c, x0 + bw + gap, H * 0.38f + bh * 1.3f, bw, bh, "hourly") { screen = Screen.HOURLY }
        val st = prog.streak
        if (st > 0) {
            text.textAlign = Paint.Align.LEFT; text.textSize = H * 0.045f
            c.drawText("daily streak $st", W * 0.04f, H * 0.12f, text)
        }
    }

    private fun drawLevels(c: Canvas) {
        val def = Levels.MAIN[levelIndex]
        menuBackdrop(c, def.bg, def.accent)
        backButton(c)
        beatsLabel(c)
        text.textAlign = Paint.Align.CENTER
        text.textSize = H * if (def.name.length > 16) 0.075f else 0.11f
        c.drawText(def.name, W / 2, H * 0.3f, text)
        bold.textAlign = Paint.Align.CENTER; bold.textSize = H * 0.045f; bold.color = def.accent
        c.drawText("${def.rating}  ·  ${def.stars}", W / 2, H * 0.39f, bold)
        bold.color = Color.WHITE

        // best bars
        val bx = W * 0.32f; val bwid = W * 0.36f
        for ((i, pair) in listOf("normal" to prog.best(def.id), "practice" to prog.practiceBest(def.id)).withIndex()) {
            val y = H * (0.47f + i * 0.08f)
            line.color = alpha(Color.WHITE, 50); line.strokeWidth = H * 0.018f
            c.drawLine(bx, y, bx + bwid, y, line)
            line.color = if (i == 0) def.accent else alpha(Color.WHITE, 200)
            if (pair.second > 0) c.drawLine(bx, y, bx + bwid * pair.second / 100f, y, line)
            text.textAlign = Paint.Align.RIGHT; text.textSize = H * 0.035f
            c.drawText(pair.first, bx - W * 0.015f, y + H * 0.012f, text)
            text.textAlign = Paint.Align.LEFT
            c.drawText("${pair.second}%", bx + bwid + W * 0.015f, y + H * 0.012f, text)
        }
        text.textAlign = Paint.Align.CENTER; text.textSize = H * 0.035f
        c.drawText("${prog.attempts(def.id)} attempts", W / 2, H * 0.66f, text)

        val bh = H * 0.13f
        button(c, W * 0.05f, H * 0.42f, W * 0.08f, bh, "<") { levelIndex = (levelIndex + Levels.MAIN.size - 1) % Levels.MAIN.size }
        button(c, W * 0.87f, H * 0.42f, W * 0.08f, bh, ">") { levelIndex = (levelIndex + 1) % Levels.MAIN.size }
        button(c, W / 2 - W * 0.21f, H * 0.72f, W * 0.2f, bh, "play", def.accent, true) { start(Run.Main(def), false) }
        button(c, W / 2 + W * 0.01f, H * 0.72f, W * 0.2f, bh, "practice") { start(Run.Main(def), true) }

        // page dots
        for (i in Levels.MAIN.indices) {
            fill.color = if (i == levelIndex) Color.WHITE else alpha(Color.WHITE, 70)
            c.drawCircle(W / 2 + (i - (Levels.MAIN.size - 1) / 2f) * H * 0.04f, H * 0.93f, H * 0.008f, fill)
        }
    }

    private fun drawEndless(c: Canvas, kind: String) {
        val daily = kind == "daily"
        val key = if (daily) prog.dailyKey() else prog.hourlyKey()
        val count = if (daily) Endless.DAILY else Endless.HOURLY
        menuBackdrop(c, 0xFF111418.toInt(), 0xFF8CF0C8.toInt())
        backButton(c)
        beatsLabel(c)
        text.textAlign = Paint.Align.CENTER; text.textSize = H * 0.08f
        c.drawText(kind, W / 2, H * 0.14f, text)
        val cal = Calendar.getInstance()
        val left = if (daily) {
            val mins = (23 - cal.get(Calendar.HOUR_OF_DAY)) * 60 + (59 - cal.get(Calendar.MINUTE))
            "new levels in ${mins / 60}h ${mins % 60}m"
        } else "new levels in ${59 - cal.get(Calendar.MINUTE)}m"
        text.textSize = H * 0.035f
        val done = (0 until count).count { prog.endlessDone(kind, key, it) }
        val bonus = if (daily) 100 else 40
        c.drawText("$left   ·   $done/$count done   ·   finish all for +$bonus", W / 2, H * 0.21f, text)

        val rowH = H * (if (daily) 0.11f else 0.14f)
        val top = H * 0.27f
        for (i in 0 until count) {
            val spec = if (daily) Endless.daily(key, i) else Endless.hourly(key, i)
            val y = top + i * rowH * 1.12f
            val r = RectF(W * 0.2f, y, W * 0.8f, y + rowH)
            val isDone = prog.endlessDone(kind, key, i)
            fill.color = alpha(spec.accent, if (isDone) 70 else 25)
            c.drawRoundRect(r, rowH * 0.2f, rowH * 0.2f, fill)
            line.color = alpha(spec.accent, 200); line.strokeWidth = H * 0.004f
            c.drawRoundRect(r, rowH * 0.2f, rowH * 0.2f, line)
            text.textAlign = Paint.Align.LEFT; text.textSize = rowH * 0.38f
            c.drawText(spec.name, r.left + rowH * 0.4f, r.centerY() + rowH * 0.13f, text)
            text.textAlign = Paint.Align.CENTER
            c.drawText(diffName(spec.diff), r.centerX(), r.centerY() + rowH * 0.13f, text)
            text.textAlign = Paint.Align.RIGHT
            c.drawText(if (isDone) "done" else "${prog.endlessBest(kind, key, i)}%", r.right - rowH * 0.4f, r.centerY() + rowH * 0.13f, text)
            buttons += Button(r) { start(Run.End(kind, key, i, spec), false) }
        }
    }

    private fun diffName(d: Double) = when {
        d < 2.5 -> "easy"; d < 4.5 -> "normal"; d < 6.5 -> "hard"; d < 8.5 -> "harder"; else -> "insane"
    }

    private fun drawSkins(c: Canvas) {
        menuBackdrop(c, 0xFF121214.toInt(), Color.WHITE)
        backButton(c)
        beatsLabel(c)
        text.textAlign = Paint.Align.CENTER; text.textSize = H * 0.08f
        c.drawText("skins", W / 2, H * 0.14f, text)

        // preview of every mode in the chosen colour
        val pc = playerColor()
        val modes = Mode.values()
        val preview = Player()
        for ((i, m) in modes.withIndex()) {
            preview.mode = m; preview.rot = 0.0; preview.vy = 0.0; preview.g = 1
            val wx = W * (0.2f + i * 0.6f / (modes.size - 1))
            camX = 0.0
            val px = wx / s; val py = (H - H * 0.32f) / s - 1.6
            preview.x = px.toDouble(); preview.y = py
            drawPlayer(c, preview, pc)
            text.textSize = H * 0.03f; text.textAlign = Paint.Align.CENTER
            c.drawText(m.label, wx, H * 0.38f, text)
        }

        val cols = prog.colors.size
        val sw = H * 0.12f
        val gap = W * 0.015f
        val total = cols * sw + (cols - 1) * gap
        var x = (W - total) / 2
        val y = H * 0.5f
        for (i in 0 until cols) {
            val (color, cost) = prog.colors[i]
            val r = RectF(x, y, x + sw, y + sw)
            fill.color = color
            c.drawRoundRect(r, sw * 0.15f, sw * 0.15f, fill)
            line.color = if (i == prog.colorIndex) Color.WHITE else alpha(Color.WHITE, 60)
            line.strokeWidth = if (i == prog.colorIndex) H * 0.008f else H * 0.003f
            c.drawRoundRect(r, sw * 0.15f, sw * 0.15f, line)
            text.textSize = H * 0.032f; text.textAlign = Paint.Align.CENTER
            c.drawText(if (prog.owns(i)) (if (i == prog.colorIndex) "on" else "") else "$cost", r.centerX(), r.bottom + H * 0.05f, text)
            buttons += Button(r) {
                if (prog.owns(i)) prog.colorIndex = i
                else if (prog.buy(i)) { prog.colorIndex = i; showToast("unlocked") }
                else showToast("need $cost beats")
            }
            x += sw + gap
        }
        button(c, W / 2 - W * 0.1f, H * 0.74f, W * 0.2f, H * 0.11f, if (prog.trail) "trail: on" else "trail: off") { prog.trail = !prog.trail }
        text.textSize = H * 0.028f; text.textAlign = Paint.Align.CENTER; text.color = alpha(Color.WHITE, 150)
        c.drawText(if (skins.count > 0) "${skins.count} custom textures loaded" else "custom textures: put pngs in Android/data/app.foreverbeats/files/skins", W / 2, H * 0.94f, text)
        text.color = Color.WHITE
    }

    private fun drawResult(c: Canvas) {
        val r = run ?: return
        menuBackdrop(c, r.bg, r.accent)
        text.textAlign = Paint.Align.CENTER; text.textSize = H * 0.12f
        c.drawText(if (practice) "practice done" else "complete", W / 2, H * 0.3f, text)
        text.textSize = H * 0.055f
        c.drawText(r.name, W / 2, H * 0.4f, text)
        text.textSize = H * 0.04f
        c.drawText("$attempt ${if (attempt == 1) "attempt" else "attempts"}", W / 2, H * 0.48f, text)
        resultMsg?.let {
            bold.textAlign = Paint.Align.CENTER; bold.textSize = H * 0.05f; bold.color = r.accent
            c.drawText(it, W / 2, H * 0.57f, bold); bold.color = Color.WHITE
        }
        val bh = H * 0.13f
        button(c, W / 2 - W * 0.21f, H * 0.66f, W * 0.2f, bh, "again", r.accent, true) { start(r, practice) }
        button(c, W / 2 + W * 0.01f, H * 0.66f, W * 0.2f, bh, "back") { quitToMenu() }
    }
}
