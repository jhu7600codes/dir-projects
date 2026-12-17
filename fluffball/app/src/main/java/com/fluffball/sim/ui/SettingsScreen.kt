package com.fluffball.sim.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fluffball.sim.data.AppSettings
import com.fluffball.sim.pet.PetViewModel
import com.fluffball.sim.pet.TestState
import kotlinx.coroutines.launch
import java.net.URL
import kotlin.math.roundToInt

private val modelSuggestions = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.0-flash")

private fun validateUrl(u: String): String? {
    val t = u.trim()
    if (t.isEmpty()) return "the api base url can't be empty"
    if (!t.startsWith("https://") && !t.startsWith("http://")) return "it must start with https://"
    return try {
        URL(t)
        null
    } catch (_: Exception) {
        "that doesn't look like a valid url"
    }
}

private fun validateModel(m: String): String? = when {
    m.isBlank() -> "enter a model name"
    m.trim().any { it.isWhitespace() } -> "model names have no spaces"
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: PetViewModel, onBack: () -> Unit) {
    val saved by vm.settings.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var key by rememberSaveable(saved.apiKey) { mutableStateOf(saved.apiKey) }
    var model by rememberSaveable(saved.model) { mutableStateOf(saved.model) }
    var baseUrl by rememberSaveable(saved.baseUrl) { mutableStateOf(saved.baseUrl) }
    var timer by rememberSaveable(saved.timerSeconds) { mutableIntStateOf(saved.timerSeconds) }
    var loud by rememberSaveable(saved.loudThresholdDb) { mutableFloatStateOf(saved.loudThresholdDb) }
    var fur by rememberSaveable(saved.furColor) { mutableIntStateOf(saved.furColor) }
    var showKey by rememberSaveable { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { vm.clearTest() } }

    val modelError = validateModel(model)
    val urlError = validateUrl(baseUrl)
    val dirty = key.trim() != saved.apiKey || model.trim() != saved.model || baseUrl.trim().trimEnd('/') != saved.baseUrl ||
        timer != saved.timerSeconds || loud != saved.loudThresholdDb || fur != saved.furColor
    val valid = modelError == null && urlError == null

    fun save(): Boolean {
        if (!valid) {
            scope.launch { snackbar.showSnackbar(modelError ?: urlError ?: "check the fields") }
            return false
        }
        vm.saveSettings(key, model, baseUrl, timer, loud, fur)
        return true
    }

    BackHandler(enabled = dirty) { confirmLeave = true }

    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("settings") },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmLeave = true else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "back")
                    }
                },
                actions = {
                    TextButton(enabled = dirty, onClick = {
                        if (save()) scope.launch { snackbar.showSnackbar("saved") }
                    }) { Text("save") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("gemini vision")
            OutlinedTextField(
                value = key,
                onValueChange = { key = it; vm.clearTest() },
                label = { Text("api key") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                trailingIcon = {
                    TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "hide" else "show") }
                },
                supportingText = { Text("stored only on this phone. leave empty to use offline eyes") },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "get a free key at aistudio.google.com/apikey",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable {
                    try {
                        uri.openUri("https://aistudio.google.com/apikey")
                    } catch (_: Exception) {
                        scope.launch { snackbar.showSnackbar("no browser found") }
                    }
                },
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it; vm.clearTest() },
                label = { Text("model name") },
                singleLine = true,
                isError = modelError != null,
                supportingText = { Text(modelError ?: "any gemini model that accepts images") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                modelSuggestions.forEach { m ->
                    SuggestionChip(onClick = { model = m; vm.clearTest() }, label = { Text(m) })
                }
            }
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; vm.clearTest() },
                label = { Text("api base url") },
                singleLine = true,
                isError = urlError != null,
                supportingText = { Text(urlError ?: "requests go to <base>/models/<model>:generateContent") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            if (baseUrl.trim().trimEnd('/') != AppSettings.DEFAULT_BASE_URL) {
                TextButton(onClick = { baseUrl = AppSettings.DEFAULT_BASE_URL; vm.clearTest() }) { Text("reset to the default url") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    enabled = valid && test != TestState.Running,
                    onClick = { vm.testConnection(key, model, baseUrl) },
                ) { Text("test connection") }
                Spacer(Modifier.width(12.dp))
                when (val t = test) {
                    TestState.Idle -> Unit
                    TestState.Running -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    is TestState.Ok -> Text(
                        "works! it said: \"${t.reply}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    is TestState.Failed -> Text(t.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }

            HorizontalDivider()
            Section("auto look")
            Text("look every ${timer}s when auto look is on", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = timer.toFloat(),
                onValueChange = { timer = ((it / 5f).roundToInt() * 5).coerceIn(10, 300) },
                valueRange = 10f..300f,
                steps = 57,
            )
            Text(
                "each auto look sends one frame to gemini. longer intervals use less of your quota",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider()
            Section("ears")
            val sens = when {
                loud <= -24f -> "very jumpy"
                loud <= -16f -> "jumpy"
                loud <= -9f -> "normal"
                else -> "only really loud stuff"
            }
            Text("loud noise sensitivity: $sens", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = -loud,
                onValueChange = { loud = -(it.roundToInt().toFloat()) },
                valueRange = 4f..30f,
            )
            Text(
                "the mic is only used for the sound level while ears are on. nothing is recorded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider()
            Section("fur color")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FurColors.forEachIndexed { i, c ->
                    val selected = i == fur
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (selected) 3.dp else 0.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                            .clickable { fur = i }
                            .semantics { contentDescription = FurColorNames[i] + if (selected) ", selected" else "" }
                    )
                }
            }

            HorizontalDivider()
            Section("pet")
            OutlinedButton(onClick = { confirmReset = true }) { Text("reset fluffball") }
            Text(
                "no ads, no analytics. camera frames only leave the phone when you press look or auto look is on, and only to the api url above",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = dirty,
                onClick = { if (save()) onBack() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("save and go back") }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("reset fluffball?") },
            text = { Text("all stats go back to a fresh, happy pompom. settings stay") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    vm.resetPet()
                    scope.launch { snackbar.showSnackbar("fluffball was reset") }
                }) { Text("reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("cancel") } },
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("unsaved changes") },
            text = { Text("save your changes before leaving?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    if (save()) onBack()
                }) { Text("save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onBack()
                }) { Text("discard") }
            },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
}
