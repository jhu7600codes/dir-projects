package com.deragade.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import com.deragade.game.logic.Beam
import com.deragade.game.logic.Box
import com.deragade.game.logic.Game
import com.deragade.game.logic.Kind
import com.deragade.game.logic.LANES
import com.deragade.game.logic.LANE_W
import com.deragade.game.logic.Power
import com.deragade.game.logic.Shot
import com.deragade.game.logic.State
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

class Renderer(private val g: Game) {
    private var w = 1f
    private var h = 1f
    private var s = 1f          // px per world unit
    var padTop = 1f
        private set

    private val bg = Color.rgb(9, 8, 18)
    private val cyan = Color.rgb(34, 229, 255)
    private val pink = Color.rgb(255, 46, 110)
    private val yellow = Color.rgb(255, 242, 122)
    private val green = Color.rgb(124, 255, 90)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()
    private val rnd = Random(1)

    private class Part(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val max: Float, val color: Int)
    private val parts = ArrayList<Part>()
    private val trail = ArrayDeque<Pair<Float, Float>>()

    fun layout(width: Int, height: Int) {
        w = width.toFloat()
        h = height.toFloat()
        s = w
        padTop = h * 0.8f
        g.aspect = (padTop / s).toDouble()
    }

    private fun X(x: Double) = (x * s).toFloat()
    private fun Y(y: Double) = (y * s).toFloat()

