package app.deanara.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import app.deanara.core.*
import app.deanara.draw.*
import kotlinx.coroutines.delay
import kotlin.math.*

/** the border controller's desk */
fun desk(g: Game) { val c = g.land ?: return; val p = g.me; if (p.shift == g.s.w.day) return g.toast("your shift is over for today")
    g.sheet("border post") { Txt("two minutes. look at the person, look at the passport, decide. +5 gold when you're right, −4 when you're wrong."); Lab("today's rules") { for (r in Desk.rules(g.s, c)) Txt(r) }; Wide("open the window", Look2.main) { g.close(); g.full(must = true) { DeskScreen(g, c) } } } }

@Composable private fun DeskScreen(g: Game, c: Country) {
    val r = remember { Rng(System.nanoTime().toInt()) }; val level = g.me.shifts; var left by remember { mutableIntStateOf(120) }; var who by remember { mutableStateOf(Desk.next(g.s, r, c, level)) }; var verdict by remember { mutableStateOf<Boolean?>(null) }; var good by remember { mutableIntStateOf(0) }; var bad by remember { mutableIntStateOf(0) }; var book by remember { mutableStateOf(false) }; var over by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); if (!book) left-- }; if (!over && verdict == null) over = true }
    fun decide(yes: Boolean) { if (verdict != null || over) return; verdict = yes; g.play("stamp"); g.buzz(35); if (yes == (who.why == null)) good++ else { bad++; g.play("bad") } }
    fun next() { if (left <= 0) over = true else { who = Desk.next(g.s, r, c, level); verdict = null; g.play("page") } }
    val pay = max(0, good * 5 - bad * 4)
    if (over) { Page("shift done", null, foot = { Wide("go home", Look2.main) { g.me.shift = g.s.w.day; g.me.shifts++; g.close(); g.earn(pay, "wage"); g.save() } }) { Spacer(Modifier.height(20.dp)); Head(if (bad == 0 && good > 0) "not a single mistake" else if (good > bad) "a decent day" else "your boss sighs", size = 30); Column { Line("right decisions", "$good"); Line("mistakes", "$bad"); Line("wage", "$pay gold") }; Mute("fakes get better the longer you work here") }; return }
    if (book) { Page("rule book", { book = false }) { Mute("today is ${g.s.date()}. the clock is stopped", size = 15); Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (q in Desk.rules(g.s, c)) Txt(q) }; Lab("every real country") { Grid(g.s.alive, 140.dp) { k, m -> Row(m.clip(RoundedCornerShape(10.dp)).background(Ui.card).padding(9.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { FlagArt(k.flag, 42.dp); Txt(k.name, size = 14, lines = 1) } } } }; return }
    Page("${left / 60}:${"%02d".format(java.util.Locale.US, left % 60)}", null, { Mute("$good right, $bad wrong", Modifier.padding(end = 12.dp)) }, foot = {
        if (verdict == null) { Btn("deny", Modifier.weight(1f), Look2.red) { decide(false) }; Btn("rules", Modifier.weight(.8f)) { book = true }; Btn("let in", Modifier.weight(1f), Look2.ok) { decide(true) } } else Wide(if (left > 0) "next" else "finish", Look2.main) { next() } }) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xff49657d)).padding(start = 14.dp, top = 12.dp, end = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { PhotoArt(who.p.look, 92.dp, bg = 0); Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(3.dp)) { Txt("\"hello. ${who.purpose}.\"", color = Ui.cream, size = 16); Txt("today is ${g.s.date()}", color = Color(0xffd5dfe2), size = 13) } }
        Box(contentAlignment = Alignment.Center) { PassPage(Subject("passport", null, listOf(Row3("name", who.p.name, true), Row3("born", who.p.born), Row3("citizen of", who.country), Row3("works as", who.p.job, true), Row3("number", who.p.no), Row3("valid until", who.exp)), who.mrz, full = who.full, flag = who.flag, coat = who.coat) { x, w -> PeopleArt.photo(x, w, who.photo) })
            verdict?.let { v -> val drop = remember(who) { Animatable(2.2f) }; LaunchedEffect(who) { drop.animateTo(1f, tween(170, easing = FastOutLinearInEasing)) }; val col = if (v) Color(0xff2c6a47) else Color(0xffb3261e); Txt(if (v) "let in" else "denied", Modifier.scale(drop.value).rotate(-11f).border(4.dp, col, RoundedCornerShape(8.dp)).background(Color(0xddf4ecd8)).padding(18.dp, 8.dp), col, 28, font = Ui.disp) } }
        who.visa?.let { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xffdfe9d8)).padding(14.dp, 10.dp), Arrangement.SpaceBetween) { Txt("visa for ${c.name}", color = Ui.navy, size = 14); Txt(it, color = Ui.navy, size = 14, w = FontWeight.SemiBold) } }
        verdict?.let { v -> val right = v == (who.why == null); Txt(if (right) (if (v) "right. the papers were fine" else "right. ${who.why}") else if (v) "wrong. ${who.why}" else "wrong. the papers were fine", color = if (right) Ui.ink else Ui.red, w = FontWeight.SemiBold) } }
}

