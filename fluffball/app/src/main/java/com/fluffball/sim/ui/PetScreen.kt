package com.fluffball.sim.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fluffball.sim.data.AppSettings
import com.fluffball.sim.pet.Bubble
import com.fluffball.sim.pet.Mood
import com.fluffball.sim.pet.MsgAction
import com.fluffball.sim.pet.PetUiState
import com.fluffball.sim.pet.PetViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun Context.has(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

fun Context.openAppSettings() {
    try {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun moodColor(mood: Mood): Color = when (mood) {
    Mood.HAPPY -> Color(0xFFF48FB1)
    Mood.CURIOUS -> Color(0xFFFFE082)
    Mood.SLEEPY -> Color(0xFF9FA8DA)
    Mood.SCARED -> Color(0xFF80DEEA)
    Mood.GRUMPY -> Color(0xFFFF8A65)
    Mood.LONELY -> Color(0xFF90A4AE)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PetScreen(vm: PetViewModel, onOpenSettings: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val petCamera = remember { PetCamera() }
    DisposableEffect(Unit) { onDispose { petCamera.shutdown() } }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    var cameraGranted by remember { mutableStateOf(context.has(Manifest.permission.CAMERA)) }
    var lookWhenReady by remember { mutableStateOf(false) }

    LaunchedEffect(resumed) {
        if (resumed) cameraGranted = context.has(Manifest.permission.CAMERA)
    }
    LaunchedEffect(settings.eyesOn, cameraGranted) {
        if (settings.eyesOn && !cameraGranted) vm.setEyes(false)
    }

    fun denied(what: String, permission: String) {
        val permanent = activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        scope.launch {
            if (permanent) {
                val r = snackbar.showSnackbar(
                    "$what permission is blocked. allow it in app settings",
                    actionLabel = "open",
                    duration = SnackbarDuration.Long,
                )
                if (r == SnackbarResult.ActionPerformed) context.openAppSettings()
            } else {
                snackbar.showSnackbar("$what permission denied, so fluffball can't use it", withDismissAction = true)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        if (granted) vm.setEyes(true) else {
            lookWhenReady = false
            denied("camera", Manifest.permission.CAMERA)
        }
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.setEars(true) else denied("microphone", Manifest.permission.RECORD_AUDIO)
    }

    fun turnEyesOn() {
        if (context.has(Manifest.permission.CAMERA)) {
            cameraGranted = true
            vm.setEyes(true)
        } else cameraLauncher.launch(Manifest.permission.CAMERA)
    }

    fun toggleEars() {
        if (settings.earsOn) vm.setEars(false)
        else if (context.has(Manifest.permission.RECORD_AUDIO)) vm.setEars(true)
        else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val eyesActive = settings.eyesOn && cameraGranted

    fun look() {
        if (eyesActive && petCamera.ready) {
            vm.look(auto = false) { petCamera.capture() }
        } else {
            lookWhenReady = true
            if (!eyesActive) turnEyesOn()
        }
    }

    // first look right after the camera comes up (give auto exposure a moment)
    LaunchedEffect(lookWhenReady, petCamera.ready) {
        if (lookWhenReady && petCamera.ready) {
            delay(700)
            lookWhenReady = false
            vm.look(auto = false) { petCamera.capture() }
        }
    }

    // auto look timer
    var countdown by remember { mutableIntStateOf(0) }
    val autoActive = settings.autoLook && eyesActive && resumed
    LaunchedEffect(autoActive, settings.timerSeconds) {
        if (!autoActive) {
            countdown = 0
            return@LaunchedEffect
        }
        while (true) {
            for (i in settings.timerSeconds downTo 1) {
                countdown = i
                delay(1000)
            }
            countdown = 0
            if (petCamera.ready) vm.look(auto = true) { petCamera.capture() }
        }
    }

    // messages from the pet logic
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            val r = snackbar.showSnackbar(
                m.text,
                actionLabel = when (m.action) {
                    MsgAction.OPEN_SETTINGS -> "settings"
                    MsgAction.OPEN_APP_SETTINGS -> "open"
                    null -> null
                },
                withDismissAction = m.action == null,
                duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (r == SnackbarResult.ActionPerformed) when (m.action) {
                MsgAction.OPEN_SETTINGS -> onOpenSettings()
                MsgAction.OPEN_APP_SETTINGS -> context.openAppSettings()
                null -> Unit
            }
        }
    }

    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("fluffball sim", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg),
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            StatsRow(state, Modifier.padding(horizontal = 16.dp))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 92.dp)
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    SpeechBubble(state.bubble, onClick = vm::dismissBubble)
                }
                if (state.loaded) {
                    PetView(
                        mood = state.mood,
                        sleeping = state.sleeping,
                        furColor = FurColors[settings.furColor.coerceIn(0, FurColors.lastIndex)],
                        anims = vm.anims,
                        onTap = vm::onTap,
                        onPet = vm::onPet,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
            SensesRow(state, settings, onToggleEars = ::toggleEars, modifier = Modifier.padding(horizontal = 16.dp))
            VisionPanel(
                state = state,
                settings = settings,
                eyesActive = eyesActive,
                petCamera = petCamera,
                countdown = countdown,
                waitingForCamera = lookWhenReady,
                onLook = ::look,
                onEyesOn = ::turnEyesOn,
                onEyesOff = { vm.setEyes(false) },
                onFlip = { vm.setFrontCamera(!settings.useFrontCamera) },
                onAuto = { vm.setAutoLook(!settings.autoLook) },
                onCameraError = vm::reportCameraError,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun StatsRow(state: PetUiState, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val label = if (state.sleeping) "asleep" else state.mood.key
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(moodColor(state.mood))
                )
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            StatBar("happy", state.stats.happiness, Color(0xFFF48FB1))
            StatBar("energy", state.stats.energy, Color(0xFFFFE082))
            StatBar("social", state.stats.social, Color(0xFF80CBC4))
        }
    }
}

@Composable
private fun StatBar(name: String, value: Float, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp),
        )
        LinearProgressIndicator(
            progress = { (value / 100f).coerceIn(0f, 1f) },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {},
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
        Text(
            value.toInt().toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(28.dp),
        )
    }
}

@Composable
private fun SpeechBubble(bubble: Bubble?, onClick: () -> Unit) {
    AnimatedContent(
        targetState = bubble,
        transitionSpec = { (fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.85f)) togetherWith fadeOut(tween(140)) },
        contentKey = { it?.id },
        label = "bubble",
    ) { b ->
        if (b == null) {
            Spacer(Modifier.height(1.dp))
        } else {
            val bubbleColor = Color(0xFFFFF4F8)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = bubbleColor,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clickable(onClick = onClick),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            b.text,
                            color = Color(0xFF2B1B33),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                        )
                        if (b.saw != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "saw: ${b.saw}" + if (b.local) "  ·  offline eyes" else "",
                                color = Color(0xFF7A6483),
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                Canvas(Modifier.size(width = 20.dp, height = 10.dp)) {
                    val p = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width / 2f, size.height)
                        close()
                    }
                    drawPath(p, bubbleColor)
                    drawLine(bubbleColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 2f)
                }
            }
        }
    }
}

