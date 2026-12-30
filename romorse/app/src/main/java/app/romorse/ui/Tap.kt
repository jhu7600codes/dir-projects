package app.romorse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.romorse.Signal
import app.romorse.Store

@Composable
fun Tap(store: Store, signal: Signal, back: () -> Unit) {
    val book = store.book
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    val key = rememberTapKey(
        signal, book, store.unit,
        onLetter = { message += book.decode(it) ?: '?' },
        onWord = { if (message.isNotEmpty() && !message.endsWith(" ")) message += " " },
    )
    DisposableEffect(Unit) { onDispose { signal.stop() } }

    Column(Modifier.fillMaxSize().padding(bottom = 16.dp)) {
        TopBar("tap", back)
        val scroll = rememberScrollState()
        LaunchedEffect(message, scroll.maxValue) { if (message.isNotEmpty()) scroll.scrollTo(scroll.maxValue) }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
            if (message.isEmpty()) {
                Text("press the pad to send a letter.", style = MaterialTheme.typography.titleLarge)
                Gap(8.dp)
                Text(
                    "stop for a moment and the letter is done. stop a bit longer and you get a space. too fast or too slow? change the speed on the home screen.",
                    color = Soft,
                )
            } else {
                Text(message, Modifier.testTag("message"), style = MaterialTheme.typography.displaySmall)
                if ('?' in message) {
                    Gap(8.dp)
                    Text("? means there's no such code", color = Bad)
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyphs(key.code, height = 22.dp, color = Lamp)
            if (key.code.isNotEmpty()) {
                Gap(20.dp)
                Text("${book.decode(key.code) ?: "?"}", color = Soft, style = MaterialTheme.typography.headlineSmall)
            }
        }
        TapPad(key, book)
        Gap(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                { key.reset(); signal.play(scope, book.encode(message.replace("?", "")).words) },
                Modifier.weight(1f), enabled = message.any { it in book.codes },
            ) { Text("replay") }
            OutlinedButton(
                { key.reset(); message = message.trimEnd().dropLast(1) },
                Modifier.weight(1f), enabled = message.isNotEmpty(),
            ) { Text("undo") }
            OutlinedButton(
                { key.reset(); signal.stop(); message = "" },
                Modifier.weight(1f), enabled = message.isNotEmpty(),
            ) { Text("clear") }
        }
    }
}
