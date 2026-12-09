package app.thirdoption.world

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thirdoption.data.Phase
import app.thirdoption.ui.Buzz
import app.thirdoption.ui.rememberBuzz
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.sin

@Composable
fun TriplWorldScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val world = remember { World() }
    var sheet by remember { mutableStateOf<Spot?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val near by remember { derivedStateOf { world.near } }
    val buzz = rememberBuzz()

    LaunchedEffect(Unit) {
        WorldSave.load(context)?.let { world.decode(it) }
        world.loaded = true
        ready = true
    }
    // save every few seconds, and once more on the way out
    LaunchedEffect(ready) {
        if (ready) while (true) { delay(8000); WorldSave.save(context, world.encode()) }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (world.loaded) {
                val data = world.encode()
                CoroutineScope(Dispatchers.IO).launch { WorldSave.save(context, data) }
            }
        }
    }
    // the world runs every frame, and stops while you are choosing something
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                world.anim += dt
                val paused = sheet != null || world.calling != null || world.stranger != null || world.showEnding
                if (!paused) world.tick(dt)
            }
        }
    }
    LaunchedEffect(world.calling) { while (world.calling != null) { buzz(Buzz.HEAVY); delay(1400) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("tripl# world") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "back") }
                },
                actions = { TextButton(onClick = { confirmReset = true }) { Text("new life") } },
            )
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val measurer = rememberTextMeasurer()
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { off ->
                            val s = min(size.width / WORLD_W, size.height / WORLD_H)
                            val ox = (size.width - WORLD_W * s) / 2
                            val oy = (size.height - WORLD_H * s) / 2
                            world.tap((off.x - ox) / s, (off.y - oy) / s)
                        }
                    },
                ) { drawWorld(world, measurer, near) }

                sheet?.let { spot -> ChoiceSheet(world, spot, Modifier.align(Alignment.BottomCenter)) { sheet = null } }
                if (world.calling != null) CallOverlay(world)
                world.stranger?.let { StrangerOverlay(world, it.normals[0], it.normals[1], it.third) }
                if (world.showEnding) EndingOverlay { world.showEnding = false }
            }
            Hud(world, near, enabled = ready && sheet == null) { sheet = it }
        }
    }

    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("start a new life?") },
        text = { Text("everything you explained will be unexplained again.") },
        confirmButton = { TextButton(onClick = { world.decode(""); sheet = null; confirmReset = false }) { Text("new life") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("keep this one") } },
    )
}

// ---- hud ----

@Composable
private fun Hud(world: World, near: Spot?, enabled: Boolean, onUse: (Spot) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${world.clockText()}  ${world.phase.name.lowercase()}", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text("explained ${world.found.size}/$GOAL", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelLarge)
        }
        Text(world.dateText(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("food", world.hunger, Modifier.weight(1f))
            Stat("energy", world.energy, Modifier.weight(1f))
            Stat("warmth", world.warmth, Modifier.weight(1f))
        }
        Text(
            "coins ${world.coins}" + (if (world.plecc > 0) "   pleccative ${world.plecc}" else "") + (if (world.bank > 0) "   atm ${world.bank}" else ""),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(world.thought, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary, minLines = 2, maxLines = 3)
        Button(onClick = { near?.let(onUse) }, enabled = enabled && near != null, modifier = Modifier.fillMaxWidth()) {
            Text(near?.let { "use the ${it.label}" } ?: "tap the map to walk")
        }
    }
}

@Composable
private fun Stat(label: String, v: Float, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall)
        LinearProgressIndicator(
            progress = { v },
            modifier = Modifier.fillMaxWidth(),
            color = if (v < 0.2f) Color(0xFFFF6B6B) else MaterialTheme.colorScheme.primary,
        )
    }
}

// ---- overlays ----

@Composable
private fun ChoiceSheet(world: World, spot: Spot, modifier: Modifier, close: () -> Unit) {
    Card(modifier.fillMaxWidth().padding(10.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${spot.label}: ${spot.title}...", style = MaterialTheme.typography.titleMedium)
            val now = world.current(spot)
            if (now.isNotEmpty()) Text(now, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                spot.normals.forEach { o ->
                    FilledTonalButton(onClick = { world.choose(spot, o); close() }) { Text(o) }
                }
                OutlinedButton(
                    onClick = { world.choose(spot, spot.third); close() },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                ) { Text(spot.third, fontStyle = FontStyle.Italic) }
            }
            TextButton(onClick = close) { Text("never mind") }
        }
    }
}