@Composable
private fun SensesRow(state: PetUiState, settings: AppSettings, onToggleEars: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilterChip(
            selected = settings.earsOn,
            onClick = onToggleEars,
            label = { Text(if (settings.earsOn) "ears on" else "ears off") },
        )
        if (settings.earsOn) {
            LinearProgressIndicator(
                progress = { state.micLevel },
                color = if (state.micLevel > 0.75f) Color(0xFFFF8A65) else MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                drawStopIndicator = {},
                modifier = Modifier
                    .width(56.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
            )
        }
        Spacer(Modifier.weight(1f))
        val light = when {
            !state.hasLightSensor -> "no light sensor"
            state.lux == null -> "light: ..."
            state.dark -> "dark"
            else -> "light ${state.lux.toInt()} lx"
        }
        Text(light, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun VisionPanel(
    state: PetUiState,
    settings: AppSettings,
    eyesActive: Boolean,
    petCamera: PetCamera,
    countdown: Int,
    waitingForCamera: Boolean,
    onLook: () -> Unit,
    onEyesOn: () -> Unit,
    onEyesOff: () -> Unit,
    onFlip: () -> Unit,
    onAuto: () -> Unit,
    onCameraError: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(112.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center,
            ) {
                if (eyesActive) {
                    CameraPreview(
                        petCamera = petCamera,
                        useFront = settings.useFrontCamera,
                        onError = onCameraError,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        onClick = onFlip,
                        shape = RoundedCornerShape(topStart = 10.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.align(Alignment.BottomEnd),
                    ) {
                        Text(
                            "flip",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (state.looking) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.White.copy(alpha = 0.12f))
                        )
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("eyes off", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = onEyesOn) { Text("turn on") }
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onLook,
                        enabled = !state.looking && !waitingForCamera && state.loaded,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (state.looking || waitingForCamera) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("looking")
                        } else Text("look")
                    }
                    if (eyesActive) {
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(onClick = onEyesOff) { Text("off") }
                    }
                }
                FilterChip(
                    selected = settings.autoLook && eyesActive,
                    enabled = eyesActive,
                    onClick = onAuto,
                    label = {
                        Text(
                            when {
                                settings.autoLook && eyesActive && countdown > 0 -> "auto look in ${countdown}s"
                                settings.autoLook && eyesActive -> "auto look..."
                                else -> "auto every ${settings.timerSeconds}s"
                            }
                        )
                    },
                )
                if (settings.apiKey.isBlank()) {
                    Text(
                        "offline eyes (no api key). add one in settings",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(onClick = onOpenSettings),
                    )
                } else {
                    Text(
                        state.lastSaw?.let { "saw: $it" } ?: "gemini: ${settings.model}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
