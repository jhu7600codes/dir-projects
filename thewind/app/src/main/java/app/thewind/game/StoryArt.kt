package app.thewind.game

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** drawing for story mode: the cart, the bosses, their projectiles, the park and the cutscene frame */
object StoryArt {
    private val path = Path()

    private fun sx(v: View, x: Float) = (x - v.camX) * v.s

    fun cart(v: View, x: Float) = with(v.scope) {
        val s = v.s
        val px = sx(v, x)
        val g = Physics.GROUND_Y * s
        val metal = Color(0xFF9AA3AD)
        // basket as a wire trapezoid
        path.reset()
        path.moveTo(px - 70f * s, g - 130f * s); path.lineTo(px + 80f * s, g - 130f * s)
        path.lineTo(px + 60f * s, g - 50f * s); path.lineTo(px - 55f * s, g - 50f * s); path.close()
        drawPath(path, metal.copy(alpha = 0.25f))
        drawPath(path, metal, style = Stroke(4f * s))
        for (i in 1..4) {
            val t = i / 5f
            drawLine(metal, Offset(px - 70f * s + 150f * s * t, g - 130f * s), Offset(px - 55f * s + 115f * s * t, g - 50f * s), 2f * s)
        }
        drawLine(metal, Offset(px - 70f * s, g - 130f * s), Offset(px - 100f * s, g - 160f * s), 5f * s, cap = StrokeCap.Round)
        drawLine(Color(0xFFD9534F), Offset(px - 112f * s, g - 166f * s), Offset(px - 88f * s, g - 154f * s), 9f * s, cap = StrokeCap.Round)
        drawLine(metal, Offset(px - 50f * s, g - 50f * s), Offset(px - 40f * s, g - 14f * s), 4f * s)
        drawLine(metal, Offset(px + 50f * s, g - 50f * s), Offset(px + 40f * s, g - 14f * s), 4f * s)
        drawCircle(Color(0xFF2B2E3A), 12f * s, Offset(px - 40f * s, g - 12f * s))
        drawCircle(Color(0xFF2B2E3A), 12f * s, Offset(px + 40f * s, g - 12f * s))
    }

    fun tree(v: View, x: Float, env: Env) = with(v.scope) {
        val s = v.s
        val px = sx(v, x)
        if (px < -400 || px > size.width + 400) return@with
        val g = Physics.GROUND_Y * s
        val leaf = lerpC(Color(0xFF4CAF50), Color(0xFF1E3A24), env.look.dark * 0.7f)
        drawRect(Color(0xFF6D4C35), Offset(px - 22f * s, g - 260f * s), Size(44f * s, 260f * s))
        drawCircle(leaf, 150f * s, Offset(px, g - 340f * s))
        drawCircle(leaf.copy(alpha = 0.9f), 110f * s, Offset(px - 120f * s, g - 280f * s))
        drawCircle(leaf.copy(alpha = 0.9f), 120f * s, Offset(px + 120f * s, g - 290f * s))
        // grass
        drawRect(lerpC(Color(0xFF6CC56F), Color(0xFF1F3B25), env.look.dark * 0.7f), Offset(px - 700f * s, g - 6f * s), Size(1600f * s, 30f * s))
    }

    // ---------------- bosses ----------------

