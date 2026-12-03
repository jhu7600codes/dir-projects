package app.krala.ui.transfer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.krala.R
import app.krala.data.sync.TransferService
import app.krala.ui.settings.BackTopBar
import app.krala.ui.theme.LocalHaptics
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@HiltViewModel
class KralaKeyViewModel @Inject constructor(private val transfers: TransferService) : ViewModel() {
    val busy = MutableStateFlow(false)
    val created = MutableStateFlow<TransferService.Created?>(null)
    val message = MutableStateFlow<String?>(null)

    fun create() = viewModelScope.launch {
        busy.value = true; message.value = null
        runCatching { transfers.create() }.onSuccess { created.value = it }.onFailure { message.value = it.message }
        busy.value = false
    }

    fun import(key: String, done: String) = viewModelScope.launch {
        busy.value = true; message.value = null
        runCatching { transfers.import(key) }
            .onSuccess { message.value = done.format(it.chats, it.messages, it.memory, it.providers) }
            .onFailure { message.value = it.message }
        busy.value = false
    }
}

@Composable
fun KralaKeyScreen(vm: KralaKeyViewModel, onBack: () -> Unit, startOnImport: Boolean = false) {
    val context = LocalContext.current
    val h = LocalHaptics.current
    val cs = MaterialTheme.colorScheme
    val busy by vm.busy.collectAsStateWithLifecycle()
    val created by vm.created.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(if (startOnImport) 1 else 0) }
    var key by remember { mutableStateOf("") }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val doneText = stringResource(R.string.key_imported)
    val fmt = remember { DateTimeFormatter.ofPattern("d MMM, HH:mm").withZone(ZoneId.systemDefault()) }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.krala_key), onBack, scroll) },
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection).imePadding(),
    ) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.krala_key_explainer), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(tab == 0, { tab = 0 }, SegmentedButtonDefaults.itemShape(0, 2), icon = { Icon(Icons.Rounded.Upload, null) }) { Text(stringResource(R.string.key_send)) }
                SegmentedButton(tab == 1, { tab = 1 }, SegmentedButtonDefaults.itemShape(1, 2), icon = { Icon(Icons.Rounded.Download, null) }) { Text(stringResource(R.string.key_receive)) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (tab == 0) {
                Button(onClick = { h.click(); vm.create() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Key, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.key_generate))
                }
                AnimatedVisibility(created != null) {
                    created?.let { c ->
                        Surface(shape = MaterialTheme.shapes.large, color = cs.surfaceContainerHigh) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.key_your), style = MaterialTheme.typography.labelLarge, color = cs.primary)
                                SelectionContainer { Text(c.key, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
                                Text(
                                    stringResource(R.string.key_contains, c.summary.chats, c.summary.memory, c.summary.providers) + " · " +
                                        stringResource(R.string.key_expires, fmt.format(Instant.ofEpochMilli(c.expiresAt))),
                                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                )
                                FilledTonalButton(onClick = {
                                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("krala key", c.key))
                                    h.confirm()
                                }) { Icon(Icons.Rounded.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.copy)) }
                                Text(stringResource(R.string.key_secret_warning), style = MaterialTheme.typography.bodySmall, color = cs.error)
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    key, { key = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.krala_key)) },
                    placeholder = { Text("krala_sk_…") }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()?.let { key = it.trim() }
                        }) { Icon(Icons.Rounded.ContentPaste, stringResource(R.string.paste)) }
                    },
                )
                Button(onClick = { h.click(); vm.import(key, doneText) }, enabled = !busy && key.startsWith("krala_sk_"), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.key_import))
                }
                Text(stringResource(R.string.key_merge_note), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            message?.let { Text(it, color = cs.primary, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
