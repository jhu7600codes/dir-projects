package app.deanara.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke as Pen
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.deanara.core.*
import app.deanara.draw.*
import kotlin.math.*

/** undo steps. small slider moves melt into one step */
class Past<T>(start: T) { var now by mutableStateOf(start); private val old = ArrayDeque<T>(); private var at = 0L
    fun set(v: T, tiny: Boolean = false) { val t = System.currentTimeMillis(); if (!tiny || t - at > 700) { old += now; if (old.size > 60) old.removeFirst() }; at = t; now = v }
    fun undo() { now = old.removeLastOrNull() ?: return; at = 0 } }
private fun dice() = Rng(System.nanoTime().toInt())
@Composable private fun Tabs(l: List<String>, v: Int, set: (Int) -> Unit) = Column { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) { l.forEachIndexed { i, t -> Column(Modifier.tapped { set(i) }.width(IntrinsicSize.Max)) { Txt(t, Modifier.padding(12.dp, 13.dp), if (i == v) Ui.ink else Ui.mute, w = FontWeight.SemiBold); Box(Modifier.fillMaxWidth().height(3.dp).background(if (i == v) Ui.red else Color.Transparent)) } } }; Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.line)) }

@Composable fun FlagMaker(start: FlagSpec, back: () -> Unit, done: (FlagSpec) -> Unit) {
    val h = remember { Past(start) }; val f = h.now; var tab by remember { mutableIntStateOf(0) }; var sel by remember { mutableIntStateOf(if (start.s.isEmpty()) -1 else 0) }; var pc by remember { mutableIntStateOf(Design.RED) }; var pw by remember { mutableFloatStateOf(5f) }; if (sel >= f.s.size) sel = f.s.size - 1
    fun sym(tiny: Boolean = true, e: (Sym) -> Sym) = h.set(h.now.copy(s = h.now.s.mapIndexed { i, s -> if (i == sel) e(s) else s }), tiny)
    Page("flag", back, { Ico("undo", "undo") { h.undo() }; Ico("dice", "random") { h.set(Design.flag(dice())); sel = h.now.s.size - 1 } }, {
        Box(Modifier.fillMaxWidth().padding(20.dp, 4.dp, 20.dp, 14.dp), Alignment.Center) { BoxWithConstraints(Modifier.widthIn(max = 420.dp).fillMaxWidth()) { val u = constraints.maxWidth / 150f; val wide = maxWidth
            Box { FlagArt(f, wide); val s = f.s.getOrNull(sel)
                Canvas(Modifier.size(wide, wide * 2 / 3).pointerInput(tab == 3) {
                    if (tab == 3) detectDragGestures(onDragStart = { h.set(h.now.copy(d = h.now.d + Stroke(pc, pw, listOf(it.x / u, it.y / u)))) }) { c, _ -> c.consume(); val d = h.now.d.last(); val x = c.position.x / u; val y = c.position.y / u; if (hypot(d.p[d.p.size - 2] - x, d.p.last() - y) > 1.2f) h.now = h.now.copy(d = h.now.d.dropLast(1) + d.copy(p = d.p + listOf(x, y))) }
                    else { var ox = 0f; var oy = 0f; var on = false; detectDragGestures(onDragStart = { p -> val x = p.x / u; val y = p.y / u; val i = h.now.s.indexOfLast { hypot(it.x - x, it.y - y) < max(it.r, 13f) }; on = i >= 0; if (on) { sel = i; ox = x - h.now.s[i].x; oy = y - h.now.s[i].y; h.set(h.now) } }) { c, _ -> if (on) { c.consume(); fun snap(v: Float, m: Float) = if (abs(v - m) < 2.2f) m else v
                         val x = snap((c.position.x / u - ox).coerceIn(0f, 150f), 75f); val y = snap((c.position.y / u - oy).coerceIn(0f, 100f), 50f); h.now = h.now.copy(s = h.now.s.mapIndexed { i, q -> if (i == sel) q.copy(x = x, y = y) else q }) } } } }
                    .pointerInput(tab == 3, 1) { detectTapGestures { p -> if (tab == 3) h.set(h.now.copy(d = h.now.d + Stroke(pc, pw, listOf(p.x / u, p.y / u)))) else { val i = h.now.s.indexOfLast { hypot(it.x - p.x / u, it.y - p.y / u) < max(it.r, 13f) }; if (i >= 0) sel = i } } }) { if (tab == 2 && s != null) { val r = s.r * (if (s.n > 1) 1.4f else 1.08f) * u; drawCircle(Ui.navy, r, Offset(s.x * u, s.y * u), style = Pen(3.dp.toPx())); drawCircle(Ui.cream, r, Offset(s.x * u, s.y * u), style = Pen(1.2.dp.toPx())) } } } } }
        Tabs(listOf("layout", "colours", "symbols", "draw"), tab) { tab = it }
    }, { Wide("done", Look2.main) { done(f) } }) { val n = Design.LAYOUTS[f.layout]!!; when (tab) {
        0 -> Grid(Design.LAYOUTS.keys.toList()) { l, m -> Cell(l == f.layout, "layout $l", m, { h.set(f.copy(layout = l)) }) { FlagArt(FlagSpec(l, f.c), 54.dp) } }
        1 -> for (i in 0 until n) key(i) { Lab(if (n > 1) "colour ${i + 1}" else "colour") { Colors(f.c[i]) { v -> h.set(h.now.copy(c = h.now.c.mapIndexed { k, o -> if (k == i) v else o }), true) } } }
        2 -> { val s = f.s.getOrNull(sel)
            if (f.s.isEmpty()) Mute("pick a symbol, then drag it around on the flag", size = 15) else Flow { f.s.forEachIndexed { i, q -> Cell(i == sel, "symbol ${i + 1}", Modifier.width(58.dp), { sel = i }) { Box(Modifier.background(Color(0xffaab4bd))) { SymArt(q.k, 34.dp, q.c, q.rot) } } }; if (f.s.size < 8) Btn("add another", small = true) { h.set(f.copy(s = f.s + Sym("star", 75f, 50f, 18f, c = if (lum(f.c[0]) > .6) Design.INK else Design.CREAM))); sel = f.s.size } }
            if (s != null) { Column { Slide("size", s.r, 4f, 70f) { v -> sym { it.copy(r = v) } }; Slide("turn", s.rot, -180f, 180f) { v -> sym { it.copy(rot = if (abs(v) < 5) 0f else v) } }; Slide("how many", s.n.toFloat(), 1f, 16f) { v -> sym { it.copy(n = v.roundToInt()) } } }; key(sel) { Lab("colour") { Colors(s.c) { v -> sym { it.copy(c = v) } } } }; Btn("remove this symbol", small = true) { h.set(f.copy(s = f.s.filterIndexed { i, _ -> i != sel })) } }
            Lab(if (s != null) "change symbol" else "symbols") { Grid(Design.SYMBOLS, 58.dp) { k, m -> Cell(s?.k == k, k, m, { if (s != null) sym(false) { it.copy(k = k) } else { h.set(f.copy(s = listOf(Sym(k, 75f, 50f, 22f, c = if (lum(f.c[0]) > .6) Design.INK else Design.CREAM)))); sel = 0 } }) { SymArt(k, 38.dp) } } } }
        else -> { Mute("draw on the flag with your finger", size = 15); Slide("brush", pw, 1f, 24f) { pw = it }; Lab("colour") { Colors(pc) { pc = it } }; if (f.d.isNotEmpty()) Btn("erase drawing", small = true) { h.set(f.copy(d = emptyList())) } }
    } }
}

