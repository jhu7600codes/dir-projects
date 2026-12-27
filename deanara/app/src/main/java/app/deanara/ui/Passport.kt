package app.deanara.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.deanara.core.*
import app.deanara.draw.*

class Row3(val k: String, val v: String, val wide: Boolean = false)
/** anything that can hold a passport. people, pets, houses, trees, whole countries */
class Subject(val title: String, val c: Country?, val rows: List<Row3>, val mrz: String, val stamps: List<Stamp>? = null, val nobody: String = "nobody's land", val full: String? = c?.full, val flag: FlagSpec? = c?.flag, val coat: CoatSpec? = c?.coat, val photo: (Gx, Float) -> Unit)

object Subjects {
    private const val BG = 0xffd5dfe2.toInt()
    fun person(s: Sim, p: Person, stamps: List<Stamp>? = null): Subject { val c = s.c(p.cit); val n = c?.name ?: "stateless"; return Subject("passport", c, listOf(Row3("name", p.name, true), Row3("born", p.born), Row3("citizen of", n), Row3("works as", p.job, true), Row3("number", p.no), Row3("valid until", p.exp)), Papers.mrz('P', n, p.name, p.no, p.born), stamps, "stateless") { g, w -> PeopleArt.photo(g, w, p.look, over = p.hat) } }
    fun me(s: Sim) = s.me!!.let { person(s, Person(it.name, it.look, it.cit, it.jobName, it.born, it.no, it.exp), it.stamps) }
    fun country(s: Sim, c: Country) = Subject("passport of a country", c, listOf(Row3("name", c.name, true), Row3("born", s.date(c.born)), Row3("works as", c.gov.label), Row3("leader", c.leader, true), Row3("people", "${s.budget(c.id).pop.toInt()}k"), Row3("towns", "${s.provsOf(c.id).size}")), Papers.mrz('C', c.name, c.name, Papers.number(s.w.seed, "c", c.id), s.date(c.born))) { g, w -> g.at(0f, w * .08f) { Heraldry.coat(g, c.coat, w) } }
    fun land(s: Sim, i: Int): Subject { val l = s.geo.lands[i]; val c = s.ownerOf(i); return Subject("passport of a place", c, listOf(Row3("name", l.name, true), Row3("works as", l.biome.label), Row3("people", "${s.w.provs[i].pop.toInt()}k"), Row3("belongs to", c?.name ?: "nobody", true), Row3("by the sea", if (l.coast) "yes" else "no"), Row3("neighbours", "${l.nbs.size}")), Papers.mrz('L', c?.name ?: "wild", l.name, Papers.number(s.w.seed, "l", i), "01 jan ${s.w.year}")) { g, w -> g.c.drawColor(l.biome.color); Heraldry.symbol(g, l.biome.symbol, w / 2, w * .62f, w * .37f, Design.INK) } }
    private fun rng(s: Sim, vararg k: Any?) = Rng(seedOf(s.w.seed, s.me!!.prov, *k)); private fun date(s: Sim, r: Rng, n: Int) = "%02d %s %d".format(java.util.Locale.US, r.int(1, 28), r.pick(MONTHS), s.w.year - r.int(1, n))
    fun pet(s: Sim, p: Pet, mine: Boolean): Subject { val r = rng(s, p.no); val b = if (mine) s.date(p.since) else date(s, r, 8); val c = s.c(if (mine) s.me!!.cit else s.w.provs[s.me!!.prov].o); return Subject("animal passport", c, listOf(Row3("name", p.name, true), Row3(if (mine) "moved in" else "born", b), Row3("is a", p.kind), Row3("works as", if (p.kind == "chicken") "egg supplier" else r.pick("chief of naps", "mouse inspector", "professional good boy", "head of security", "food critic"), true), Row3("number", p.no), Row3("owner", if (mine) s.me!!.name else "the street")), Papers.mrz('A', c?.name ?: "wild", p.name, p.no, b)) { g, w -> g.c.drawColor(BG); PeopleArt.animal(g, w * .47f, w * .9f, w * 1.1f, p, false, -1f) } }
    fun bld(s: Sim, b: Bld): Subject { val r = rng(s, b.no); val y = date(s, r, 80); val c = s.ownerOf(s.me!!.prov); val n = if (b.n >= 0) "house number ${b.n + 1}" else b.k.label; return Subject("building passport", c, listOf(Row3("name", n, true), Row3("built", y), Row3("size", "${b.w} by ${b.h}"), Row3("works as", b.k.label, true), Row3("number", b.no), Row3("doors", "1")), Papers.mrz('B', c?.name ?: "wild", n, b.no, y)) { g, w -> g.c.drawColor(BG); val u = w * .8f / b.w; TownArt(g).building(b, w * .1f, w * 1.08f - b.h * u, u, c, false, false) } }
    fun obj(s: Sim, o: Obj): Subject { val r = rng(s, o.t, o.x, o.y); val y = date(s, r, 60); val c = s.ownerOf(s.me!!.prov); val no = Papers.number(s.w.seed, s.me!!.prov, o.t, o.x, o.y); val (n, job) = when (o.t) { "tree" -> "tree" to "shade supplier"; "pine" -> "pine" to "shade supplier"; "snowpine" -> "snowy pine" to "holding snow"; "cactus" -> "cactus" to "do not hug"; "rock" -> "rock" to "being a rock"; "lamp" -> "street lamp" to "night shift"; "pole" -> "the main flagpole" to "holding the flag"; "booth" -> "border post" to "waiting room"; "fire" -> "campfire" to "heating"; else -> "tent" to "bedroom" }
        return Subject("object passport", c, listOf(Row3("name", n, true), Row3("since", y), Row3("moves", if (o.t == "fire") "a little" else "never"), Row3("works as", job, true), Row3("number", no), Row3("criminal record", if (r.chance(.1)) "one pigeon" else "none")), Papers.mrz('T', c?.name ?: "wild", n, no, y)) { g, w -> g.c.drawColor(BG); TownArt(g).obj(Obj(o.t, 0f, 0f, 1f, o.c), w / 2, w * 1.08f, w * when (o.t) { "pole" -> .28f; "tent", "booth" -> .42f; else -> .56f }, c) } }
}

