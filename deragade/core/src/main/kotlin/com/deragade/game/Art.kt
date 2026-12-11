package com.deragade.game

import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Paint
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * the hand-made vector art: the glitch logo, the app icon and the menu icons.
 * no image files, everything is drawn so it stays sharp on any screen.
 */
object Art {
    val ink = Color.rgb(9, 8, 18)
    val cyan = Color.rgb(34, 229, 255)
    val pink = Color.rgb(255, 46, 110)
    val yellow = Color.rgb(255, 242, 122)

    private val stroke = Paint(Paint.Style.STROKE).apply { roundCap = false }
    private val fill = Paint()
    private val path = Path()

    // ---------------------------------------------------------------- letters

    /** angular letterforms on a 0.7 x 1 box, as polylines */
    private val glyphs: Map<Char, List<FloatArray>> = mapOf(
        'D' to listOf(floatArrayOf(0f, 0f, 0.42f, 0f, 0.7f, 0.28f, 0.7f, 0.72f, 0.42f, 1f, 0f, 1f, 0f, -0.08f)),
        'E' to listOf(floatArrayOf(0.7f, 0f, 0f, 0f, 0f, 1f, 0.7f, 1f), floatArrayOf(0f, 0.5f, 0.48f, 0.5f)),
        'R' to listOf(floatArrayOf(0f, 1.08f, 0f, 0f, 0.52f, 0f, 0.7f, 0.18f, 0.7f, 0.36f, 0.52f, 0.52f, 0f, 0.52f), floatArrayOf(0.34f, 0.52f, 0.7f, 1.04f)),
        'A' to listOf(floatArrayOf(0f, 1.08f, 0f, 0.32f, 0.32f, 0f, 0.38f, 0f, 0.7f, 0.32f, 0.7f, 1.08f), floatArrayOf(0f, 0.62f, 0.7f, 0.62f)),
        'G' to listOf(floatArrayOf(0.7f, 0.2f, 0.5f, 0f, 0f, 0f, 0f, 1f, 0.7f, 1f, 0.7f, 0.54f, 0.32f, 0.54f)),
    )

    private fun word(g: Gfx, text: String, x0: Float, y0: Float, h: Float, color: Int, weight: Float) {
        stroke.color = color
        stroke.strokeWidth = h * weight
        var x = x0
        for (ch in text) {
            for (line in glyphs[ch] ?: emptyList()) {
                var i = 0
                while (i + 3 < line.size) {
                    g.drawLine(x + line[i] * h, y0 + line[i + 1] * h, x + line[i + 2] * h, y0 + line[i + 3] * h, stroke)
                    i += 2
                }
            }
            x += h * 0.96f
        }
    }

    fun wordWidth(text: String, h: Float) = text.length * h * 0.96f - h * 0.26f

    /**
     * the logo: DERAGADE in angular strokes, cyan and pink ghosts pulled apart on the beat,
     * a slice of it shoved sideways now and then, and the shard cutting through the first A.
     */
    fun logo(g: Gfx, cx: Float, cy: Float, h: Float, beat: Double) {
        val text = "DERAGADE"
        val w = wordWidth(text, h)
        val x0 = cx - w / 2
        val y0 = cy - h / 2
        val frac = (beat - floor(beat)).toFloat()
        val kick = (1 - frac) * (1 - frac)
        val split = h * (0.03f + 0.07f * kick)
        val weight = 0.17f

        word(g, text, x0 - split, y0, h, alpha(cyan, 0.75f), weight)
        word(g, text, x0 + split, y0 + split * 0.3f, h, alpha(pink, 0.75f), weight)
        word(g, text, x0, y0, h, Color.WHITE, weight)

        // glitch slices: a couple of thin horizontal bands of the word shifted sideways
        val seed = floor(beat * 2).toInt()
        for (k in 0 until 2) {
            val r = hash(seed * 7 + k)
            if (r < 0.45f) continue
            val bandY = y0 + h * (0.1f + hash(seed * 13 + k) * 0.8f)
            val bandH = h * (0.06f + hash(seed * 17 + k) * 0.08f)
            val shift = (hash(seed * 23 + k) - 0.5f) * h * 0.5f
            g.save()
            g.clipRect(x0 - h, bandY, x0 + w + h, bandY + bandH)
            fill.color = ink; g.drawRect(x0 - h, bandY, x0 + w + h, bandY + bandH, fill)
            word(g, text, x0 + shift, y0, h, if (k == 0) cyan else Color.WHITE, weight)
            g.restore()
        }

        // the shard slicing through the first A
        val ax = x0 + h * 0.96f * 3 + h * 0.35f
        val ay = y0 + h * 0.62f
        shard(g, ax, ay, h * 0.2f, yellow, (beat * 0.25).toFloat())
    }

