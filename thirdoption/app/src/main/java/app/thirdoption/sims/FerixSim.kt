package app.thirdoption.sims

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun FerixSim(onBack: () -> Unit) {
    var cpu by remember { mutableStateOf("intel") }
    var running by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf("") }

    LaunchedEffect(running) {
        if (running == 0) return@LaunchedEffect
        result = ""
        if (cpu == "ferix") {
            // ferix finishes before it starts
            progress = 1f
            delay(400)
            progress = 0f
            result = "score: ${Random.nextInt(3, 9)}.${Random.nextInt(10, 99)} ferihertz on 7.5 cores. benchmark finished before it started."
            return@LaunchedEffect
        }
        progress = 0f
        while (progress < 1f) { progress += 0.02f; delay(40) }
        result = when (cpu) {
            "intel" -> "score: ${Random.nextInt(14000, 16000)}. 4.5 ghz, 8 cores. warm."
            else -> "score: ${Random.nextInt(14000, 16000)}. 4.7 ghz, 8 cores. also warm."
        }
    }

    SimScaffold("intel / amd / ferix", onBack) {
        OptionChips(listOf("intel", "amd"), cpu, "ferix") { cpu = it; progress = 0f; result = "" }
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val s = size.minDimension * 0.55f
            val o = Offset((size.width - s) / 2, (size.height - s) / 2)
            val die = when (cpu) { "intel" -> Color(0xFF3D6FB5); "amd" -> Color(0xFFC0392B); else -> Color(0xFF55A84A) }
            // pins
            val pins = if (cpu == "ferix") 7 else 8
            for (i in 0 until pins) {
                val t = o.x + s * (i + 0.5f) / pins
                drawRect(Color(0xFFC9A646), Offset(t - 4f, o.y - 24f), Size(8f, 24f))
                drawRect(Color(0xFFC9A646), Offset(t - 4f, o.y + s), Size(8f, 24f))
            }
            for (i in 0 until 8) {
                val t = o.y + s * (i + 0.5f) / 8
                drawRect(Color(0xFFC9A646), Offset(o.x - 24f, t - 4f), Size(24f, 8f))
                if (cpu != "ferix") drawRect(Color(0xFFC9A646), Offset(o.x + s, t - 4f), Size(24f, 8f))
            }
            drawRect(Color(0xFF2B2B2B), o, Size(s, s))
            drawRect(die, Offset(o.x + s * 0.2f, o.y + s * 0.2f), Size(s * 0.6f, s * 0.6f))
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text(result, color = MaterialTheme.colorScheme.tertiary)
        Button(onClick = { running++ }, modifier = Modifier.fillMaxWidth()) { Text("run benchmark") }
        Hint(if (cpu == "ferix") "ferix: pins on three sides. made by nobody you know." else "a cpu")
    }
}