    /** the leaf blower guy. [blowing] 0..1 draws the air cone */
    fun gary(v: View, x: Float, t: Float, blowing: Float, hurt: Boolean) = with(v.scope) {
        val s = v.s
        val px = sx(v, x)
        val g = Physics.GROUND_Y * s
        val k = 1.8f * s
        val vest = if (hurt) Color.White else Color(0xFFFF8A2B)
        val skin = if (hurt) Color.White else Color(0xFFE0B48F)
        // legs
        drawLine(Color(0xFF2E3A59), Offset(px, g - 60f * k), Offset(px - 12f * k, g), 7f * k, cap = StrokeCap.Round)
        drawLine(Color(0xFF2E3A59), Offset(px, g - 60f * k), Offset(px + 12f * k, g), 7f * k, cap = StrokeCap.Round)
        // backpack engine
        drawRoundRect(Color(0xFF3A3F4A), Offset(px + 6f * k, g - 112f * k), Size(30f * k, 46f * k), CornerRadius(6f * k))
        // body + vest stripes
        drawRoundRect(vest, Offset(px - 16f * k, g - 120f * k), Size(32f * k, 62f * k), CornerRadius(10f * k))
        drawRect(Color(0xFFF4F4F4).copy(alpha = 0.85f), Offset(px - 16f * k, g - 96f * k), Size(32f * k, 5f * k))
        drawRect(Color(0xFFF4F4F4).copy(alpha = 0.85f), Offset(px - 16f * k, g - 82f * k), Size(32f * k, 5f * k))
        // head + cap
        drawCircle(skin, 13f * k, Offset(px, g - 134f * k))
        drawRoundRect(Color(0xFF2F6FE0), Offset(px - 14f * k, g - 150f * k), Size(26f * k, 10f * k), CornerRadius(4f * k))
        drawRect(Color(0xFF2F6FE0), Offset(px - 24f * k, g - 143f * k), Size(14f * k, 4f * k))
        drawCircle(Color(0xFF1B1F27), 2f * k, Offset(px - 6f * k, g - 135f * k))
        // the blower tube, pointing left
        val wob = sin(t * 30f) * blowing * 2f * k
        drawLine(Color(0xFF5A606B), Offset(px - 6f * k, g - 88f * k), Offset(px - 70f * k, g - 70f * k + wob), 9f * k, cap = StrokeCap.Round)
        drawLine(Color(0xFFFF8A2B), Offset(px - 70f * k, g - 70f * k + wob), Offset(px - 82f * k, g - 67f * k + wob), 11f * k, cap = StrokeCap.Round)
        if (blowing > 0.01f) {
            val nx = px - 84f * k; val ny = g - 67f * k
            for (i in 0 until 7) {
                val ph = ((t * 2.2f + i / 7f) % 1f)
                val len = 120f + ph * 620f
                val spread = (ph * 190f) * (if (i % 2 == 0) 1f else -1f) * (i / 7f)
                drawLine(Color.White.copy(alpha = 0.35f * blowing * (1f - ph)),
                    Offset(nx - (len - 90f) * s, ny + spread * 0.6f * s), Offset(nx - len * s, ny + spread * s), 4f * s, cap = StrokeCap.Round)
            }
        }
    }

    /** the big intake: a jumbo jet hovering over the rooftops. [suck] 0..1 spins the engine faster */
    fun intake(v: View, x: Float, y: Float, t: Float, suck: Float, hurt: Boolean, doorGlow: Float) = with(v.scope) {
        val s = v.s
        val px = sx(v, x)
        val py = y * s
        val L = 620f * s
        val body = if (hurt) Color.White else Color(0xFFE3E8EF)
        val shade = Color(0xFFB7C0CC)
        // tail
        path.reset()
        path.moveTo(px + L * 0.38f, py - 30f * s); path.lineTo(px + L * 0.52f, py - 150f * s)
        path.lineTo(px + L * 0.58f, py - 150f * s); path.lineTo(px + L * 0.52f, py - 20f * s); path.close()
        drawPath(path, Color(0xFFD9534F))
        // body
        drawRoundRect(body, Offset(px - L / 2, py - 46f * s), Size(L, 92f * s), CornerRadius(46f * s))
        drawRoundRect(shade, Offset(px - L / 2 + 20f * s, py + 10f * s), Size(L - 40f * s, 30f * s), CornerRadius(15f * s))
        // windows
        var wx = px - L / 2 + 90f * s
        while (wx < px + L * 0.3f) { drawCircle(Color(0xFF5B87C7), 7f * s, Offset(wx, py - 14f * s)); wx += 32f * s }
        drawRoundRect(Color(0xFF2B3A55), Offset(px - L / 2 + 22f * s, py - 26f * s), Size(40f * s, 20f * s), CornerRadius(8f * s))
        // cargo door: the weak spot
        val door = Color(0xFFFFC857).copy(alpha = 0.45f + 0.5f * doorGlow)
        drawRoundRect(door, Offset(px + 145f * s, py - 4f * s), Size(110f * s, 48f * s), CornerRadius(8f * s))
        drawRoundRect(Color(0xFF6B5A2B), Offset(px + 145f * s, py - 4f * s), Size(110f * s, 48f * s), CornerRadius(8f * s), style = Stroke(3f * s))
        // wing + engine pod under it
        path.reset()
        path.moveTo(px - 60f * s, py + 10f * s); path.lineTo(px + 120f * s, py + 10f * s)
        path.lineTo(px + 10f * s, py + 120f * s); path.lineTo(px - 70f * s, py + 120f * s); path.close()
        drawPath(path, shade)
        val ex = px - 110f * s; val ey = py + 150f * s
        drawRoundRect(Color(0xFF8E98A6), Offset(ex - 20f * s, ey - 34f * s), Size(150f * s, 68f * s), CornerRadius(34f * s))
        drawCircle(Color(0xFF1B1F27), 32f * s, Offset(ex, ey))
        val spin = t * (6f + suck * 30f)
        for (i in 0 until 6) {
            val a = spin + i * 1.047f
            drawLine(Color(0xFF8E98A6), Offset(ex, ey), Offset(ex + cos(a) * 28f * s, ey + sin(a) * 28f * s), 4f * s)
        }
        drawCircle(Color(0xFFDDE3EA), 6f * s, Offset(ex, ey))
        if (suck > 0.05f) for (i in 0 until 8) {
            val ph = ((t * 1.6f + i / 8f) % 1f)
            val a = i * 0.785f + t
            val r = (40f + (1f - ph) * 260f) * s
            drawCircle(Color.White.copy(alpha = 0.25f * suck * ph), 4f * s, Offset(ex + cos(a) * r, ey + sin(a) * r * 0.7f))
        }
    }

