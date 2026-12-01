package com.deragade.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.deragade.game.logic.Beam
import com.deragade.game.logic.Blast
import com.deragade.game.logic.Box
import com.deragade.game.logic.Game
import com.deragade.game.logic.Kind
import com.deragade.game.logic.LANES
import com.deragade.game.logic.LANE_W
import com.deragade.game.logic.Laser
import com.deragade.game.logic.Power
import com.deragade.game.logic.RunKind
import com.deragade.game.logic.Shot
import com.deragade.game.logic.State
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/** draws the arena, the player and the in-run hud. menus live in [Ui]. */
class Renderer(private val g: Game) {
    var w = 1f; private set
    var h = 1f; private set
    var s = 1f; private set          // px per world unit
    var padTop = 1f
        private set

    val bg = Color.rgb(9, 8, 18)
    val cyan = Color.rgb(34, 229, 255)
    val pink = Color.rgb(255, 46, 110)
    val yellow = Color.rgb(255, 242, 122)
    val green = Color.rgb(124, 255, 90)
    private val orange = Color.rgb(255, 159, 28)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val darkPaint = Paint()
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

    fun alpha(c: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun draw(c: Canvas, dt: Double, pads: BooleanArray, showGame: Boolean) {
        c.drawColor(bg)
        val beat = g.beat
        val frac = (beat - floor(beat)).toFloat()
        val pulse = (1 - frac).let { it * it }
        val accent = g.mode?.color ?: cyan

        c.save()
        if (g.shake > 0) c.translate((rnd.nextFloat() - 0.5f) * g.shake.toFloat() * 2, (rnd.nextFloat() - 0.5f) * g.shake.toFloat() * 2)

        drawLanes(c, beat, pulse, accent, showGame)
        if (showGame && g.state != State.MENU) {
            drawHazards(c, beat, false)
            drawPickups(c, beat)
            drawDecoys(c, beat)
            drawSwarm(c)
            drawSlasher(c, beat)
            if (g.dark) {
                drawDark(c, pulse)
                drawHazards(c, beat, true)
            }
            if (g.state != State.DEAD) drawPlayer(c, beat)
        }
        drawParts(c, dt)
        c.restore()

        if (g.hurtT > 0 && showGame) {
            stroke.color = alpha(pink, (g.hurtT * 0.9).toFloat()); stroke.strokeWidth = s * 0.05f
            c.drawRect(0f, 0f, w, padTop, stroke)
        }
        if (showGame) {
            drawPads(c, pads, pulse, accent)
            if (g.inRun) drawHud(c, accent)
        }
    }

    // ------------------------------------------------------------ arena

    private fun drawLanes(c: Canvas, beat: Double, pulse: Float, accent: Int, game: Boolean) {
        val laneW = (LANE_W * s).toFloat()
        val bottom = if (game) padTop else h
        for (l in 0 until LANES) {
            val x0 = l * laneW
            when (g.infected[l]) {
                2 -> { fill.color = alpha(green, 0.16f + pulse * 0.08f); c.drawRect(x0, 0f, x0 + laneW, padTop, fill) }
                1 -> { fill.color = alpha(green, if ((beat * 4).toInt() % 2 == 0) 0.14f else 0.03f); c.drawRect(x0, 0f, x0 + laneW, padTop, fill) }
            }
            if (g.jugWarnLane >= 0 && (l == g.jugWarnLane || l == g.jugWarnLane + 1)) {
                fill.color = alpha(orange, if ((beat * 6).toInt() % 2 == 0) 0.22f else 0.06f)
                c.drawRect(x0, 0f, x0 + laneW, padTop, fill)
            }
        }
        stroke.strokeWidth = 2f
        stroke.color = alpha(accent, 0.10f + pulse * 0.12f)
        for (l in 1 until LANES) c.drawLine(l * laneW, 0f, l * laneW, bottom, stroke)
        fill.color = alpha(accent, 0.05f)
        val by = (1 - pulse) * bottom
        c.drawRect(0f, by, w, by + 3f, fill)
    }

    private fun drawDark(c: Canvas, pulse: Float) {
        // pitch black except a small light around you, and the whole arena flashes on each beat
        val a = (0.97f - pulse * 0.75f).coerceIn(0f, 1f)
        val p = g.player
        val dark = Color.argb((a * 255).toInt(), 0, 0, 0)
        darkPaint.shader = RadialGradient(X(p.x), Y(p.y), s * 0.22f,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, dark), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, padTop, darkPaint)
    }

