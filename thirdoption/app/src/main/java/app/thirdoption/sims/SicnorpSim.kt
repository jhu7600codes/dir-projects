package app.thirdoption.sims

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.data.ai.randomLines
import app.thirdoption.ui.Buzz
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberBuzz
import kotlinx.coroutines.delay
import kotlin.random.Random

private enum class CallState { RINGING, TALKING, DECLINED, HELD, PAUSED }

@Composable
fun SicnorpSim(onBack: () -> Unit) {
    val buzz = rememberBuzz()
    var state by remember { mutableStateOf(CallState.RINGING) }
    var heldWith by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(0) }
    var caller by remember { mutableStateOf("unknown (probably)") }
    var tilt by remember { mutableFloatStateOf(0f) }
    var swapped by remember { mutableStateOf(false) }
    var tint by remember { mutableStateOf(Color(0xFF1B2A3A)) }
    var mlyylpsLabel by remember { mutableStateOf("mlyylps") }
    var whisper by remember { mutableStateOf("") }
    val tiltAnim by animateFloatAsState(tilt, label = "tilt")

    // the ringing buzz, and the call timer
    LaunchedEffect(state) {
        when (state) {
            CallState.RINGING -> while (true) { buzz(Buzz.HEAVY); delay(1400) }
            CallState.TALKING, CallState.HELD -> while (true) { delay(1000); seconds++ }
            CallState.DECLINED, CallState.PAUSED -> { delay(1800); seconds = 0; state = CallState.RINGING }
        }
    }

    val status = when (state) {
        CallState.RINGING -> "incoming call"
        CallState.TALKING -> "on call  ${fmt(seconds)}"
        CallState.DECLINED -> "declined. they will call again."
        CallState.HELD -> "$heldWith in progress  ${fmt(seconds)}"
        CallState.PAUSED -> "call ended (temporarily)"
    }

    SimScaffold("accept / decline / sicnorp", onBack) {
        Column(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(28.dp)).background(tint)
                .graphicsLayer { rotationZ = tiltAnim }.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Spacer(Modifier.size(20.dp))
            Box(Modifier.size(84.dp).clip(CircleShape).background(Color(0xFF3E5873)), contentAlignment = Alignment.Center) {
                Text(caller.take(1), style = MaterialTheme.typography.headlineLarge, color = Color.White)
            }
            Text(caller, style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Text(status, color = Color(0xFFBFD3E6))
            if (whisper.isNotEmpty()) Text(whisper, color = Color(0xFF9CFF8A), fontStyle = FontStyle.Italic)
            Spacer(Modifier.weight(1f))

            if (state == CallState.TALKING) {
                Button(
                    onClick = { state = CallState.DECLINED },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9534F)),
                ) { Text("hang up") }
            } else {
                val accept: @Composable () -> Unit = {
                    Button(
                        onClick = { seconds = 0; state = CallState.TALKING },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3DA35D)),
                    ) { Text("accept") }
                }
                val decline: @Composable () -> Unit = {
                    Button(
                        onClick = { state = CallState.DECLINED },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9534F)),
                    ) { Text("decline") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (swapped) { decline(); accept() } else { accept(); decline() }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("sicnorp", "cline", "ac").forEach { name ->
                    HoldButton(
                        name,
                        onDown = {
                            buzz(Buzz.TAP); heldWith = name; seconds = 0; state = CallState.HELD
                            // sicnorp does not keep the call you had. it picks up a random line.
                            if (name == "sicnorp") randomLines.random().let { (who, line) -> caller = who; whisper = line }
                        },
                        onUp = { if (state == CallState.HELD) state = CallState.PAUSED },
                    )
                }
            }
            Hint("hold sicnorp, cline or ac. let go and it ends. for now.")
            Button(
                onClick = {
                    buzz(Buzz.TAP)
                    whisper = ""
                    when (Random.nextInt(10)) {
                        0 -> caller = listOf("your fridge", "unknown (definitely)", "mom (2)", "the call itself", "nobody, loudly").random()
                        1 -> tilt = if (tilt == 0f) Random.nextInt(-9, 9).toFloat() else 0f
                        2 -> swapped = !swapped
                        3 -> tint = Color(Random.nextInt(20, 70), Random.nextInt(20, 70), Random.nextInt(20, 70))
                        4 -> seconds += 3600
                        5 -> mlyylpsLabel = mlyylpsLabel.toList().shuffled().joinToString("")
                        6 -> repeat(3) { buzz(Buzz.HEAVY) }
                        7 -> whisper = "."
                        8 -> { state = CallState.TALKING; seconds = 59 }
                        else -> { /* nothing happened. or did it */ }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5B4B8A)),
            ) { Text(mlyylpsLabel) }
        }
    }
}

@Composable
private fun HoldButton(label: String, onDown: () -> Unit, onUp: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (pressed) Color(0xFF9CFF8A) else Color(0xFF2E4D2A))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true; onDown()
                    tryAwaitRelease()
                    pressed = false; onUp()
                })
            }
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .rotate(if (pressed) 0f else -2f),
    ) {
        Text(label, color = if (pressed) Color.Black else Color(0xFF9CFF8A), fontStyle = FontStyle.Italic)
    }
}

private fun fmt(s: Int) = "%d:%02d".format(s / 60, s % 60)
