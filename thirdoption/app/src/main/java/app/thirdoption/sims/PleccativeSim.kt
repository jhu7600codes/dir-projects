package app.thirdoption.sims

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun PleccativeSim(onBack: () -> Unit) {
    var x by remember { mutableFloatStateOf(2f) } // the normal part
    var p by remember { mutableFloatStateOf(0f) } // the pleccative part, sideways from zero
    val unit = 70f

    val kind = when {
        abs(p) > 0.25f -> "pleccative"
        x < -0.05f -> "negative"
        x > 0.05f -> "positive"
        else -> "zero"
    }

    SimScaffold("negative / positive / pleccative", onBack) {
        Canvas(
            Modifier.fillMaxWidth().weight(1f).pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    x = ((change.position.x - size.width / 2) / unit).coerceIn(-5f, 5f)
                    p = ((size.height / 2 - change.position.y) / unit).coerceIn(-4f, 4f)
                }
            },
        ) {
            val o = Offset(size.width / 2, size.height / 2)
            // the normal number line
            drawLine(Color(0xFF8899AA), Offset(0f, o.y), Offset(size.width, o.y), 4f)
            for (i in -5..5) {
                drawLine(Color(0xFF8899AA), Offset(o.x + i * unit, o.y - 10f), Offset(o.x + i * unit, o.y + 10f), 3f)
            }
            // the pleccative axis: sideways from zero, and a bit crooked
            drawLine(
                Color(0xFF7CE36B), Offset(o.x - 40f, size.height), Offset(o.x + 40f, 0f), 3f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
            )
            val dot = Offset(o.x + x * unit + p * 10f, o.y - p * unit)
            drawCircle(if (kind == "pleccative") Color(0xFF7CE36B) else Color(0xFF9FC3FF), 18f, dot)
        }
        val xs = (x * 10).roundToInt() / 10f
        val ps = (p * 10).roundToInt() / 10f
        Text(
            if (kind == "pleccative") "$xs and $ps plecc" else "$xs",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            when (kind) {
                "pleccative" -> "this number is pleccative. compared to zero it is sideways."
                "negative" -> "negative. less than zero."
                "positive" -> "positive. more than zero."
                else -> "zero. the place pleccative numbers leave from."
            },
            color = MaterialTheme.colorScheme.tertiary,
        )
        OutlinedButton(onClick = { p += 1f }, modifier = Modifier.fillMaxWidth()) { Text("add one pleccative") }
        Hint("drag left and right for normal numbers. drag up and down to go pleccative.")
    }
}
