package app.deanara.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.deanara.R
import app.deanara.core.*
import app.deanara.draw.*

/** paper and ink. everything on screen takes its colours from here */
object Ui {
    var night by mutableStateOf(false)
    val paper get() = if (night) Color(0xff151b2a) else Color(0xfff3ecda); val card get() = if (night) Color(0xff1f283e) else Color(0xfffffaf0); val ink get() = if (night) Color(0xfff0e8d6) else Color(0xff1e2b4a)
    val mute get() = if (night) Color(0xffa4abba) else Color(0xff646c80); val line get() = ink.copy(alpha = .15f); val soft get() = ink.copy(alpha = .07f); val red get() = if (night) Color(0xffe05a4f) else Color(0xffc8372d); val ok = Color(0xff3a7549); val cream = Color(0xfffffaf0); val navy = Color(0xff1e2b4a)
    val disp = FontFamily(Font(R.font.oranienbaum)); val body = FontFamily(Font(R.font.golos), Font(R.font.golos_semi, FontWeight.SemiBold), Font(R.font.golos_bold, FontWeight.Bold)); val mono = FontFamily(Font(R.font.pt_mono))
    var click: () -> Unit = {}
}
@Composable fun Txt(s: String, m: Modifier = Modifier, color: Color = Ui.ink, size: Int = 15, w: FontWeight = FontWeight.Normal, font: FontFamily = Ui.body, align: TextAlign = TextAlign.Start, lines: Int = Int.MAX_VALUE) =
    BasicText(s, m, TextStyle(color = color, fontSize = size.sp, fontWeight = w, fontFamily = font, textAlign = align, lineHeight = (size * if (font == Ui.disp) 1.12f else 1.4f).sp), maxLines = lines, overflow = TextOverflow.Ellipsis)
@Composable fun Mute(s: String, m: Modifier = Modifier, size: Int = 13) = Txt(s, m, Ui.mute, size)
@Composable fun Head(s: String, m: Modifier = Modifier, size: Int = 21) = Txt(s, m, size = size, font = Ui.disp)

@Composable fun Modifier.tapped(on: Boolean = true, fn: () -> Unit): Modifier { val i = remember { MutableInteractionSource() }; val p by i.collectIsPressedAsState(); return scale(if (p) .97f else 1f).alpha(if (on) 1f else .42f).clickable(i, null, on, role = androidx.compose.ui.semantics.Role.Button) { Ui.click(); fn() } }
enum class Look2 { plain, main, red, ok }
@Composable fun Btn(s: String, m: Modifier = Modifier, look: Look2 = Look2.plain, on: Boolean = true, small: Boolean = false, fn: () -> Unit) {
    val (bg, fg) = when (look) { Look2.plain -> Ui.soft to Ui.ink; Look2.main -> Ui.ink to Ui.card; Look2.red -> Ui.red to Ui.cream; Look2.ok -> Ui.ok to Ui.cream }
    Box(m.tapped(on, fn).heightIn(min = if (small) 44.dp else 50.dp).clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = if (small) 12.dp else 18.dp, vertical = 8.dp), Alignment.Center) { Txt(s, color = fg, size = if (small) 14 else 15, w = FontWeight.SemiBold, align = TextAlign.Center) }
}
@Composable fun Wide(s: String, look: Look2 = Look2.plain, on: Boolean = true, fn: () -> Unit) = Btn(s, Modifier.fillMaxWidth(), look, on, fn = fn)
@Composable fun Opt(t: String, d: String? = null, on: Boolean = true, picked: Boolean = false, pic: (@Composable () -> Unit)? = null, fn: () -> Unit) =
    Row(Modifier.fillMaxWidth().tapped(on, fn).heightIn(min = 58.dp).clip(RoundedCornerShape(12.dp)).background(Ui.card).then(if (picked) Modifier.border(2.dp, Ui.ink, RoundedCornerShape(12.dp)) else Modifier).padding(14.dp, 11.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { pic?.invoke(); Column(Modifier.weight(1f)) { Txt(t, w = FontWeight.SemiBold); if (!d.isNullOrEmpty()) Mute(d) } }
@Composable fun <T> Seg(opts: List<Pair<T, String>>, v: T, set: (T) -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ui.soft).padding(3.dp)) { for ((k, t) in opts) Box(Modifier.weight(1f).tapped { set(k) }.semantics { selected = k == v }.heightIn(min = 44.dp).then(if (k == v) Modifier.shadow(1.dp, RoundedCornerShape(9.dp)) else Modifier).clip(RoundedCornerShape(9.dp)).background(if (k == v) Ui.card else Color.Transparent), Alignment.Center) { Txt(t, size = 14, w = FontWeight.SemiBold, align = TextAlign.Center) } }
@Composable fun Line(a: String, b: String) = Column { Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(14.dp)) { Txt(a, Modifier.weight(1f)); Txt(b, Modifier.widthIn(max = 220.dp), w = FontWeight.SemiBold, align = TextAlign.End) }; Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.line)) }
@Composable fun Lab(t: String, body: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { Mute(t); body() }
@Composable fun Inp(v: String, hint: String, m: Modifier = Modifier, max: Int = 24, set: (String) -> Unit) = BasicTextField(v, { set(it.replace("\n", "").take(max)) }, m.fillMaxWidth(), textStyle = TextStyle(color = Ui.ink, fontSize = 16.sp, fontFamily = Ui.body), singleLine = true, cursorBrush = SolidColor(Ui.red)) { f -> Box(Modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(10.dp)).background(Ui.card).border(1.dp, Ui.line, RoundedCornerShape(10.dp)).padding(14.dp, 12.dp), Alignment.CenterStart) { if (v.isEmpty()) Mute(hint, size = 15); f() } }
@Composable fun Slide(t: String, v: Float, a: Float, b: Float, set: (Float) -> Unit) {
    val cur by rememberUpdatedState(set)
    Row(verticalAlignment = Alignment.CenterVertically) { Mute(t, Modifier.width(84.dp)); BoxWithConstraints(Modifier.weight(1f).height(44.dp)) { val w = constraints.maxWidth.toFloat(); val pad = with(LocalDensity.current) { 11.dp.toPx() }
        fun at(x: Float) = a + (b - a) * ((x - pad) / (w - 2 * pad)).coerceIn(0f, 1f)
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = t; progressBarRangeInfo = ProgressBarRangeInfo(v, a..b); setProgress { cur(it); true } }.pointerInput(a, b, w) { detectTapGestures { cur(at(it.x)) } }.pointerInput(a, b, w) { detectHorizontalDragGestures(onDragStart = { cur(at(it.x)) }) { c, _ -> c.consume(); cur(at(c.position.x)) } }) { val y = size.height / 2; val x = pad + (w - 2 * pad) * ((v - a) / (b - a)).coerceIn(0f, 1f); drawLine(Ui.line, Offset(pad, y), Offset(w - pad, y), 4.dp.toPx(), StrokeCap.Round); drawLine(Ui.red, Offset(pad, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round); drawCircle(Ui.red, pad, Offset(x, y)) } } }
}
private val LocalDensity = androidx.compose.ui.platform.LocalDensity