private val COVERS = "22386b 7a1f2b 1f4d3a 4b3566 5a3d28 23262f".split(" ").map(::hex); private val P_INK = Color(0xff1e2b4a); private val P_MUTE = Color(0xff5d6273); private val P_PAPER = Color(0xfffbf4e2); private const val FOIL = 0xffe0bd6a.toInt()
private fun <T> pickBy(l: List<T>, vararg k: Any?) = l[(seedOf(*k) and 0x7fffffff) % l.size]
@Composable fun StampMark(s: Stamp, i: Int) { val r = Rng(seedOf(s.c, s.d, i)); val col = if (!s.ok) Color(0xffb3261e) else Color(hex(pickBy(listOf("22386b", "2c6a47", "6b3a78", "9a3b26"), s.c, "ink"))); val shape = if (!s.ok) RoundedCornerShape(6.dp) else pickBy(listOf(RoundedCornerShape(8.dp), CircleShape, CutCornerShape(9.dp)), s.c)
    Column(Modifier.rotate(r.f(-14f, 12f)).alpha(.8f).border(2.5.dp, col, shape).padding(if (shape == CircleShape) 18.dp else 10.dp, if (shape == CircleShape) 14.dp else 5.dp), horizontalAlignment = Alignment.CenterHorizontally) { Txt(s.c, color = col, size = 14, w = FontWeight.Bold, lines = 1); Txt(if (s.ok) "entry" else "entry denied", color = col, size = 12, font = Ui.mono); Txt(s.d, color = col, size = 12, font = Ui.mono) } }

