package app.thewind.ui

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import app.thewind.game.World
import app.thewind.game.WorldCfg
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

/** the live sky behind the menus: same clock, same weather, lamps hanging from heaven, a bag drifting by */
@Composable
fun Backdrop(modifier: Modifier = Modifier) {
    val env = remember { Env(WeatherRepo.current, allowTrianSun = false) }
    val world = remember {
        World(WorldCfg(buildings = false, humans = false, planes = false, skyPoles = true, poleSpacing = Physics.SKY_POLE_SPACING), 7L)
    }
    var t by remember { mutableLongStateOf(0L) }
    val text = rememberTextMeasurer()
    val skin = Catalog.bag()
    LaunchedEffect(Unit) {
        var last = 0L
        var start = 0L
        while (true) withFrameNanos { now ->
            if (start == 0L) start = now
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            env.weather = if (Save.randomWeather) env.weather else WeatherRepo.current
            env.update(dt, 0f, 2000f, gusts = false)
            env.updateDrops(dt, 60f)
            val camX = (now - start) / 1e9f * 40f
            world.update(dt, camX, camX + 3000f)
            t = now - start
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val time = t / 1e9f
        val v = View(this, time * 40f, text)
        Art.sky(v, env, time)
        Art.farClouds(v, env, time)
        Art.heaven(v, env)
        Art.poles(v, world, env, null)
        val bx = v.camX + v.viewW * (0.15f + 0.7f * ((time * 0.04f) % 1f))
        Art.bag(v, bx, 420f + sin(time * 0.7f) * 140f, sin(time * 1.3f) * 0.3f, 0.3f, skin, Physics.BAG_RADIUS * 1.3f)
        Art.cloudSea(v, env, time)
        Art.weatherFront(v, env)
    }
}

// ---------------------------------------------------------------- glass bits
/** frosted dark glass: reads the same over any sky, light or dark theme */
val GlassFill = Color(0xFF0D1524).copy(alpha = 0.52f)
val GlassLine = Color.White.copy(alpha = 0.14f)

fun Modifier.glassPanel(radius: Int = 24, fill: Color = GlassFill) = this
    .clip(RoundedCornerShape(radius.dp))
    .background(fill)
    .border(1.dp, GlassLine, RoundedCornerShape(radius.dp))

/** clickable that squishes a little when pressed */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    return this.graphicsLayer { scaleX = k; scaleY = k }.clickable(src, ripple(color = Color.White), onClick = onClick)
}