/** runs the shared art code inside compose */
@Composable fun Art(m: Modifier, d: (Gx, Float) -> Unit) { val g = remember { Gx() }; Canvas(m) { drawIntoCanvas { g.c = it.nativeCanvas; d(g, size.width) } } }
@Composable fun FlagArt(f: FlagSpec, w: Dp, m: Modifier = Modifier) = Art(m.size(w, w * 2 / 3).border(1.dp, Color(0x481e2b4a))) { g, px -> Heraldry.flag(g, f, px) }
@Composable fun FlagOr(c: Country?, w: Dp = 46.dp) { if (c != null) FlagArt(c.flag, w) else Box(Modifier.size(w, w * 2 / 3).background(Ui.soft)) }
@Composable fun CoatArt(a: CoatSpec, w: Dp, m: Modifier = Modifier, mono: Int = 0) = Art(m.size(w, w * 1.1f)) { g, px -> Heraldry.coat(g, a, px, mono) }
@Composable fun PhotoArt(k: Look, w: Dp, hat: String? = null, bg: Int = 0xffd5dfe2.toInt()) = Art(Modifier.size(w, w * 1.25f).clip(RoundedCornerShape(4.dp))) { g, px -> PeopleArt.photo(g, px, k, bg, hat) }
@Composable fun SymArt(k: String, w: Dp, c: Int = Ui.ink.toArgb(), rot: Float = 0f) = Art(Modifier.size(w)) { g, px -> Heraldry.symbol(g, k, px / 2, px / 2, px * .46f, c, rot) }

