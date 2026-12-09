package app.thirdoption.sims

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay
import kotlin.random.Random

private const val GLYPHS = "@#%&?!~*^{}<>/\\|"

@Composable
fun CksedSim(onBack: () -> Unit) {
    var a by remember { mutableIntStateOf(Random.nextInt(2, 20)) }
    var b by remember { mutableIntStateOf(Random.nextInt(2, 20)) }
    var answer by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("unsolved") }
    var problem by remember { mutableStateOf("$a + $b = ?") }
    var round by remember { mutableIntStateOf(0) }

    // after answering, it is solved for a moment. then it cksed.
    LaunchedEffect(round) {
        if (round == 0) return@LaunchedEffect
        delay(1100)
        val chars = problem.toCharArray()
        for (i in chars.indices) {
            if (chars[i] != ' ') chars[i] = GLYPHS.random()
            problem = String(chars)
            delay(70)
        }
        status = "cksed"
    }

    SimScaffold("solved / unsolved / cksed", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("solved", "unsolved", "cksed").forEach { s ->
                AssistChip(onClick = {}, label = { Text(if (s == status) "[$s]" else s) })
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            AnimatedContent(problem, label = "p") {
                Text(it, style = MaterialTheme.typography.displaySmall, fontFamily = FontFamily.Monospace)
            }
        }
        OutlinedTextField(
            answer, { answer = it.filter { c -> c.isDigit() || c == '-' }.take(5) },
            label = { Text("answer") },
            singleLine = true,
            enabled = status == "unsolved",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    // right or wrong, it ends up in the same place
                    status = "solved"
                    problem = if (answer.toIntOrNull() == a + b) "$a + $b = $answer" else "$a + $b = $answer?"
                    round++
                },
                enabled = status == "unsolved" && answer.isNotEmpty(),
                modifier = Modifier.weight(1f),
            ) { Text("check") }
            OutlinedButton(onClick = {
                a = Random.nextInt(2, 20); b = Random.nextInt(2, 20)
                problem = "$a + $b = ?"; answer = ""; status = "unsolved"
            }, modifier = Modifier.weight(1f)) { Text("next problem") }
        }
        Hint(if (status == "cksed") "the problem is cksed now. it is neither. it was your answer." else "answer it. see what happens.")
    }
}