// ---------------------------------------------------------------- hub
@Composable
fun Hub(onPlay: (ModeInfo) -> Unit, onStory: () -> Unit, onDaily: () -> Unit, onSkins: () -> Unit, onAchievements: () -> Unit,
        onScores: () -> Unit, onSettings: () -> Unit) {
    Save.rev
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(450), label = "in")
    val slide by animateFloatAsState(if (shown) 0f else 24f, tween(450), label = "slide")
    val main = Modes.all.first()
    val story = Modes.byId("story")!!
    val rest = Modes.all.filter { it.id != "normal" && it.id != "story" }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        // soft shade on the left so the title always reads
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.2f)))))
        Row(
            Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).graphicsLayer { this.alpha = alpha; translationY = slide * density },
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // left: title, the big play button, daily, nav
            Column(Modifier.weight(0.44f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Logo()
                    Spacer(Modifier.width(8.dp))
                    Text("v" + BuildConfig.VERSION_NAME, fontSize = 13.sp, color = Color.White.copy(alpha = 0.75f),
                        modifier = Modifier.padding(bottom = 10.dp))
                }
                Spacer(Modifier.height(12.dp))
                SkyChip()
                Spacer(Modifier.height(12.dp))
                PlayHero(main, locked = !Save.normalUnlocked) { if (Save.normalUnlocked) onPlay(main) else onStory() }
                Spacer(Modifier.height(10.dp))
                StoryCard(story, onStory)
                Spacer(Modifier.height(10.dp))
                DailyCard(onDaily)
            }
            // right: every other mode
            Column(Modifier.weight(0.56f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("other modes", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.weight(1f).padding(start = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NavButton(Icons.Rounded.Palette, "skins", onSkins)
                        NavButton(Icons.Rounded.EmojiEvents, "achievements", onAchievements)
                        NavButton(Icons.Rounded.Leaderboard, "high scores", onScores)
                        NavButton(Icons.Rounded.Settings, "settings", onSettings)
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(rest, key = { it.id }) { m ->
                        // endless fight opens up with normal mode, after the first boss
                        val locked = m.id == "fight" && !Save.normalUnlocked
                        ModeTile(m, locked) { if (locked) onStory() else onPlay(m) }
                    }
                }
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
    val wx = if (Save.randomWeather) "random weather" else "${WeatherRepo.current.label} · ${WeatherRepo.source}"
    Row(Modifier.glassPanel(50).padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (phase.name == "TRIAN") Color(0xFF8FFF86) else Color(0xFFFFD36E)))
        Spacer(Modifier.width(8.dp))
        Text("${Clock.format(hour)} · ${phase.label} · $wx", color = if (phase.name == "TRIAN") Color(0xFFB8FFB0) else Color.White,
            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlayHero(m: ModeInfo, locked: Boolean, onClick: () -> Unit) {
    val glow = rememberInfiniteTransition(label = "hero")
    val shift by glow.animateFloat(0f, 1f, infiniteRepeatable(tween(4000), RepeatMode.Reverse), label = "shift")
    Row(
        Modifier.fillMaxWidth().pressable(onClick)
            .clip(RoundedCornerShape(28.dp))
            .background(if (locked) Brush.linearGradient(listOf(Color(0xFF3A4458), Color(0xFF515C72))) else
                Brush.linearGradient(listOf(Color(0xFF3D8BFF), Color(0xFF6FD3FF).copy(alpha = 0.9f + 0.1f * shift), Color(0xFF9B8CFF)),
                start = Offset(0f, 0f), end = Offset(900f * (0.6f + shift * 0.4f), 300f)))
            .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(28.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("play", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White)
            Text(if (locked) "endless · locked" else "${m.title} · ${m.desc}", fontSize = 13.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(if (locked) "beat the first boss in The Story" else "best ${Save.best(m.id)} ${m.unit}", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                color = Color.White, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f))
                    .padding(horizontal = 10.dp, vertical = 2.dp))
        }
        Box(Modifier.size(60.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(if (locked) Icons.Rounded.Lock else Icons.Rounded.PlayArrow, if (locked) "locked" else "play",
                tint = if (locked) Color(0xFF515C72) else Color(0xFF2F6FE0), modifier = Modifier.size(if (locked) 30.dp else 38.dp))
        }
    }
}

/** the main campaign, right under the play button */
@Composable
private fun StoryCard(m: ModeInfo, onClick: () -> Unit) {
    val red = Color(0xFFFF5A6A)
    val violet = Color(0xFFC5B3FF)
    val done = Save.hasAchievement("story")
    val bosses = (1..4).count { Save.hasAchievement("boss$it") }
    Row(
        Modifier.fillMaxWidth().pressable(onClick).glassPanel(24)
            .background(Brush.horizontalGradient(listOf(violet.copy(alpha = 0.3f), red.copy(alpha = 0.14f), Color.Transparent)))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(violet.copy(alpha = 0.3f)), contentAlignment = Alignment.Center) {
            Icon(m.icon, null, tint = violet, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.title, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.weight(1f))
                Text(if (Save.chaptersUnlocked) "chapter select" else if (done) "finished" else "main campaign",
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, color = violet)
            }
            Text(m.desc, fontSize = 12.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 1..4) Box(Modifier.size(10.dp).clip(CircleShape).background(if (i <= bosses) red else Color.White.copy(alpha = 0.2f)))
                Spacer(Modifier.width(2.dp))
                Text("$bosses/4 bosses · best ${Save.best(m.id)}%", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun NavButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).pressable(onClick).glassPanel(50), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ModeTile(m: ModeInfo, locked: Boolean = false, onClick: () -> Unit) {
    val accent = modeAccent(m.id)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 112.dp).pressable(onClick).glassPanel(24)
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.18f), Color.Transparent)))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.28f)), contentAlignment = Alignment.Center) {
                Icon(if (locked) Icons.Rounded.Lock else m.icon, null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(m.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (m.playerPicker != null) Text("${m.playerPicker.first}-${m.playerPicker.last}p", fontSize = 11.sp, color = accent,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        Text(m.desc, fontSize = 12.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f, fill = false))
        Spacer(Modifier.height(6.dp))
        Text(if (locked) "beat the first boss in The Story" else "best ${Save.best(m.id)} ${m.unit}", fontSize = 12.sp,
            fontWeight = FontWeight.Bold, color = accent)
    }
}

@Composable
private fun DailyCard(onClick: () -> Unit) {
    val d = Daily.today()
    val best = Save.dailyBest(d.day)
    val done = best >= d.target
    val gold = Color(0xFFFFC857)
    Row(
        Modifier.fillMaxWidth().pressable(onClick).glassPanel(24)
            .background(Brush.horizontalGradient(listOf(gold.copy(alpha = 0.22f), Color.Transparent)))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(gold.copy(alpha = 0.28f)), contentAlignment = Alignment.Center) {
            Icon(if (done) Icons.Rounded.CheckCircle else Icons.Rounded.Today, null, tint = gold, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("daily · ${d.name}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("streak ${Save.dailyStreak()}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = gold)
            }
            Text("${d.desc} · reach ${d.target} m", fontSize = 12.sp, color = Color.White.copy(alpha = 0.75f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { (best.toFloat() / d.target.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(50)),
                    color = gold, trackColor = Color.White.copy(alpha = 0.15f), drawStopIndicator = {}, gapSize = 0.dp,
                )
                Spacer(Modifier.width(8.dp))
                Text("$best m", fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

/** each mode gets its own little color so the hub isn't one flat wall */
fun modeAccent(id: String) = when (id) {
    "normal" -> Color(0xFF6EC6FF)
    "free" -> Color(0xFF9AE3F0)
    "bird" -> Color(0xFFFFB74D)
    "human" -> Color(0xFFF48FB1)
    "story" -> Color(0xFFC5B3FF)
    "fight" -> Color(0xFFFF7E8C)
    "multi" -> Color(0xFF8BE39A)
    "party" -> Color(0xFFFFD54F)
    else -> Color(0xFFB0BEC5)
}