private val ICONS = mapOf(
    "back" to "M15 5L8 12L15 19", "close" to "M6 6L18 18M18 6L6 18", "map" to "M9 4L3 6.5V19.500L9 17L15 20L21 17.500V4.500L15 7L9 4ZM9 4V17M15 7V20", "pass" to "M7 3H17A2 2 0 0 1 19 5V19A2 2 0 0 1 17 21H7A2 2 0 0 1 5 19V5A2 2 0 0 1 7 3ZM9 17H15M8.800 10A3.200 3.200 0 1 0 15.200 10A3.200 3.200 0 1 0 8.800 10",
    "menu" to "M4 7H20M4 12H20M4 17H20", "dice" to "M8 4H16A4 4 0 0 1 20 8V16A4 4 0 0 1 16 20H8A4 4 0 0 1 4 16V8A4 4 0 0 1 8 4ZM8.500 8.500H8.510M15.500 15.500H15.510M12 12H12.010M15.500 8.500H15.510M8.500 15.500H8.510", "undo" to "M9 7L4 12L9 17M4 12H14A5 5 0 0 1 14 22",
    "play" to "M8 5L19 12L8 19Z", "pause" to "M8 5V19M16 5V19", "fast" to "M4 6L12 12L4 18ZM12 6L20 12L12 18Z", "layers" to "M12 4L21 9L12 14L3 9ZM3 14L12 19L21 14",
)
@Composable fun Ico(k: String, label: String, m: Modifier = Modifier, bg: Color = Color.Transparent, on: Boolean = true, fn: () -> Unit) = Box(m.tapped(on, fn).semantics { contentDescription = label }.size(50.dp).clip(RoundedCornerShape(12.dp)).background(bg), Alignment.Center) { val p = remember(k) { androidx.compose.ui.graphics.vector.PathParser().parsePathString(ICONS[k]!!).toPath() }; val c = Ui.ink; Canvas(Modifier.size(24.dp)) { scale(size.width / 24, Offset.Zero) { drawPath(p, c, style = androidx.compose.ui.graphics.drawscope.Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } } }

@OptIn(ExperimentalLayoutApi::class)
@Composable fun <T> Grid(items: List<T>, min: Dp = 72.dp, cell: @Composable (T, Modifier) -> Unit) = BoxWithConstraints { val n = ((maxWidth + 8.dp) / (min + 8.dp)).toInt().coerceAtLeast(1); Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (r in items.chunked(n)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (i in r) cell(i, Modifier.weight(1f)); repeat(n - r.size) { Spacer(Modifier.weight(1f)) } } } }
@Composable fun Cell(on: Boolean, label: String, m: Modifier = Modifier, fn: () -> Unit, body: @Composable () -> Unit) = Box(m.tapped(fn = fn).semantics { contentDescription = label; selected = on }.heightIn(min = 58.dp).clip(RoundedCornerShape(10.dp)).background(Ui.card).border(2.dp, if (on) Ui.red else Color.Transparent, RoundedCornerShape(10.dp)).padding(7.dp), Alignment.Center) { body() }
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Flow(body: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { body() }
@Composable fun Swatch(c: Int, on: Boolean, fn: () -> Unit) = Box(Modifier.tapped(fn = fn).semantics { contentDescription = "colour"; selected = on }.size(44.dp).border(if (on) 3.dp else 1.dp, if (on) Ui.ink else Ui.line, RoundedCornerShape(10.dp)).padding(if (on) 5.dp else 1.dp).clip(RoundedCornerShape(if (on) 6.dp else 9.dp)).background(Color(c)))
/** the palette plus a mixer for any colour */
@Composable fun Colors(v: Int, pal: List<Int> = Design.DYES, set: (Int) -> Unit) { var mix by remember { mutableStateOf(false) }; var hsv by remember { mutableStateOf(floatArrayOf(210f, .6f, .7f)) }; Flow { for (c in pal) Swatch(c, c == v) { mix = false; set(c) }; Box(Modifier.tapped { mix = !mix }.semantics { contentDescription = "mix your own" }.size(44.dp).border(if (v !in pal) 3.dp else 1.dp, if (v !in pal) Ui.ink else Ui.line, RoundedCornerShape(10.dp)).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Brush.sweepGradient(listOf(0xffc8372d, 0xffe9b949, 0xff3f7d4e, 0xff3c7fb8, 0xff6b4a8a, 0xffc8372d).map { Color(it) }))) }
    if (mix) { fun up(i: Int, x: Float) { hsv = hsv.copyOf().also { it[i] = x }; set(android.graphics.Color.HSVToColor(hsv)) }; Slide("colour", hsv[0], 0f, 360f) { up(0, it) }; Slide("strength", hsv[1], 0f, 1f) { up(1, it) }; Slide("brightness", hsv[2], 0f, 1f) { up(2, it) } } }

/** full page: title bar, content, buttons at the bottom */
@Composable fun Page(title: String, back: (() -> Unit)?, tools: @Composable RowScope.() -> Unit = {}, top: @Composable ColumnScope.() -> Unit = {}, foot: (@Composable RowScope.() -> Unit)? = null, scroll: Boolean = true, body: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().background(Ui.paper).pointerInput(Unit) { detectTapGestures {} }.safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) { Column(Modifier.widthIn(max = 620.dp)) {
    Row(Modifier.fillMaxWidth().padding(8.dp, 6.dp).heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) { if (back != null) Ico("back", "back", fn = back) else Spacer(Modifier.width(12.dp)); Head(title, Modifier.weight(1f).padding(start = 6.dp), 25); tools() }; top()
    Column(Modifier.weight(1f).fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(20.dp, 12.dp, 20.dp, 24.dp), Arrangement.spacedBy(18.dp), content = body)
    if (foot != null) { Box(Modifier.fillMaxWidth().height(1.dp).background(Ui.line)); Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp), Arrangement.spacedBy(10.dp), content = foot) } } }