    /** the street sweeper truck, driving along the street */
    fun sweeper(v: View, x: Float, dir: Float, t: Float, hurt: Boolean, hatchGlow: Float) = with(v.scope) {
        val s = v.s
        val px = sx(v, x)
        val g = Physics.GROUND_Y * s
        val body = if (hurt) Color.White else Color(0xFFF2C230)
        val W = 380f * s; val H = 170f * s
        val left = px - W / 2
        drawRoundRect(body, Offset(left, g - H - 24f * s), Size(W, H), CornerRadius(16f * s))
        drawRect(Color(0xFF2B2E3A).copy(alpha = 0.6f), Offset(left, g - 84f * s), Size(W, 12f * s))
        // cab window on the driving side
        val cabX = if (dir < 0) left + 16f * s else left + W - 96f * s
        drawRoundRect(Color(0xFF6FA8DC), Offset(cabX, g - H - 6f * s), Size(80f * s, 56f * s), CornerRadius(8f * s))
        // hatch on top: weak spot
        drawRoundRect(Color(0xFFFF7043).copy(alpha = 0.5f + 0.5f * hatchGlow), Offset(px - 70f * s, g - H - 40f * s), Size(140f * s, 18f * s), CornerRadius(6f * s))
        // flashing light
        val on = sin(t * 9f) > 0
        drawCircle(if (on) Color(0xFFFFA726) else Color(0xFF8A5A1A), 14f * s, Offset(px + 110f * s * -dir, g - H - 36f * s))
        // wheels
        for (wx in listOf(left + 70f * s, left + W - 70f * s)) {
            drawCircle(Color(0xFF1B1F27), 30f * s, Offset(wx, g - 24f * s))
            drawCircle(Color(0xFF8E98A6), 10f * s, Offset(wx, g - 24f * s))
        }
        // spinning brush in front
        val bx = if (dir < 0) left - 30f * s else left + W + 30f * s
        val by = g - 40f * s
        rotate(t * 600f * -dir, Offset(bx, by)) {
            for (i in 0 until 10) {
                val a = i * 0.628f
                drawLine(Color(0xFF8D6E63), Offset(bx, by), Offset(bx + cos(a) * 44f * s, by + sin(a) * 44f * s), 5f * s, cap = StrokeCap.Round)
            }
        }
        drawCircle(Color(0xFF5D4037), 12f * s, Offset(bx, by))
    }

