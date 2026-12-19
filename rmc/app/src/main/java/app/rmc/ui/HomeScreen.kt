package app.rmc.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rmc.audio.ClickPlayer
import app.rmc.data.Settings
import app.rmc.data.SettingsStore
import app.rmc.data.TriggerMode
import app.rmc.engine.Engine
import app.rmc.engine.Phase
import app.rmc.engine.RmcService
import app.rmc.root.RootStatus
import app.rmc.root.Su
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun HomeScreen(settings: Settings, onSettings: (Settings) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by Engine.state.collectAsState()
    var root by remember { mutableStateOf(Su.status) }
    var macroTick by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf("") }
    var browsing by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf<String?>(null) } // "play" / "eclipse"
    var calTick by remember { mutableIntStateOf(0) }
    val s = settings
    fun set(f: (Settings) -> Settings) = onSettings(f(s))

    LaunchedEffect(Unit) { root = withContext(Dispatchers.IO) { Su.check() } }
    LaunchedEffect(st.phase) { calTick++ }

    val importMacro = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            toast = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                    Engine.loadMacro(ctx, bytes)
                    set { it.copy(macroName = displayName(ctx, uri) ?: "macro.gdr2", macroSource = uri.toString()) }
                    "macro loaded"
                }.getOrElse { "can't load: ${it.message}" }
            }
            macroTick++
        }
    }
    var pendingAction by remember { mutableStateOf(RmcService.ACTION_ARM) }
    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK && r.data != null) {
            RmcService.send(ctx, pendingAction, r.resultCode, r.data)
        } else {
            // no screen capture: still works, just with slow root screencap and no recording
            toast = "no screen capture, using root screencap (slower)"
            RmcService.send(ctx, pendingAction)
        }
    }
    fun arm(action: String = RmcService.ACTION_ARM) {
        pendingAction = action
        scope.launch {
            if (s.overlay) {
                val ok = withContext(Dispatchers.IO) { app.rmc.engine.Overlay.ensurePermission(ctx) }
                if (!ok) {
                    // root couldn't do it: send the user to the toggle, then they arm again
                    toast = "allow \"display over other apps\" for rmc, then arm again. if it's greyed out: app info, ⋮, allow restricted settings"
                    ctx.startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:${ctx.packageName}"),
                        ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    return@launch
                }
            }
            if (!s.record && !s.fastCapture) { RmcService.send(ctx, action); return@launch }
            withContext(Dispatchers.IO) {
                // game audio capture needs the mic permission; root grants it without a dialog
                if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    Su.exec("pm grant ${ctx.packageName} android.permission.RECORD_AUDIO", 15)
                }
            }
            val mpm = ctx.getSystemService(android.media.projection.MediaProjectionManager::class.java)
            projLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    val importDown = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch { toast = withContext(Dispatchers.IO) { importSamples(ctx, uris, "down_") }; Preview.reset() }
    }
    val importUp = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch { toast = withContext(Dispatchers.IO) { importSamples(ctx, uris, "up_") }; Preview.reset() }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("RMC", fontSize = 30.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                    Text("realistic macro clicks", color = MaterialTheme.colorScheme.secondary, fontSize = 13.sp)
                }
                val (label, ok) = when (root) {
                    RootStatus.READY -> "root ok" to true
                    RootStatus.DENIED -> "root denied" to false
                    RootStatus.NO_SU -> "no su" to false
                    RootStatus.UNKNOWN -> "checking root" to true
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                ) { Text(label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 12.sp) }
            }

            StatusCard(st.phase, st.message, st.attempt, st.fakeDeaths)

            // run controls
            val running = st.phase.busy
            if (!running) {
                Button(
                    onClick = { arm() },
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    enabled = Engine.macro != null && root == RootStatus.READY,
                    shape = RoundedCornerShape(20.dp),
                ) { Text("arm", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            } else {
                if (st.phase == Phase.WAITING_TRIGGER) {
                    Button(
                        onClick = { Engine.session?.trigger(System.nanoTime()) },
                        modifier = Modifier.fillMaxWidth().height(96.dp),
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    ) { Text("start", fontSize = 28.sp, fontWeight = FontWeight.Black) }
                }
                OutlinedButton(
                    onClick = { RmcService.send(ctx, RmcService.ACTION_STOP) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("stop") }
            }
            if (toast.isNotEmpty()) Text(toast, color = MaterialTheme.colorScheme.secondary, fontSize = 13.sp)

            // macro
            Section("macro") {
                val m = remember(macroTick, st.phase) { Engine.macro }
                if (m == null) Text("no macro loaded", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    Text(s.macroName.ifEmpty { "macro" }, fontWeight = FontWeight.Bold)
                    val lvl = if (m.levelName.isNotEmpty()) "${m.levelName} (${m.levelId})" else "level ${m.levelId}"
                    Info("level", lvl)
                    Info("bot", "${m.botName.ifEmpty { "?" }} ${m.botVersion}")
                    Info("fps", "%.0f".format(m.fps))
                    Info("inputs", "${m.inputs.size} (p2: ${m.inputs.count { it.player2 }})")
                    Info("length", "%.2f s".format(m.lengthSec))
                    if (m.platformer) Info("mode", "platformer")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { browsing = true }, enabled = root == RootStatus.READY) { Text("browse geode") }
                    OutlinedButton(onClick = { importMacro.launch(arrayOf("*/*")) }) { Text("import file") }
                }
            }

            // clicks
            Section("clicks") {
                LabeledSlider("volume", s.volume, 0f..1f, "${(s.volume * 100).roundToInt()}%") { v -> set { it.copy(volume = v) } }
                LabeledSlider("click boost", s.clickBoostDb, 0f..18f, "+${s.clickBoostDb.roundToInt()} dB") { v ->
                    Preview.reset()
                    set { it.copy(clickBoostDb = v.roundToInt().toFloat()) }
                }
                SwitchRow("humanize (tiny volume/pitch variation)", s.humanize) { v -> set { it.copy(humanize = v) } }
                SwitchRow("player 2 clicks", s.includeP2) { v -> set { it.copy(includeP2 = v) } }
                if (s.includeP2) {
                    LabeledSlider("player 2 pan", s.p2Pan, -1f..1f, "%.1f".format(s.p2Pan)) { v -> set { it.copy(p2Pan = v) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { Preview.test(ctx, s, true) }) { Text("test down") }
                    OutlinedButton(onClick = { Preview.test(ctx, s, false) }) { Text("test up") }
                    OutlinedButton(onClick = { Preview.toggleDryRun(ctx, s) }, enabled = Engine.macro != null) { Text("dry run") }
                }
                Text("click pack", fontSize = 14.sp)
                Segmented(
                    ClickPlayer.packs.map { it.second },
                    ClickPlayer.packs.indexOfFirst { it.first == s.samplePack }.coerceAtLeast(0),
                ) { i ->
                    Preview.reset()
                    set { it.copy(samplePack = ClickPlayer.packs[i].first) }
                }
                val user = ClickPlayer.userDir(ctx).listFiles()?.size ?: 0
                Text(
                    if (user == 0) "cc0 clicks from opengameart (1j01, kenney, lfa)" else "using your samples ($user files), pack fills empty slots",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { importDown.launch(arrayOf("audio/*")) }) { Text("import down") }
                    FilledTonalButton(onClick = { importUp.launch(arrayOf("audio/*")) }) { Text("import up") }
                }
                TextButton(onClick = {
                    ClickPlayer.userDir(ctx).deleteRecursively()
                    Preview.reset()
                    toast = "back to built-in samples"
                }) { Text("reset to built-in") }
            }

            // start
            Section("start") {
                Segmented(
                    listOf("manual", "auto detect"),
                    if (s.trigger == TriggerMode.MANUAL) 0 else 1,
                ) { i -> set { it.copy(trigger = if (i == 0) TriggerMode.MANUAL else TriggerMode.TEMPLATE) } }
                SwitchRow("volume down = start", s.volumeKeyStart) { v -> set { it.copy(volumeKeyStart = v) } }
                if (s.trigger == TriggerMode.TEMPLATE) {
                    TemplateRow("play button", s.playTemplate.isNotEmpty(), { cropping = "play" }) { set { it.copy(playTemplate = "") } }
                    TemplateRow("eclipse playback (optional)", s.eclipseTemplate.isNotEmpty(), { cropping = "eclipse" }) { set { it.copy(eclipseTemplate = "") } }
                    LabeledSlider("match strictness", s.matchThreshold, 6f..50f, s.matchThreshold.roundToInt().toString()) { v -> set { it.copy(matchThreshold = v) } }
                } else {
                    TemplateRow("eclipse playback check (optional)", s.eclipseTemplate.isNotEmpty(), { cropping = "eclipse" }) { set { it.copy(eclipseTemplate = "") } }
                }

                if (s.trigger == TriggerMode.TEMPLATE) {
                    Text(
                        "starts once play is gone for a few frames and the level (or your icon) actually moves.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    SwitchRow("auto start offset", s.autoOffset) { v -> set { it.copy(autoOffset = v) } }
                    val cal = remember(calTick) { SettingsStore.calibration(ctx, TriggerMode.MANUAL) }
                    if (s.autoOffset) {
                        Info("calibrated", if (cal == null) "not yet" else "$cal ms (this device)")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { arm(RmcService.ACTION_CALIBRATE) },
                                enabled = !running && root == RootStatus.READY,
                            ) { Text(if (cal == null) "calibrate" else "recalibrate") }
                            if (cal != null) TextButton(onClick = {
                                SettingsStore.setCalibration(ctx, TriggerMode.MANUAL, null); calTick++
                            }) { Text("forget") }
                        }
                        Text(
                            "arm calibration, press start, then start the level like you would for real. it waits for the level to move and stores the delay.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LabeledSlider("start offset", s.manualOffsetMs.toFloat(), -1000f..2000f, "${s.manualOffsetMs} ms") { v ->
                            set { it.copy(manualOffsetMs = v.roundToInt()) }
                        }
                    }
                }
                LabeledSlider("fine tune (all starts + restarts)", s.fineTuneMs.toFloat(), -300f..300f, "${s.fineTuneMs} ms") { v ->
                    set { it.copy(fineTuneMs = v.roundToInt()) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in listOf(-10, -1, 1, 10)) {
                        OutlinedButton(onClick = { set { it.copy(fineTuneMs = it.fineTuneMs + d) } }) {
                            Text(if (d > 0) "+$d" else "$d")
                        }
                    }
                }
                Text(
                    "the overlay's +/- change the fine tune live while the clicks play, that's the easiest way to find gd's offset.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Section("overlay & recording") {
                SwitchRow("overlay (only you see it)", s.overlay) { v -> set { it.copy(overlay = v) } }
                if (s.overlay) OutlinedButton(onClick = {
                    scope.launch {
                        val o = app.rmc.engine.Overlay(ctx.applicationContext)
                        val err = withContext(Dispatchers.IO) { o.show() }
                        if (err != null) {
                            toast = "$err. allow it in the page that opened, then try again"
                            ctx.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:${ctx.packageName}"),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } else {
                            toast = "overlay test: showing for 5 s"
                            kotlinx.coroutines.delay(5000)
                            o.hide()
                        }
                    }
                }) { Text("test overlay") }
                SwitchRow("60 fps detection (screen capture)", s.fastCapture) { v -> set { it.copy(fastCapture = v) } }
                Text(
                    "watches the game at display rate with exact frame times, so clicks start on the right frame. android asks once per arm; off = root screencap (~5 fps, late).",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SwitchRow("record gameplay", s.record) { v -> set { it.copy(record = v) } }
                if (s.record) {
                    LabeledSlider("game in recording", s.recGameVolume, 0f..1f, "${(s.recGameVolume * 100).roundToInt()}%") { v -> set { it.copy(recGameVolume = v) } }
                    LabeledSlider("clicks in recording", s.recClickVolume, 0f..2f, "${(s.recClickVolume * 100).roundToInt()}%") { v -> set { it.copy(recClickVolume = v) } }
                    Text(
                        if (android.os.Build.VERSION.SDK_INT >= 34)
                            "when android asks, pick \"a single app\" and choose gd: the overlay is then never in the video. saved to Movies/RMC."
                        else
                            "the overlay is marked skip-screenshot so the recording leaves it out. saved to Movies/RMC.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // realistic
            Section("realistic mode") {
                SwitchRow("fake deaths", s.realistic) { v -> set { it.copy(realistic = v) } }
                if (s.realistic) {
                    LabeledSlider("chance per attempt", s.chance, 0f..1f, "${(s.chance * 100).roundToInt()}%") { v -> set { it.copy(chance = v) } }
                    Segmented(listOf("fixed %", "random range"), if (s.randomRange) 1 else 0) { i -> set { it.copy(randomRange = i == 1) } }
                    if (s.randomRange) {
                        LabeledSlider("from", s.minPercent, 1f..99f, "${s.minPercent.roundToInt()}%") { v -> set { it.copy(minPercent = v) } }
                        LabeledSlider("to", s.maxPercent, 1f..99f, "${s.maxPercent.roundToInt()}%") { v -> set { it.copy(maxPercent = v) } }
                    } else {
                        LabeledSlider("death at", s.fixedPercent, 1f..99f, "${s.fixedPercent.roundToInt()}%") { v -> set { it.copy(fixedPercent = v) } }
                    }
                    LabeledSlider("max fake deaths", s.maxFakeDeaths.toFloat(), 1f..15f, s.maxFakeDeaths.toString(), steps = 13) { v ->
                        set { it.copy(maxFakeDeaths = v.roundToInt()) }
                    }
                    LabeledSlider("survived if still moving after", s.restartTimeoutMs.toFloat(), 1000f..5000f, "${s.restartTimeoutMs} ms") { v ->
                        set { it.copy(restartTimeoutMs = (v / 100).roundToInt() * 100) }
                    }
                    SwitchRow("fast tap (raw input write, else sendevent)", s.fastTap) { v -> set { it.copy(fastTap = v) } }
                    Text(
                        "the last attempt never gets a tap. a tap that doesn't kill just lets the run go on.",
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Section("other") {
                SwitchRow("wallpaper colors (material you)", s.wallpaperColors) { v -> set { it.copy(wallpaperColors = v) } }
                OutlinedTextField(
                    value = s.extraRoots,
                    onValueChange = { v -> set { it.copy(extraRoots = v) } },
                    label = { Text("extra folders to search (gdps etc)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (browsing) {
        RootBrowser(
            extraRoots = s.extraRootList(),
            onDismiss = { browsing = false },
            onPick = { path ->
                browsing = false
                scope.launch {
                    toast = withContext(Dispatchers.IO) {
                        runCatching {
                            Engine.loadMacro(ctx, app.rmc.root.GeodeFiles.read(path))
                            set { it.copy(macroName = path.substringAfterLast('/'), macroSource = path) }
                            "macro loaded"
                        }.getOrElse { "can't load: ${it.message}" }
                    }
                    macroTick++
                }
            },
        )
    }
    cropping?.let { which ->
        TemplateCropDialog(
            title = if (which == "play") "crop the play button" else "crop eclipse's playback label",
            onDismiss = { cropping = null },
            onDone = { tpl ->
                cropping = null
                set { if (which == "play") it.copy(playTemplate = tpl) else it.copy(eclipseTemplate = tpl) }
            },
        )
    }
}

@Composable
private fun StatusCard(phase: Phase, msg: String, attempt: Int, deaths: Int) {
    val color = when (phase) {
        Phase.ERROR -> MaterialTheme.colorScheme.errorContainer
        Phase.PLAYING -> MaterialTheme.colorScheme.primaryContainer
        Phase.IDLE, Phase.DONE -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    Card(colors = CardDefaults.cardColors(containerColor = color), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(phase.name.lowercase().replace('_', ' '), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (msg.isNotEmpty()) Text(msg, fontSize = 14.sp)
            if (attempt > 0) Text("attempt $attempt, fake deaths $deaths", fontSize = 13.sp)
        }
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun Info(k: String, v: String) {
    Row {
        Text(k, Modifier.width(90.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Text(v, fontSize = 14.sp)
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    shown: String,
    steps: Int = 0,
    onChange: (Float) -> Unit,
) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), fontSize = 14.sp)
            Text(shown, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps)
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, o ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(o) }
        }
    }
}

@Composable
private fun TemplateRow(label: String, set: Boolean, onSet: () -> Unit, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp)
            Text(if (set) "set" else "not set", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onSet) { Text(if (set) "redo" else "set") }
        if (set) TextButton(onClick = onClear) { Text("clear") }
    }
}

private fun displayName(ctx: Context, uri: Uri): String? =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }

/** copies picked audio into the user sample dir, replacing that slot's old files */
private fun importSamples(ctx: Context, uris: List<Uri>, prefix: String): String = runCatching {
    val dir = ClickPlayer.userDir(ctx)
    dir.mkdirs()
    dir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
    uris.forEachIndexed { i, u ->
        val ext = displayName(ctx, u)?.substringAfterLast('.', "wav")?.lowercase() ?: "wav"
        ctx.contentResolver.openInputStream(u)!!.use { inp ->
            File(dir, "$prefix$i.$ext").outputStream().use { inp.copyTo(it) }
        }
    }
    "${uris.size} ${prefix.trimEnd('_')} sample(s) imported"
}.getOrElse { "import failed: ${it.message}" }