@Composable fun CoatMaker(start: CoatSpec, flag: FlagSpec?, back: () -> Unit, done: (CoatSpec) -> Unit) {
    val h = remember { Past(start) }; val a = h.now; var tab by remember { mutableIntStateOf(0) }; fun mini(c: CoatSpec) = c.copy(motto = "", top = "none", side = "none")
    Page("coat of arms", back, { Ico("undo", "undo") { h.undo() }; Ico("dice", "random") { h.set(Design.coat(dice(), flag, a.motto)) } }, { Box(Modifier.fillMaxWidth().padding(bottom = 10.dp), Alignment.Center) { CoatArt(a, 196.dp) }; Tabs(listOf("shield", "symbol", "colours", "motto and extras"), tab) { tab = it } }, { Wide("done", Look2.main) { done(a) } }) { when (tab) {
        0 -> { Lab("shape") { Grid(Design.SHIELDS) { k, m -> Cell(k == a.shield, k, m, { h.set(a.copy(shield = k)) }) { CoatArt(mini(a.copy(shield = k)), 60.dp) } } }; Lab("pattern") { Grid(Design.FIELDS.keys.toList()) { k, m -> Cell(k == a.field, k, m, { h.set(a.copy(field = k)) }) { CoatArt(mini(a.copy(field = k, k = "none")), 60.dp) } } } }
        1 -> { Lab("how many") { Seg(listOf(1 to "one", 2 to "two", 3 to "three"), a.n) { h.set(a.copy(n = it)) } }; Grid(listOf("none") + Design.SYMBOLS, 58.dp) { k, m -> Cell(k == a.k, k, m, { h.set(a.copy(k = k)) }) { if (k == "none") Mute("none") else SymArt(k, 38.dp) } } }
        2 -> { for (i in 0 until Design.FIELDS[a.field]!!) key(i) { Lab("shield colour ${i + 1}") { Colors(a.c[i]) { v -> h.set(h.now.copy(c = h.now.c.mapIndexed { k, o -> if (k == i) v else o }), true) } } }; Lab("symbol colour") { Colors(a.kc) { h.set(h.now.copy(kc = it), true) } }; Lab("ribbon colour") { Colors(a.rc) { h.set(h.now.copy(rc = it), true) } } }
        else -> { Lab("motto") { Inp(a.motto, "something your people shout", max = 32) { h.set(a.copy(motto = it), true) } }; Lab("on top") { Grid(Design.TOPS, 58.dp) { k, m -> Cell(k == a.top, k, m, { h.set(a.copy(top = k)) }) { if (k == "none") Mute("none") else SymArt(k, 38.dp) } } }; Lab("on the sides") { Grid(Design.SIDES) { k, m -> Cell(k == a.side, k, m, { h.set(a.copy(side = k)) }) { if (k == "none") Mute("none") else CoatArt(a.copy(motto = "", top = "none", side = k), 60.dp) } } } }
    } }
}