class BattleInfo(val us: FlagSpec, val usTint: Int, val them: FlagSpec, val themTint: Int, val biome: Biome, val ratio: Double)
fun battle(g: Game, title: String, i: BattleInfo, then: (Boolean, Int) -> Unit) = g.full(must = true) { BattleScreen(g, title, i, then) }
@Composable private fun BattleScreen(g: Game, title: String, i: BattleInfo, then: (Boolean, Int) -> Unit) {
    var ready by remember { mutableStateOf(false) }; var score by remember { mutableStateOf(Triple(0, 0, 0)) }; var hp by remember { mutableFloatStateOf(1f) }; var end by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }; var stop by remember { mutableStateOf(false) }; var view by remember { mutableStateOf<BattleView?>(null) }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ x -> BattleView(x, BattleView.Setup(i.us, i.usTint, i.them, i.themTint, i.biome, i.ratio, g.me.look, { g.play(it) }, { a, b, c -> score = Triple(a, b, c) }, { hp = it }, { w, k -> end = w to k; g.play(if (w) "win" else "lose"); g.buzz(60) })).also { view = it } }, Modifier.fillMaxSize(), update = { it.running = ready && end == null && !stop })
        DisposableEffect(Unit) { onDispose { view?.running = false } }
        Column(Modifier.fillMaxWidth().safeDrawingPadding().padding(10.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ui.card).padding(start = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { FlagArt(i.us, 42.dp); Head("${score.first}"); Txt(when (score.third) { 1 -> "we hold the flag"; -1 -> "they hold the flag"; else -> "take the flag" }, Modifier.weight(1f), size = 14, align = TextAlign.Center); Head("${score.second}"); FlagArt(i.them, 42.dp); Ico("pause", "pause") { stop = true } }
            Box(Modifier.width(150.dp).height(10.dp).clip(CircleShape).background(Ui.navy).padding(2.dp)) { Box(Modifier.fillMaxHeight().fillMaxWidth(hp).clip(CircleShape).background(if (hp > .35f) Ui.ok else Ui.red)) } }
        val e = end; if (!ready || e != null || stop) Box(Modifier.fillMaxSize().background(Color(0x8c101626)).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}, Alignment.Center) { Column(Modifier.padding(24.dp).widthIn(max = 360.dp).clip(RoundedCornerShape(16.dp)).background(Ui.paper).padding(20.dp), Arrangement.spacedBy(14.dp)) {
            if (e != null) { Head(if (e.first) "victory" else "defeat", size = 32); Txt(if (e.first) "${title.replace("battle of ", "")} is won. you knocked out ${e.second}." else "that didn't go well. you knocked out ${e.second}."); Wide("okay", Look2.main) { g.close(); then(e.first, e.second) } }
            else if (stop) { Head("leave the fight?"); Txt("leaving counts as a loss."); Wide("keep fighting", Look2.main) { stop = false }; Wide("leave", Look2.red) { g.close(); then(false, 0) } }
            else { Head(title); Txt("drag anywhere to run. hold the red button to fire, it aims by itself. stand at the flag in the middle, that wears them down."); Wide("go", Look2.main) { ready = true } } } }
    }
}
