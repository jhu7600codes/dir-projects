package app.thirdoption.sims

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold

@Composable
fun SpordgeSim(onBack: () -> Unit) {
    var tool by remember { mutableStateOf("spordge") }
    var broth by remember { mutableIntStateOf(0) }
    var chunks by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf("pick a utensil and scoop") }

    SimScaffold("spoon / fork / knife / spordge", onBack) {
        OptionChips(listOf("spoon", "fork", "knife"), tool, "spordge") { tool = it; broth = 0; chunks = 0 }
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val cx = size.width / 2
            // the bowl
            drawArc(Color(0xFF8D6E63), 0f, 180f, true, Offset(cx - 260f, size.height * 0.45f), Size(520f, 380f))
            drawArc(Color(0xFFD9A441), 0f, 180f, true, Offset(cx - 230f, size.height * 0.48f), Size(460f, 300f))
            listOf(-120f, -40f, 50f, 140f).forEachIndexed { i, x ->
                drawCircle(Color(0xFFE76F51), 22f, Offset(cx + x, size.height * 0.56f + (i % 2) * 30f))
            }
            drawUtensil(tool, cx, size.height * 0.2f)
            // whatever ended up on the utensil
            repeat(broth.coerceAtMost(12)) { drawCircle(Color(0xFFE8B95A), 9f, Offset(cx - 50f + it * 9f, size.height * 0.2f + 30f)) }
            repeat(chunks.coerceAtMost(6)) { drawCircle(Color(0xFFE76F51), 14f, Offset(cx - 40f + it * 18f, size.height * 0.2f + 10f)) }
        }
        Text(said, color = MaterialTheme.colorScheme.tertiary)
        Button(onClick = {
            when (tool) {
                "spoon" -> { broth += 6; chunks += 1; said = "soup. on a spoon. fine." }
                "fork" -> { chunks += 2; said = "you got the chunks. the broth left." }
                "knife" -> { said = "you cut the soup. it healed." }
                else -> {
                    // holes too small for pure liquid: the broth stays, the soup falls through
                    broth += 8; chunks = 0
                    said = listOf(
                        "the holes are too small for pure liquid. you have filtered broth. the soup fell through.",
                        "spordge kept the liquid and lost the food. it is working.",
                        "you strained the soup out of the soup.",
                    ).random()
                }
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("scoop") }
        Hint("spoon: ${broth} drops, ${chunks} bits")
    }
}

private fun DrawScope.drawUtensil(tool: String, cx: Float, y: Float) {
    val metal = Color(0xFFC9CED6)
    when (tool) {
        "spoon", "spordge" -> {
            drawOval(metal, Offset(cx - 70f, y - 10f), Size(140f, 80f))
            drawRect(metal, Offset(cx + 60f, y + 20f), Size(220f, 16f))
            if (tool == "spordge") {
                // tiny holes. too tiny.
                for (i in 0 until 5) for (j in 0 until 2) drawCircle(Color(0xFF2A2A2A), 3f, Offset(cx - 40f + i * 20f, y + 20f + j * 20f))
            }
        }
        "fork" -> {
            repeat(4) { drawRect(metal, Offset(cx - 60f + it * 32f, y - 20f), Size(10f, 70f)) }
            drawRect(metal, Offset(cx - 60f, y + 40f), Size(110f, 20f))
            drawRect(metal, Offset(cx + 50f, y + 42f), Size(220f, 16f))
        }
        else -> {
            drawRect(metal, Offset(cx - 80f, y + 10f), Size(160f, 30f))
            drawRect(Color(0xFF5D4037), Offset(cx + 80f, y + 8f), Size(180f, 34f))
        }
    }
}
