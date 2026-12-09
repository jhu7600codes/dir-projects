package app.thirdoption.sims

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.data.Phase
import app.thirdoption.data.phaseOf
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberNow

private val answers = listOf(
    "dirf" to "obviously. it was right there between the fox and the wolf.",
    "mlyylps" to "it does what it does. you knew that.",
    "gor" to "the cat is gor the box. you can point at it now. it does not move.",
    "kralked" to "the door finished. it was always going to.",
    "centeday" to "you were invited after all.",
    "wertember" to "you remember all of it.",
    "pleccative" to "sideways. of course sideways.",
    "kwenk" to "the internet was in the bars the whole time.",
)

// only reachable between 04:00 and 12:00. outside of trian it forgets.
@Composable
fun TrianEggSim(onBack: () -> Unit) {
    val now = rememberNow()
    val trian = phaseOf(now.hour) == Phase.TRIAN

    SimScaffold("trian time", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!trian) {
                Text("you forgot. it is not trian anymore.", style = MaterialTheme.typography.titleLarge)
                Hint("come back between 04:00 and 12:00")
                return@Column
            }
            Text("the unexplained ones finally make sense", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF9CFF8A))
            answers.forEach { (word, meaning) ->
                Column {
                    Text(word, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.titleMedium)
                    Text(meaning)
                }
            }
            Hint("this will make sense until 12:00")
        }
    }
}
