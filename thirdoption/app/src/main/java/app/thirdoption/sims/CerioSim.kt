package app.thirdoption.sims

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay

@Composable
fun CerioSim(onBack: () -> Unit) {
    var mode by remember { mutableStateOf("photo") }
    var recording by remember { mutableStateOf(false) }
    var secs by remember { mutableIntStateOf(0) }
    var captured by remember { mutableStateOf<Float?>(null) }
    var result by remember { mutableStateOf("") }
    var cerioPhase by remember { mutableFloatStateOf(0f) }

    val live by rememberInfiniteTransition(label = "v").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse), label = "b",
    )
    LaunchedEffect(recording) { while (recording) { delay(1000); secs++ } }
    // a cerio is a still that keeps moving a little, very slowly, when you are not looking straight at it
    LaunchedEffect(captured, mode) { while (mode == "cerio" && captured != null) { cerioPhase += 0.004f; delay(40) } }

    SimScaffold("photo / video / cerio", onBack) {
        OptionChips(listOf("photo", "video"), mode, "cerio") { mode = it; recording = false; captured = null; result = "" }
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp)).background(Color.Black)) {
            Scene(live)
        }
        Hint("result")
        Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF15161A))) {
            captured?.let { Scene(if (mode == "cerio") (it + cerioPhase) % 1f else it) }
        }
        Text(result, color = MaterialTheme.colorScheme.tertiary)
        Button(onClick = {
            when (mode) {
                "photo" -> { captured = live; result = "photo. 1 frame. still." }
                "video" -> if (recording) {
                    recording = false; captured = live; result = "video. $secs seconds. it played once."
                } else { secs = 0; recording = true; result = "recording..." }
                else -> {
                    captured = live; cerioPhase = 0f
                    result = listOf(
                        "cerio. 0.5 photos long.",
                        "cerio captured. it is still. it is moving. it is still.",
                        "cerio. duration: a bit.",
                    ).random()
                }
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    mode == "video" && recording -> "stop  ${secs}s"
                    mode == "video" -> "record"
                    mode == "photo" -> "take photo"
                    else -> "take cerio"
                },
            )
        }
    }
}

@Composable
private fun Scene(t: Float) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF2D4F6E))
        drawRect(Color(0xFF3C6E47), Offset(0f, size.height * 0.7f))
        drawCircle(Color(0xFFFFD36E), size.minDimension * 0.12f, Offset(size.width * (0.15f + 0.7f * t), size.height * 0.3f))
        drawCircle(Color(0xFFE8E8E8), size.minDimension * 0.06f, Offset(size.width * (0.9f - 0.6f * t), size.height * 0.62f))
    }
}
