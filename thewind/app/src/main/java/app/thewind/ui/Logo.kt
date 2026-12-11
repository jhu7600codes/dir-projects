package app.thewind.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * the theWIND logo: a slanted "WIND" being pushed along, a little "the" tucked on top,
 * wind streaks sweeping through it and theBAG riding the end of the big one.
 */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    val anim = rememberInfiniteTransition(label = "logo")
    val bob by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "bob")
    val sky = Color(0xFF8FD3FF)
    Box(modifier.size(222.dp, 92.dp).semantics { contentDescription = "theWIND" }) {
        // streaks behind the letters
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val big = Path().apply {
                moveTo(w * 0.02f, h * 0.86f)
                cubicTo(w * 0.30f, h * 0.98f, w * 0.62f, h * 0.70f, w * 0.80f, h * 0.48f)
                cubicTo(w * 0.86f, h * 0.40f, w * 0.90f, h * 0.36f, w * 0.93f, h * 0.36f)
            }
            drawPath(big, Brush.horizontalGradient(listOf(sky.copy(alpha = 0f), sky.copy(alpha = 0.9f), Color.White)),
                style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
            val small = Path().apply {
                moveTo(w * 0.14f, h * 0.97f)
                cubicTo(w * 0.40f, h * 1.02f, w * 0.60f, h * 0.88f, w * 0.72f, h * 0.76f)
            }
            drawPath(small, Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.55f))),
                style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
            // theBAG riding the tip of the big streak
            val bx = w * 0.935f; val by = h * 0.30f - bob * 4.dp.toPx()
            val u = 1.dp.toPx()
            rotate(12f - bob * 8f, Offset(bx, by)) {
                val bag = Path().apply {
                    moveTo(bx - 9 * u, by - 6 * u)
                    lineTo(bx - 6 * u, by - 6 * u)
                    cubicTo(bx - 6 * u, by - 12 * u, bx - 1 * u, by - 12 * u, bx - 1 * u, by - 6 * u)
                    lineTo(bx + 2 * u, by - 6 * u)
                    cubicTo(bx + 2 * u, by - 12 * u, bx + 7 * u, by - 12 * u, bx + 7 * u, by - 6 * u)
                    lineTo(bx + 10 * u, by - 6 * u)
                    lineTo(bx + 12 * u, by + 11 * u)
                    cubicTo(bx + 6 * u, by + 15 * u, bx - 6 * u, by + 15 * u, bx - 11 * u, by + 11 * u)
                    close()
                }
                drawPath(bag, Color(0xFFF7F7F2))
                drawPath(bag, Color.Black.copy(alpha = 0.25f), style = Stroke(1.2f * u))
                drawLine(Color.Black.copy(alpha = 0.35f), Offset(bx - 5 * u, by + 1 * u), Offset(bx + 5 * u, by + 1 * u), 1.2f * u, cap = StrokeCap.Round)
            }
        }
        Text(
            "the", fontSize = 17.sp, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic,
            color = Color.White.copy(alpha = 0.9f), modifier = Modifier.offset(x = 6.dp, y = 0.dp),
            style = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.3f), Offset(0f, 2f), 6f)),
        )
        Text(
            "WIND", fontSize = 54.sp, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, letterSpacing = (-1).sp,
            modifier = Modifier.offset(x = 4.dp, y = 10.dp),
            style = TextStyle(
                brush = Brush.linearGradient(listOf(Color.White, Color(0xFFDDF2FF), sky)),
                shadow = Shadow(Color(0xFF0B2A55).copy(alpha = 0.45f), Offset(4f, 6f), 12f),
            ),
        )
    }
}
