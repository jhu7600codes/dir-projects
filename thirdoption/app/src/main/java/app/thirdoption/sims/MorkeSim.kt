package app.thirdoption.sims

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun MorkeSim(onBack: () -> Unit) {
    var mode by remember { mutableStateOf("eating") }
    var soup by remember { mutableFloatStateOf(1f) }
    var going by remember { mutableStateOf(false) }
    var t by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(going) {
        while (going && soup > 0f) {
            t += 0.15f
            soup = when (mode) {
                "eating" -> soup - 0.01f
                "drinking" -> soup - 0.02f
                // morking: eaten and drunk at once. sometimes the bowl gets fuller.
                else -> (soup + if (Random.nextInt(4) == 0) 0.03f else -0.025f).coerceAtMost(1f)
            }
            delay(60)
        }
        going = false
    }
    val tilt by animateFloatAsState(if (going && mode != "eating") -25f else 0f, label = "tilt")
    val spoonY = if (going && mode != "drinking") kotlin.math.sin(t) * 60f else 0f

    SimScaffold("eating / drinking / morke", onBack) {
        OptionChips(listOf("eating", "drinking"), mode, "morke") { mode = it; going = false }
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val cx = size.width / 2; val cy = size.height * 0.55f
            rotate(tilt, Offset(cx, cy)) {
                drawArc(Color(0xFF6D4C41), 0f, 180f, true, Offset(cx - 220f, cy - 160f), Size(440f, 320f))
                val level = soup.coerceIn(0f, 1f)
                drawArc(Color(0xFFD9A441), 0f, 180f, true, Offset(cx - 190f * level, cy - 120f * level + 20f), Size(380f * level, 240f * level))
            }
            if (mode != "drinking") {
                drawOval(Color(0xFFC9CED6), Offset(cx + 120f, cy - 260f + spoonY), Size(80f, 50f))
                drawRect(Color(0xFFC9CED6), Offset(cx + 190f, cy - 245f + spoonY), Size(160f, 12f))
            }
        }
        LinearProgressIndicator(progress = { soup.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Text(
            when {
                soup <= 0f -> "the soup is gone. it was ${mode}ed."
                mode == "morke" && going -> "you are morking. the soup is unsure what is happening."
                going -> "you are $mode the soup"
                else -> "soup: ${(soup * 100).toInt()}%"
            },
            color = MaterialTheme.colorScheme.tertiary,
        )
        Button(onClick = { if (soup <= 0f) soup = 1f else going = !going }, modifier = Modifier.fillMaxWidth()) {
            Text(if (soup <= 0f) "more soup" else if (going) "stop" else "start $mode")
        }
        Hint("morke is eating and drinking at the same time")
    }
}
