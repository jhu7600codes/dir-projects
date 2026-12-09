package app.thirdoption.sims

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold

@Composable
fun CradeSim(onBack: () -> Unit) {
    var thing by remember { mutableStateOf("chair") }
    var said by remember { mutableStateOf("") }
    val lean by animateFloatAsState(if (thing == "crade") 4f else 0f, label = "lean")

    SimScaffold("chair / table / crade", onBack) {
        OptionChips(listOf("chair", "table"), thing, "crade") { thing = it; said = "" }
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val wood = Color(0xFFA47148)
            val cx = size.width / 2; val floor = size.height * 0.85f
            drawRect(Color(0xFF2A2A2E), Offset(0f, floor), Size(size.width, 6f))
            rotate(lean, Offset(cx, floor)) {
                when (thing) {
                    "chair" -> {
                        drawRect(wood, Offset(cx - 90f, floor - 180f), Size(180f, 24f))
                        drawRect(wood, Offset(cx - 90f, floor - 420f), Size(24f, 420f))
                        drawRect(wood, Offset(cx + 66f, floor - 180f), Size(24f, 180f))
                    }
                    "table" -> {
                        drawRect(wood, Offset(cx - 260f, floor - 300f), Size(520f, 30f))
                        drawRect(wood, Offset(cx - 240f, floor - 270f), Size(26f, 270f))
                        drawRect(wood, Offset(cx + 214f, floor - 270f), Size(26f, 270f))
                    }
                    else -> {
                        // too tall to sit on, too small to eat at, has a backrest on the wrong side
                        drawRect(wood, Offset(cx - 150f, floor - 360f), Size(300f, 26f))
                        drawRect(wood, Offset(cx - 140f, floor - 334f), Size(22f, 334f))
                        drawRect(wood, Offset(cx + 118f, floor - 334f), Size(22f, 334f))
                        drawRect(wood, Offset(cx + 128f, floor - 600f), Size(22f, 240f))
                        drawRect(wood, Offset(cx - 150f, floor - 470f), Size(22f, 110f))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                said = when (thing) {
                    "chair" -> "you sat down. nice."
                    "table" -> "you sat on the table. people are looking."
                    else -> "you sat on the crade. your feet do not reach. your knees are at dinner."
                }
            }, modifier = Modifier.weight(1f)) { Text("sit") }
            OutlinedButton(onClick = {
                said = when (thing) {
                    "chair" -> "the cup is on the chair. weird but okay."
                    "table" -> "the cup is on the table. correct."
                    else -> "you put the cup on the crade. the cup is now sitting."
                }
            }, modifier = Modifier.weight(1f)) { Text("put a cup on it") }
        }
        Text(said, color = MaterialTheme.colorScheme.tertiary)
        Hint("crade: furniture")
    }
}
