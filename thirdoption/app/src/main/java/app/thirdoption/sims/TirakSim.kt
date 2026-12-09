package app.thirdoption.sims

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold

@Composable
fun TirakSim(onBack: () -> Unit) {
    var thing by remember { mutableStateOf("pillow") }
    val comfort by animateFloatAsState(
        when (thing) { "pillow" -> 0.6f; "blanket" -> 0.7f; else -> 1.15f }, label = "c",
    )

    SimScaffold("pillow / blanket / tirak", onBack) {
        OptionChips(listOf("pillow", "blanket"), thing, "tirak") { thing = it }
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val bedY = size.height * 0.55f
            // bed and a sleeping person, roughly
            drawRoundRect(Color(0xFF5D4037), Offset(20f, bedY), Size(size.width - 40f, 70f), CornerRadius(12f))
            drawRoundRect(Color(0xFFCFD8DC), Offset(30f, bedY - 30f), Size(size.width - 60f, 34f), CornerRadius(10f))
            drawCircle(Color(0xFFE0B48C), 40f, Offset(110f, bedY - 70f))
            drawRoundRect(Color(0xFF546E7A), Offset(150f, bedY - 90f), Size(size.width - 230f, 70f), CornerRadius(30f))
            val soft = Color(0xFFB39DDB)
            when (thing) {
                "pillow" -> drawRoundRect(Color(0xFFF5F5F5), Offset(40f, bedY - 50f), Size(150f, 40f), CornerRadius(18f))
                "blanket" -> drawRoundRect(Color(0xFF7986CB), Offset(140f, bedY - 110f), Size(size.width - 190f, 100f), CornerRadius(26f))
                else -> {
                    // tirak: under your head, over your body, and somehow also under your feet
                    drawRoundRect(soft, Offset(40f, bedY - 50f), Size(150f, 40f), CornerRadius(18f))
                    drawRoundRect(soft.copy(alpha = 0.85f), Offset(140f, bedY - 112f), Size(size.width - 190f, 100f), CornerRadius(26f))
                    drawRoundRect(soft, Offset(size.width - 120f, bedY - 40f), Size(90f, 36f), CornerRadius(14f))
                }
            }
        }
        LinearProgressIndicator(progress = { comfort.coerceAtMost(1f) }, modifier = Modifier.fillMaxWidth())
        Text(
            when (thing) {
                "pillow" -> "comfort: ${(comfort * 100).toInt()}%. head ok. cold feet."
                "blanket" -> "comfort: ${(comfort * 100).toInt()}%. warm. neck hurts."
                else -> "comfort: ${(comfort * 100).toInt()}%. that is more than all of it."
            },
            color = MaterialTheme.colorScheme.tertiary,
        )
        Hint("tirak supports your head and covers you. nobody knows where it ends.")
    }
}
