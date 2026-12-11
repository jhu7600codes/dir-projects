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

/** drawing for story mode: the cart, the park and the cutscene frame */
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
