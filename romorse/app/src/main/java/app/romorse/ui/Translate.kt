package app.romorse.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.romorse.Signal
import app.romorse.Store

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Translate(store: Store, signal: Signal, back: () -> Unit) {
    val book = store.book
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var toCode by remember { mutableStateOf(true) }
    var text by remember { mutableStateOf("") }
    // keeps the cursor too, so the buttons below can put it back at the end
    var codeField by remember { mutableStateOf(TextFieldValue()) }
    val code = codeField.text
    fun setCode(new: String) {
        signal.stop()
        codeField = TextFieldValue(new, TextRange(new.length))
    }
    DisposableEffect(Unit) { onDispose { signal.stop() } }

    val decoded = book.read(code)
    val encoded = book.encode(if (toCode) text else decoded.replace("?", ""))
    val written = book.write(encoded.words)

    Column(Modifier.fillMaxSize()) {
        TopBar("translate", back, "swap") {
            signal.stop()
            // carry the message over so you can check it the other way round
            if (toCode) setCode(written) else text = decoded
            toCode = !toCode
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            val style = MaterialTheme.typography.titleLarge
            if (toCode) {
                OutlinedTextField(
                    text, { signal.stop(); text = it }, Modifier.fillMaxWidth(),
                    label = { Text("your text") }, minLines = 3, textStyle = style,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                )
            } else {
                OutlinedTextField(
                    codeField, { signal.stop(); codeField = it }, Modifier.fillMaxWidth(),
                    label = { Text("your code") }, minLines = 3,
                    textStyle = style.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                )
            }
            if (!toCode) {
                Gap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (if (book.hasSlash) ".-/" else ".-").forEach { s ->
                        FilledTonalButton({ setCode(code + s) }, Modifier.weight(1f)) { Glyphs(s.toString(), height = 18.dp) }
                    }
                    FilledTonalButton({ setCode(code.dropLast(1)) }, Modifier.weight(1f)) { Text("del") }
                }
                Gap(4.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ setCode(code.trimEnd() + " ") }, Modifier.weight(1f)) { Text("next letter") }
                    OutlinedButton({ setCode(code.trimEnd() + " ${book.wordMark} ") }, Modifier.weight(1f)) { Text("next word") }
                }
            }
            Gap(16.dp)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(20.dp),
            ) {
                when {
                    !toCode -> {
                        if (decoded.isEmpty()) Text("the text shows up here", color = Soft)
                        else SelectionContainer { Text(decoded, style = MaterialTheme.typography.headlineMedium) }
                        if ('?' in decoded) {
                            Gap(8.dp)
                            Text("? means there's no such code", color = Bad)
                        }
                    }
                    encoded.words.isEmpty() -> Text("the code shows up here", color = Soft)
                    else -> {
                        var i = 0
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            encoded.words.forEach { word ->
                                word.forEachIndexed { n, c ->
                                    val now = signal.at == i++
                                    // the space hangs off the last letter, so a wrapped word starts at the edge
                                    Column(Modifier.padding(end = if (n == word.lastIndex) 24.dp else 0.dp)) {
                                        Glyphs(book.codes.getValue(c), height = 20.dp, color = if (now) Lamp else Ink)
                                        Gap(4.dp)
                                        Text(c.toString(), color = if (now) Lamp else Soft)
                                    }
                                }
                            }
                        }
                    }
                }
                if (toCode && encoded.skipped.isNotEmpty()) {
                    Gap(12.dp)
                    Text("no code for ${encoded.skipped.joinToString(" ")}, so i left it out", color = Bad)
                }
            }
            Gap(16.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val playing = signal.at >= 0
                Button(
                    { if (playing) signal.stop() else signal.play(scope, encoded.words) },
                    enabled = encoded.words.isNotEmpty(),
                ) { Text(if (playing) "stop" else "play") }
                OutlinedButton(
                    {
                        val out = if (toCode) written else decoded
                        context.getSystemService(Context.CLIPBOARD_SERVICE).let { it as ClipboardManager }
                            .setPrimaryClip(ClipData.newPlainText("romorse", out))
                    },
                    enabled = if (toCode) written.isNotEmpty() else decoded.isNotEmpty(),
                ) { Text("copy") }
                Gap(1.dp)
                LampLight(signal.lit, Modifier.semantics { contentDescription = "lamp" })
            }
        }
    }
}
