package app.thewind.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.thewind.BuildConfig
import app.thewind.data.Catalog
import app.thewind.data.Save
import app.thewind.game.Art
import app.thewind.game.Env
import app.thewind.game.Physics
import app.thewind.game.View
import app.thewind.modes.Daily
import app.thewind.modes.ModeInfo
import app.thewind.modes.Modes
import app.thewind.sky.Clock
import app.thewind.sky.WeatherRepo
import kotlin.math.sin

/** the live sky behind the menus: same clock, same weather, a bag drifting by */
@Composable
fun Backdrop(modifier: Modifier = Modifier) {
    val env = remember { Env(WeatherRepo.current, allowTrianSun = false) }
    var t by remember { mutableLongStateOf(0L) }
    val text = rememberTextMeasurer()
    val skin = Catalog.bag()
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            env.weather = if (Save.randomWeather) env.weather else WeatherRepo.current
            env.update(dt, 0f, 2000f, gusts = false)
            env.updateDrops(dt, 60f)
            t = now
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val time = t / 1e9f
        val v = View(this, time * 40f, text)
        Art.sky(v, env, time)
        Art.farCity(v, env, false)
        Art.street(v, env)
        val bx = v.camX + v.viewW * (0.15f + 0.7f * ((time * 0.04f) % 1f))
        Art.bag(v, bx, 300f + sin(time * 0.7f) * 120f, sin(time * 1.3f) * 0.3f, 0.3f, skin, Physics.BAG_RADIUS * 1.3f)
        Art.weatherFront(v, env)
    }
}

@Composable
fun Hub(onPlay: (ModeInfo) -> Unit, onDaily: () -> Unit, onSkins: () -> Unit, onAchievements: () -> Unit,
        onScores: () -> Unit, onSettings: () -> Unit) {
    Save.rev
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        Box(Modifier.fillMaxSize().padding(0.dp)) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("theWIND", fontSize = 34.sp, fontWeight = FontWeight.Black, color = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text(BuildConfig.VERSION_NAME, fontSize = 15.sp, color = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.padding(bottom = 6.dp))
                        }
                        SkyChip()
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = onSkins) { Icon(Icons.Rounded.Palette, "skins") }
                        FilledTonalIconButton(onClick = onAchievements) { Icon(Icons.Rounded.EmojiEvents, "achievements") }
                        FilledTonalIconButton(onClick = onScores) { Icon(Icons.Rounded.Leaderboard, "high scores") }
                        FilledTonalIconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "settings") }
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(220.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) { DailyCard(onDaily) }
                    items(Modes.all, key = { it.id }) { m -> ModeCard(m) { onPlay(m) } }
                }
            }
        }
    }
}

@Composable
private fun SkyChip() {
    val hour = Save.clockHours
    val trian = Save.trianUnlocked
    val phase = Clock.phase(hour, trian)
    val wx = if (Save.randomWeather) "random weather" else "${WeatherRepo.current.label} (${WeatherRepo.source})"
    Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.3f), contentColor = Color.White) {
        Text("${Clock.format(hour)} · ${phase.label} · $wx", color = if (phase.name == "TRIAN") Color(0xFFB8FFB0) else Color.White,
            fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

@Composable
private fun ModeCard(m: ModeInfo, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().heightIn(min = 118.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val accent = modeAccent(m.id)
            Surface(shape = RoundedCornerShape(18.dp), color = accent.copy(alpha = 0.22f), modifier = Modifier.size(54.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(m.icon, null, tint = accent, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(m.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text("best ${Save.best(m.id)} ${m.unit}", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DailyCard(onClick: () -> Unit) {
    val d = Daily.today()
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Today, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("daily challenge · ${d.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("${d.desc} · reach ${d.target} m", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (Save.dailyBest(d.day).toFloat() / d.target.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(0.85f).height(6.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.15f),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("today ${Save.dailyBest(d.day)} m", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text("streak ${Save.dailyStreak()}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
}

/** each mode gets its own little color so the hub isn't one flat wall */
private fun modeAccent(id: String) = when (id) {
    "normal" -> androidx.compose.ui.graphics.Color(0xFF6EC6FF)
    "free" -> androidx.compose.ui.graphics.Color(0xFF9AD7E8)
    "bird" -> androidx.compose.ui.graphics.Color(0xFFFFB74D)
    "human" -> androidx.compose.ui.graphics.Color(0xFFF48FB1)
    "story" -> androidx.compose.ui.graphics.Color(0xFFB39DDB)
    "multi" -> androidx.compose.ui.graphics.Color(0xFF81C784)
    "party" -> androidx.compose.ui.graphics.Color(0xFFFFD54F)
    else -> androidx.compose.ui.graphics.Color(0xFF90A4AE)
}