@Composable
private fun Scrim(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC000000))
            .clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun CallOverlay(world: World) {
    val caller = world.calling ?: return
    var line by remember { mutableStateOf("incoming call") }
    var accepted by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(holding) { while (holding != null) { delay(100); held += 0.1f } }

    Scrim {
        Card(Modifier.fillMaxWidth().padding(20.dp)) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(caller, style = MaterialTheme.typography.headlineSmall)
                Text(
                    holding?.let { if (it == "sicnorp") "$line  ${"%.1f".format(held)}s" else "$it in progress  ${"%.1f".format(held)}s" } ?: line,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                if (accepted) {
                    Button(onClick = { world.calling = null }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9534F))) { Text("hang up") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { line = world.acceptCall(); accepted = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3DA35D)),
                        ) { Text("accept") }
                        Button(
                            onClick = { world.declineCall() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD9534F)),
                        ) { Text("decline") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("sicnorp", "cline", "ac").forEach { name ->
                            HoldChip(name, onDown = {
                                held = 0f; holding = name
                                if (name == "sicnorp") line = world.sicnorpLine()
                            }, onUp = {
                                val secs = held
                                holding = null
                                world.endHold(name, secs)
                            })
                        }
                    }
                    Text("hold sicnorp, cline or ac", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = { line = world.mlyylps() }) { Text("mlyylps") }
            }
        }
    }
}

@Composable
private fun HoldChip(label: String, onDown: () -> Unit, onUp: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier.background(if (pressed) Color(0xFF9CFF8A) else Color(0xFF2E4D2A), RoundedCornerShape(50))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    pressed = true; onDown()
                    tryAwaitRelease()
                    pressed = false; onUp()
                })
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) { Text(label, color = if (pressed) Color.Black else Color(0xFF9CFF8A), fontStyle = FontStyle.Italic) }
}

@Composable
private fun StrangerOverlay(world: World, a: String, b: String, third: String) {
    Scrim {
        Card(Modifier.fillMaxWidth().padding(20.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("a stranger walks up to you", style = MaterialTheme.typography.titleMedium)
                Text("\"$a or $b?\"")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { world.answerStranger(a) }) { Text(a) }
                    FilledTonalButton(onClick = { world.answerStranger(b) }) { Text(b) }
                    OutlinedButton(
                        onClick = { world.answerStranger(third) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                    ) { Text(third, fontStyle = FontStyle.Italic) }
                }
            }
        }
    }
}

@Composable
private fun EndingOverlay(onClose: () -> Unit) {
    Scrim {
        Card(Modifier.fillMaxWidth().padding(20.dp)) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("you reached the dirf", style = MaterialTheme.typography.headlineSmall, color = Color(0xFF9CFF8A))
                Text("it stood still. it was trian. you looked at it for a long time.")
                Text("you understand the dirf now. you will never be able to explain it to anyone.")
                Text("the third option was always there.", fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.tertiary)
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("keep living") }
            }
        }
    }
}

// ---- drawing ----

private val labelColor = Color(0xCCFFFFFF)

