package app.thirdoption.sims

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.thirdoption.data.Phase
import app.thirdoption.data.phaseOf
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberNow
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import kotlin.random.Random

@Composable
fun DayNightTrianSim(onBack: () -> Unit) {
    val now = rememberNow()
    val live = phaseOf(now.hour)
    // "live" follows the clock, the chips let you peek at the others
    var peek by remember { mutableStateOf<Phase?>(null) }
    val phase = peek ?: live

    val sky by animateColorAsState(
        when (phase) {
            Phase.DAY -> Color(0xFF6FB7FF)
            Phase.NIGHT -> Color(0xFF0B1530)
            Phase.TRIAN -> Color(0xFF6E6A3A)
        },
        tween(1200), label = "sky",
    )
    val label = phase.name.lowercase()

    // during trian a green thing shows up for a moment, somewhere
    var green by remember { mutableStateOf(false) }
    var gx by remember { mutableStateOf(0.5f) }
    var gy by remember { mutableStateOf(0.5f) }
    LaunchedEffect(phase) {
        green = false
        while (phase == Phase.TRIAN) {
            delay(Random.nextLong(2500, 6000))
            gx = Random.nextFloat(); gy = Random.nextFloat()
            green = true
            delay(Random.nextLong(250, 700))
            green = false
        }
    }

    SimScaffold("day / night / trian", onBack) {
        OptionChips(listOf("day", "night"), peek?.name?.lowercase() ?: "", "trian") { picked ->
            val p = Phase.valueOf(picked.uppercase())
            peek = if (peek == p || p == live) null else p
        }
        Hint(if (peek == null) "live. 12-20 day, 20-04 night, 04-12 trian" else "peeking. tap it again to go back to live")
        Box(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).background(sky),
        ) {
            BoxWithSize { w, h ->
                androidx.compose.animation.AnimatedVisibility(
                    visible = green,
                    enter = scaleIn() + fadeIn(tween(80)),
                    exit = fadeOut(tween(120)) + scaleOut(),
                    modifier = Modifier.offset(w * gx * 0.8f, h * gy * 0.8f),
                ) {
                    Box(Modifier.size(38.dp, 22.dp).clip(CircleShape).background(Color(0xFF39FF14)))
                }
            }
            when (phase) {
                Phase.DAY -> Box(Modifier.align(Alignment.TopEnd).offset((-30).dp, 30.dp).size(70.dp).clip(CircleShape).background(Color(0xFFFFE07A)))
                Phase.NIGHT -> Box(Modifier.align(Alignment.TopEnd).offset((-30).dp, 30.dp).size(50.dp).clip(CircleShape).background(Color(0xFFDDE3F0)))
                // trian has something in the sky but it is a square and it is not centered on anything
                Phase.TRIAN -> Box(Modifier.align(Alignment.TopStart).offset(37.dp, 51.dp).size(44.dp).background(Color(0xFFB9C27A)))
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    now.format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                    style = MaterialTheme.typography.displayMedium,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White,
                )
                Text("it is $label", style = MaterialTheme.typography.titleLarge, color = Color.White)
                if (phase == Phase.TRIAN) Hint("did you see that")
            }
        }
    }
}