/** the data page. real paper colours by day and by night */
@Composable fun PassPage(s: Subject, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp)) = Box(Modifier.widthIn(max = 370.dp).fillMaxWidth().shadow(3.dp, shape).clip(shape).background(P_PAPER)) {
    s.coat?.let { CoatArt(it, 190.dp, Modifier.align(Alignment.TopEnd).offset(22.dp, 14.dp).alpha(.1f), Design.INK) }
    Column(Modifier.padding(16.dp, 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) { s.flag?.let { FlagArt(it, 48.dp) }; Column { Txt(s.full ?: s.nobody, color = P_INK, size = 20, font = Ui.disp); Txt(s.title, color = P_MUTE, size = 12) } }
        Row(Modifier.padding(top = 11.dp), Arrangement.spacedBy(14.dp)) { Art(Modifier.size(96.dp, 120.dp).clip(RoundedCornerShape(4.dp)), s.photo)
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) { var i = 0; while (i < s.rows.size) { val a = s.rows[i]; val b = s.rows.getOrNull(i + 1); Row { if (a.wide || b == null || b.wide) { Datum(a, Modifier.weight(1f)); i++ } else { Datum(a, Modifier.weight(1f)); Datum(b, Modifier.weight(1f)); i += 2 } } } } }
        BoxWithConstraints(Modifier.padding(top = 12.dp)) { val f = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth / 36 / .605f).toSp() }; BasicTextMono(s.mrz, f) }
    } }
@Composable private fun Datum(r: Row3, m: Modifier) = Column(m.padding(end = 6.dp)) { Txt(r.k, color = P_MUTE, size = 12); Txt(r.v, color = P_INK, size = 14, w = FontWeight.SemiBold) }
@Composable private fun BasicTextMono(s: String, f: TextUnit) = androidx.compose.foundation.text.BasicText(s, style = TextStyle(color = P_INK, fontFamily = Ui.mono, fontSize = f, lineHeight = f * 1.5f), softWrap = false)

@Composable fun PassBook(s: Subject) {
    var open by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { kotlinx.coroutines.delay(650); open = true }; val turn by animateFloatAsState(if (open) 1f else 0f, tween(560, easing = CubicBezierEasing(.5f, 0f, .3f, 1f)), label = "cover")
    Box(Modifier.widthIn(max = 370.dp)) {
        Column { PassPage(s, if (s.stamps == null) RoundedCornerShape(10.dp) else RoundedCornerShape(10.dp, 10.dp)); s.stamps?.let { st -> Column(Modifier.fillMaxWidth().heightIn(min = 150.dp).shadow(3.dp, RoundedCornerShape(0.dp, 0.dp, 10.dp, 10.dp)).clip(RoundedCornerShape(0.dp, 0.dp, 10.dp, 10.dp)).background(P_PAPER).drawBehind { drawLine(Color(0x401e2b4a), androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset(size.width, 0f), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))) }.padding(14.dp), Arrangement.spacedBy(12.dp)) { if (st.isEmpty()) Txt("no stamps yet. cross a border to get one", color = P_MUTE, size = 13); st.takeLast(12).chunked(2).forEachIndexed { k, r -> Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) { r.forEachIndexed { q, x -> StampMark(x, k * 2 + q) } } } } } }
        if (turn < 1f) Column(Modifier.matchParentSize().graphicsLayer { transformOrigin = TransformOrigin(.5f, 0f); rotationX = turn * 92f; cameraDistance = 14 * density }.clip(RoundedCornerShape(10.dp)).background(Color(s.c?.let { pickBy(COVERS, it.name) } ?: hex("55524a"))).padding(16.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { Txt(s.full ?: s.nobody, color = Color(FOIL), size = 26, font = Ui.disp, align = TextAlign.Center); if (s.coat != null) CoatArt(s.coat, 124.dp, mono = FOIL) else SymArt("star8", 88.dp, FOIL); Txt(s.title, color = Color(FOIL), size = 15) }
    }
}
