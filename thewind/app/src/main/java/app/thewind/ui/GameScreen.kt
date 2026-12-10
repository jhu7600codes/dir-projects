package app.thewind.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.thewind.audio.SoundEngine
import app.thewind.data.Save
import app.thewind.game.Input
import app.thewind.game.ModeOptions
import app.thewind.game.Physics
import app.thewind.game.Session
import app.thewind.game.View
import app.thewind.modes.ModeInfo
import app.thewind.sky.Clock
import app.thewind.sky.Phase

@Composable
fun GameScreen(mode: ModeInfo, options: ModeOptions, onExit: () -> Unit) {
    var runId by remember { mutableIntStateOf(0) }
    val session = remember(runId) { mode.create(options) }
    val input = remember(runId) { Input() }
    var frame by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var tutorial by remember { mutableStateOf(Save.alwaysTutorial || !Save.tutorialSeen(mode.id)) }
    val text = rememberTextMeasurer()

    // auto pause when the app goes to the background
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) paused = true }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); SoundEngine.wind = 0f; SoundEngine.engine = 0f }
    }

    LaunchedEffect(session) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(1f / 20f)
                last = now
                if (!paused && !tutorial) session.step(dt, input) else input.clear()
                frame = now
            }
        }
    }

    BackHandler { if (session.over) onExit() else paused = !paused }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(session) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val s = size.height / Physics.VIEW_H
                        for (c in e.changes) {
                            val p = c.position
                            when {
                                c.pressed && !c.previousPressed ->
                                    input.down(c.id.value, p.x / s, p.y / s, p.x / size.width, p.y / size.height)
                                c.pressed -> input.move(c.id.value, p.x / s, p.y / s)
                                !c.pressed && c.previousPressed -> input.up(c.id.value)
                            }
                            c.consume()
                        }
                    }
                }
            }
        ) {
            frame // read so every frame redraws
            val v = View(this, session.camX, text)
            session.viewW = v.viewW
            session.render(v)
        }

        Hud(session, frame, onPause = { paused = true })

        GlassTheme {
        AnimatedVisibility(paused && !session.over, enter = fadeIn(), exit = fadeOut()) {
            Scrim {
                Card(Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp)), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2E).copy(alpha = 0.88f), contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("paused", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("${Clock.format(session.env.hour)} · ${session.env.weather.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { paused = false }, Modifier.width(220.dp)) { Text("keep blowing") }
                        FilledTonalButton(onClick = { paused = false; runId++ }, Modifier.width(220.dp)) { Text("restart") }
                        OutlinedButton(onClick = { session.quit(); onExit() }, Modifier.width(220.dp)) { Text("back to hub") }
                    }
                }
            }
        }

        if (session.over) {
            frame
            GameOver(session, mode, onRetry = { runId++ ; paused = false }, onExit = onExit)
        }

        if (tutorial) Tutorial(mode) { Save.markTutorialSeen(mode.id); tutorial = false }
        }
    }
}

@Composable
private fun Hud(session: Session, frame: Long, onPause: () -> Unit) {
    frame
    val trian = Save.trianUnlocked
    val phase = Clock.phase(session.env.hour, trian)
    val shadow = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.45f), androidx.compose.ui.geometry.Offset(0f, 2f), 6f))
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides shadow) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        Column(Modifier.align(Alignment.TopStart).glass().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(session.scoreText, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text("best ${Save.best(session.modeId)}", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
            session.hudExtra?.let { Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp) }
            session.meter?.let { (label, k) ->
                Spacer(Modifier.height(6.dp))
                Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                LinearProgressIndicator(
                    progress = { k }, modifier = Modifier.width(120.dp).height(6.dp),
                    color = if (k > 0.7f) Color(0xFFFF5A4E) else if (k > 0.45f) Color(0xFFFFC14E) else Color(0xFF8BE0A4),
                    trackColor = Color.White.copy(alpha = 0.25f),
                )
            }
        }
        // the 36 hour clock
        Column(Modifier.align(Alignment.TopCenter).glass().padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Clock.format(session.env.hour), color = if (phase == Phase.TRIAN) Color(0xFFB8FFB0) else Color.White,
                fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("${phase.label} · ${session.env.weather.label}", color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
        }
        Box(Modifier.align(Alignment.TopEnd).size(48.dp).pressable(onPause).glassPanel(50), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Pause, "pause", tint = Color.White)
        }
        session.banner?.let { b ->
            Column(
                Modifier.align(Alignment.Center).padding(bottom = 120.dp)
                    .glass(0.4f).padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val green = b.startsWith("triantime")
                Text(b, color = if (green) Color(0xFF9CFF8F) else Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                session.bannerSub?.let { Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, textAlign = TextAlign.Center) }
            }
        }
        Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in session.toasts.takeLast(3)) {
                Row(
                    Modifier.background(if (t.trian) Color(0xDD1F5E2A) else Color(0xDD1B2025), RoundedCornerShape(16.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(22.dp), tint = if (t.trian) Color(0xFF9CFF8F) else Color(0xFFFFD36E))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(t.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(t.sub, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun Scrim(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFF070B14).copy(alpha = 0.55f)).pointerInput(Unit) {}, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun GameOver(session: Session, mode: ModeInfo, onRetry: () -> Unit, onExit: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) {}, contentAlignment = Alignment.Center) {
        Card(
            Modifier.widthIn(max = 460.dp).padding(16.dp).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2E).copy(alpha = 0.88f), contentColor = MaterialTheme.colorScheme.onSurface),
            shape = RoundedCornerShape(28.dp),
        ) {
            Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(session.overTitle, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                Text(session.overReason, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text(session.scoreText, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                if (session.newBest) Text("new best!", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                else Text("best ${Save.best(mode.id)} ${mode.unit}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                val st = session.stats
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Stat("time", "${st.time.toInt() / 60}:${(st.time.toInt() % 60).toString().padStart(2, '0')}")
                    Stat("distance", "${st.distance.toInt()} m")
                    Stat("hooks", "${st.hooks}")
                    Stat("slings", "${st.slings}")
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onExit) { Text("hub") }
                    Button(onClick = onRetry) { Text("again") }
                }
            }
        }
    }
}

@Composable
private fun Tutorial(mode: ModeInfo, onDone: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) {}, contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 480.dp).padding(16.dp).border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp)), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2E).copy(alpha = 0.9f), contentColor = Color.White)) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(mode.icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                Text("how to play: ${mode.title}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(mode.tutorial[page], style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text("${page + 1} / ${mode.tutorial.size}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onDone) { Text("skip") }
                    Button(onClick = { if (page < mode.tutorial.lastIndex) page++ else onDone() }) {
                        Text(if (page < mode.tutorial.lastIndex) "next" else "let's blow")
                    }
                }
            }
        }
    }
}

/** a soft dark glass pill for hud bits so they read over any sky */
private fun Modifier.glass(a: Float = 0.28f) = this
    .background(Color.Black.copy(alpha = a), RoundedCornerShape(20.dp))
    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