    private fun drawHazards(c: Canvas, beat: Double, warningsOnly: Boolean) {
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
                } else if (hz.active(beat) && !warningsOnly) {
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
            is Laser -> {
                val x0 = X(hz.ax); val y0 = Y(hz.ay)
                val x1 = X(hz.ax + hz.dx * 3); val y1 = Y(hz.ay + hz.dy * 3)
                val col = Color.rgb(255, 74, 216)
                if (hz.warning(beat)) {
                    val t = ((beat - (hz.start - hz.warn)) / hz.warn).toFloat()
                    stroke.color = alpha(col, if ((beat * 8).toInt() % 2 == 0) 0.25f + t * 0.5f else 0.12f)
                    stroke.strokeWidth = 2f + t * 3f
                    c.drawLine(x0, y0, x1, y1, stroke)
                } else if (hz.active(beat) && !warningsOnly) {
                    stroke.color = alpha(col, 0.35f); stroke.strokeWidth = s * 0.05f
                    c.drawLine(x0, y0, x1, y1, stroke)
                    stroke.color = Color.WHITE; stroke.strokeWidth = s * 0.015f
                    c.drawLine(x0, y0, x1, y1, stroke)
                }
            }
            is Blast -> {
                val x = X(hz.x); val y = Y(hz.y); val r = (hz.r * s).toFloat()
                if (hz.warning(beat)) {
                    val t = ((beat - (hz.start - hz.warn)) / hz.warn).toFloat()
                    fill.color = alpha(orange, 0.06f + t * 0.16f); c.drawCircle(x, y, r, fill)
                    stroke.color = alpha(orange, 0.7f); stroke.strokeWidth = 3f
                    c.drawCircle(x, y, r * (1.6f - t * 0.6f), stroke)
                } else if (hz.active(beat) && !warningsOnly) {
                    fill.color = alpha(orange, 0.5f); c.drawCircle(x, y, r * 1.2f, fill)
                    fill.color = alpha(Color.WHITE, 0.8f); c.drawCircle(x, y, r * 0.7f, fill)
                }
            }
            is Box -> if (!warningsOnly) {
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
            is Shot -> if (!warningsOnly) {
                val x = X(hz.x(beat)); val y = Y(hz.y(beat)); val r = (hz.r * s).toFloat()
                val col = if (hz.kind == Kind.ICE) Color.rgb(170, 240, 255) else pink
                fill.color = alpha(col, 0.3f); c.drawCircle(x, y, r * 1.8f, fill)
                fill.color = col; c.drawCircle(x, y, r, fill)
            }
        }
    }

