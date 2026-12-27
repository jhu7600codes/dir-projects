package app.deanara

import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import app.deanara.draw.*
import app.deanara.ui.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    lateinit var g: Game
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); Fonts.load(this); g = Game(this)
        setContent { LaunchedEffect(Ui.night) { val s = if (Ui.night) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0); enableEdgeToEdge(s, s) }; App(g, ::finish) } }
    override fun onPause() { super.onPause(); g.pause(false); g.save() }
    override fun onResume() { super.onResume(); g.pause(true) }
}

/** the game state is plain objects, compose can't see it change. a static local redraws everything below it */
private val Rev = staticCompositionLocalOf { 0 }

@Composable fun App(g: Game, quit: () -> Unit = {}) = Box(Modifier.fillMaxSize().background(Ui.paper)) {
    BackHandler { if (!g.back()) quit() }
    if (g.sim == null) Home(g) else Play(g)
    val rev = g.rev; for (l in g.layers.toList()) key(l) { CompositionLocalProvider(Rev provides rev) { if (l.full) l.body(rev) else SheetBox(g, l, rev) } }
    Column(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(horizontal = 16.dp).padding(top = if (g.sim != null && g.layers.none { it.full }) 116.dp else 70.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { for (t in g.toasts.toList()) key(t) { LaunchedEffect(Unit) { delay(3200); g.toasts.remove(t) }; Row(Modifier.clip(RoundedCornerShape(12.dp)).background(if (t.bad) Color(0xffb3261e) else Ui.navy).padding(16.dp, 11.dp)) { Txt(t.text, color = Ui.cream, w = FontWeight.SemiBold, size = 14) } } }
}

@Composable private fun SheetBox(g: Game, l: Layer, rev: Int) { val a = remember { Animatable(0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(190, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().background(Color(0xff101626).copy(alpha = .5f * a.value)).clickable(remember { MutableInteractionSource() }, null) { if (!l.must) g.close() }, Alignment.BottomCenter) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(top = 40.dp).widthIn(max = 560.dp).fillMaxWidth().graphicsLayer { translationY = (1 - a.value) * 90 * density; alpha = a.value }.clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Ui.paper).clickable(remember { MutableInteractionSource() }, null) {}) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 10.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Head(l.title ?: "", Modifier.weight(1f), 24); if (!l.must) Ico("close", "close") { g.close() } }
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(20.dp, 6.dp, 20.dp, 22.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) { Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { l.body(rev) } } } } }

@Composable private fun Play(g: Game) { g.rev; val s = g.sim ?: return
    Box(Modifier.fillMaxSize()) {
        AndroidView({ SceneView(it, g).also { v -> g.view = v; v.load(s, s.me!!.prov); g.pause() } }, Modifier.fillMaxSize())
        DisposableEffect(Unit) { onDispose { g.view?.running = false } }
        val c = g.land; val p = g.me
        Column(Modifier.fillMaxWidth().safeDrawingPadding().padding(10.dp), Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ui.card).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) { FlagOr(c, 42.dp); Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp)) { Txt(s.geo.lands[g.here].name, w = FontWeight.SemiBold, lines = 1); Mute("${s.date()}, ${p.gold} gold") }; Ico("map", "map") { map(g) }; Ico("pass", "my passport") { g.passport(Subjects.me(s)) }; Ico("menu", "menu") { menu(g) } }
            Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Ui.card.copy(alpha = .88f)).padding(11.dp, 6.dp)) { Txt(g.goal(), size = 13) } }
        g.act?.let { a -> Box(Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(20.dp, 26.dp)) { Box(Modifier.tapped { g.view?.fire() }.shadow(3.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Ui.red).heightIn(min = 62.dp).widthIn(min = 116.dp, max = 230.dp).padding(20.dp, 12.dp), Alignment.Center) { Txt(a.label, color = Ui.cream, size = 17, w = FontWeight.SemiBold, align = androidx.compose.ui.text.style.TextAlign.Center) } } }
    } }
