package app.thirdoption.sims

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.data.ThirdCard
import app.thirdoption.ui.Buzz
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberBuzz
import kotlinx.coroutines.delay
import kotlin.random.Random

private const val EFFECTS = 12

// one screen for every plain pair. the third button never does the same thing twice in a row.
@Composable
fun GenericSim(card: ThirdCard, onBack: () -> Unit) {
    val buzz = rememberBuzz()
    val (a, b) = card.normals
    val third = card.third
    var picked by remember { mutableStateOf("nothing yet") }
    var last by remember { mutableIntStateOf(-1) }
    var presses by remember { mutableIntStateOf(0) }

    var flip by remember { mutableFloatStateOf(0f) }
    var swap by remember { mutableStateOf(false) }
    var thirdLabel by remember { mutableStateOf(third) }
    var scale by remember { mutableFloatStateOf(1f) }
    var runX by remember { mutableIntStateOf(0) }
    var ghost by remember { mutableStateOf(false) }
    var copies by remember { mutableIntStateOf(1) }
    var countdown by remember { mutableIntStateOf(0) }

    val flipAnim by animateFloatAsState(flip, label = "flip")
    val scaleAnim by animateFloatAsState(scale, label = "scale")
    val runAnim by animateDpAsState(runX.dp, label = "run")
    val ghostAlpha by animateFloatAsState(if (ghost) 0.08f else 1f, label = "ghost")

    LaunchedEffect(ghost) { if (ghost) { delay(1600); ghost = false } }
    LaunchedEffect(countdown) {
        if (countdown > 0) { delay(700); countdown--; if (countdown == 0) picked = "$third. it happened. you missed it." }
    }

    fun pressThird() {
        buzz(Buzz.TAP)
        presses++
        // undo the last trick, then do a new one
        flip = 0f; swap = false; thirdLabel = third; scale = 1f; runX = 0; copies = 1; countdown = 0
        var e: Int
        do { e = Random.nextInt(EFFECTS) } while (e == last)
        last = e
        picked = when (e) {
            0 -> "you picked $third. it picked you back."
            1 -> { flip = 180f; "$third. the screen agreed." }
            2 -> { swap = true; "$b. wait. $a? $third moved them." }
            3 -> { thirdLabel = third.reversed(); "${third.reversed()}" }
            4 -> { scale = 0.45f; "$third, but smaller" }
            5 -> { runX = if (Random.nextBoolean()) 120 else -120; "$third would rather not be picked" }
            6 -> { ghost = true; "where did $third go" }
            7 -> "$a and $b at the same time. that is what $third is. probably."
            8 -> { copies = 3; "there are more $third now" }
            9 -> { countdown = 3; "$third in..." }
            10 -> "error: $third is not an option (it is)"
            else -> { repeat(2) { buzz(Buzz.HEAVY) }; "$third. you felt that." }
        }
    }

    SimScaffold("$a / $b / $third", onBack) {
        Box(Modifier.fillMaxWidth().weight(1f).graphicsLayer { rotationZ = flipAnim }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("pick one", style = MaterialTheme.typography.headlineSmall)
                val first = if (swap) b else a
                val second = if (swap) a else b
                Button(onClick = { picked = first }, modifier = Modifier.fillMaxWidth(0.7f)) { Text(first) }
                Button(onClick = { picked = second }, modifier = Modifier.fillMaxWidth(0.7f)) { Text(second) }
                repeat(copies) {
                    OutlinedButton(
                        onClick = { pressThird() },
                        modifier = Modifier.fillMaxWidth(0.7f).offset(x = runAnim)
                            .graphicsLayer { scaleX = scaleAnim; scaleY = scaleAnim; alpha = ghostAlpha; rotationZ = -2f },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                    ) { Text(thirdLabel, fontStyle = FontStyle.Italic) }
                }
            }
        }
        Text(
            if (countdown > 0) "$third in $countdown" else "you picked: $picked",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.tertiary,
        )
        Hint(if (presses == 0) "two options. and $third." else "$third pressed $presses times. it was different every time.")
    }
}

@Composable
fun GoneSim(onBack: () -> Unit) {
    SimScaffold("gone", onBack) {
        Text("this card is gone. it picked the third option.")
    }
}
