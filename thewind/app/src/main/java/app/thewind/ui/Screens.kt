package app.thewind.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thewind.BuildConfig
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.data.Save
import app.thewind.data.Skin
import app.thewind.data.SkinKind
import app.thewind.game.Art
import app.thewind.game.Physics
import app.thewind.game.View
import app.thewind.modes.Modes
import java.time.LocalDate

@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    // the same live sky as the hub, dimmed, with the page floating on top
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        Box(Modifier.fillMaxSize().background(Color(0xFF070B14).copy(alpha = 0.55f)))
        GlassTheme {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).pressable(onBack).glassPanel(50), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "back", tint = Color.White)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(title, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
                }
                Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)) { content() }
            }
        }
    }
}

// ---------------------------------------------------------------- skins
@Composable
fun SkinsScreen(onBack: () -> Unit) {
    Save.rev
    var tab by remember { mutableIntStateOf(0) }
    val kinds = SkinKind.entries
    Page("skins", onBack) {
        Column {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp, containerColor = Color.Transparent) {
                kinds.forEachIndexed { i, k ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(k.name.lowercase() + if (k == SkinKind.TRAIL) "s" else "s") })
                }
            }
            val kind = kinds[tab]
            val list = Catalog.skins.filter { it.kind == kind && Catalog.visible(it) }
            val selected = when (kind) {
                SkinKind.BAG -> Save.bagSkin; SkinKind.BIRD -> Save.birdSkin; SkinKind.HUMAN -> Save.humanSkin; SkinKind.TRAIL -> Save.trail
            }
            LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { s -> SkinTile(s, s.id == selected) }
            }
        }
    }
}

