package app.thirdoption.sims

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay

@Composable
fun KralkedSim(onBack: () -> Unit) {
    var mode by remember { mutableStateOf("closed") }
    var kralk by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(0f) }

    // kralking: always heading somewhere, always halfway there, never done
    LaunchedEffect(mode) {
        progress = 0f
        if (mode == "kralked") while (true) {
            progress += (1f - progress) * 0.02f
            kralk = 40f * progress + 6f * kotlin.math.sin(progress * 50f)
            delay(50)
        }
    }
    val angle by animateFloatAsState(
        when (mode) { "open" -> 75f; "closed" -> 0f; else -> kralk },
        tween(if (mode == "kralked") 60 else 700), label = "door",
    )

    SimScaffold("open / closed / kralked", onBack) {
        OptionChips(listOf("open", "closed"), mode, "kralked") { mode = it }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            // the frame and the dark room behind it
            Box(Modifier.size(170.dp, 300.dp).background(Color(0xFF0A0A0C)))
            Box(
                Modifier.size(160.dp, 290.dp)
                    .graphicsLayer {
                        rotationY = -angle
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        cameraDistance = 12f * density
                    }
                    .background(Color(0xFF8D5A3B)),
            ) {
                Box(Modifier.align(Alignment.CenterEnd).offset((-14).dp).size(16.dp).clip(CircleShape).background(Color(0xFFE0C16E)))
            }
        }
        if (mode == "kralked") {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("kralking... %.4f%%".format(progress * 100), color = MaterialTheme.colorScheme.tertiary)
        }
        Hint(
            when (mode) {
                "open" -> "the door is open"
                "closed" -> "the door is closed"
                else -> "the door is kralked. it is still kralking. it will finish soon."
            },
        )
    }
}
