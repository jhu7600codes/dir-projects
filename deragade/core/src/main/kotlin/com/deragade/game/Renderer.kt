package com.deragade.game

import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Font
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Paint
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import com.deragade.game.logic.Band
import com.deragade.game.logic.Beam
import com.deragade.game.logic.Blast
import com.deragade.game.logic.Box
import com.deragade.game.logic.Cast
import com.deragade.game.logic.Game
import com.deragade.game.logic.Hazard
import com.deragade.game.logic.Pickup
import com.deragade.game.logic.Kind
import com.deragade.game.logic.LANES
import com.deragade.game.logic.LANE_W
import com.deragade.game.logic.Laser
import com.deragade.game.logic.Orb
import com.deragade.game.logic.Power
import com.deragade.game.logic.Ring
import com.deragade.game.logic.RunKind
import com.deragade.game.logic.Shape
import com.deragade.game.logic.Shot
import com.deragade.game.logic.Skin
import com.deragade.game.logic.Skins
import com.deragade.game.logic.Spokes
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
    var skin: Skin = Skins.all[0]

    val bg = Color.rgb(9, 8, 18)
    val cyan = Color.rgb(34, 229, 255)
    val pink = Color.rgb(255, 46, 110)
    val yellow = Color.rgb(255, 242, 122)
    val green = Color.rgb(124, 255, 90)
    private val orange = Color.rgb(255, 159, 28)
    private val laserCol = Color.rgb(255, 74, 216)

    private val fill = Paint()
    private val glow = Paint().apply { additive = true }
    private val stroke = Paint(Paint.Style.STROKE)
    private val text = Paint().apply {
        font = Font.BODY
        textAlign = Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()
    private val rnd = Random(1)

    private class Part(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val max: Float,
                       val color: Int, val size: Float = 4f, val shardPiece: Boolean = false, var rot: Float = 0f)
    private val parts = ArrayList<Part>()
    private val trail = ArrayDeque<Pair<Float, Float>>()
    private var lastSwaps = 0
    private var wipeT = 0f
    private var wasDead = false
    private val stars = Array(60) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), 0.3f + rnd.nextFloat()) }

    /** landscape screens run the arena turned 90 degrees: hazards that "fall" in the logic come from the right */
    var rotated = false; private set
    /** arena size in pixels in world orientation (before the rotation) */
    private var aw = 1f
    private var ah = 1f

    fun layout(width: Int, height: Int) {
        w = width.toFloat()
        h = height.toFloat()
        rotated = w > h
        s = if (rotated) h else w
        aw = s
        ah = if (rotated) w else h
        padTop = h
        g.aspect = (ah / s).toDouble()
    }

    private fun worldBegin(c: Gfx) { c.save(); if (rotated) { c.translate(w, 0f); c.rotate(90f, 0f, 0f) } }
    fun toScreenX(wx: Float, wy: Float) = if (rotated) w - wy else wx
    fun toScreenY(wx: Float, wy: Float) = if (rotated) wx else wy

    // text inside the arena is drawn upright after the world pass, at the right screen spot
    private class WText(val s: String, val x: Float, val y: Float, val dx: Float, val dy: Float, val size: Float, val color: Int)
    private val wtexts = ArrayList<WText>()
    private fun wtext(str: String, x: Float, y: Float, dx: Float, dy: Float, size: Float, color: Int) { wtexts += WText(str, x, y, dx, dy, size, color) }
    private fun flushWorldText(c: Gfx) {
        text.textAlign = Align.CENTER
        for (t in wtexts) {
            text.textSize = t.size; text.color = t.color
            c.drawText(t.s, toScreenX(t.x, t.y) + t.dx, toScreenY(t.x, t.y) + t.dy, text)
        }
        wtexts.clear()
    }

    private fun X(x: Double) = (x * s).toFloat()
    private fun Y(y: Double) = (y * s).toFloat()

    fun alpha(c: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun draw(c: Gfx, dt: Double, showGame: Boolean, idleShard: Boolean = true) {
        c.clear(bg)
        val beat = g.beat
        val frac = (beat - floor(beat)).toFloat()
        val pulse = (1 - frac).let { it * it }
        val accent = g.custom?.accent ?: g.mode?.color ?: cyan
        val inGame = showGame && g.state != State.MENU

        if (g.modeSwaps != lastSwaps) { lastSwaps = g.modeSwaps; wipeT = 1f }
        wipeT = (wipeT - dt.toFloat() * 2.2f).coerceAtLeast(0f)
        if (g.state == State.DEAD && !wasDead) shatter()
        wasDead = g.state == State.DEAD

        c.save()
        if (g.shake > 0) c.translate((rnd.nextFloat() - 0.5f) * g.shake.toFloat() * 2, (rnd.nextFloat() - 0.5f) * g.shake.toFloat() * 2)

        drawBackground(c, beat, pulse, if (inGame) accent else cyan, dt)
        if (inGame) {
            worldBegin(c)
            drawLanes(c, beat, pulse, accent)
            drawHazards(c, beat, afterDark = false)
            drawPickups(c, beat)
            drawDecoys(c, beat)
            drawSwarm(c)
            drawBoss(c, beat)
            drawSlasher(c, beat)
            c.restore()
            if (g.dark) {
                drawDark(c, pulse)
                worldBegin(c); drawHazards(c, beat, afterDark = true); c.restore()
            }
            worldBegin(c)
            if (g.state != State.DEAD) drawPlayer(c, beat)
            drawParts(c, dt)
            c.restore()
            flushWorldText(c)
        } else {
            if (!showGame) drawMenuIdle(c, beat, pulse, idleShard)
            drawParts(c, dt)
        }
        c.restore()

        if (inGame && g.flashT > 0) {
            fill.color = alpha(g.flashColor, (g.flashT * 1.4).toFloat().coerceAtMost(0.6f)); c.drawRect(0f, 0f, w, h, fill)
        }
        if (inGame && g.hurtT > 0) {
            stroke.color = alpha(pink, (g.hurtT * 0.9).toFloat()); stroke.strokeWidth = s * 0.05f
            c.drawRect(0f, 0f, w, h, stroke)
        }
        if (inGame && wipeT > 0) {
            // diagonal wipe in the new mode's color
            val x = (1f - wipeT) * (w * 1.6f) - w * 0.3f
            path.reset()
            path.moveTo(x - s * 0.25f, 0f); path.lineTo(x + s * 0.05f, 0f); path.lineTo(x - s * 0.25f, h); path.lineTo(x - s * 0.55f, h); path.close()
            fill.color = alpha(accent, 0.35f * wipeT); c.drawPath(path, fill)
        }
        if (showGame && g.inRun) drawHud(c, accent)
    }

    // ------------------------------------------------------------ background

    private fun drawBackground(c: Gfx, beat: Double, pulse: Float, accent: Int, dt: Double, force: Int? = null) {
        val style = force ?: g.custom?.background ?: when (g.mode?.musicStyle) {
            "slasher", "juggernaut", "boss" -> 1      // rushing streaks
            "crown", "hot potato" -> 2                 // rings from center
            "freeze", "blackout", "tutorial" -> 3     // starfield
            "infection", "mirror" -> 4                 // hex-ish dot grid
            else -> 0                                  // scrolling grid
        }
        val t = beat.toFloat()
        stroke.strokeWidth = 1.5f
        when (style) {
            0 -> {
                stroke.color = alpha(accent, 0.05f + pulse * 0.05f)
                val step = s * 0.125f
                val off = (t * step * 0.5f) % step
                var y = off - step
                while (y < h) { c.drawLine(0f, y, w, y, stroke); y += step }
            }
            1 -> {
                for (i in stars.indices) {
                    val st = stars[i]
                    val y = ((st[1] + t * 0.25f * st[2]) % 1f) * h
                    stroke.color = alpha(accent, 0.08f * st[2])
                    c.drawLine(st[0] * w, y, st[0] * w, y + s * 0.08f * st[2], stroke)
                }
            }
            2 -> {
                val f = (t % 1f)
                for (k in 0 until 4) {
                    val rr = (k + f) * s * 0.35f
                    stroke.color = alpha(accent, 0.07f * (1 - (k + f) / 4f))
                    c.drawCircle(w / 2, h * 0.45f, rr, stroke)
                }
            }
            3 -> {
                for (st in stars) {
                    val y = ((st[1] + t * 0.03f * st[2]) % 1f) * h
                    fill.color = alpha(Color.WHITE, 0.12f * st[2] + pulse * 0.05f)
                    c.drawCircle(st[0] * w, y, 1.5f + st[2], fill)
                }
            }
            else -> {
                val step = s * 0.1f
                var row = 0
                var y = 0f
                while (y < h) {
                    var x = if (row % 2 == 0) 0f else step / 2
                    while (x < w) {
                        val d = kotlin.math.hypot(x - w / 2, y - h / 2) / h
                        val a = 0.05f + 0.07f * ((sin(t * PI.toFloat() - d * 8f) + 1f) / 2f)
                        fill.color = alpha(accent, a); c.drawCircle(x, y, 2.2f, fill)
                        x += step
                    }
                    y += step * 0.87f; row++
                }
            }
        }
    }

    private fun drawMenuIdle(c: Gfx, beat: Double, pulse: Float, shard: Boolean) {
        // a few soft blocks drift down behind the menu, the shard bobs at the bottom
        val t = beat.toFloat()
        for (i in 0 until 6) {
            val st = stars[i * 7]
            val y = ((st[1] + t * 0.04f * st[2]) % 1.2f - 0.1f) * h
            val size = s * 0.05f * st[2]
            fill.color = alpha(pink, 0.08f)
            c.drawRect(st[0] * w - size, y - size, st[0] * w + size, y + size, fill)
        }
        if (!shard) return
        val r = s * 0.035f
        val x = w / 2 + sin(t * PI.toFloat() / 4) * s * 0.05f
        val y = h * 0.9f + sin(t * PI.toFloat()) * s * 0.01f
        glow.color = alpha(skin.color, 0.18f + pulse * 0.12f); c.drawCircle(x, y, r * 2.6f, glow)
        drawShape(c, x, y, r, skin.color, skin.shape, t * 0.5f)
    }

    // ------------------------------------------------------------ arena

    private fun drawLanes(c: Gfx, beat: Double, pulse: Float, accent: Int) {
        val laneW = (LANE_W * s).toFloat()
        for (l in 0 until LANES) {
            val x0 = l * laneW
            when (g.infected[l]) {
                2 -> { fill.color = alpha(green, 0.16f + pulse * 0.08f); c.drawRect(x0, 0f, x0 + laneW, ah, fill) }
                1 -> { fill.color = alpha(green, if ((beat * 4).toInt() % 2 == 0) 0.14f else 0.03f); c.drawRect(x0, 0f, x0 + laneW, ah, fill) }
            }
        }
        stroke.strokeWidth = 2f
        stroke.color = alpha(accent, 0.08f + pulse * 0.1f)
        for (l in 1 until LANES) c.drawLine(l * laneW, 0f, l * laneW, ah, stroke)
    }

    private fun drawDark(c: Gfx, pulse: Float) {
        // pitch black except a small light around you, and the whole arena flashes on each beat
        val a = (0.95f - pulse * 0.75f).coerceIn(0f, 1f)
        val p = g.player
        c.darkness(toScreenX(X(p.x), Y(p.y)), toScreenY(X(p.x), Y(p.y)), s * 0.24f, a)
    }

    /**
     * [afterDark]: second pass over a blackout. the big telegraphed stuff (beams, bands, lasers,
     * blasts, spokes, rings) is drawn fully so it's always readable, small debris only as faint outlines.
     */
    private fun drawHazards(c: Gfx, beat: Double, afterDark: Boolean, list: List<Hazard> = g.hazards) {
        for (hz in list) when (hz) {
            is Beam -> {
                val x0 = X(hz.lane * LANE_W)
                val x1 = X((hz.lane + 1) * LANE_W)
                val col = if (hz.kind == Kind.SLASH) Color.rgb(255, 60, 80) else pink
                zone(c, x0, 0f, x1, ah, hz.warning(beat), hz.active(beat), beat, hz.start, hz.warn, col, vertical = true)
                if (hz.kind == Kind.SLASH && hz.active(beat)) {
                    stroke.color = Color.WHITE; stroke.strokeWidth = 6f
                    c.drawLine(x0, 0f, x1, ah, stroke)
                }
            }
            is Band -> zone(c, 0f, Y(hz.y0), aw, Y(hz.y0 + hz.h), hz.warning(beat), hz.active(beat), beat, hz.start, hz.warn, pink, vertical = false)
            is Laser -> {
                val x0 = X(hz.ax); val y0 = Y(hz.ay)
                val x1 = X(hz.ax + hz.dx * 3); val y1 = Y(hz.ay + hz.dy * 3)
                if (hz.warning(beat)) {
                    val t = ((beat - (hz.start - hz.warn)) / hz.warn).toFloat()
                    stroke.color = alpha(laserCol, if ((beat * 8).toInt() % 2 == 0) 0.3f + t * 0.5f else 0.15f)
                    stroke.strokeWidth = 2f + t * 3f
                    c.drawLine(x0, y0, x1, y1, stroke)
                    fill.color = alpha(laserCol, 0.6f); c.drawCircle(x0, y0, s * 0.02f, fill)
                } else if (hz.active(beat)) {
                    glow.color = alpha(laserCol, 0.35f); glow.strokeWidth = s * 0.06f; glow.style = Paint.Style.STROKE
                    c.drawLine(x0, y0, x1, y1, glow); glow.style = Paint.Style.FILL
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
                } else if (hz.active(beat)) {
                    glow.color = alpha(orange, 0.5f); c.drawCircle(x, y, r * 1.3f, glow)
                    fill.color = alpha(Color.WHITE, 0.85f); c.drawCircle(x, y, r * 0.7f, fill)
                }
            }
            is Ring -> {
                val rr = (hz.radius(beat) * s).toFloat()
                if (rr > 0) {
                    val cx = X(hz.cx); val cy = Y(hz.cy)
                    rect.set(cx - rr, cy - rr, cx + rr, cy + rr)
                    val gapDeg = Math.toDegrees(hz.gapWidth).toFloat()
                    val start = Math.toDegrees(hz.gapAngle).toFloat() + gapDeg / 2
                    stroke.color = alpha(pink, 0.3f); stroke.strokeWidth = (hz.thick * s).toFloat() * 2f
                    c.drawArc(rect, start, 360f - gapDeg, stroke)
                    stroke.color = pink; stroke.strokeWidth = (hz.thick * s).toFloat()
                    c.drawArc(rect, start, 360f - gapDeg, stroke)
                }
            }
            is Spokes -> {
                val cx = X(hz.cx); val cy = Y(hz.cy); val len = (hz.len * s).toFloat()
                val warn = hz.warning(beat)
                if (warn || hz.active(beat)) {
                    for (k in 0 until hz.arms) {
                        val a = (hz.angle(beat) + k * 2 * PI / hz.arms).toFloat()
                        val ex = cx + cos(a) * len; val ey = cy + sin(a) * len
                        if (warn) {
                            stroke.color = alpha(pink, if ((beat * 6).toInt() % 2 == 0) 0.4f else 0.15f); stroke.strokeWidth = 3f
                        } else {
                            stroke.color = pink; stroke.strokeWidth = s * 0.022f
                        }
                        c.drawLine(cx, cy, ex, ey, stroke)
                    }
                    fill.color = if (warn) alpha(pink, 0.4f) else Color.WHITE
                    c.drawCircle(cx, cy, s * 0.025f, fill)
                }
            }
            is Box -> {
                if (hz.kind == Kind.RAM && beat < hz.spawn) {
                    // a charge that hasn't started yet: flash the stripe it's about to run down
                    fill.color = alpha(orange, if ((beat * 6).toInt() % 2 == 0) 0.24f else 0.07f)
                    if (hz.vy != 0.0) c.drawRect(X(hz.x0), 0f, X(hz.x0 + hz.w), ah, fill)
                    else c.drawRect(0f, Y(hz.y0), aw, Y(hz.y0 + hz.h), fill)
                    continue
                }
                val y = hz.y(beat); val bx = hz.x(beat)
                rect.set(X(bx), Y(y), X(bx + hz.w), Y(y + hz.h))
                if (afterDark) {
                    // in blackout, just a ghost of the outline
                    stroke.color = alpha(pink, 0.22f); stroke.strokeWidth = 2f; c.drawRect(rect, stroke)
                } else if (hz.kind == Kind.RAM) {
                    fill.color = Color.rgb(120, 20, 10); c.drawRect(rect, fill)
                    stroke.color = Color.rgb(255, 122, 46); stroke.strokeWidth = 8f; c.drawRect(rect, stroke)
                    fill.color = Color.rgb(255, 122, 46)
                    c.drawCircle(rect.centerX() - rect.width() * 0.2f, rect.centerY(), s * 0.025f, fill)
                    c.drawCircle(rect.centerX() + rect.width() * 0.2f, rect.centerY(), s * 0.025f, fill)
                } else {
                    glow.color = alpha(pink, 0.18f)
                    c.drawRect(rect.left - 6, rect.top - 6, rect.right + 6, rect.bottom + 6, glow)
                    fill.color = pink; c.drawRect(rect, fill)
                    // bevel: a lit facet on the top-left half and a dark rim, so blocks read as solid chunks
                    val m = minOf(rect.width(), rect.height())
                    if (m > 6) {
                        path.reset()
                        path.moveTo(rect.left, rect.top); path.lineTo(rect.right, rect.top); path.lineTo(rect.left, rect.bottom); path.close()
                        fill.color = alpha(Color.WHITE, 0.22f); c.drawPath(path, fill)
                        val inset = m * 0.28f
                        fill.color = alpha(Color.rgb(60, 0, 25), 0.55f)
                        c.drawRect(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset, fill)
                        fill.color = alpha(Color.WHITE, 0.9f)
                        c.drawRect(rect.left + inset * 1.5f, rect.top + inset * 1.5f, rect.right - inset * 1.5f, rect.bottom - inset * 1.5f, fill)
                    }
                    stroke.color = Color.rgb(120, 10, 50); stroke.strokeWidth = 2f; c.drawRect(rect, stroke)
                }
            }
            is Shot -> {
                val x = X(hz.x(beat)); val y = Y(hz.y(beat)); val r = (hz.r * s).toFloat()
                val col = if (hz.kind == Kind.ICE) Color.rgb(170, 240, 255) else pink
                if (afterDark) { stroke.color = alpha(col, 0.3f); stroke.strokeWidth = 2f; c.drawCircle(x, y, r, stroke) }
                else { glow.color = alpha(col, 0.3f); c.drawCircle(x, y, r * 2f, glow); fill.color = col; c.drawCircle(x, y, r, fill) }
            }
            is Orb -> {
                val x = X(hz.x); val y = Y(hz.y); val r = (hz.r * s).toFloat()
                val fade = if (hz.warning(beat)) 0.35f else 1f
                if (afterDark) { stroke.color = alpha(pink, 0.3f); stroke.strokeWidth = 2f; c.drawCircle(x, y, r, stroke) }
                else {
                    glow.color = alpha(pink, 0.25f * fade); c.drawCircle(x, y, r * 2.2f, glow)
                    fill.color = alpha(pink, fade); c.drawCircle(x, y, r, fill)
                    fill.color = alpha(Color.WHITE, fade); c.drawCircle(x, y, r * 0.35f, fill)
                }
            }
        }
    }

    /** beam/band: telegraph shrinks in, then the solid zone with an energy line. */
    private fun zone(c: Gfx, x0: Float, y0: Float, x1: Float, y1: Float, warning: Boolean, active: Boolean,
                     beat: Double, start: Double, warn: Double, col: Int, vertical: Boolean) {
        if (warning) {
            val t = ((beat - (start - warn)) / warn).toFloat()
            fill.color = alpha(col, 0.08f + 0.2f * t)
            c.drawRect(x0, y0, x1, y1, fill)
            stroke.color = alpha(col, 0.65f); stroke.strokeWidth = 3f
            if (vertical) { val i = (1 - t) * (x1 - x0) * 0.45f; c.drawRect(x0 + i, y0, x1 - i, y1, stroke) }
            else { val i = (1 - t) * (y1 - y0) * 0.45f; c.drawRect(x0, y0 + i, x1, y1 - i, stroke) }
        } else if (active) {
            glow.color = alpha(col, 0.3f); c.drawRect(x0 - 8, y0 - 8, x1 + 8, y1 + 8, glow)
            fill.color = col; c.drawRect(x0 + 3, y0 + 3, x1 - 3, y1 - 3, fill)
            stroke.color = alpha(Color.WHITE, 0.7f); stroke.strokeWidth = 4f
            if (vertical) c.drawLine((x0 + x1) / 2, y0, (x0 + x1) / 2, y1, stroke)
            else c.drawLine(x0, (y0 + y1) / 2, x1, (y0 + y1) / 2, stroke)
        }
    }

    private fun drawPickups(c: Gfx, beat: Double) {
        text.textSize = s * 0.04f
        text.textAlign = Align.CENTER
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
            glow.color = alpha(col, 0.25f); c.drawCircle(x, y, r * 1.8f, glow)
            stroke.color = col; stroke.strokeWidth = 4f; c.drawCircle(x, y, r, stroke)
            wtext(label, x, y, 0f, text.textSize * 0.35f, text.textSize, col)
        }
    }

    /**
     * the cast, for the title screen and story scenes. drawn in screen space around (x, y),
     * [r] is about the body radius. everyone bobs on the beat.
     */
    fun character(c: Gfx, who: Cast, x: Float, y0: Float, r: Float, beat: Double, lookX: Float = 0f) {
        val t = beat.toFloat()
        val pulse = (1 - (beat - floor(beat))).toFloat().let { it * it }
        val y = y0 + sin(t * PI.toFloat() / 2 + x * 0.01f) * r * 0.12f
        when (who) {
            Cast.SHARD -> {
                glow.color = alpha(skin.color, 0.2f + pulse * 0.15f); c.drawCircle(x, y, r * 2.4f, glow)
                stroke.color = alpha(cyan, 0.85f); stroke.strokeWidth = r * 0.3f
                rect.set(x - r * 2.1f, y - r * 2.1f, x + r * 2.1f, y + r * 2.1f)
                for (i in 0 until 4) c.drawArc(rect, -90f + i * 90f + 8f + t * 20f, 74f, stroke)
                drawShape(c, x, y, r, skin.color, skin.shape, t * 0.3f)
            }
            Cast.PRISM -> {
                // the light: a big slowly turning triangle made of faint lines, brighter on the beat
                for (k in 0 until 3) {
                    val rr = r * (1.4f + k * 0.55f)
                    val a0 = t * 0.15f * (if (k % 2 == 0) 1 else -1) + k * 0.4f
                    path.reset()
                    for (i in 0 until 3) {
                        val a = a0 + i * 2 * PI.toFloat() / 3 - PI.toFloat() / 2
                        if (i == 0) path.moveTo(x + cos(a) * rr, y + sin(a) * rr) else path.lineTo(x + cos(a) * rr, y + sin(a) * rr)
                    }
                    path.close()
                    stroke.color = alpha(if (k == 1) pink else cyan, 0.25f + pulse * 0.25f - k * 0.05f); stroke.strokeWidth = r * 0.08f
                    c.drawPath(path, stroke)
                }
                glow.color = alpha(Color.WHITE, 0.12f + pulse * 0.1f); c.drawCircle(x, y, r * 1.2f, glow)
            }
            Cast.BUTCHER -> {
                val col = Color.rgb(255, 46, 74)
                glow.color = alpha(col, 0.22f); c.drawCircle(x, y, r * 2f, glow)
                spiky(c, x, y, r, 7, t * 0.4f, col)
                eye(c, x, y, r, lookX)
                // its blades
                stroke.color = col; stroke.strokeWidth = r * 0.14f
                val sp = t * PI.toFloat() * 0.5f
                for (k in 0 until 2) {
                    val a = sp + k * PI.toFloat() / 2
                    c.drawLine(x + r * 1.9f - cos(a) * r * 0.6f, y - r * 1.3f - sin(a) * r * 0.6f, x + r * 1.9f + cos(a) * r * 0.6f, y - r * 1.3f + sin(a) * r * 0.6f, stroke)
                }
            }
            Cast.QUEEN -> {
                val col = Color.rgb(255, 194, 58)
                glow.color = alpha(col, 0.22f); c.drawCircle(x, y, r * 2f, glow)
                spiky(c, x, y, r, 10, -t * 0.3f, col)
                eye(c, x, y, r, lookX)
                // crown
                val cy = y - r * 1.5f
                path.reset()
                path.moveTo(x - r * 0.7f, cy); path.lineTo(x - r * 0.7f, cy - r * 0.6f); path.lineTo(x - r * 0.3f, cy - r * 0.25f)
                path.lineTo(x, cy - r * 0.75f); path.lineTo(x + r * 0.3f, cy - r * 0.25f); path.lineTo(x + r * 0.7f, cy - r * 0.6f); path.lineTo(x + r * 0.7f, cy); path.close()
                fill.color = Color.WHITE; c.drawPath(path, fill)
            }
            Cast.SWARM -> {
                for (i in 0 until 7) {
                    val a = t * 0.9f + i * 0.9f
                    val rr = r * (0.9f + (i % 3) * 0.45f)
                    val bx = x + cos(a) * rr; val by = y + sin(a * 1.3f) * rr * 0.7f
                    glow.color = alpha(pink, 0.25f); c.drawCircle(bx, by, r * 0.35f, glow)
                    fill.color = pink; c.drawCircle(bx, by, r * 0.2f, fill)
                }
            }
            Cast.DERAGADE -> {
                val col = Color.rgb(224, 64, 255)
                glow.color = alpha(col, 0.25f + pulse * 0.1f); c.drawCircle(x, y, r * 2.2f, glow)
                // glitch: a couple of offset copies that jump on the beat
                val j = if ((t * 4).toInt() % 4 == 0) r * 0.18f else r * 0.05f
                spiky(c, x - j, y, r * 1.1f, 12, t * 0.6f, alpha(cyan, 0.5f))
                spiky(c, x + j, y, r * 1.1f, 12, t * 0.6f, alpha(pink, 0.5f))
                spiky(c, x, y, r * 1.1f, 12, t * 0.6f, col)
                eye(c, x, y, r * 1.1f, lookX)
            }
        }
    }

    private fun spiky(c: Gfx, x: Float, y: Float, r: Float, spikes: Int, rot: Float, col: Int) {
        path.reset()
        for (k in 0 until spikes * 2) {
            val a = rot + k * PI.toFloat() / spikes
            val rr = if (k % 2 == 0) r * 1.25f else r * 0.8f
            val px = x + cos(a) * rr; val py = y + sin(a) * rr
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        fill.color = col; c.drawPath(path, fill)
    }

    private fun eye(c: Gfx, x: Float, y: Float, r: Float, look: Float) {
        fill.color = Color.rgb(15, 10, 20); c.drawCircle(x, y, r * 0.45f, fill)
        fill.color = Color.WHITE; c.drawCircle(x + look * r * 0.18f, y, r * 0.17f, fill)
    }

    private fun drawShape(c: Gfx, x: Float, y: Float, r: Float, color: Int, shape: Shape, spin: Float = 0f) {
        path.reset()
        when (shape) {
            Shape.DIAMOND -> { path.moveTo(x, y - r * 1.3f); path.lineTo(x + r, y); path.lineTo(x, y + r * 1.3f); path.lineTo(x - r, y); path.close() }
            Shape.CIRCLE -> path.addCircle(x, y, r * 1.05f)
            Shape.SQUARE -> { path.addRect(x - r * 0.9f, y - r * 0.9f, x + r * 0.9f, y + r * 0.9f) }
            Shape.TRIANGLE -> { path.moveTo(x, y - r * 1.3f); path.lineTo(x + r * 1.1f, y + r * 0.8f); path.lineTo(x - r * 1.1f, y + r * 0.8f); path.close() }
            Shape.STAR -> {
                for (k in 0 until 10) {
                    val a = spin + k * PI.toFloat() / 5 - PI.toFloat() / 2
                    val rr = if (k % 2 == 0) r * 1.3f else r * 0.55f
                    val px = x + cos(a) * rr; val py = y + sin(a) * rr
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
        }
        fill.color = color
        c.drawPath(path, fill)
    }

    private fun bomb(c: Gfx, x: Float, y: Float, beat: Double) {
        val r = s * 0.022f
        fill.color = Color.rgb(30, 30, 36); c.drawCircle(x, y, r, fill)
        stroke.color = orange; stroke.strokeWidth = 3f; c.drawCircle(x, y, r, stroke)
        fill.color = if ((beat * 8).toInt() % 2 == 0) yellow else orange
        c.drawCircle(x + r * 0.7f, y - r * 1.1f, r * 0.35f, fill)
    }

    private fun drawDecoys(c: Gfx, beat: Double) {
        val r = s * 0.026f
        for ((i, d) in g.decoys.withIndex()) {
            val x = X(d.x); val y = Y(d.y)
            fill.color = alpha(Color.WHITE, 0.08f); c.drawCircle(x, y, r * 2.2f, fill)
            drawShape(c, x, y, r, Color.rgb(150, 150, 170), Shape.DIAMOND)
            if (i == g.bombHolder) bomb(c, x, y - r * 2.2f, beat)
        }
    }

    private fun drawSwarm(c: Gfx) {
        val col = Color.rgb(255, 194, 58)
        for (b in g.swarm) {
            val x = X(b.x); val y = Y(b.y); val r = s * 0.02f
            val a = kotlin.math.atan2(b.vy, b.vx)
            path.reset()
            path.moveTo(x + cos(a).toFloat() * r * 1.4f, y + sin(a).toFloat() * r * 1.4f)
            path.lineTo(x + cos(a + 2.4).toFloat() * r, y + sin(a + 2.4).toFloat() * r)
            path.lineTo(x + cos(a - 2.4).toFloat() * r, y + sin(a - 2.4).toFloat() * r)
            path.close()
            glow.color = alpha(col, 0.25f); c.drawCircle(x, y, r * 1.8f, glow)
            fill.color = col; c.drawPath(path, fill)
        }
    }

    private fun drawBoss(c: Gfx, beat: Double) {
        val b = g.boss ?: return
        val x = X(b.x); val y = Y(b.y); val r = s * (0.09f + 0.01f * (1 - ((beat % 1).toFloat())))
        val col = if (b.hurtT > 0 && (beat * 10).toInt() % 2 == 0) Color.WHITE else b.color
        glow.color = alpha(b.color, 0.25f); c.drawCircle(x, y, r * 2f, glow)
        // a spiky body that grows more spikes each phase
        val spikes = 6 + b.phase * 3
        path.reset()
        for (k in 0 until spikes * 2) {
            val a = (beat * 0.4).toFloat() + k * PI.toFloat() / spikes
            val rr = if (k % 2 == 0) r * 1.25f else r * 0.8f
            val px = x + cos(a) * rr; val py = y + sin(a) * rr
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        fill.color = col; c.drawPath(path, fill)
        // the eye follows you
        val ex = (g.player.x - b.x).toFloat(); val ey = (g.player.y - b.y).toFloat()
        val ed = kotlin.math.hypot(ex, ey).coerceAtLeast(0.001f)
        fill.color = Color.rgb(15, 10, 20); c.drawCircle(x, y, r * 0.45f, fill)
        fill.color = Color.WHITE; c.drawCircle(x + ex / ed * r * 0.18f, y + ey / ed * r * 0.18f, r * 0.17f, fill)
        // phase cracks
        stroke.color = Color.rgb(20, 10, 20); stroke.strokeWidth = 4f
        for (k in 0 until b.phase) c.drawLine(x - r * 0.9f + k * r * 0.5f, y - r * 0.9f, x - r * 0.3f + k * r * 0.5f, y - r * 0.2f, stroke)
    }

    private fun drawSlasher(c: Gfx, beat: Double) {
        val sl = g.slasher ?: return
        if (g.boss != null) return // the butcher draws itself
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
    private fun drawPlayer(c: Gfx, beat: Double) {
        val p = g.player
        val x = X(p.x); val y = Y(p.y); val r = (p.r * s).toFloat()
        val skinCol = skin.color
        if (p.dashAnim < 1.0) {
            stroke.color = alpha(Color.WHITE, (1 - p.dashAnim).toFloat() * 0.6f); stroke.strokeWidth = r * 1.4f
            c.drawLine(X(p.dashFrom), Y(p.dashFromY), x, y, stroke)
        }
        // dash afterimages: fading copies along the dash path
        val ai = g.afterimages
        for ((i, pos) in ai.withIndex()) {
            val a = (i + 1f) / (ai.size + 1f)
            drawShape(c, X(pos[0]), Y(pos[1]), r * (0.5f + 0.4f * a), alpha(skinCol, 0.35f * a), skin.shape)
        }
        trail.addLast(x to y)
        while (trail.size > 10) trail.removeFirst()
        trail.forEachIndexed { i, (tx, ty) ->
            fill.color = alpha(skinCol, i / trail.size.toFloat() * 0.3f)
            c.drawCircle(tx, ty, r * i / trail.size, fill)
        }
        val max = g.maxHealth
        val hp = g.health.coerceIn(0, max)
        val frac = hp / max.toFloat()
        val body = when {
            frac > 0.75f -> skinCol
            frac > 0.5f -> blend(skinCol, orange, 0.4f)
            frac > 0.25f -> orange
            else -> pink
        }

        // health ring: one arc per segment
        val rr = r * 2.3f
        rect.set(x - rr, y - rr, x + rr, y + rr)
        stroke.strokeWidth = r * 0.35f
        val seg = 360f / max
        for (i in 0 until max) {
            stroke.color = if (i < hp) alpha(cyan, 0.85f) else alpha(Color.WHITE, 0.08f)
            c.drawArc(rect, -90f + i * seg + 6f, seg - 12f, stroke)
        }

        // dash ring: fills back up while the dash recharges, faint when it's ready
        if (g.state == State.PLAY) {
            val ringR = r * 2.9f
            rect.set(x - ringR, y - ringR, x + ringR, y + ringR)
            if (g.dashCooldown > 0) {
                val f = 1f - (g.dashCooldown / Game.DASH_COOLDOWN).toFloat().coerceIn(0f, 1f)
                stroke.color = alpha(Color.WHITE, 0.45f); stroke.strokeWidth = 3f
                c.drawArc(rect, -90f, 360f * f, stroke)
            } else {
                stroke.color = alpha(skinCol, 0.18f); stroke.strokeWidth = 2f
                c.drawCircle(x, y, ringR, stroke)
            }
            val hx = g.dirX.toFloat(); val hy = g.dirY.toFloat()
            stroke.color = alpha(skinCol, 0.5f); stroke.strokeWidth = r * 0.25f
            c.drawLine(x + hx * r * 2.9f, y + hy * r * 2.9f, x + hx * r * 3.9f, y + hy * r * 3.9f, stroke)
        }
        if (g.mirrorDrag) {
            text.textAlign = Align.CENTER
            wtext(if (g.flipY) "<> ^v" else "<>", x, y, 0f, r * 5.2f, s * 0.04f, Color.rgb(74, 242, 200))
        }

        val blink = p.invuln > 0 && (beat * 8).toInt() % 2 == 0
        if (!blink) {
            glow.color = alpha(body, if (p.iframes > 0) 0.5f else 0.22f)
            c.drawCircle(x, y, r * 2f, glow)
            // squash along the dash direction while sliding
            c.save()
            if (p.dashAnim < 1.0) {
                val a = Math.toDegrees(kotlin.math.atan2(g.dirY, g.dirX)).toFloat()
                c.rotate(a, x, y); c.scale(1.35f, 0.75f, x, y); c.rotate(-a, x, y)
            }
            if (g.hurtT > 0.2) {
                // chromatic split on a hit
                val o = (g.hurtT * 10).toFloat()
                drawShape(c, x - o, y, r, alpha(Color.RED, 0.6f), skin.shape)
                drawShape(c, x + o, y, r, alpha(Color.CYAN, 0.6f), skin.shape)
            }
            val col = if (g.hurtT > 0.3 || p.iframes > 0) Color.WHITE else body
            // jsab-style: the shard shrinks while dashing
            val dr = if (p.iframes > 0) r * 0.62f else r
            drawShape(c, x, y, dr, col, skin.shape)
            c.restore()
            // a crack for every lost segment (up to 3 drawn)
            stroke.color = Color.argb(220, 20, 10, 20); stroke.strokeWidth = r * 0.14f
            val lost = max - hp
            if (lost >= 1) { c.drawLine(x - r * 0.1f, y - r * 1.1f, x + r * 0.25f, y - r * 0.2f, stroke); c.drawLine(x + r * 0.25f, y - r * 0.2f, x - r * 0.15f, y + r * 0.3f, stroke) }
            if (lost >= 2) { c.drawLine(x - r * 0.8f, y, x - r * 0.2f, y + r * 0.15f, stroke); c.drawLine(x - r * 0.2f, y + r * 0.15f, x, y + r * 0.9f, stroke) }
            if (lost >= 3) { c.drawLine(x + r * 0.75f, y + r * 0.1f, x + r * 0.1f, y + r * 0.6f, stroke) }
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
            text.textAlign = Align.CENTER
            wtext("$left", x, y, r * 2.2f, -r * 3.6f, s * 0.035f, if (left <= 2) pink else orange)
        }
        if (p.frozen) {
            fill.color = alpha(Color.rgb(170, 240, 255), 0.55f)
            c.drawRect(x - r * 2, y - r * 2, x + r * 2, y + r * 2, fill)
            text.textAlign = Align.CENTER
            wtext("tap x${p.frozenTaps}", x, y, 0f, -r * 3.2f, s * 0.04f, Color.WHITE)
        }
        text.textAlign = Align.CENTER
        if (g.judgeT > 0 && g.lastJudge.isNotEmpty()) {
            wtext(g.lastJudge, x, y, 0f, r * 4.6f, s * 0.045f, alpha(yellow, (g.judgeT / 0.45).toFloat()))
        }
        if (g.nearT > 0) {
            wtext("close!", x, y, 0f, -r * 4.5f - (0.5f - g.nearT.toFloat()) * s * 0.06f, s * 0.04f, alpha(Color.WHITE, (g.nearT / 0.5).toFloat()))
        }
    }

    private fun blend(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())

    /** death: the shard breaks into slow spinning pieces */
    private fun shatter() {
        val x = X(g.player.x); val y = Y(g.player.y)
        repeat(14) {
            val a = rnd.nextDouble() * PI * 2
            val v = (0.1 + rnd.nextDouble() * 0.35) * s
            parts += Part(x, y, (cos(a) * v).toFloat(), (sin(a) * v).toFloat(), 1.6f, 1.6f, skin.color,
                size = s * (0.008f + rnd.nextFloat() * 0.012f), shardPiece = true, rot = rnd.nextFloat() * 6f)
        }
    }

    private fun drawParts(c: Gfx, dt: Double) {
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
            val drag = if (q.shardPiece) 0.97f else 0.92f
            q.vx *= drag; q.vy *= drag
            q.life -= d
            q.rot += d * 4f
            if (q.life <= 0) { it.remove(); continue }
            if (q.shardPiece) {
                path.reset()
                val sz = q.size
                path.moveTo(q.x + cos(q.rot) * sz, q.y + sin(q.rot) * sz)
                path.lineTo(q.x + cos(q.rot + 2.3f) * sz, q.y + sin(q.rot + 2.3f) * sz)
                path.lineTo(q.x + cos(q.rot + 4.1f) * sz * 0.7f, q.y + sin(q.rot + 4.1f) * sz * 0.7f)
                path.close()
                fill.color = alpha(q.color, q.life / q.max); c.drawPath(path, fill)
            } else {
                glow.color = alpha(q.color, q.life / q.max)
                c.drawRect(q.x - q.size, q.y - q.size, q.x + q.size, q.y + q.size, glow)
            }
        }
    }

    // ------------------------------------------------------------ hud

    private fun drawHud(c: Gfx, accent: Int) {
        val top = s * 0.1f
        if (g.state == State.COUNTDOWN) {
            text.textAlign = Align.CENTER
            text.textSize = s * 0.25f; text.color = alpha(Color.WHITE, 0.8f)
            c.drawText("${g.countdown}", w / 2, h * 0.45f, text)
            text.textSize = s * 0.06f; text.color = accent
            val title = when (g.kind) {
                RunKind.LEVEL -> g.level?.let { "${it.id + 1}. ${it.name}" }
                RunKind.DAILY -> "daily: ${g.modifier.label}"
                else -> null
            }
            if (title != null) c.drawText(title, w / 2, h * 0.25f, text)
            if (g.kind == RunKind.DAILY) {
                text.textSize = s * 0.04f; text.color = alpha(Color.WHITE, 0.6f)
                c.drawText(g.modifier.blurb, w / 2, h * 0.29f, text)
            }
            text.textSize = s * 0.038f; text.color = alpha(Color.WHITE, 0.5f)
            c.drawText(g.difficulty.label, w / 2, h * 0.52f, text)
            return
        }
        if (g.kind == RunKind.LEVEL) {
            fill.color = alpha(Color.WHITE, 0.08f); c.drawRect(0f, 0f, w, 6f, fill)
            fill.color = accent; c.drawRect(0f, 0f, (w * g.levelProgress).toFloat(), 6f, fill)
        }
        g.boss?.let { b ->
            // boss bar: drains as you survive
            val bw = w * 0.6f; val bx = (w - bw) / 2; val by = h - s * 0.1f
            fill.color = alpha(Color.WHITE, 0.1f); c.drawRect(bx, by, bx + bw, by + s * 0.018f, fill)
            fill.color = b.color; c.drawRect(bx, by, bx + bw * b.life.toFloat(), by + s * 0.018f, fill)
            text.textAlign = Align.CENTER; text.textSize = s * 0.035f; text.color = b.color
            c.drawText(b.name, w / 2, by - s * 0.012f, text)
        }
        text.textAlign = Align.LEFT
        text.textSize = s * 0.06f; text.color = Color.WHITE
        c.drawText("${g.score}", s * 0.04f, top, text)
        text.textSize = s * 0.035f; text.color = alpha(Color.WHITE, 0.5f)
        val where = when (g.kind) {
            RunKind.LEVEL -> "${g.modeIndex + 1}/${g.totalModes} "
            RunKind.CUSTOM -> ""
            RunKind.ENDLESS, RunKind.DAILY -> "#${g.modeIndex + 1} "
            RunKind.TUTORIAL -> ""
        }
        c.drawText("$where${g.mode?.name ?: ""}  ${g.bpm.toInt()}bpm", s * 0.04f, top + s * 0.05f, text)
        if (g.combo > 1) { text.color = skin.color; c.drawText("x${g.combo}", s * 0.04f, top + s * 0.095f, text) }
        if (g.magnet > 0) { text.color = yellow; c.drawText("overdrive ${g.magnet}", s * 0.04f, top + s * 0.14f, text) }
        if (g.cheats.any) { text.color = alpha(pink, 0.7f); c.drawText("cheats on", s * 0.04f, top + s * 0.185f, text) }
        text.textAlign = Align.CENTER

        if (g.hint.isNotEmpty()) {
            text.textSize = s * 0.042f; text.color = Color.WHITE
            wrap(c, g.hint, w / 2, h * 0.3f, w * 0.85f)
        }
        if (g.cardShowing) {
            val m = g.mode
            if (m != null) {
                val t = g.modeBeat.toFloat()
                val a = if (t < 3f) 1f else 1f - (t - 3f)
                val slide = (1f - (t / 0.5f).coerceAtMost(1f)) * w * 0.3f
                fill.color = alpha(Color.BLACK, 0.5f * a)
                c.drawRect(0f, h * 0.3f, w, h * 0.55f, fill)
                text.textSize = s * 0.12f; text.color = alpha(m.color, a)
                c.drawText(m.name, w / 2 - slide, h * 0.44f, text)
                text.textSize = s * 0.045f; text.color = alpha(Color.WHITE, 0.8f * a)
                c.drawText(m.tagline, w / 2 + slide, h * 0.51f, text)
            }
        }
        if (g.slow) {
            fill.color = alpha(Color.rgb(180, 140, 255), 0.08f)
            c.drawRect(0f, 0f, w, h, fill)
        }
    }

    /**
     * the editor's live preview: background, lanes, the given hazards and pickups at [beat].
     * call [layout] with the preview's size first (it keeps the real game's arena shape).
     */
    fun drawPreview(c: Gfx, beat: Double, hazards: List<Hazard>, pickups: List<Pickup>, accent: Int, bg: Int) {
        c.clear(bg(accent))
        val frac = (beat - floor(beat)).toFloat()
        val pulse = (1 - frac).let { it * it }
        drawBackground(c, beat, pulse, accent, 0.0, bg)
        stroke.strokeWidth = 2f
        stroke.color = alpha(accent, 0.08f + pulse * 0.1f)
        val laneW = (LANE_W * s).toFloat()
        worldBegin(c)
        for (l in 1 until LANES) c.drawLine(l * laneW, 0f, l * laneW, ah, stroke)
        drawHazards(c, beat, false, hazards.filter { !it.gone(beat, g.aspect) })
        for (p in pickups) {
            val col = when (p.type) { Power.SHIELD -> cyan; Power.SLOWMO -> Color.rgb(180, 140, 255); Power.MAGNET -> yellow; Power.CURE -> green }
            stroke.color = col; stroke.strokeWidth = 3f; c.drawCircle(X(p.x), Y(p.y), s * 0.035f, stroke)
        }
        c.restore()
    }

    private fun bg(accent: Int) = Color.rgb(9 + Color.red(accent) / 40, 8 + Color.green(accent) / 40, 18 + Color.blue(accent) / 40)

    /** centered text, wrapped on spaces. */
    fun wrap(c: Gfx, str: String, cx: Float, y0: Float, maxW: Float) {
        var y = y0
        var line = ""
        for (word in str.split(" ")) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (c.measureText(next, text) > maxW && line.isNotEmpty()) {
                c.drawText(line, cx, y, text); y += text.textSize * 1.3f; line = word
            } else line = next
        }
        if (line.isNotEmpty()) c.drawText(line, cx, y, text)
    }
}