    private fun drawPickups(c: Canvas, beat: Double) {
        text.textSize = s * 0.04f
        text.textAlign = Paint.Align.CENTER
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

    private fun shard(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        path.reset()
        path.moveTo(x, y - r * 1.3f); path.lineTo(x + r, y); path.lineTo(x, y + r * 1.3f); path.lineTo(x - r, y); path.close()
        fill.color = color
        c.drawPath(path, fill)
    }

    private fun bomb(c: Canvas, x: Float, y: Float, beat: Double) {
        val r = s * 0.022f
        fill.color = Color.rgb(30, 30, 36); c.drawCircle(x, y, r, fill)
        stroke.color = orange; stroke.strokeWidth = 3f; c.drawCircle(x, y, r, stroke)
        fill.color = if ((beat * 8).toInt() % 2 == 0) yellow else orange
        c.drawCircle(x + r * 0.7f, y - r * 1.1f, r * 0.35f, fill)
    }

    private fun drawDecoys(c: Canvas, beat: Double) {
        val r = s * 0.026f
        for ((i, d) in g.decoys.withIndex()) {
            val x = X(d.x); val y = Y(d.y)
            fill.color = alpha(Color.WHITE, 0.08f); c.drawCircle(x, y, r * 2.2f, fill)
            shard(c, x, y, r, Color.rgb(150, 150, 170))
            if (i == g.bombHolder) bomb(c, x, y - r * 2.2f, beat)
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

    /** damage lives on the shard: health ring, cracks, slash scars, red flash. */
    private fun drawPlayer(c: Canvas, beat: Double) {
        val p = g.player
        val x = X(p.x); val y = Y(p.y); val r = (p.r * s).toFloat()
        trail.addLast(x to y)
        while (trail.size > 10) trail.removeFirst()
        trail.forEachIndexed { i, (tx, ty) ->
            fill.color = alpha(yellow, i / trail.size.toFloat() * 0.35f)
            c.drawCircle(tx, ty, r * i / trail.size, fill)
        }
        val hp = g.health.coerceIn(0, Game.MAX_HEALTH)
        val body = when (hp) { 4 -> yellow; 3 -> Color.rgb(255, 214, 90); 2 -> orange; else -> pink }

        // health ring: one arc per segment
        val rr = r * 2.3f
        rect.set(x - rr, y - rr, x + rr, y + rr)
        stroke.strokeWidth = r * 0.35f
        for (i in 0 until Game.MAX_HEALTH) {
            stroke.color = if (i < hp) alpha(cyan, 0.85f) else alpha(Color.WHITE, 0.08f)
            c.drawArc(rect, -90f + i * 90f + 8f, 74f, false, stroke)
        }

        val blink = p.invuln > 0 && (beat * 8).toInt() % 2 == 0
        if (!blink) {
            fill.color = alpha(body, if (p.iframes > 0) 0.5f else 0.22f)
            c.drawCircle(x, y, r * 1.8f, fill)
            val col = when {
                g.hurtT > 0.3 -> Color.WHITE
                p.iframes > 0 -> Color.WHITE
                else -> body
            }
            shard(c, x, y, r, col)
            // a crack for every lost segment
            stroke.color = Color.argb(220, 20, 10, 20); stroke.strokeWidth = r * 0.14f
            val lost = Game.MAX_HEALTH - hp
            if (lost >= 1) { c.drawLine(x - r * 0.1f, y - r * 1.1f, x + r * 0.25f, y - r * 0.2f, stroke); c.drawLine(x + r * 0.25f, y - r * 0.2f, x - r * 0.15f, y + r * 0.3f, stroke) }
            if (lost >= 2) { c.drawLine(x - r * 0.8f, y, x - r * 0.2f, y + r * 0.15f, stroke); c.drawLine(x - r * 0.2f, y + r * 0.15f, x, y + r * 0.9f, stroke) }
            if (lost >= 3) { c.drawLine(x + r * 0.75f, y + r * 0.1f, x + r * 0.1f, y + r * 0.6f, stroke) }
            // slasher scars
            if (g.slashHits > 0) {
                stroke.color = Color.rgb(255, 46, 74); stroke.strokeWidth = r * 0.22f
                c.drawLine(x - r * 1.2f, y - r * 1.2f, x + r * 1.2f, y + r * 1.2f, stroke)
                if (g.slashHits > 1) c.drawLine(x + r * 1.2f, y - r * 1.2f, x - r * 1.2f, y + r * 1.2f, stroke)
            }
        }
        if (g.hurtT > 0) {
            stroke.color = alpha(pink, (g.hurtT * 1.6).toFloat()); stroke.strokeWidth = 4f
            c.drawCircle(x, y, r * (2.4f + (0.6f - g.hurtT.toFloat()) * 6f), stroke)
        }
        if (g.shield) {
            stroke.color = cyan; stroke.strokeWidth = 4f
            c.drawCircle(x, y, r * 3f, stroke)
        }
        if (g.crown) {
            val cy = y - r * 2.6f
            path.reset()
            path.moveTo(x - r, cy); path.lineTo(x - r, cy - r * 0.8f); path.lineTo(x - r * 0.4f, cy - r * 0.3f)
            path.lineTo(x, cy - r); path.lineTo(x + r * 0.4f, cy - r * 0.3f); path.lineTo(x + r, cy - r * 0.8f); path.lineTo(x + r, cy); path.close()
            fill.color = Color.rgb(255, 194, 58); c.drawPath(path, fill)
        }
        if (g.bombHolder == -1) {
            val bx = x + r * 2.2f; val by = y - r * 2.2f
            bomb(c, bx, by, beat)
            val left = ceil(g.bombFuse - beat).toInt().coerceAtLeast(0)
            text.textAlign = Paint.Align.CENTER
            text.textSize = s * 0.035f; text.color = if (left <= 2) pink else orange
            c.drawText("$left", bx, by - r * 1.4f, text)
        }
        if (p.frozen) {
            fill.color = alpha(Color.rgb(170, 240, 255), 0.55f)
            c.drawRect(x - r * 2, y - r * 2, x + r * 2, y + r * 2, fill)
            text.textAlign = Paint.Align.CENTER
            text.textSize = s * 0.04f; text.color = Color.WHITE
            c.drawText("tap x${p.frozenTaps}", x, y - r * 3.2f, text)
        }
        if (g.judgeT > 0 && g.lastJudge.isNotEmpty()) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = s * 0.045f; text.color = alpha(yellow, (g.judgeT / 0.4).toFloat())
            c.drawText(g.lastJudge, x, y + r * 4.2f, text)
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
        val flipped = g.padsFlipped
        val padForPlayer = if (flipped) LANES - 1 - g.playerLane else g.playerLane
        text.textAlign = Paint.Align.CENTER
        for (l in 0 until LANES) {
            rect.set(l * pw + 8, padTop + 12, (l + 1) * pw - 8, h - 24)
            fill.color = when {
                pads[l] -> alpha(accent, 0.55f)
                l == padForPlayer && g.state == State.PLAY -> alpha(accent, 0.14f)
                else -> alpha(Color.WHITE, 0.04f)
            }
            c.drawRoundRect(rect, 18f, 18f, fill)
            stroke.color = alpha(accent, 0.25f + pulse * 0.5f); stroke.strokeWidth = 3f + pulse * 4f
            c.drawRoundRect(rect, 18f, 18f, stroke)
            if (flipped) {
                text.textSize = s * 0.045f; text.color = alpha(Color.rgb(74, 242, 200), 0.8f)
                c.drawText("${LANES - l}", rect.centerX(), rect.centerY() + text.textSize * 0.35f, text)
            }
        }
        stroke.color = alpha(accent, 0.4f); stroke.strokeWidth = 2f
        c.drawLine(0f, padTop, w, padTop, stroke)
    }

    private fun drawHud(c: Canvas, accent: Int) {
        val top = s * 0.1f
        if (g.state == State.COUNTDOWN) {
            text.textAlign = Paint.Align.CENTER
            text.textSize = s * 0.25f; text.color = alpha(Color.WHITE, 0.8f)
            c.drawText("${g.countdown}", w / 2, padTop * 0.45f, text)
            g.level?.let { l ->
                if (g.kind == RunKind.LEVEL) {
                    text.textSize = s * 0.06f; text.color = accent
                    c.drawText("${l.id + 1}. ${l.name}", w / 2, padTop * 0.25f, text)
                }
            }
            return
        }
        if (g.kind == RunKind.LEVEL) {
            fill.color = alpha(Color.WHITE, 0.08f); c.drawRect(0f, 0f, w, 6f, fill)
            fill.color = accent; c.drawRect(0f, 0f, (w * g.levelProgress).toFloat(), 6f, fill)
        }
        text.textAlign = Paint.Align.LEFT
        text.textSize = s * 0.06f; text.color = Color.WHITE
        c.drawText("${g.score}", s * 0.04f, top, text)
        text.textSize = s * 0.035f; text.color = alpha(Color.WHITE, 0.5f)
        val where = when (g.kind) {
            RunKind.LEVEL -> "${g.modeIndex + 1}/${g.totalModes} "
            RunKind.ENDLESS -> "#${g.modeIndex + 1} "
            RunKind.TUTORIAL -> ""
        }
        c.drawText("$where${g.mode?.name ?: ""}  ${g.bpm.toInt()}bpm", s * 0.04f, top + s * 0.05f, text)
        if (g.combo > 1) { text.color = yellow; c.drawText("x${g.combo}", s * 0.04f, top + s * 0.095f, text) }
        if (g.magnet > 0) { text.color = yellow; c.drawText("magnet ${g.magnet}", s * 0.04f, top + s * 0.14f, text) }
        if (g.cheats.any) { text.color = alpha(pink, 0.7f); c.drawText("cheats on", s * 0.04f, top + s * 0.185f, text) }
        text.textAlign = Paint.Align.CENTER

        if (g.hint.isNotEmpty()) {
            text.textSize = s * 0.042f; text.color = Color.WHITE
            wrap(c, g.hint, w / 2, padTop * 0.3f, w * 0.85f)
        }
        if (g.cardShowing) {
            val m = g.mode
            if (m != null) {
                val t = g.modeBeat.toFloat()
                val a = if (t < 3f) 1f else 1f - (t - 3f)
                fill.color = alpha(Color.BLACK, 0.5f * a)
                c.drawRect(0f, padTop * 0.3f, w, padTop * 0.55f, fill)
                text.textSize = s * 0.12f; text.color = alpha(m.color, a)
                c.drawText(m.name, w / 2, padTop * 0.44f, text)
                text.textSize = s * 0.045f; text.color = alpha(Color.WHITE, 0.8f * a)
                c.drawText(m.tagline, w / 2, padTop * 0.51f, text)
            }
        }
        if (g.slow) {
            fill.color = alpha(Color.rgb(180, 140, 255), 0.08f)
            c.drawRect(0f, 0f, w, padTop, fill)
        }
    }

    /** centered text, wrapped on spaces. */
    fun wrap(c: Canvas, str: String, cx: Float, y0: Float, maxW: Float) {
        var y = y0
        var line = ""
        for (word in str.split(" ")) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (text.measureText(next) > maxW && line.isNotEmpty()) {
                c.drawText(line, cx, y, text); y += text.textSize * 1.3f; line = word
            } else line = next
        }
        if (line.isNotEmpty()) c.drawText(line, cx, y, text)
    }
}
