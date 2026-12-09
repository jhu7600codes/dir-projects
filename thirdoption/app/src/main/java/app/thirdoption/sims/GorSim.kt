package app.thirdoption.sims

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlin.math.hypot
import kotlin.random.Random

@Composable
fun GorSim(onBack: () -> Unit) {
    var where by remember { mutableStateOf("next to") }
    // gor position, as a fraction of the area. it moves whenever you point near it.
    var gx by remember { mutableFloatStateOf(0.8f) }
    var gy by remember { mutableFloatStateOf(0.2f) }
    var dodges by remember { mutableStateOf(0) }

    // cat position relative to the box center, in box widths
    val (tx, ty) = when (where) {
        "on" -> 0f to -0.85f
        "under" -> 0f to 0.95f
        "next to" -> 1.05f to 0.2f
        "behind" -> 0.35f to -0.35f
        "in" -> 0f to -0.42f
        "out" -> -2.2f to -1.6f
        "over" -> 0f to -1.9f
        else -> 99f to 99f
    }
    val ax by animateFloatAsState(tx, spring(0.6f), label = "x")
    val ay by animateFloatAsState(ty, spring(0.6f), label = "y")

    SimScaffold("cat and box", onBack) {
        OptionChips(listOf("on", "under", "next to", "behind", "in", "out", "over"), where, "gor") { where = it }
        Box(
            Modifier.fillMaxWidth().weight(1f).pointerInput(where) {
                if (where != "gor") return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val p = awaitPointerEvent().changes.firstOrNull() ?: continue
                        val cat = Offset(gx * size.width, gy * size.height)
                        if (hypot(p.position.x - cat.x, p.position.y - cat.y) < size.width * 0.35f) {
                            // you pointed at it, so it is not there anymore
                            gx = if (p.position.x > size.width / 2) Random.nextFloat() * 0.3f + 0.05f else Random.nextFloat() * 0.3f + 0.65f
                            gy = if (p.position.y > size.height / 2) Random.nextFloat() * 0.3f + 0.05f else Random.nextFloat() * 0.3f + 0.65f
                            dodges++
                        }
                    }
                }
            },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val bw = size.width * 0.32f
                val box = Offset(size.width / 2, size.height * 0.6f)
                val catAt = if (where == "gor") Offset(gx * size.width, gy * size.height)
                else Offset(box.x + ax * bw, box.y + ay * bw)
                val catScale = if (where == "in") 0.55f else 1f
                val behind = where == "behind" || where == "in"
                if (behind) drawCat(catAt, bw * 0.45f * catScale, if (where == "gor") 0.35f else 1f)
                drawBox(box, bw)
                if (!behind) drawCat(catAt, bw * 0.45f, if (where == "gor") 0.35f else 1f)
            }
        }
        Text(
            if (where == "gor") "the cat is gor the box. point at it." else "the cat is $where the box",
            color = MaterialTheme.colorScheme.tertiary,
        )
        Hint(if (where == "gor") "you pointed $dodges times. it was never there." else "tap a word to move the cat")
    }
}

private fun DrawScope.drawBox(c: Offset, w: Float) {
    drawRect(Color(0xFFB08150), Offset(c.x - w / 2, c.y - w / 2), Size(w, w))
    drawRect(Color(0xFF8C6239), Offset(c.x - w / 2, c.y - w / 2), Size(w, w * 0.15f))
}

private fun DrawScope.drawCat(c: Offset, r: Float, alpha: Float) {
    val fur = Color(0xFFE6A45C).copy(alpha = alpha)
    drawOval(fur, Offset(c.x - r, c.y - r * 0.2f), Size(r * 2, r * 1.3f))
    drawCircle(fur, r * 0.6f, Offset(c.x, c.y - r * 0.5f))
    val ear = Path().apply {
        moveTo(c.x - r * 0.55f, c.y - r * 0.7f); lineTo(c.x - r * 0.35f, c.y - r * 1.3f); lineTo(c.x - r * 0.1f, c.y - r * 0.95f); close()
        moveTo(c.x + r * 0.55f, c.y - r * 0.7f); lineTo(c.x + r * 0.35f, c.y - r * 1.3f); lineTo(c.x + r * 0.1f, c.y - r * 0.95f); close()
    }
    drawPath(ear, fur)
    drawCircle(Color.Black.copy(alpha = alpha), r * 0.08f, Offset(c.x - r * 0.22f, c.y - r * 0.55f))
    drawCircle(Color.Black.copy(alpha = alpha), r * 0.08f, Offset(c.x + r * 0.22f, c.y - r * 0.55f))
}
