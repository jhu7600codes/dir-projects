package app.thirdoption.sims

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay

@Composable
fun GrienSim(onBack: () -> Unit) {
    var device by remember { mutableStateOf("phone") }
    var result by remember { mutableStateOf("") }
    var boot by remember { mutableFloatStateOf(0f) }

    // grien boots to 99 percent, then thinks about it and goes back
    LaunchedEffect(device) {
        boot = 0f
        result = ""
        if (device == "grien") while (true) {
            while (boot < 0.99f) { boot += 0.01f; delay(40) }
            delay(1200)
            while (boot > 0.6f) { boot -= 0.01f; delay(20) }
        }
    }
    val morph by rememberInfiniteTransition(label = "g").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Reverse), label = "m",
    )

    SimScaffold("phone / computer / grien", onBack) {
        OptionChips(listOf("phone", "computer"), device, "grien") { device = it }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val (w, h) = when (device) {
                "phone" -> 120f to 230f
                "computer" -> 260f to 170f
                // grien cannot decide its shape
                else -> (120f + 140f * morph) to (230f - 60f * morph)
            }
            Box(
                Modifier.size(w.dp, h.dp).clip(RoundedCornerShape(if (device == "phone") 22.dp else 8.dp))
                    .background(Color(0xFF0F1115))
                    .border(6.dp, if (device == "grien") Color(0xFF7CE36B) else Color(0xFF555B66), RoundedCornerShape(if (device == "phone") 22.dp else 8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when (device) {
                        "phone" -> "12:00"
                        "computer" -> "desktop"
                        else -> "grien os ${(boot * 100).toInt()}%"
                    },
                    color = Color(0xFFCCD6E0),
                )
            }
        }
        if (device == "grien") LinearProgressIndicator(progress = { boot }, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            result = when (device) {
                "phone" -> "you scrolled for 40 minutes"
                "computer" -> "you compiled something. it worked."
                else -> listOf(
                    "you griened. it griened back.",
                    "grien is in your pocket and on your desk. neither fits.",
                    "grien asked you to update grien. grien is the update.",
                ).random()
            }
        }) { Text("use it") }
        Hint(result.ifEmpty { "pick a device and use it" })
    }
}
