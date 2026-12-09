package app.thirdoption.sims

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
fun DiordSim(onBack: () -> Unit) {
    var mode by remember { mutableStateOf("keyboard") }
    var text by remember { mutableStateOf("") }
    var cx by remember { mutableFloatStateOf(100f) }
    var cy by remember { mutableFloatStateOf(60f) }
    var travel by remember { mutableFloatStateOf(0f) }

    SimScaffold("keyboard / mouse / diord", onBack) {
        OptionChips(listOf("keyboard", "mouse"), mode, "diord") { mode = it }
        Box(
            Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF15161A)).padding(12.dp),
        ) {
            Text(text + "|", fontFamily = FontFamily.Monospace, color = Color(0xFFD8DEE9))
            if (mode != "keyboard") {
                Box(
                    Modifier.offset { IntOffset(cx.roundToInt(), cy.roundToInt()) }.size(12.dp)
                        .clip(CircleShape).background(if (mode == "diord") Color(0xFF7CE36B) else Color.White),
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when (mode) {
                "keyboard" -> FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ("qwertyuiopasdfghjklzxcvbnm").forEach { k ->
                        FilledTonalButton(onClick = { text = (text + k).takeLast(200) }, modifier = Modifier.size(40.dp, 44.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(k.toString()) }
                    }
                    FilledTonalButton(onClick = { text = text.dropLast(1) }) { Text("del") }
                    FilledTonalButton(onClick = { text += " " }) { Text("space") }
                }
                else -> Box(
                    Modifier.fillMaxWidth().height(260.dp)
                        .clip(if (mode == "diord") CircleShape else RoundedCornerShape(16.dp))
                        .background(if (mode == "diord") Color(0xFF233322) else MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(mode) {
                            detectDragGestures { _, d ->
                                cx = (cx + d.x).coerceIn(0f, 800f)
                                cy = (cy + d.y).coerceIn(0f, 330f)
                                if (mode == "diord") {
                                    // diord types and points at the same time. the direction you move picks the letter.
                                    travel += kotlin.math.hypot(d.x, d.y)
                                    if (travel > 60f) {
                                        travel = 0f
                                        val a = (atan2(d.y, d.x) + Math.PI) / (2 * Math.PI)
                                        text = (text + "diordxqz"[(a * 8).toInt().coerceIn(0, 7)]).takeLast(200)
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(if (mode == "diord") "diord" else "touchpad", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Hint(
            when (mode) {
                "keyboard" -> "type"
                "mouse" -> "point"
                else -> "drag to point and type at once. you cannot choose which letters."
            },
        )
    }
}
