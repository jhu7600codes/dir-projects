package app.subhop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Welcome(onTakeout: () -> Unit, onPick: () -> Unit, onManual: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
                .background(Brush.linearGradient(listOf(Pink.copy(alpha = .28f), Color.Transparent, Cyan.copy(alpha = .22f))))
                .padding(24.dp),
        ) {
            Column {
                HopMark(Modifier.size(width = 120.dp, height = 84.dp))
                Spacer(Modifier.height(12.dp))
                Text("take your subs with you", fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(8.dp))
                Text(
                    "moving from shorts to tiktok? subhop finds the creators you watch on youtube over on tiktok, so you can follow them all in a couple of minutes.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Step(
            1, "get your subscriptions",
            "open google takeout, keep only youtube, tap \"all youtube data included\" and pick just subscriptions. google emails you a zip in a few minutes.",
        ) {
            OutlinedButton(onTakeout) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("open google takeout") }
        }
        Step(2, "pick the file", "the zip from the email, or subscriptions.csv if you unpacked it. it never leaves your phone.") {
            Button(onPick) { Icon(Icons.Rounded.FileOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("pick the file") }
        }
        Step(3, "swipe through them", "subhop finds their tiktoks. swipe right to follow in tiktok, left to skip. that's it.") {}
        TextButton(onManual, Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Rounded.PersonAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("or add channels one by one")
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String, action: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(24.dp)) {
        Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Pink, Cyan))),
                contentAlignment = Alignment.Center,
            ) { Text("$n", fontWeight = FontWeight.Black, color = Color.White) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                action()
            }
        }
    }
}
