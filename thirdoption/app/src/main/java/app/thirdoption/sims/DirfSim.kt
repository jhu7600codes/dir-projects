package app.thirdoption.sims

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay

@Composable
fun DirfSim(onBack: () -> Unit) {
    var animal by remember { mutableStateOf("dirf") }
    var asks by remember { mutableIntStateOf(0) }
    var loading by remember { mutableFloatStateOf(0f) }
    var shown by remember { mutableIntStateOf(0) }
    val full = "the dirf is a medium sized animal that is known for being the one that"

    LaunchedEffect(animal, asks) {
        loading = 0f; shown = 0
        if (animal != "dirf") return@LaunchedEffect
        // the explanation stalls at the last word. always.
        launchLoad({ loading = it }, { shown = it }, full.length)
    }
    val wobble by rememberInfiniteTransition(label = "d").animateFloat(
        -1f, 1f, infiniteRepeatable(tween(2100, easing = LinearEasing), RepeatMode.Reverse), label = "w",
    )

    SimScaffold("fox / wolf / dirf", onBack) {
        OptionChips(listOf("fox", "wolf"), animal, "dirf") { animal = it }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val color = when (animal) { "fox" -> Color(0xFFE67E22); "wolf" -> Color(0xFF8E9AA6); else -> Color(0xFF8A7F6A) }
            Box(
                Modifier.size(180.dp)
                    .graphicsLayer {
                        if (animal == "dirf") { translationX = wobble * 18f; scaleY = 1f + wobble * 0.08f }
                    }
                    .let { if (animal == "dirf" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) it.blur(26.dp) else it }
                    .background(
                        if (animal == "dirf") Brush.radialGradient(listOf(color, Color.Transparent))
                        else Brush.linearGradient(listOf(color, color)),
                        CircleShape,
                    ),
            )
        }
        when (animal) {
            "fox" -> Text("the fox is a small orange canine. explained.")
            "wolf" -> Text("the wolf is a large grey canine. explained.")
            else -> {
                LinearProgressIndicator(progress = { loading }, modifier = Modifier.fillMaxWidth())
                Text(full.take(shown) + "_", color = MaterialTheme.colorScheme.tertiary)
            }
        }
        if (animal == "dirf") Button(onClick = { asks++ }, modifier = Modifier.fillMaxWidth()) {
            Text(if (asks == 0) "explain dirf" else "explain dirf again (${asks})")
        }
        Hint(if (animal == "dirf") "explanation unavailable. it was almost available." else "a known animal")
    }
}

private suspend fun launchLoad(setLoad: (Float) -> Unit, setShown: (Int) -> Unit, len: Int) {
    var l = 0f
    var s = 0
    while (l < 0.97f) {
        l += (0.98f - l) * 0.04f
        s = (l * len).toInt().coerceAtMost(len - 6)
        setLoad(l); setShown(s)
        delay(60)
    }
}
