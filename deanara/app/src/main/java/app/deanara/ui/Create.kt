package app.deanara.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import app.deanara.core.*
import app.deanara.draw.*
import kotlinx.coroutines.*
import kotlin.math.*

@Composable fun Home(g: Game) { var worlds by remember { mutableStateOf<List<World>?>(null) }; g.rev; LaunchedEffect(g.rev) { worlds = withContext(Dispatchers.IO) { g.saves.list() } }; val ws = worlds ?: return
    var back by remember { mutableStateOf<Sim?>(null) }; LaunchedEffect(ws.firstOrNull()?.id) { back = withContext(Dispatchers.Default) { Sim(ws.firstOrNull() ?: World.random()) } }
    Column(Modifier.fillMaxSize().background(Ui.paper)) { Box(Modifier.fillMaxWidth().weight(1f)) { back?.let { s -> AndroidView({ MapView(it).apply { still = true } }, Modifier.fillMaxSize(), update = { it.night = Ui.night; it.sim = s }) }; Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(.45f to androidx.compose.ui.graphics.Color.Transparent, 1f to Ui.paper))) }
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(20.dp, 0.dp, 20.dp, 20.dp), Arrangement.spacedBy(12.dp)) { Head("Deanara", size = 58); Txt("make a world. be anyone in it.", Modifier.padding(bottom = 8.dp), size = 17)
            Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { for (w in ws) { val p = w.me!!; Opt(w.name, "${p.name}, ${p.jobName}" + (w.countries[p.cit]?.let { " in ${it.name}" } ?: "") + ". day ${w.day - 59}", pic = { FlagOr(w.countries[p.cit]) }) { g.sheet(w.name) { Txt("${p.name} is waiting."); Wide("play", Look2.main) { g.start(w) }; Wide("delete this world") { g.ask("delete ${w.name}?", "it's gone forever, with everyone in it.", "delete it") { g.saves.remove(w.id); g.closeAll() } } } } } }
            Wide("new world", if (ws.isEmpty()) Look2.red else Look2.main) { val d = Draft(); g.full { WorldMaker(g, d) } }; Wide("settings") { g.sheet("settings") { toggles(g) } } } } }
private fun World.Companion.random(): World { val r = Rng(System.nanoTime().toInt()); return Sim.create("home", "", r.s.toString(), Size.small, 40, false) }

/** what you have picked so far */
class Draft { val r = Rng(System.nanoTime().toInt()); var name by mutableStateOf(Names.continent(r)); var seed by mutableStateOf(r.int(10000, 999999).toString()); var size by mutableStateOf(Size.medium); var land by mutableFloatStateOf(40f); var empty by mutableStateOf(false); var world by mutableStateOf<World?>(null)
    var person by mutableStateOf(Names.person(r)); var look by mutableStateOf(Design.look(r)); var role by mutableStateOf(Role.resident); var job by mutableStateOf("") }

@Composable private fun WorldMaker(g: Game, d: Draft) { val land = d.land.roundToInt(); LaunchedEffect(d.seed, d.size, land, d.empty) { delay(180); val seed = d.seed.trim().ifEmpty { "0" }; d.world = withContext(Dispatchers.Default) { Sim.create(System.currentTimeMillis().toString(36), d.name, seed, d.size, land, d.empty) } }
    Page("new world", { g.close() }, { Ico("dice", "another one") { d.seed = d.r.int(10000, 999999).toString(); d.name = Names.continent(d.r) } }, { val s = remember(d.world) { d.world?.let { Sim(it) } }; Box(Modifier.fillMaxWidth().height(270.dp).background(Ui.soft), Alignment.Center) { if (s == null) Mute("drawing the map") else AndroidView({ MapView(it).apply { still = true } }, Modifier.fillMaxSize(), update = { it.night = Ui.night; it.sim = s }) } }, { Wide("next", Look2.main, d.world != null) { g.full { PersonMaker(g, d) } } }) {
        Lab("who lives here") { Opt("countries already exist", "flags, borders, old grudges", picked = !d.empty) { d.empty = false }; Opt("empty world", "nobody yet. countries show up as time goes by", picked = d.empty) { d.empty = true } }
        Lab("size") { Seg(Size.entries.map { it to it.name }, d.size) { d.size = it } }; Slide("land", d.land, 28f, 55f) { d.land = it }; Lab("name") { Inp(d.name, "name of the world") { d.name = it } }; Lab("seed. the same seed makes the same world") { Inp(d.seed, "any text or number") { d.seed = it } } } }

