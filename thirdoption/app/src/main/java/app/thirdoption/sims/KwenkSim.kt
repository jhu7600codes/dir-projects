package app.thirdoption.sims

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.thirdoption.ui.Hint
import app.thirdoption.ui.OptionChips
import app.thirdoption.ui.SimScaffold
import kotlinx.coroutines.delay

@Composable
fun KwenkSim(onBack: () -> Unit) {
    var mode by remember { mutableStateOf("wifi") }
    var loaded by remember { mutableStateOf(false) }
    var retries by remember { mutableIntStateOf(0) }
    LaunchedEffect(mode, retries) {
        loaded = false
        if (mode != "kwenk") { delay(900); loaded = true }
    }

    SimScaffold("wifi / mobile data / kwenk", onBack) {
        OptionChips(listOf("wifi", "mobile data"), mode, "kwenk") { mode = it; retries = 0 }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (mode != "mobile data") { Bars(4); Text("wifi") }
            if (mode != "wifi") { Bars(4); Text("5g+") }
            if (mode == "kwenk") Text("kwenk", color = MaterialTheme.colorScheme.tertiary)
        }
        Hint(
            when (mode) {
                "wifi" -> "connected. internet works."
                "mobile data" -> "connected. internet works. it costs something."
                else -> "full bars. every bar. no internet. this is kwenk."
            },
        )
        Column(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF1A1C20)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("third-option.example/news", fontFamily = FontFamily.Monospace, color = Color(0xFF8A9BB0))
            when {
                loaded -> {
                    Text("today's news", style = MaterialTheme.typography.titleLarge)
                    Text("local person picks one of two options. more at 11.")
                    Text("weather: day, then night. no trian expected.")
                }
                mode == "kwenk" -> {
                    // it spins, it looks like it is about to load, it does not
                    val spin by rememberInfiniteTransition(label = "k").animateFloat(
                        0f, 360f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "s",
                    )
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(progress = { 0.97f }, modifier = Modifier.rotate(spin))
                            Text(
                                listOf(
                                    "almost loaded",
                                    "very connected. to nothing.",
                                    "signal: excellent. internet: no.",
                                    "the bars are full of nothing",
                                    "kwenk is working as intended",
                                )[retries % 5],
                            )
                            OutlinedButton(onClick = { retries++ }) { Text("retry") }
                        }
                    }
                }
                else -> CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun Bars(n: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        repeat(4) { i ->
            Box(
                Modifier.width(5.dp).height((6 + i * 5).dp).clip(RoundedCornerShape(1.dp))
                    .background(if (i < n) MaterialTheme.colorScheme.primary else Color.Gray),
            )
        }
    }
    Box(Modifier.size(2.dp))
}