@Composable
private fun SkinTile(s: Skin, selected: Boolean) {
    val owned = Catalog.owns(s)
    val text = rememberTextMeasurer()
    Card(
        Modifier.fillMaxWidth().height(170.dp)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(22.dp)) else Modifier)
            .clickable(enabled = owned) {
                when (s.kind) {
                    SkinKind.BAG -> Save.bagSkin = s.id; SkinKind.BIRD -> Save.birdSkin = s.id
                    SkinKind.HUMAN -> Save.humanSkin = s.id; SkinKind.TRAIL -> Save.trail = s.id
                }
            },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (s.trian && owned) Color(0xFF1E4A26) else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (s.trian && owned) Color(0xFFDDFFD8) else MaterialTheme.colorScheme.onSurface),
    ) {
        Column(Modifier.padding(10.dp).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (owned) Canvas(Modifier.fillMaxSize()) {
                    // a tiny 300-unit-tall world just for the preview
                    val v = View(this, 0f, text)
                    val cx = v.viewW / 2
                    when (s.kind) {
                        SkinKind.BAG -> Art.bag(v, cx, Physics.VIEW_H / 2 + 60f, 0.1f, 0.2f, s, 280f)
                        SkinKind.BIRD -> scale(3f, 3f, Offset(cx * v.s, size.height / 2)) {
                            Art.bird(View(this, 0f, text), cx, Physics.VIEW_H / 2, 1f, 0f, s, 0.1f, null)
                        }
                        SkinKind.HUMAN -> scale(3f, 3f, Offset(cx * v.s, Physics.GROUND_Y * v.s)) {
                            Art.human(View(this, 0f, text), cx, s, 0f, false, null)
                        }
                        SkinKind.TRAIL -> for (i in 0 until 6) drawCircle(if (i % 2 == 0) s.body else s.accent, (10 - i).dp.toPx(),
                            Offset(size.width * (0.8f - i * 0.12f), size.height / 2))
                    }
                } else Icon(Icons.Rounded.Lock, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (owned || !s.trian) s.name else "???", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            if (!owned) {
                val a = s.unlockedBy?.let { Catalog.achievement(it) }
                Text(if (s.trian) "???" else a?.desc ?: "", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

// ---------------------------------------------------------------- achievements
@Composable
fun AchievementsScreen(onBack: () -> Unit) {
    Save.rev
    val list = Catalog.achievements.filter { Catalog.visible(it) }
    val done = list.count { Save.hasAchievement(it.id) }
    Page("achievements · $done / ${list.size}", onBack) {
        LazyVerticalGrid(GridCells.Adaptive(260.dp), contentPadding = PaddingValues(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { a ->
                val has = Save.hasAchievement(a.id)
                val hidden = a.trian && !has
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(contentColor = when {
                        a.trian && has -> Color(0xFFDDFFD8)
                        has -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }, containerColor = when {
                        a.trian && has -> Color(0xFF1E4A26)
                        has -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainer
                    }),
                ) {
                    Column(Modifier.padding(14.dp).fillMaxWidth()) {
                        Text(if (hidden) "???" else a.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall,
                            color = if (a.trian && has) Color(0xFFB8FFB0) else Color.Unspecified)
                        Text(if (hidden) "only during triantime..." else a.desc, style = MaterialTheme.typography.bodySmall,
                            color = if (a.trian && has) Color(0xFFDDFFD8) else MaterialTheme.colorScheme.onSurfaceVariant)
                        val skins = Catalog.unlockedSkinsFor(a.id).filter { Catalog.visible(it) }
                        if (skins.isNotEmpty() && !hidden) Text("reward: " + skins.joinToString { it.name },
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- high scores
@Composable
fun ScoresScreen(onBack: () -> Unit) {
    Save.rev
    val modes = Modes.all + Modes.daily
    var tab by remember { mutableIntStateOf(0) }
    Page("high scores", onBack) {
        Column {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp, containerColor = Color.Transparent) {
                modes.forEachIndexed { i, m -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(m.title) }) }
            }
            val m = modes[tab]
            val list = Save.leaderboard(m.id)
            if (list.isEmpty()) Text("no runs yet. go fly something.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(list.withIndex().toList()) { (i, e) ->
                    Row(
                        Modifier.fillMaxWidth().background(
                            if (i == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("#${i + 1}", fontWeight = FontWeight.Black, modifier = Modifier.width(48.dp))
                        Text("${e.score} ${m.unit}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (e.trian && Save.trianUnlocked) Text("trian ", color = TrianGreen, style = MaterialTheme.typography.labelSmall)
                        Text(LocalDate.ofEpochDay(e.day).toString(), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- settings
@Composable
fun SettingsScreen(onBack: () -> Unit, onAskLocation: () -> Unit, onRefreshWeather: () -> Unit, onChangelog: () -> Unit) {
    Save.rev
    Page("settings", onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Section("controls")
            SliderRow("joystick sensitivity", Save.sensitivity, 0.4f..2f, "%.1fx".format(Save.sensitivity)) { Save.sensitivity = it }
            SwitchRow("haptics", "buzz on hooks, slingshots and crashes", Save.haptics) { Save.haptics = it }
            SwitchRow("always show tutorials", "show how to play before every run", Save.alwaysTutorial) { Save.alwaysTutorial = it }
            OutlinedButton(onClick = { Save.resetTutorials() }) { Text("reset tutorials") }

            Section("graphics")
            Text("quality", style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow {
                listOf("low", "medium", "high").forEachIndexed { i, l ->
                    SegmentedButton(selected = Save.quality == i, onClick = { Save.quality = i }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                }
            }

            Section("sound")
            SliderRow("music", Save.musicVolume, 0f..1f, "${(Save.musicVolume * 100).toInt()}%") { Save.musicVolume = it; SoundEngine.musicVolume = it }
            SliderRow("sound effects", Save.sfxVolume, 0f..1f, "${(Save.sfxVolume * 100).toInt()}%") { Save.sfxVolume = it; SoundEngine.sfxVolume = it }

            Section("weather")
            SwitchRow("random weather", "ignore the real sky and roll a random one each run", Save.randomWeather) { Save.randomWeather = it }
            Text("real weather uses your coarse location and open-meteo. nothing else leaves the phone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("right now: ${app.thewind.sky.WeatherRepo.current.label} (${app.thewind.sky.WeatherRepo.source})",
                style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onAskLocation) { Text("use my location") }
                OutlinedButton(onClick = onRefreshWeather) { Text("refresh weather") }
            }

            Section("about")
            Text("theWIND ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            Text("you are the wind. a plastic bag is your friend.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onChangelog) { Text("changelog") }
        }
    }
}

@Composable
private fun Section(t: String) {
    Spacer(Modifier.height(10.dp))
    Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column {
        Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); Text(shown) }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SwitchRow(label: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
fun ChangelogScreen(text: String, onBack: () -> Unit) {
    Page("changelog", onBack) {
        Text(text, Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), style = MaterialTheme.typography.bodyMedium)
    }
}


// ---------------------------------------------------------------- player count
@Composable
fun PlayerPicker(mode: app.thewind.modes.ModeInfo, onBack: () -> Unit, onGo: (Int) -> Unit) {
    val range = mode.playerPicker ?: 2..4
    Page(mode.title, onBack) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("how many players?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(mode.desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (n in range) FilledTonalButton(onClick = { onGo(n) }, Modifier.size(88.dp), shape = RoundedCornerShape(24.dp)) {
                    Text("$n", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("everyone plays on this phone. hold it flat and share the screen.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The Story's chapter select, unlocked once every boss is beaten */
@Composable
fun ChapterSelect(onBack: () -> Unit, onGo: (Int) -> Unit) {
    val chapters = app.thewind.modes.StorySession.chapters
    val bossAfter = listOf(null, "chronophage", "the null", null, "stalemate", "society")
    Page("The Story", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("chapter select", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("you beat every boss. jump back in anywhere.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            for (row in chapters.indices.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    for (i in row) {
                        val (num, name) = chapters[i].second.split(": ", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                        FilledTonalButton(onClick = { onGo(i) }, Modifier.width(210.dp).heightIn(min = 92.dp), shape = RoundedCornerShape(24.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(num, style = MaterialTheme.typography.labelMedium)
                                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                                bossAfter[i]?.let { Text("boss: $it", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFF5A6A)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