    private fun hash(n: Int): Float {
        var x = n * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        return ((x xor (x ushr 16)) and 0xffff) / 65535f
    }

    fun alpha(c: Int, a: Float) = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(c), Color.green(c), Color.blue(c))

    fun shard(g: Gfx, x: Float, y: Float, r: Float, color: Int, tilt: Float = 0f, glow: Boolean = true) {
        g.save()
        g.rotate(tilt * 20f, x, y)
        path.reset()
        path.moveTo(x, y - r * 1.4f); path.lineTo(x + r, y); path.lineTo(x, y + r * 1.4f); path.lineTo(x - r, y); path.close()
        if (glow) { fill.color = alpha(color, 0.25f); g.drawCircle(x, y, r * 1.9f, fill) }
        fill.color = color; g.drawPath(path, fill)
        // facet
        path.reset()
        path.moveTo(x, y - r * 1.4f); path.lineTo(x + r, y); path.lineTo(x, y); path.close()
        fill.color = alpha(Color.WHITE, 0.45f); g.drawPath(path, fill)
        g.restore()
    }

    // ---------------------------------------------------------------- icon

    /** app icon: four lanes, a falling hazard, the glitching shard */
    fun icon(g: Gfx, size: Float) {
        val r = RectF(size * 0.04f, size * 0.04f, size * 0.96f, size * 0.96f)
        fill.color = ink; g.drawRoundRect(r, size * 0.2f, size * 0.2f, fill)
        stroke.strokeWidth = size * 0.012f
        stroke.color = alpha(cyan, 0.25f)
        for (k in 1..3) { val x = r.left + r.width() * k / 4; g.drawLine(x, r.top + size * 0.1f, x, r.bottom - size * 0.1f, stroke) }
        fill.color = pink
        g.drawRect(r.left + r.width() * 0.5f + size * 0.02f, r.top + size * 0.12f, r.left + r.width() * 0.75f - size * 0.02f, r.top + size * 0.34f, fill)
        val cx = size * 0.5f; val cy = size * 0.6f; val sr = size * 0.17f
        shard(g, cx - size * 0.035f, cy, sr, alpha(cyan, 0.9f), glow = false)
        shard(g, cx + size * 0.035f, cy, sr, alpha(pink, 0.9f), glow = false)
        shard(g, cx, cy, sr, yellow, glow = false)
    }

    // ---------------------------------------------------------------- menu icons

    enum class Icon { PLAY, LEVELS, DAILY, CREATE, ONLINE, AWARDS, SKINS, SETTINGS, TUTORIAL, CHEATS, BACK, UNDO, REDO, TRASH, COPY, PASTE, CHECK, UPLOAD, HEART, SEARCH, LOCK, BOSS, STORY }

    /** simple line icons in a box of size [s] centered at (x, y) */
    fun icon(g: Gfx, which: Icon, x: Float, y: Float, s: Float, color: Int) {
        stroke.color = color; stroke.strokeWidth = s * 0.11f; stroke.roundCap = true
        fill.color = color
        val h = s / 2
        fun l(ax: Float, ay: Float, bx: Float, by: Float) = g.drawLine(x + ax * h, y + ay * h, x + bx * h, y + by * h, stroke)
        fun poly(vararg p: Float, filled: Boolean = true) {
            path.reset(); path.moveTo(x + p[0] * h, y + p[1] * h)
            var i = 2; while (i < p.size) { path.lineTo(x + p[i] * h, y + p[i + 1] * h); i += 2 }
            path.close()
            if (filled) g.drawPath(path, fill) else g.drawPath(path, stroke)
        }
        when (which) {
            Icon.PLAY -> poly(-0.55f, -0.75f, 0.8f, 0f, -0.55f, 0.75f)
            Icon.LEVELS -> { for (k in 0..2) { val yy = -0.6f + k * 0.6f; l(-0.8f, yy, -0.5f, yy); l(-0.2f, yy, 0.8f, yy) } }
            Icon.DAILY -> { g.drawCircle(x, y, h * 0.8f, stroke); l(0f, 0f, 0f, -0.55f); l(0f, 0f, 0.4f, 0.25f) }
            Icon.CREATE -> { l(-0.7f, 0.7f, 0.5f, -0.5f); poly(0.45f, -0.75f, 0.75f, -0.45f, 0.55f, -0.25f, 0.25f, -0.55f); l(-0.8f, 0.8f, -0.4f, 0.8f) }
            Icon.ONLINE -> { g.drawCircle(x, y, h * 0.8f, stroke); l(-0.8f, 0f, 0.8f, 0f); g.drawArc(RectF(x - h * 0.4f, y - h * 0.8f, x + h * 0.4f, y + h * 0.8f), 0f, 360f, stroke) }
            Icon.AWARDS -> { poly(-0.55f, -0.75f, 0.55f, -0.75f, 0.4f, 0.05f, -0.4f, 0.05f); l(0f, 0.05f, 0f, 0.5f); l(-0.4f, 0.75f, 0.4f, 0.75f) }
            Icon.SKINS -> { poly(0f, -0.85f, 0.6f, 0f, 0f, 0.85f, -0.6f, 0f) }
            Icon.SETTINGS -> {
                g.drawCircle(x, y, h * 0.35f, stroke)
                for (k in 0 until 6) { val a = k * PI.toFloat() / 3; l(cos(a) * 0.55f, sin(a) * 0.55f, cos(a) * 0.85f, sin(a) * 0.85f) }
            }
            Icon.TUTORIAL -> { g.drawCircle(x, y, h * 0.8f, stroke); l(0f, 0.1f, 0f, 0.15f); l(0f, -0.45f, 0f, -0.4f) }
            Icon.CHEATS -> { poly(-0.6f, -0.3f, 0.6f, -0.3f, 0.6f, 0.7f, -0.6f, 0.7f, filled = false); l(-0.35f, -0.3f, -0.35f, -0.6f); l(0.35f, -0.3f, 0.35f, -0.6f); l(-0.35f, -0.6f, 0.35f, -0.6f) }
            Icon.BACK -> { l(0.6f, 0f, -0.6f, 0f); l(-0.6f, 0f, -0.15f, -0.45f); l(-0.6f, 0f, -0.15f, 0.45f) }
            Icon.UNDO -> { l(-0.6f, -0.2f, 0.3f, -0.2f); l(0.3f, -0.2f, 0.6f, 0.1f); l(0.6f, 0.1f, 0.3f, 0.5f); l(-0.6f, -0.2f, -0.3f, -0.5f); l(-0.6f, -0.2f, -0.3f, 0.1f) }
            Icon.REDO -> { l(0.6f, -0.2f, -0.3f, -0.2f); l(-0.3f, -0.2f, -0.6f, 0.1f); l(-0.6f, 0.1f, -0.3f, 0.5f); l(0.6f, -0.2f, 0.3f, -0.5f); l(0.6f, -0.2f, 0.3f, 0.1f) }
            Icon.TRASH -> { l(-0.6f, -0.5f, 0.6f, -0.5f); poly(-0.45f, -0.4f, 0.45f, -0.4f, 0.35f, 0.75f, -0.35f, 0.75f, filled = false); l(-0.2f, -0.7f, 0.2f, -0.7f) }
            Icon.COPY -> { poly(-0.6f, -0.3f, 0.3f, -0.3f, 0.3f, 0.7f, -0.6f, 0.7f, filled = false); l(-0.3f, -0.6f, 0.6f, -0.6f); l(0.6f, -0.6f, 0.6f, 0.4f) }
            Icon.PASTE -> { poly(-0.55f, -0.5f, 0.55f, -0.5f, 0.55f, 0.75f, -0.55f, 0.75f, filled = false); l(-0.25f, -0.7f, 0.25f, -0.7f) }
            Icon.CHECK -> { l(-0.65f, 0f, -0.2f, 0.5f); l(-0.2f, 0.5f, 0.7f, -0.55f) }
            Icon.UPLOAD -> { l(0f, 0.5f, 0f, -0.6f); l(0f, -0.6f, -0.45f, -0.15f); l(0f, -0.6f, 0.45f, -0.15f); l(-0.7f, 0.8f, 0.7f, 0.8f) }
            Icon.HEART -> poly(0f, 0.75f, -0.8f, -0.1f, -0.55f, -0.65f, 0f, -0.35f, 0.55f, -0.65f, 0.8f, -0.1f)
            Icon.SEARCH -> { g.drawCircle(x - h * 0.15f, y - h * 0.15f, h * 0.5f, stroke); l(0.2f, 0.2f, 0.75f, 0.75f) }
            Icon.LOCK -> { poly(-0.55f, -0.1f, 0.55f, -0.1f, 0.55f, 0.75f, -0.55f, 0.75f); g.drawArc(RectF(x - h * 0.35f, y - h * 0.7f, x + h * 0.35f, y + h * 0.1f), 180f, 180f, stroke) }
            Icon.STORY -> {
                poly(-0.85f, -0.55f, -0.06f, -0.4f, -0.06f, 0.7f, -0.85f, 0.55f, filled = false)
                poly(0.85f, -0.55f, 0.06f, -0.4f, 0.06f, 0.7f, 0.85f, 0.55f, filled = false)
            }
            Icon.BOSS -> { poly(-0.7f, 0.3f, -0.7f, -0.5f, -0.35f, -0.15f, 0f, -0.7f, 0.35f, -0.15f, 0.7f, -0.5f, 0.7f, 0.3f) }
        }
        stroke.roundCap = false
    }

    /**
     * slanted shard button body: a parallelogram with a cut corner and a bright edge.
     * [press] 0..1 squashes it a little.
     */
    fun shardButton(g: Gfx, r: RectF, color: Int, glowAmt: Float, enabled: Boolean) {
        val slant = r.height() * 0.28f
        path.reset()
        path.moveTo(r.left + slant, r.top)
        path.lineTo(r.right, r.top)
        path.lineTo(r.right - slant, r.bottom)
        path.lineTo(r.left + slant * 0.25f, r.bottom)
        path.lineTo(r.left, r.bottom - slant * 0.75f)
        path.close()
        fill.color = alpha(color, if (enabled) 0.10f + glowAmt * 0.08f else 0.03f); g.drawPath(path, fill)
        stroke.color = alpha(color, if (enabled) 0.75f + glowAmt * 0.25f else 0.18f); stroke.strokeWidth = 3f
        g.drawPath(path, stroke)
        if (enabled) {
            // the lit edge along the top
            stroke.strokeWidth = 5f; stroke.color = color
            g.drawLine(r.left + slant, r.top, r.left + slant + r.width() * 0.25f, r.top, stroke)
        }
    }
}