@Composable fun LookEditor(k: Look, set: (Look) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    @Composable fun <T> faces(l: List<T>, on: T, mk: (T) -> Look) = Grid(l, 60.dp) { v, m -> Cell(v == on, "$v", m, { set(mk(v)) }) { PhotoArt(mk(v), 44.dp) } }
    Lab("skin") { Flow { for (c in Design.SKIN) Swatch(c, c == k.skin) { set(k.copy(skin = c)) } } }; Lab("hair") { faces(Design.STYLES, k.hair) { k.copy(hair = it, hat = "none") }; Flow { for (c in Design.HAIR) Swatch(c, c == k.hairC) { set(k.copy(hairC = c)) } } }; Lab("clothes") { Flow { for (c in Design.SHIRT) Swatch(c, c == k.shirt) { set(k.copy(shirt = c)) } } }
    Lab("eyes") { faces(listOf(0, 1, 2), k.eyes) { k.copy(eyes = it) } }; Lab("beard") { faces(listOf(0, 1, 2), k.beard) { k.copy(beard = it) } }; Lab("glasses") { Seg(listOf(false to "no", true to "yes"), k.glasses) { set(k.copy(glasses = it)) } }; Lab("hat") { faces(Design.HATS, k.hat) { k.copy(hat = it) } }
}