private fun DrawScope.drawWorld(w: World, tm: TextMeasurer, near: Spot?) {
    val s = min(size.width / WORLD_W, size.height / WORLD_H)
    val ox = (size.width - WORLD_W * s) / 2
    val oy = (size.height - WORLD_H * s) / 2
    fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    fun sz(x: Float, y: Float) = Size(x * s, y * s)
    val small = TextStyle(color = labelColor, fontSize = 9.sp)
    fun label(text: String, x: Float, y: Float, style: TextStyle = small) {
        val r = tm.measure(text, style)
        drawText(r, topLeft = Offset(ox + x * s - r.size.width / 2f, oy + y * s))
    }
    fun thing(x: Float, y: Float, wd: Float, h: Float, c: Color) =
        drawRoundRect(c, p(x - wd / 2, y - h / 2), sz(wd, h), CornerRadius(0.12f * s))

    val phase = w.phase
    val kitchenFloor = Color(0xFF4A3B2F)

    // yard, then the house floors
    drawRect(Color(0xFF0E0E10))
    drawRect(
        when (phase) { Phase.DAY -> Color(0xFF4E8A3E); Phase.NIGHT -> Color(0xFF15261A); Phase.TRIAN -> Color(0xFF5A6326) },
        p(0f, 0f), sz(WORLD_W, WORLD_H),
    )
    drawRect(Color(0xFF3B3346), p(0f, 0f), sz(5f, 5f))
    drawRect(Color(0xFF2F3B4A), p(5f, 0f), sz(5f, 5f))
    drawRect(kitchenFloor, p(0f, 5f), sz(10f, 6f))
    val faint = TextStyle(color = Color(0x55FFFFFF), fontSize = 10.sp)
    label("bedroom", 2.5f, 3.2f, faint); label("office", 7.5f, 3.2f, faint); label("kitchen", 4f, 9.6f, faint); label("yard", 2f, 11.4f, faint)

    // the atm out in the yard
    thing(Spot.ATM.x, Spot.ATM.y, 0.8f, 1.1f, Color(0xFF8A8F98))
    thing(Spot.ATM.x, Spot.ATM.y - 0.2f, 0.55f, 0.35f, Color(0xFF7CE36B).copy(alpha = if (w.plecc > 0) 1f else 0.4f))

    // furniture and things
    thing(Spot.BED.x, Spot.BED.y, 1.5f, 2.3f, Color(0xFF6D4C41))
    thing(Spot.BED.x, Spot.BED.y + 0.25f, 1.35f, 1.5f, Color(0xFF7986CB))
    thing(Spot.BED.x, Spot.BED.y - 0.75f, 1.0f, 0.4f, Color(0xFFEEEEEE))
    thing(Spot.CAMERA.x, Spot.CAMERA.y, 0.6f, 0.4f, Color(0xFF222222))
    drawCircle(Color(0xFF5C6B7A), 0.12f * s, p(Spot.CAMERA.x, Spot.CAMERA.y))
    thing(Spot.WINDOW.x, Spot.WINDOW.y, 1.6f, 0.3f,
        when (phase) { Phase.DAY -> Color(0xFF6FB7FF); Phase.NIGHT -> Color(0xFF0B1530); Phase.TRIAN -> Color(0xFF6E6A3A) })
    if (w.cerio) {
        thing(2.5f, 0.3f, 1.0f, 0.4f, Color(0xFF2D4F6E))
        drawCircle(Color(0xFFFFD36E), 0.1f * s, p(2.1f + 0.8f * ((sin(w.cerioT) + 1f) / 2f), 0.3f))
    }
    thing(Spot.PC.x, Spot.PC.y, 0.5f, 0.8f,
        when (w.cpu) { "intel" -> Color(0xFF3D6FB5); "amd" -> Color(0xFFC0392B); else -> Color(0xFF55A84A) })
    thing(Spot.DESK.x, Spot.DESK.y, 1.8f, 0.8f, Color(0xFF7B5B3A))
    thing(Spot.DESK.x, Spot.DESK.y - 0.15f, 0.9f, 0.4f, Color(0xFF111418))
    thing(Spot.ROUTER.x, Spot.ROUTER.y, 0.6f, 0.3f, Color(0xFF222222))
    repeat(4) { i ->
        val on = w.router == "kwenk" || i < 3
        drawRect(if (w.router == "kwenk") Color(0xFF7CE36B) else if (on) Color.White else Color.Gray,
            p(Spot.ROUTER.x - 0.25f + i * 0.13f, Spot.ROUTER.y - 0.25f - i * 0.06f), sz(0.08f, 0.1f + i * 0.06f))
    }
    thing(Spot.INPUT.x, Spot.INPUT.y, 0.9f, 0.5f, Color(0xFF5D4037))
    thing(Spot.ARCADE.x, Spot.ARCADE.y, 0.8f, 1.0f, Color(0xFF6A1B9A))
    thing(Spot.ARCADE.x, Spot.ARCADE.y - 0.15f, 0.55f, 0.4f, Color(0xFFFFD000).copy(alpha = 0.5f + 0.5f * sin(w.anim * 3f)))
    thing(Spot.POT.x, Spot.POT.y, 0.9f, 0.9f, Color(0xFF424242))
    drawCircle(Color(0xFFD9A441), 0.34f * s, p(Spot.POT.x, Spot.POT.y))
    thing(Spot.DRAWER.x, Spot.DRAWER.y, 0.9f, 0.5f, Color(0xFF8D6E63))
    if (w.furniture == "crade") {
        // too tall to sit on, too low to eat at, backrest on the wrong side
        thing(Spot.TABLE.x, Spot.TABLE.y, 1.2f, 1.0f, Color(0xFFA47148))
        thing(Spot.TABLE.x + 0.75f, Spot.TABLE.y - 0.3f, 0.25f, 1.3f, Color(0xFF8A5A30))
    } else {
        thing(Spot.TABLE.x, Spot.TABLE.y, 1.7f, 1.1f, Color(0xFFA47148))
        thing(Spot.TABLE.x - 1.2f, Spot.TABLE.y, 0.5f, 0.5f, Color(0xFF8A5A30))
    }
    thing(Spot.HOMEWORK.x, Spot.HOMEWORK.y, 0.5f, 0.6f,
        when (w.homework) { "solved" -> Color(0xFFE8F5E9); "cksed" -> Color(0xFF9CFF8A); else -> Color(0xFFF5F5F5) })
    thing(Spot.RADIATOR.x, Spot.RADIATOR.y, 0.4f, 1.3f,
        when (w.radiator) { "hot" -> Color(0xFFFF6A2B); "cold" -> Color(0xFF6EC8FF); else -> Color(0xFFB0A0FF) })
    thing(Spot.CALENDAR.x, Spot.CALENDAR.y, 0.5f, 0.6f, Color(0xFFECEFF1))

    // cat and box
    val bx = Spot.BOX.x
    val by = Spot.BOX.y
    val (cdx, cdy) = when (w.cat) {
        "on" -> 0f to -0.45f
        "under" -> 0f to 0.55f
        "next to" -> 0.7f to 0.1f
        "behind" -> 0.25f to -0.3f
        "in" -> 0f to -0.2f
        "over" -> 0f to -1.0f
        else -> 0f to 0f
    }
    val free = w.cat == "gor" || w.cat == "out"
    val catBehind = w.cat == "behind" || w.cat == "in"
    if (catBehind) drawCat(p(bx + cdx, by + cdy), s * (if (w.cat == "in") 0.18f else 0.25f), 1f)
    thing(bx, by, 0.8f, 0.8f, Color(0xFFB08150))
    if (!catBehind && !free) drawCat(p(bx + cdx, by + cdy), s * 0.25f, 1f)
    if (free) drawCat(p(w.catX, w.catY), s * 0.25f, if (w.cat == "gor") 0.4f + 0.2f * sin(w.anim * 5f) else 1f)

    // the house wall, with the door in it
    drawRect(Color(0xFF1A1A1E), p(0f, 0f), sz(WORLD_W, WALL_Y), style = Stroke(0.15f * s))
    drawRect(kitchenFloor, p(DOOR_X - 0.6f, WALL_Y - 0.1f), sz(1.2f, 0.2f))
    val doorAngle = when (w.door) { "open" -> 80f; "closed" -> 0f; else -> 32f + 14f * sin(w.anim * 1.3f) }
    rotate(-doorAngle, p(DOOR_X - 0.6f, WALL_Y)) {
        drawRect(Color(0xFF8D5A3B), p(DOOR_X - 0.6f, WALL_Y - 0.08f), sz(1.2f, 0.16f))
    }

    // light inside the house
    val dark = when {
        w.lamp == "gran" -> 0.55f
        phase == Phase.DAY -> 0f
        w.lamp == "on" -> 0.1f
        else -> 0.45f
    }
    if (dark > 0f) drawRect((if (w.lamp == "gran") Color(0xFF12001F) else Color.Black).copy(alpha = dark), p(0f, 0f), sz(WORLD_W, WALL_Y))
    if (phase != Phase.DAY) drawRect(Color.Black.copy(alpha = 0.3f), p(0f, WALL_Y), sz(WORLD_W, WORLD_H - WALL_Y))
    val lampAt = p(Spot.LAMP.x, Spot.LAMP.y)
    when (w.lamp) {
        "on" -> drawCircle(Brush.radialGradient(listOf(Color(0x66FFD36E), Color.Transparent), lampAt, 3.5f * s), 3.5f * s, lampAt)
        "gran" -> drawCircle(Brush.radialGradient(listOf(Color(0x885E2BFF), Color.Transparent), lampAt, 2.2f * s), 2.2f * s, lampAt)
    }
    drawCircle(if (w.lamp == "gran") Color(0xFF3B1E7A) else Color(0xFFD8C7A0), 0.3f * s, lampAt)

    // animals
    drawAnimal(p(w.fox.x, w.fox.y), 0.28f * s, Color(0xFFE67E22))
    drawAnimal(p(w.wolf.x, w.wolf.y), 0.36f * s, Color(0xFF8E9AA6))
    label("fox", w.fox.x, w.fox.y + 0.35f); label("wolf", w.wolf.x, w.wolf.y + 0.42f)
    for (i in 0..4) {
        val c = p(w.dirf.x + 0.15f * sin(w.anim * (i + 1)), w.dirf.y + 0.1f * sin(w.anim * (i + 2) * 0.7f))
        drawCircle(Color(0xFF8A7F6A).copy(alpha = if (w.dirfReady) 0.35f else 0.13f), (0.25f + i * 0.14f) * s, c)
    }
    label(if (w.dirfReady) "dirf" else "dirf".take(1 + (w.anim * 2f).toInt() % 4) + "_", w.dirf.x, w.dirf.y + 0.7f)

    // the green thing, only during trian, only for a moment
    if (w.greenLeft > 0f) drawOval(Color(0xFF39FF14), p(w.greenX - 0.35f, w.greenY - 0.2f), sz(0.7f, 0.4f))

    // labels on top of the light
    Spot.entries.forEach { if (it != Spot.WINDOW) label(it.label, it.x, it.y + 0.45f) }
    label("window", Spot.WINDOW.x, Spot.WINDOW.y + 0.2f)

    near?.let { drawCircle(Color(0xFF9CFF8A), 0.75f * s, p(it.x, it.y), style = Stroke(2.dp.toPx())) }

    // you
    drawCircle(Color(0x55000000), 0.3f * s, p(w.px, w.py + 0.32f))
    drawCircle(Color(0xFF5C8DFF), 0.3f * s, p(w.px, w.py + 0.1f))
    drawCircle(Color(0xFFF0C8A0), 0.2f * s, p(w.px, w.py - 0.25f))
    label("you", w.px, w.py + 0.42f, TextStyle(color = Color.White, fontSize = 9.sp))
}