    fun shot(v: View, x: Float, y: Float, r: Float, kind: Int, t: Float) = with(v.scope) {
        val s = v.s
        val px = sx(v, x); val py = y * s
        when (kind) {
            0 -> rotate(t * 220f + x, Offset(px, py)) { // leaf
                drawOval(if ((x.toInt() / 7) % 2 == 0) Color(0xFFE08A2E) else Color(0xFF8BBF4A), Offset(px - r * s, py - r * 0.55f * s), Size(r * 2 * s, r * 1.1f * s))
                drawLine(Color(0xFF5D4037), Offset(px - r * s, py), Offset(px + r * s, py), 2f * s)
            }
            1 -> rotate(t * 90f + x, Offset(px, py)) { // suitcase
                drawRoundRect(Color(0xFF8D5A3B), Offset(px - r * s, py - r * 0.7f * s), Size(r * 2 * s, r * 1.4f * s), CornerRadius(6f * s))
                drawRect(Color(0xFF5D3A26), Offset(px - 4f * s, py - r * 0.7f * s), Size(8f * s, r * 1.4f * s))
                drawRoundRect(Color(0xFF3E2A1E), Offset(px - 12f * s, py - r * 0.7f * s - 8f * s), Size(24f * s, 9f * s), CornerRadius(4f * s), style = Stroke(3f * s))
            }
            2 -> { // dust ball
                drawCircle(Color(0xFF9E9E9E).copy(alpha = 0.85f), r * s, Offset(px, py))
                drawCircle(Color(0xFFBDBDBD).copy(alpha = 0.7f), r * 0.6f * s, Offset(px - r * 0.35f * s, py - r * 0.3f * s))
            }
            3 -> { // a sock, harmless confetti after the plane fight
                drawLine(listOf(Color(0xFFE57373), Color(0xFF64B5F6), Color(0xFFFFF176))[(x.toInt() / 13 and 0x7fffffff) % 3],
                    Offset(px - r * s, py), Offset(px + r * s, py + r * 0.6f * s), 9f * s, cap = StrokeCap.Round)
            }
        }
    }

    // ---------------- cutscene frame ----------------

    /** letterbox bars plus the dialog box. [k] eases the bars in, [chars] is how much text is typed */
    fun cutscene(v: View, k: Float, speaker: String?, color: Color, text: String, chars: Int, t: Float, done: Boolean) = with(v.scope) {
        val s = v.s
        val bar = 95f * s * k
        drawRect(Color.Black, Offset.Zero, Size(size.width, bar))
        drawRect(Color.Black, Offset(0f, size.height - bar), Size(size.width, bar))
        if (k < 0.6f) return@with
        val a = ((k - 0.6f) / 0.4f).coerceIn(0f, 1f)
        val w = (size.width * 0.62f).coerceAtMost(1100f * s)
        val x0 = (size.width - w) / 2
        val shown = text.take(chars)
        val style = TextStyle(color = Color.White.copy(alpha = a), fontSize = (27f * s / density).sp, fontWeight = FontWeight.Medium,
            fontStyle = if (speaker == null) FontStyle.Italic else FontStyle.Normal)
        val layout = v.text.measure(shown, style, constraints = Constraints(maxWidth = (w - 56f * s).toInt().coerceAtLeast(10)))
        val full = v.text.measure(text, style, constraints = Constraints(maxWidth = (w - 56f * s).toInt().coerceAtLeast(10)))
        val h = full.size.height + (if (speaker != null) 76f else 48f) * s
        val y0 = size.height - bar - h - 18f * s
        drawRoundRect(Color(0xFF0D1524).copy(alpha = 0.86f * a), Offset(x0, y0), Size(w, h), CornerRadius(26f * s))
        drawRoundRect(Color.White.copy(alpha = 0.14f * a), Offset(x0, y0), Size(w, h), CornerRadius(26f * s), style = Stroke(2f * s))
        var ty = y0 + 22f * s
        if (speaker != null) {
            val nl = v.text.measure(speaker, TextStyle(color = color.copy(alpha = a), fontSize = (22f * s / density).sp, fontWeight = FontWeight.Black))
            drawRoundRect(color.copy(alpha = 0.2f * a), Offset(x0 + 22f * s, ty - 4f * s), Size(nl.size.width + 24f * s, nl.size.height + 8f * s), CornerRadius(50f * s))
            drawText(nl, topLeft = Offset(x0 + 34f * s, ty))
            ty += nl.size.height + 14f * s
        }
        drawText(layout, topLeft = Offset(x0 + 28f * s, ty))
        if (done && sin(t * 5f) > -0.3f) {
            val hint = v.text.measure("tap", TextStyle(color = Color.White.copy(alpha = 0.55f * a), fontSize = (18f * s / density).sp, fontWeight = FontWeight.Bold))
            drawText(hint, topLeft = Offset(x0 + w - hint.size.width - 24f * s, y0 + h - hint.size.height - 14f * s))
        }
    }

    /** a soft red flash at the edges when the bag gets hit in a boss fight */
    fun hurtFlash(v: View, a: Float) = with(v.scope) {
        if (a <= 0f) return@with
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0xFFFF3B30).copy(alpha = 0.35f * a)),
            center = Offset(size.width / 2, size.height / 2), radius = size.width * 0.7f), Offset.Zero, size)
    }

    private fun lerpC(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))
}