@Composable private fun PersonMaker(g: Game, d: Draft) { var other by remember { mutableStateOf(d.job.isNotEmpty()) }; Page("who are you?", { g.close() }, { Ico("dice", "random person") { d.look = Design.look(d.r); d.person = Names.person(d.r) } }, { Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), Alignment.Center) { PhotoArt(d.look, 116.dp) } }, { Wide("next", Look2.main, d.person.isNotBlank() && !(other && d.job.isBlank())) { if (!other) d.job = ""; if (d.role == Role.nomad) begin(g, d, null, null) else g.full { PlacePicker(g, d) } } }) {
    Lab("name") { Inp(d.person, "your name", max = 22) { d.person = it } }
    Lab("you are") { for ((r, t) in listOf(Role.resident to "live your life, find a job, maybe win a vote", Role.president to "run a country, move armies, shake hands", Role.soldier to "fight for land at the front", Role.border to "check passports, catch fakes", Role.trader to "buy cheap, sell far away", Role.nomad to "no country, no boss. found one later if you like")) Opt(r.label, t, picked = d.role == r && !(r == Role.resident && other)) { d.role = r; other = false }; Opt("something else", "anyone at all", picked = other) { d.role = Role.resident; other = true }; if (other) Inp(d.job, "pirate, wizard, plumber") { d.job = it } }
    LookEditor(d.look) { d.look = it } } }

@Composable private fun PlacePicker(g: Game, d: Draft) { val w = d.world!!; if (w.countries.isEmpty()) return CountryMaker(g, if (d.role == Role.president) d.person.trim() else Names.person(d.r), { g.close() }, "nobody owns anything here, so you start the first country", w) { p -> spot(g, d, p) }
    Page(if (d.role == Role.president) "your country" else "where from?", { g.close() }) { Wide("make my own country", Look2.red) { g.full { CountryMaker(g, if (d.role == Role.president) d.person.trim() else remember { Names.person(d.r) }, { g.close() }, null, w) { p -> spot(g, d, p) } } }
        Mute(if (d.role == Role.president) "or take over one that exists" else "or become a citizen of one that exists", size = 15); val s = remember { Sim(w) }; for (c in w.countries.values.toList()) Opt(c.name, "${c.gov.label}, ${s.provsOf(c.id).size} towns", pic = { FlagArt(c.flag, 58.dp) }) { begin(g, d, c.id, null) } } }

/** where on the map your new country starts */
private fun spot(g: Game, d: Draft, p: CountryPlan) { val w = d.world!!; val s = Sim(w); val caps = w.countries.values.map { it.cap }.toSet(); val best = w.provs.indices.filter { w.provs[it].o == 0 }.maxByOrNull { i -> s.geo.lands[i].nbs.count { w.provs[it].o == 0 } * 2 + (if (s.geo.lands[i].coast) 1 else 0) + if (s.geo.lands[i].biome == Biome.plains) 1 else 0 } ?: w.provs.indices.first { it !in caps }
    g.full { var at by remember { mutableIntStateOf(best) }; val pick by rememberUpdatedState<(Int) -> Unit> { i -> if (i in caps) g.toast("that's somebody's capital", true) else if (i >= 0) at = i }
        Page("where is it?", { g.close() }, { }, { Mute("tap the map. ${s.geo.lands[at].name}, ${s.geo.lands[at].biome.label}" + (s.ownerOf(at)?.let { ", taken from ${it.name}" } ?: ""), Modifier.padding(20.dp, 0.dp, 20.dp, 10.dp), 15) }, { Wide("this is the place", Look2.main) { begin(g, d, null, p to at) } }, scroll = false) { AndroidView({ MapView(it).apply { onTap = { i -> pick(i) }; sim = s; center(best, 2f) } }, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), update = { it.night = Ui.night; it.sel = at; it.sim = s }) } } }

