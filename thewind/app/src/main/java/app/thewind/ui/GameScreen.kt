package app.thewind.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Favorite
import app.thewind.sky.Weather
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Dehaze
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.WbSunny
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
        onDispose { owner.lifecycle.removeObserver(obs); SoundEngine.wind = 0f; SoundEngine.engine = 0f; app.thewind.audio.Music.stop() }
    }
    LaunchedEffect(paused, session) { app.thewind.audio.Music.setPaused(paused) }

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

        Hud(session, mode, frame, onPause = { paused = true })

        GlassTheme {
        AnimatedVisibility(paused && !session.over, enter = fadeIn(), exit = fadeOut()) {
            Scrim {
                Card(Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(28.dp)), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2E).copy(alpha = 0.88f), contentColor = MaterialTheme.colorScheme.onSurface)) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("paused", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text("${Clock.format(session.env.hour)} · ${session.env.weather.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { paused = false }, Modifier.width(220.dp)) { Text("resume") }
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
private fun Hud(session: Session, mode: ModeInfo, frame: Long, onPause: () -> Unit) {
    frame
    val trian = Save.trianUnlocked
    val phase = Clock.phase(session.env.hour, trian)
    val accent = modeAccent(mode.id)
    val best = Save.best(session.modeId)
    val beating = best > 0 && session.score > best
    if (session.cinematic) {
        // cutscene: just the pause button
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp)) {
            Box(Modifier.align(Alignment.TopEnd).size(48.dp).pressable(onPause).glassPanel(50), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Pause, "pause", tint = Color.White)
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp)) {
        session.bossHud?.let { bh ->
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 460.dp).fillMaxWidth(0.5f).glassPanel(22)
                .padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(bh.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f),
                        maxLines = 1)
                    for (i in 0 until bh.maxHearts) Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp),
                        tint = if (i < bh.hearts) Color(0xFFFF6B7A) else Color.White.copy(alpha = 0.2f))
                }
                Spacer(Modifier.height(6.dp))
                val hp by androidx.compose.animation.core.animateFloatAsState(bh.hp, label = "bosshp")
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(hp.coerceIn(0f, 1f)).clip(RoundedCornerShape(50))
                        .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFFF5A6E), Color(0xFFFFB14E)))))
                }
            }
        }
        // score card: mode badge, big number, best underneath
        Column(Modifier.align(Alignment.TopStart).width(IntrinsicSize.Max)) {
            Row(Modifier.glassPanel(22).padding(start = 8.dp, end = 18.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.28f)), contentAlignment = Alignment.Center) {
                    Icon(mode.icon, null, tint = accent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    val txt = session.scoreText
                    val cut = txt.indexOfFirst { !it.isDigit() }.let { if (it <= 0) txt.length else it }
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(txt.substring(0, cut), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black, lineHeight = 30.sp)
                        Text(txt.substring(cut), color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 3.dp, start = 2.dp))
                    }
                    if (beating) Text("new best", color = Color(0xFFFFD36E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    else Text("best $best", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                }
            }
            session.hudExtra?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.glassPanel(50).padding(horizontal = 12.dp, vertical = 5.dp))
            }
            session.meter?.let { (label, k) ->
                Spacer(Modifier.height(6.dp))
                val c = if (k < 0.25f) Color(0xFFFF6B5E) else if (k < 0.5f) Color(0xFFFFC14E) else Color(0xFF8BE0A4)
                Row(Modifier.glassPanel(50).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(90.dp).height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(k.coerceIn(0f, 1f)).clip(RoundedCornerShape(50)).background(c))
                    }
                }
            }
        }
        // the 36 hour clock
        Row(Modifier.align(Alignment.TopCenter).glassPanel(50).padding(start = 10.dp, end = 16.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val (ic, tint) = when (phase) {
                Phase.DAY -> Icons.Rounded.WbSunny to Color(0xFFFFD36E)
                Phase.NIGHT -> Icons.Rounded.DarkMode to Color(0xFFC9D4FF)
                Phase.TRIAN -> Icons.Rounded.ChangeHistory to Color(0xFF8FFF86)
            }
            Icon(ic, phase.label, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(Clock.format(session.env.hour), color = if (phase == Phase.TRIAN) Color(0xFFB8FFB0) else Color.White,
                fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(horizontal = 10.dp).size(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.5f)))
            if (session.env.weather != Weather.CLEAR) {
                Icon(weatherIcon(session.env.weather), null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(session.env.weather.label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
        }
        Box(Modifier.align(Alignment.TopEnd).size(48.dp).pressable(onPause).glassPanel(50), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Pause, "pause", tint = Color.White)
        }
        session.banner?.let { b ->
            val green = b.startsWith("triantime")
            Column(
                Modifier.align(Alignment.Center).padding(bottom = 120.dp)
                    .glassPanel(26, if (green) Color(0xFF123A1A).copy(alpha = 0.7f) else GlassFill)
                    .padding(horizontal = 28.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(b, color = if (green) Color(0xFF9CFF8F) else Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                session.bannerSub?.let { Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, textAlign = TextAlign.Center) }
            }
        }
        Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in session.toasts.takeLast(3)) {
                Row(
                    Modifier.glassPanel(18, if (t.trian) Color(0xFF123A1A).copy(alpha = 0.75f) else GlassFill)
                        .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val gold = if (t.trian) Color(0xFF9CFF8F) else Color(0xFFFFD36E)
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(gold.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(20.dp), tint = gold)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(t.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(t.sub, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun weatherIcon(w: Weather) = when (w) {
    Weather.CLEAR -> Icons.Rounded.WbSunny
    Weather.CLOUDY -> Icons.Rounded.Cloud
    Weather.RAIN -> Icons.Rounded.WaterDrop
    Weather.SNOW -> Icons.Rounded.AcUnit
    Weather.FOG -> Icons.Rounded.Dehaze
    Weather.STORM -> Icons.Rounded.Thunderstorm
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
                        Text(if (page < mode.tutorial.lastIndex) "next" else "let's fly")
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
