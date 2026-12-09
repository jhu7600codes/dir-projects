package app.thirdoption.sims

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Buzz
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberBuzz
import kotlinx.coroutines.delay
import kotlin.math.hypot

@Composable
fun PordSim(onBack: () -> Unit) {
    val buzz = rememberBuzz()
    var mode by remember { mutableStateOf("pord") }
    var touching by remember { mutableStateOf(false) }
    var near by remember { mutableFloatStateOf(0f) } // 1 = right on it, 0 = far away
    var temp by remember { mutableFloatStateOf(20f) }

    // temperature chases its target. pord is warm only while you touch it, and cold the moment you go.
    LaunchedEffect(mode) {
        while (true) {
            val target = when (mode) {
                "hot" -> 70f
                "cold" -> -10f
                else -> if (touching) 38f + 20f * near else -15f
            }
            temp += (target - temp) * 0.12f
            if (mode == "pord" && touching) buzz(Buzz.TICK)
            delay(60)
        }
    }
    val warmth = ((temp + 15f) / 85f).coerceIn(0f, 1f)
    val color by animateColorAsState(lerp(Color(0xFF6EC8FF), Color(0xFFFF6A2B), warmth), tween(150), label = "c")

    SimScaffold("hot / cold / pord", onBack) {
        OptionChips(listOf("hot", "cold"), mode, "pord") { mode = it }
        Box(
            Modifier.fillMaxWidth().weight(1f).pointerInput(mode) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val p = e.changes.firstOrNull()
                        val wasTouching = touching
                        touching = p?.pressed == true
                        if (p != null && touching) {
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val d = hypot(p.position.x - c.x, p.position.y - c.y)
                            near = (1f - d / (size.width * 0.6f)).coerceIn(0f, 1f)
                            // drifting away from it makes it go cold, so it should feel that way
                            if (near < 0.35f) touching = false
                        }
                        if (wasTouching != touching) buzz(if (touching) Buzz.HEAVY else Buzz.TAP)
                    }
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(180.dp).clip(RoundedCornerShape(40.dp)).background(color),
                contentAlignment = Alignment.Center,
            ) {
                Text("%.1f°".format(temp), style = MaterialTheme.typography.headlineMedium, color = Color.Black)
            }
        }
        Hint(
            when (mode) {
                "hot" -> "hot. always. do not touch."
                "cold" -> "cold. always."
                else -> if (touching) "warm. stay." else "touch it. then move away. it notices."
            },
        )
    }
}