@Composable fun CountryMaker(g: Game, leader: String, back: () -> Unit, note: String? = null, w: World? = null, done: (CountryPlan) -> Unit) { val r = remember { Rng(System.nanoTime().toInt()) }; var name by remember { mutableStateOf(Names.country(r)) }; var gov by remember { mutableStateOf(Gov.republic) }; var flag by remember { mutableStateOf(Design.flag(r)) }; var coat by remember { mutableStateOf(Design.coat(r, flag)) }; var tint by remember { mutableIntStateOf(r.pick(Design.TINTS)) }
    Page("your country", back, { Ico("dice", "surprise me") { name = Names.country(r); flag = Design.flag(r); coat = Design.coat(r, flag); tint = r.pick(Design.TINTS) } }, foot = { Wide("next", Look2.main, name.isNotBlank()) { if ((w ?: g.sim?.w)?.countries?.values?.any { it.name.equals(name.trim(), true) } == true) g.toast("that name is taken", true) else done(CountryPlan(name.trim(), gov, flag, coat, leader, tint = tint)) } }) {
        note?.let { Mute(it, size = 15) }; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) { for (i in 0..1) Column(Modifier.weight(1f).tapped { if (i == 0) g.full { FlagMaker(flag, { g.close() }) { flag = it; g.close() } } else g.full { CoatMaker(coat, flag, { g.close() }) { coat = it; g.close() } } }.clip(RoundedCornerShape(12.dp)).background(Ui.card).padding(12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { Box(Modifier.height(116.dp), Alignment.Center) { if (i == 0) FlagArt(flag, 132.dp) else CoatArt(coat, 104.dp) }; Txt(if (i == 0) "edit the flag" else "edit the coat", size = 14, w = FontWeight.SemiBold, align = TextAlign.Center) } }
        Lab("name") { Inp(name, "name of the country", max = 18) { name = it } }; Lab("government") { for (k in Gov.entries) Opt(k.label, k.about, picked = k == gov) { gov = k } }; Lab("colour on the map") { Flow { for (t in Design.TINTS) Swatch(t, t == tint) { tint = t } } } } }

private fun begin(g: Game, d: Draft, cid: Int?, own: Pair<CountryPlan, Int>?) { var w = d.world!!; if (d.name.isNotBlank() && w.name != d.name.trim()) w = World(w.id, d.name.trim(), w.seed, w.size, w.land, w.empty, w.year, w.day, w.r, w.provs, w.countries, w.nextC, w.wars, w.pacts, w.rel, w.truce, w.news, w.inbox); val s = Sim(w); val r = d.r
    val c = own?.let { (p, at) -> s.found(p.copy(look = if (d.role == Role.president) d.look else null), at).also { k -> for (n in s.geo.lands[at].nbs.filter { w.provs[it].o == 0 }.take(3)) w.provs[n].apply { o = k.id; army = 2 }; k.gold = 140.0; s.news("a new country: ${k.full}") } } ?: cid?.let { s.c(it) }
    if (c != null && d.role == Role.president) { c.leader = d.person.trim(); c.look = d.look }
    val yr = w.year + w.day / 360; val at = c?.cap ?: w.provs.indices.filter { w.provs[it].o == 0 }.ifEmpty { w.provs.indices.toList() }.let { r.pick(it) }
    w.me = Player(d.person.trim(), d.look, "%02d %s %d".format(java.util.Locale.US, r.int(1, 28), r.pick(MONTHS), yr - r.int(18, 40)), Papers.number(w.seed, d.person, r.s), "${r.int(10, 28)} ${r.pick(MONTHS)} ${yr + 9}", d.role, d.job.trim(), c?.id ?: 0, at)
    g.start(w); g.play("stamp"); g.full(onClose = { g.toast("drag anywhere to walk. tap anything to see its passport") }) { Page("your passport", null, foot = { Wide("start", Look2.main) { g.close() } }) { Box(Modifier.fillMaxWidth(), Alignment.TopCenter) { PassBook(Subjects.me(g.s)) } } } }