    private fun alpha(c: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun draw(c: Canvas, dt: Double, pads: BooleanArray) {
        c.drawColor(bg)
        val beat = g.beat
        val frac = (beat - floor(beat)).toFloat()
        val pulse = (1 - frac).let { it * it }
        val accent = g.mode?.color ?: cyan

        c.save()
        if (g.shake > 0) c.translate((rnd.nextFloat() - 0.5f) * g.shake.toFloat() * 2, (rnd.nextFloat() - 0.5f) * g.shake.toFloat() * 2)

        drawLanes(c, beat, pulse, accent)
        if (g.state == State.PLAY || g.state == State.COUNTDOWN || g.state == State.DEAD) {
            drawHazards(c, beat)
            drawPickups(c, beat)
            drawSwarm(c)
            drawSlasher(c, beat)
            if (g.state != State.DEAD) drawPlayer(c, dt, beat)
        }
        drawParts(c, dt)
        c.restore()

        drawPads(c, pads, pulse, accent)
        drawHud(c, beat, accent)
    }

    // ------------------------------------------------------------ arena

    private fun drawLanes(c: Canvas, beat: Double, pulse: Float, accent: Int) {
        val laneW = (LANE_W * s).toFloat()
        for (l in 0 until LANES) {
            val x0 = l * laneW
            when (g.infected[l]) {
                2 -> { fill.color = alpha(green, 0.16f + pulse * 0.08f); c.drawRect(x0, 0f, x0 + laneW, padTop, fill) }
                1 -> { fill.color = alpha(green, if ((beat * 4).toInt() % 2 == 0) 0.14f else 0.03f); c.drawRect(x0, 0f, x0 + laneW, padTop, fill) }
            }
            if (g.jugWarnLane >= 0 && (l == g.jugWarnLane || l == g.jugWarnLane + 1)) {
                fill.color = alpha(Color.rgb(255, 122, 46), if ((beat * 6).toInt() % 2 == 0) 0.22f else 0.06f)
                c.drawRect(x0, 0f, x0 + laneW, padTop, fill)
            }
        }
        stroke.strokeWidth = 2f
        stroke.color = alpha(accent, 0.10f + pulse * 0.12f)
        for (l in 1 until LANES) c.drawLine(l * laneW, 0f, l * laneW, padTop, stroke)
        // beat line sweeping down the arena
        fill.color = alpha(accent, 0.05f)
        val by = (1 - pulse) * padTop
        c.drawRect(0f, by, w, by + 3f, fill)
    }

    private fun drawHazards(c: Canvas, beat: Double) {
        for (hz in g.hazards) when (hz) {
            is Beam -> {
                val x0 = X(hz.lane * LANE_W)
                val x1 = X((hz.lane + 1) * LANE_W)
                val col = if (hz.kind == Kind.SLASH) Color.rgb(255, 60, 80) else pink
                if (hz.warning(beat)) {
                    val t = ((beat - (hz.start - hz.warn)) / hz.warn).toFloat()
                    fill.color = alpha(col, 0.08f + 0.22f * t)
                    c.drawRect(x0, 0f, x1, padTop, fill)
                    stroke.color = alpha(col, 0.6f); stroke.strokeWidth = 3f
                    val inset = (1 - t) * (x1 - x0) * 0.45f
                    c.drawRect(x0 + inset, 0f, x1 - inset, padTop, stroke)
                } else if (hz.active(beat)) {
                    fill.color = alpha(col, 0.35f)
                    c.drawRect(x0 - 6, 0f, x1 + 6, padTop, fill)
                    fill.color = col
                    c.drawRect(x0 + 4, 0f, x1 - 4, padTop, fill)
                    if (hz.kind == Kind.SLASH) {
                        stroke.color = Color.WHITE; stroke.strokeWidth = 6f
                        c.drawLine(x0, 0f, x1, padTop, stroke)
                    }
                }
            }
            is Box -> {
                val y = hz.y(beat)
                rect.set(X(hz.x), Y(y), X(hz.x + hz.w), Y(y + hz.h))
                if (hz.kind == Kind.RAM) {
                    fill.color = Color.rgb(120, 20, 10); c.drawRect(rect, fill)
                    stroke.color = Color.rgb(255, 122, 46); stroke.strokeWidth = 8f; c.drawRect(rect, stroke)
                    fill.color = Color.rgb(255, 122, 46)
                    c.drawCircle(rect.centerX() - rect.width() * 0.2f, rect.bottom - rect.height() * 0.2f, s * 0.025f, fill)
                    c.drawCircle(rect.centerX() + rect.width() * 0.2f, rect.bottom - rect.height() * 0.2f, s * 0.025f, fill)
                } else {
                    fill.color = alpha(pink, 0.3f)
                    c.drawRect(rect.left - 5, rect.top - 5, rect.right + 5, rect.bottom + 5, fill)
                    fill.color = pink
                    c.drawRect(rect, fill)
                }
            }
            is Shot -> {
                val x = X(hz.x(beat)); val y = Y(hz.y(beat)); val r = (hz.r * s).toFloat()
                val col = if (hz.kind == Kind.ICE) Color.rgb(170, 240, 255) else pink
                fill.color = alpha(col, 0.3f); c.drawCircle(x, y, r * 1.8f, fill)
                fill.color = col; c.drawCircle(x, y, r, fill)
            }
        }
    }

    private fun drawPickups(c: Canvas, beat: Double) {
        text.textSize = s * 0.04f
        for (p in g.pickups) {
            val left = p.spawn + p.life - beat
            if (left < 2 && (beat * 8).toInt() % 2 == 0) continue
            val x = X(p.x); val y = Y(p.y)
            val r = s * 0.035f * (1 + 0.1f * sin(beat * PI * 2).toFloat())
            val (col, label) = when (p.type) {
                Power.SHIELD -> cyan to "S"
                Power.SLOWMO -> Color.rgb(180, 140, 255) to "~"
                Power.MAGNET -> yellow to "M"
                Power.CURE -> green to "+"
            }
            fill.color = alpha(col, 0.25f); c.drawCircle(x, y, r * 1.6f, fill)
            stroke.color = col; stroke.strokeWidth = 4f; c.drawCircle(x, y, r, stroke)
            text.color = col; c.drawText(label, x, y + text.textSize * 0.35f, text)
        }
    }

    private fun drawSwarm(c: Canvas) {
        val col = Color.rgb(255, 194, 58)
        for (b in g.swarm) {
            val x = X(b.x); val y = Y(b.y); val r = s * 0.02f
            val a = kotlin.math.atan2(b.vy, b.vx)
            path.reset()
            path.moveTo(x + cos(a).toFloat() * r * 1.4f, y + sin(a).toFloat() * r * 1.4f)
            path.lineTo(x + cos(a + 2.4).toFloat() * r, y + sin(a + 2.4).toFloat() * r)
            path.lineTo(x + cos(a - 2.4).toFloat() * r, y + sin(a - 2.4).toFloat() * r)
            path.close()
            fill.color = alpha(col, 0.3f); c.drawCircle(x, y, r * 1.6f, fill)
            fill.color = col; c.drawPath(path, fill)
        }
    }

    private fun drawSlasher(c: Canvas, beat: Double) {
        val sl = g.slasher ?: return
        val x = X(sl.x); val y = Y(sl.y); val r = s * 0.05f
        val spin = (beat * PI).toFloat()
        stroke.color = Color.rgb(255, 46, 74); stroke.strokeWidth = 7f
        for (k in 0 until 2) {
            val a = spin + k * PI.toFloat() / 2
            c.drawLine(x - cos(a) * r, y - sin(a) * r, x + cos(a) * r, y + sin(a) * r, stroke)
        }
        fill.color = Color.WHITE; c.drawCircle(x, y, r * 0.22f, fill)
    }

    private fun drawPlayer(c: Canvas, dt: Double, beat: Double) {
        val p = g.player
        val x = X(p.x); val y = Y(p.y); val r = (p.r * s).toFloat()
        trail.addLast(x to y)
        while (trail.size > 10) trail.removeFirst()
        trail.forEachIndexed { i, (tx, ty) ->
            fill.color = alpha(yellow, i / trail.size.toFloat() * 0.35f)
            c.drawCircle(tx, ty, r * i / trail.size, fill)
        }
        val blink = p.invuln > 0 && (beat * 8).toInt() % 2 == 0
        if (!blink) {
            fill.color = alpha(yellow, if (p.iframes > 0) 0.5f else 0.25f)
            c.drawCircle(x, y, r * 2f, fill)
            path.reset()
            path.moveTo(x, y - r * 1.3f); path.lineTo(x + r, y); path.lineTo(x, y + r * 1.3f); path.lineTo(x - r, y); path.close()
            fill.color = if (p.iframes > 0) Color.WHITE else yellow
            c.drawPath(path, fill)
        }
        if (g.shield) {
            stroke.color = cyan; stroke.strokeWidth = 4f
            c.drawCircle(x, y, r * 2.2f, stroke)
        }
        if (g.crown) {
            val cy = y - r * 2.2f
            path.reset()
            path.moveTo(x - r, cy); path.lineTo(x - r, cy - r * 0.8f); path.lineTo(x - r * 0.4f, cy - r * 0.3f)
            path.lineTo(x, cy - r); path.lineTo(x + r * 0.4f, cy - r * 0.3f); path.lineTo(x + r, cy - r * 0.8f); path.lineTo(x + r, cy); path.close()
            fill.color = Color.rgb(255, 194, 58); c.drawPath(path, fill)
        }
        if (p.frozen) {
            fill.color = alpha(Color.rgb(170, 240, 255), 0.55f)
            c.drawRect(x - r * 2, y - r * 2, x + r * 2, y + r * 2, fill)
            text.textSize = s * 0.04f; text.color = Color.WHITE
            c.drawText("tap x${p.frozenTaps}", x, y - r * 3f, text)
        }
    }

    private fun drawParts(c: Canvas, dt: Double) {
        for (b in g.bursts) repeat(b.count) {
            val a = rnd.nextDouble() * PI * 2
            val v = (0.2 + rnd.nextDouble() * 0.8) * b.power * s
            parts += Part(X(b.x), Y(b.y), (cos(a) * v).toFloat(), (sin(a) * v).toFloat(), 0.3f + rnd.nextFloat() * 0.4f, 0.7f, b.color)
        }
        g.bursts.clear()
        val d = dt.toFloat()
        val it = parts.iterator()
        while (it.hasNext()) {
            val q = it.next()
            q.x += q.vx * d; q.y += q.vy * d
            q.vx *= 0.92f; q.vy *= 0.92f
            q.life -= d
            if (q.life <= 0) { it.remove(); continue }
            fill.color = alpha(q.color, q.life / q.max)
            c.drawRect(q.x - 4, q.y - 4, q.x + 4, q.y + 4, fill)
        }
    }

    // ------------------------------------------------------------ pads + hud

    private fun drawPads(c: Canvas, pads: BooleanArray, pulse: Float, accent: Int) {
        fill.color = Color.rgb(14, 12, 26)
        c.drawRect(0f, padTop, w, h, fill)
        val pw = w / LANES
        val playerLane = g.playerLane
        for (l in 0 until LANES) {
            rect.set(l * pw + 8, padTop + 12, (l + 1) * pw - 8, h - 24)
            fill.color = when {
                pads[l] -> alpha(accent, 0.55f)
                l == playerLane && g.state == State.PLAY -> alpha(accent, 0.14f)
                else -> alpha(Color.WHITE, 0.04f)
            }
            c.drawRoundRect(rect, 18f, 18f, fill)
            stroke.color = alpha(accent, 0.25f + pulse * 0.5f); stroke.strokeWidth = 3f + pulse * 4f
            c.drawRoundRect(rect, 18f, 18f, stroke)
        }
        stroke.color = alpha(accent, 0.4f); stroke.strokeWidth = 2f
        c.drawLine(0f, padTop, w, padTop, stroke)
    }

    private fun drawHud(c: Canvas, beat: Double, accent: Int) {
        val top = s * 0.1f
        when (g.state) {
            State.MENU -> {
                title(c, "deragade", s * 0.13f, padTop * 0.38f, Color.WHITE)
                text.textSize = s * 0.038f; text.color = alpha(Color.WHITE, 0.6f)
                c.drawText("drag up here to move", w / 2, padTop * 0.5f, text)
                c.drawText("tap the pads to dash. on the beat = perfect", w / 2, padTop * 0.5f + s * 0.06f, text)
                text.color = yellow
                if ((beat * 2).toInt() % 2 == 0) c.drawText("tap to start", w / 2, padTop * 0.7f, text)
                if (g.best > 0) { text.color = alpha(Color.WHITE, 0.5f); c.drawText("best ${g.best}", w / 2, padTop * 0.78f, text) }
            }
            State.COUNTDOWN -> title(c, "${g.countdown}", s * 0.25f, padTop * 0.45f, alpha(Color.WHITE, 0.8f))
            State.DEAD -> {
                title(c, "${g.score}", s * 0.15f, padTop * 0.38f, Color.WHITE)
                text.textSize = s * 0.045f; text.color = alpha(Color.WHITE, 0.6f)
                c.drawText(if (g.score >= g.best && g.score > 0) "new best" else "best ${g.best}", w / 2, padTop * 0.47f, text)
                c.drawText("made it to mode ${g.modeIndex + 1}", w / 2, padTop * 0.53f, text)
                if (g.deadT > 0.8) { text.color = yellow; c.drawText("tap to go again", w / 2, padTop * 0.68f, text) }
            }
            State.PLAY -> {
                text.textAlign = Paint.Align.LEFT
                text.textSize = s * 0.06f; text.color = Color.WHITE
                c.drawText("${g.score}", s * 0.04f, top, text)
                text.textSize = s * 0.035f; text.color = alpha(Color.WHITE, 0.5f)
                c.drawText("${g.mode?.name ?: ""}  ${g.bpm.toInt()}bpm", s * 0.04f, top + s * 0.05f, text)
                if (g.combo > 1) { text.color = yellow; c.drawText("x${g.combo}", s * 0.04f, top + s * 0.095f, text) }
                text.textAlign = Paint.Align.CENTER
                // health segments
                val segW = s * 0.05f
                for (i in 0 until Game.MAX_HEALTH) {
                    val x = w - s * 0.04f - (Game.MAX_HEALTH - i) * (segW + 6)
                    rect.set(x, top - s * 0.045f, x + segW, top - s * 0.01f)
                    fill.color = if (i < g.health) cyan else alpha(Color.WHITE, 0.1f)
                    c.drawRect(rect, fill)
                }
                if (g.slasher != null) {
                    text.textSize = s * 0.045f
                    for (i in 0 until 2) {
                        text.color = if (i < g.slashHits) Color.rgb(255, 46, 74) else alpha(Color.WHITE, 0.15f)
                        c.drawText("x", w - s * 0.2f + i * s * 0.07f, top + s * 0.05f, text)
                    }
                }
                if (g.magnet > 0) { text.textSize = s * 0.032f; text.color = yellow; c.drawText("magnet ${g.magnet}", w - s * 0.16f, top + s * 0.1f, text) }
                if (g.judgeT > 0 && g.lastJudge.isNotEmpty()) {
                    text.textSize = s * 0.05f; text.color = alpha(yellow, (g.judgeT / 0.4).toFloat())
                    c.drawText(g.lastJudge, X(g.player.x), Y(g.player.y) - s * 0.08f, text)
                }
                if (g.cardShowing) {
                    val m = g.mode
                    if (m != null) {
                        val t = g.modeBeat.toFloat()
                        val a = if (t < 3f) 1f else 1f - (t - 3f)
                        fill.color = alpha(Color.BLACK, 0.5f * a)
                        c.drawRect(0f, padTop * 0.3f, w, padTop * 0.55f, fill)
                        title(c, m.name, s * 0.14f, padTop * 0.44f, alpha(m.color, a))
                        text.textSize = s * 0.045f; text.color = alpha(Color.WHITE, 0.8f * a)
                        c.drawText(m.tagline, w / 2, padTop * 0.51f, text)
                    }
                }
                if (g.slow) {
                    fill.color = alpha(Color.rgb(180, 140, 255), 0.08f)
                    c.drawRect(0f, 0f, w, padTop, fill)
                }
            }
        }
    }

    private fun title(c: Canvas, s: String, size: Float, y: Float, color: Int) {
        text.textAlign = Paint.Align.CENTER
        text.textSize = size
        text.color = color
        c.drawText(s, w / 2, y, text)
    }

}
