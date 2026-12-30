package app.romorse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.romorse.CodeBook
import app.romorse.Signal
import app.romorse.Store
import app.romorse.romanName
import kotlin.math.roundToInt

enum class Screen { HOME, TRANSLATE, TAP, TRAINER, TABLE }

@Composable
fun App(store: Store, signal: Signal) = RomorseTheme {
    var screen by remember { mutableStateOf(Screen.HOME) }
    val home = { screen = Screen.HOME }
    BackHandler(screen != Screen.HOME) { home() }
    Surface(Modifier.fillMaxSize(), color = Ground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = 16.dp)) {
                when (screen) {
                    Screen.HOME -> Home(store) { screen = it }
                    Screen.TRANSLATE -> Translate(store, signal, home)
                    Screen.TAP -> Tap(store, signal, home)
                    Screen.TRAINER -> Trainer(store, signal, home)
                    Screen.TABLE -> CodeTable(store, signal, home)
                }
            }
        }
    }
}

@Composable
private fun Home(store: Store, go: (Screen) -> Unit) {
    var settings by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp)) {
        Text(
            "romorse",
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
        )
        Gap(4.dp)
        Text(
            if (store.book == CodeBook.ROMORSE) "morse, but it's roman numerals" else "the one everybody knows",
            color = Soft,
        )
        Gap(20.dp)
        BookSwitch(store)
        Gap(24.dp)
        Path(".", "translate", "text to code and back, with sound") { go(Screen.TRANSLATE) }
        Gap(12.dp)
        Path("-", "tap", "send it yourself with one button") { go(Screen.TAP) }
        Gap(12.dp)
        Path("/", "trainer", "tap your way through the code tree") { go(Screen.TRAINER) }
        Gap(16.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { go(Screen.TABLE) }) { Text("code table") }
            TextButton(onClick = { settings = true }) { Text("speed and sound") }
        }
    }
    if (settings) SettingsDialog(store) { settings = false }
}

@Composable
private fun BookSwitch(store: Store) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(4.dp).selectableGroup(),
    ) {
        CodeBook.entries.forEach { b ->
            val on = store.book == b
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .background(if (on) Lamp else Panel)
                    .selectable(on, role = Role.RadioButton) { store.book = b }
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) { Text(b.label, color = if (on) OnLamp else Ink, fontWeight = FontWeight.Medium) }
        }
    }
}

/** the three symbols are the three paths */
@Composable
private fun Path(symbol: String, title: String, about: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 104.dp).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
            Glyphs(symbol, Modifier.semantics { contentDescription = "" }, height = 44.dp, color = Lamp)
        }
        Gap(20.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(about, color = Soft)
        }
    }
}

@Composable
private fun SettingsDialog(store: Store, close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    confirmButton = { TextButton(onClick = close) { Text("done") } },
    title = { Text("speed and sound") },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("one dot is ${store.unit} ms")
            Slider(
                store.unit.toFloat(), { store.unit = (it / 10).roundToInt() * 10 },
                Modifier.semantics { contentDescription = "dot length" },
                valueRange = 60f..240f,
            )
            Text("lower is faster. it changes how long you hold when tapping too.", color = Soft,
                style = MaterialTheme.typography.bodySmall)
            Gap(16.dp)
            Text("tone is ${store.pitch} hz")
            Slider(
                store.pitch.toFloat(), { store.pitch = (it / 50).roundToInt() * 50 },
                Modifier.semantics { contentDescription = "tone pitch" },
                valueRange = 300f..1000f,
            )
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(store.sound, role = Role.Switch) { store.sound = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("sound", Modifier.weight(1f))
                Switch(store.sound, null)
            }
        }
    },
)

@Composable
private fun CodeTable(store: Store, signal: Signal, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { signal.stop() } }
    Column(Modifier.fillMaxSize()) {
        TopBar("code table", back)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                if (store.book == CodeBook.ROMORSE)
                    "a letter is its place in the alphabet, written as a roman numeral: dot is I, dash is V, slash is X. numbers carry on from z. tap one to hear it."
                else "tap one to hear it.",
                color = Soft,
            )
            Gap(16.dp)
            CodeGrid(store.book, store.book.codes.keys.toList()) { signal.play(scope, listOf(it.toString())) }
        }
    }
}

@Composable
fun CodeGrid(book: CodeBook, chars: List<Char>, onClick: (Char) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        chars.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    val code = book.codes.getValue(c)
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Panel)
                            .clickable(role = Role.Button) { onClick(c) }
                            .heightIn(min = 60.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.toString(), Modifier.width(30.dp), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold)
                        Column {
                            Glyphs(code, height = 15.dp, color = Lamp)
                            if (book == CodeBook.ROMORSE) {
                                Gap(4.dp)
                                Text(romanName(code), color = Soft, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}