private fun DrawScope.drawCat(c: Offset, r: Float, alpha: Float) {
    val fur = Color(0xFFE6A45C).copy(alpha = alpha)
    drawCircle(fur, r, c)
    val ears = Path().apply {
        moveTo(c.x - r * 0.9f, c.y - r * 0.3f); lineTo(c.x - r * 0.6f, c.y - r * 1.3f); lineTo(c.x - r * 0.1f, c.y - r * 0.8f); close()
        moveTo(c.x + r * 0.9f, c.y - r * 0.3f); lineTo(c.x + r * 0.6f, c.y - r * 1.3f); lineTo(c.x + r * 0.1f, c.y - r * 0.8f); close()
    }
    drawPath(ears, fur)
    drawCircle(Color.Black.copy(alpha = alpha), r * 0.14f, Offset(c.x - r * 0.35f, c.y - r * 0.1f))
    drawCircle(Color.Black.copy(alpha = alpha), r * 0.14f, Offset(c.x + r * 0.35f, c.y - r * 0.1f))
}

private fun DrawScope.drawAnimal(c: Offset, r: Float, color: Color) {
    drawOval(color, Offset(c.x - r * 1.3f, c.y - r * 0.6f), Size(r * 2.6f, r * 1.2f))
    drawCircle(color, r * 0.7f, Offset(c.x + r * 1.2f, c.y - r * 0.5f))
    val ears = Path().apply {
        moveTo(c.x + r * 0.8f, c.y - r * 0.9f); lineTo(c.x + r * 0.95f, c.y - r * 1.6f); lineTo(c.x + r * 1.25f, c.y - r * 1.0f); close()
        moveTo(c.x + r * 1.3f, c.y - r * 1.0f); lineTo(c.x + r * 1.55f, c.y - r * 1.6f); lineTo(c.x + r * 1.7f, c.y - r * 0.8f); close()
    }
    drawPath(ears, color)
}
