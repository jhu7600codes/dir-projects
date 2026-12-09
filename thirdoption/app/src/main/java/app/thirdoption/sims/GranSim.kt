package app.thirdoption.sims

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import app.thirdoption.ui.Buzz
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberBuzz
import kotlinx.coroutines.delay

private val warnings = listOf(
    "do not touch the lamp.",
    "please.",
    "it is gran. it does not want that.",
    "you touched the gran lamp. it remembers.",
    "the lamp is now slightly more gran.",
    "stop.",
    "...",
)

@Composable
fun GranSim(onBack: () -> Unit) {
    val buzz = rememberBuzz()
    var mode by remember { mutableStateOf("off") }
    var touches by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(flash) { if (flash) { delay(160); flash = false } }

    val room by animateColorAsState(
        when {
            flash -> Color(0xFFEFEFEF)
            mode == "on" -> Color(0xFF3A3220)
            mode == "off" -> Color(0xFF0C0C0E)
            // gran makes the room darker than off
            else -> Color(0xFF000000)
        }, label = "room",
    )

    SimScaffold("on / off / gran", onBack) {
        OptionChips(listOf("on", "off"), mode, "gran") { mode = it }
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp)).background(room)
                .pointerInput(mode) {
                    detectTapGestures {
                        if (mode == "gran") {
                            touches++
                            flash = true
                            buzz(Buzz.HEAVY)
                        }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2; val top = size.height * 0.25f
                val glow = when (mode) {
                    "on" -> Color(0x88FFD36E)
                    "gran" -> Color(0xAA5E2BFF)
                    else -> Color.Transparent
                }
                drawCircle(Brush.radialGradient(listOf(glow, Color.Transparent), Offset(cx, top + 120f), 420f), 420f, Offset(cx, top + 120f))
                val shade = Path().apply {
                    moveTo(cx - 70f, top); lineTo(cx + 70f, top); lineTo(cx + 130f, top + 140f); lineTo(cx - 130f, top + 140f); close()
                }
                drawPath(shade, if (mode == "gran") Color(0xFF3B1E7A) else Color(0xFFD8C7A0))
                drawRect(Color(0xFF6B6B6B), Offset(cx - 6f, top + 140f), Size(12f, 260f))
                drawOval(Color(0xFF4A4A4A), Offset(cx - 90f, top + 390f), Size(180f, 40f))
            }
        }
        Text(
            when {
                mode != "gran" -> "the lamp is $mode"
                touches == 0 -> "the lamp is gran. you should not touch it."
                else -> warnings[(touches - 1).coerceAtMost(warnings.lastIndex)]
            },
            color = MaterialTheme.colorScheme.tertiary,
        )
        Hint(if (mode == "gran") "touched $touches times" else "a lamp")
    }
}
