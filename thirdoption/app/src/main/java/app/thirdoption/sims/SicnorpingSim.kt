package app.thirdoption.sims

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.thirdoption.data.ai.KralaKey
import app.thirdoption.data.ai.LineClient
import app.thirdoption.data.ai.LineStore
import app.thirdoption.data.ai.Thing
import app.thirdoption.data.ai.systemFor
import app.thirdoption.data.ai.things
import app.thirdoption.ui.Buzz
import app.thirdoption.ui.Hint
import app.thirdoption.ui.SimScaffold
import app.thirdoption.ui.rememberBuzz
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private data class Said(val mine: Boolean, val text: String)

// hold sicnorp to pick up a random line. the thing on the other end only talks while you hold.
@Composable
fun SicnorpingSim(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember { LineStore(context) }
    val providers by store.providers.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()

    var thing by remember { mutableStateOf<Thing?>(null) }
    var lineNo by remember { mutableIntStateOf(0) }
    val said = remember { mutableStateListOf<Said>() }
    var input by remember { mutableStateOf("") }
    var holding by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("no line. hold sicnorp to pick up a random one.") }
    var keyDialog by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    fun send(userText: String?, t: Thing) {
        if (waiting || pending != null) return
        userText?.let { said.add(Said(true, it)) }
        val history = said.map { (if (it.mine) "user" else "assistant") to it.text }
            .ifEmpty { listOf("user" to "*the line picks up*") }
        waiting = true
        status = "the line is thinking..."
        scope.launch {
            runCatching { LineClient.reply(providers, systemFor(t), history) }
                .onSuccess { pending = it; shown = 0; status = "${t.name} is talking. keep holding." }
                .onFailure { status = "the line is busy (${it.message ?: "no answer"}). hold sicnorp to try again." }
            waiting = false
        }
    }

    // the reply only comes through while you hold sicnorp
    LaunchedEffect(holding, pending) {
        val p = pending ?: return@LaunchedEffect
        while (holding && shown < p.length) {
            shown = (shown + Random.nextInt(1, 4)).coerceAtMost(p.length)
            if (shown % 6 == 0) buzz(Buzz.TICK)
            delay(28)
        }
        if (shown >= p.length) {
            said.add(Said(false, p))
            pending = null
            status = "your turn. type, then hold sicnorp."
        } else if (!holding) {
            status = "you let go. the line went quiet (temporarily). hold sicnorp for the rest."
        }
    }
    LaunchedEffect(said.size, shown) { if (said.isNotEmpty() || pending != null) list.animateScrollToItem(said.size + 1) }

    SimScaffold("calling / texting / sicnorping", onBack) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Hint(
                if (providers.isEmpty()) "lines run through krala free"
                else "lines run through your krala key (${providers.joinToString { it.name }}), then krala free",
            )
            Box(Modifier.weight(1f))
            TextButton(onClick = { keyDialog = true }) { Text("krala key") }
        }
        Text(
            thing?.let { "line $lineNo: ${it.name}" } ?: "no line",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.tertiary,
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(said) { Bubble(it.mine, it.text) }
            item { pending?.let { Bubble(false, it.take(shown) + if (shown < it.length) "_" else "") } }
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            input, { input = it.take(400) },
            placeholder = { Text("say something into the line") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(64.dp)
                    .background(if (holding) Color(0xFF9CFF8A) else Color(0xFF2E4D2A), RoundedCornerShape(32.dp))
                    .pointerInput(providers) {
                        detectTapGestures(onPress = {
                            holding = true
                            buzz(Buzz.HEAVY)
                            val t = thing ?: things.random().also {
                                thing = it; lineNo = Random.nextInt(2, 99); said.clear()
                                status = "sicnorp picked up line $lineNo. it is ${it.name}."
                            }
                            when {
                                pending != null -> {}
                                input.isNotBlank() -> { val s = input.trim(); input = ""; send(s, t) }
                                said.isEmpty() && !waiting -> send(null, t)
                            }
                            tryAwaitRelease()
                            holding = false
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (holding) "sicnorping..." else "hold sicnorp",
                    color = if (holding) Color.Black else Color(0xFF9CFF8A),
                    fontStyle = FontStyle.Italic,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            TextButton(onClick = {
                thing = null; said.clear(); pending = null; input = ""
                status = "you hung up. hold sicnorp for a new random line."
            }) { Text("new line") }
        }
    }

    if (keyDialog) KralaKeyDialog(
        hasKey = providers.isNotEmpty(),
        onImport = { key, done ->
            scope.launch {
                runCatching { KralaKey.import(key) }
                    .onSuccess { store.save(it); done("imported ${it.size} providers: ${it.joinToString { p -> p.name }}") }
                    .onFailure { done(it.message ?: "that did not work") }
            }
        },
        onRemove = { scope.launch { store.clear() }; keyDialog = false },
        onClose = { keyDialog = false },
    )
}

@Composable
private fun Bubble(mine: Boolean, text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            text,
            modifier = Modifier.widthIn(max = 300.dp)
                .background(
                    if (mine) MaterialTheme.colorScheme.primaryContainer else Color(0xFF1F3A1C),
                    RoundedCornerShape(16.dp),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            color = if (mine) MaterialTheme.colorScheme.onPrimaryContainer else Color(0xFFDFFFD8),
        )
    }
}

@Composable
private fun KralaKeyDialog(
    hasKey: Boolean,
    onImport: (String, (String) -> Unit) -> Unit,
    onRemove: () -> Unit,
    onClose: () -> Unit,
) {
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("krala key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("make a krala key in krala (it lasts 24 hours) and paste it here. third option only keeps your providers, encrypted on this phone. chats and memory are not touched.")
                OutlinedTextField(key, { key = it.trim() }, placeholder = { Text("krala_sk_...") }, singleLine = true)
                if (result.isNotEmpty()) Text(result, color = MaterialTheme.colorScheme.tertiary)
            }
        },
        confirmButton = {
            TextButton(enabled = key.isNotBlank() && !busy, onClick = {
                busy = true; result = "opening..."
                onImport(key) { busy = false; result = it }
            }) { Text("import") }
        },
        dismissButton = {
            Row {
                if (hasKey) TextButton(onClick = onRemove) { Text("remove key") }
                TextButton(onClick = onClose) { Text("close") }
            }
        },
    )
}
