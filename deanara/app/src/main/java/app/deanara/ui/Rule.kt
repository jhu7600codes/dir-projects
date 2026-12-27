package app.deanara.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import app.deanara.core.*
import app.deanara.draw.*
import kotlinx.coroutines.delay
import kotlin.math.*

private fun sgn(v: Double) = (if (v >= 0) "+" else "−") + "%.1f".format(java.util.Locale.US, abs(v))
private fun mood(v: Int) = when { v >= 50 -> "loves us"; v >= 20 -> "friendly"; v > -20 -> "neutral"; v > -50 -> "cold"; else -> "hates us" }

/** the president's desk */
fun govern(g: Game) = g.full { val c = g.mine; if (c == null || !g.boss) { LaunchedEffect(Unit) { g.close() }; return@full }; var tab by remember { mutableIntStateOf(0) }
    Page(c.name, { g.close() }, { Ico("map", "map") { map(g) } }, { Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { Seg(listOf(0 to "state", 1 to "laws", 2 to "world", 3 to "look"), tab) { tab = it } } }) { when (tab) {
        0 -> { val b = g.s.budget(c.id); Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { CoatArt(c.coat, 92.dp); Column { Head("${c.gold.toInt()} gold", size = 30); Mute("in the treasury, ${sgn(b.net)} every day", size = 15) } }
            for (l in g.s.w.inbox.toList()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ui.card).padding(14.dp), Arrangement.spacedBy(10.dp)) { val o = g.s.c(l.from); Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { FlagOr(o); Txt("${o?.name} " + when (l.t) { Ask.peace -> "wants peace"; Ask.ally -> "wants to be allies"; Ask.help -> "asks for help against ${g.s.c(l.vs)?.name}" }, Modifier.weight(1f), w = FontWeight.SemiBold) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("no", Modifier.weight(1f), small = true) { g.s.w.inbox.remove(l); g.s.addRel(c.id, l.from, if (l.t == Ask.help) -25 else -6); if (l.t == Ask.help) g.toast("they will remember that", true); g.touch() }; Btn("yes", Modifier.weight(1f), Look2.main, small = true) { g.s.w.inbox.remove(l); g.play("stamp"); when (l.t) { Ask.peace -> g.s.peace(c.id, l.from); Ask.ally -> g.s.pact(c.id, l.from, true); Ask.help -> g.ok(g.s.declare(c.id, l.vs)) }; flush(g) } } }
            Column { Line("happy people", "${c.appr.toInt()}%"); Line("people", "${b.pop.toInt()}k"); Line("soldiers", "${b.army}k"); Line("towns", "${g.s.provsOf(c.id).size}"); if (c.gov == Gov.republic) Line("next vote", "in ${max(0, c.vote - g.s.w.day)} days") }
            Lab("money per day") { Line("taxes", sgn(b.taxes)); Line("farms and factories", sgn(b.industry)); Line("army", sgn(-b.upkeep)); Line("offices and roads", sgn(-b.admin)) }; Wide("open the map", Look2.main) { map(g) } }
        1 -> { Lab("taxes") { Seg(listOf(0 to "none", 1 to "low", 2 to "normal", 3 to "high"), c.tax) { c.tax = it; g.touch() }; Mute("high taxes bring gold and angry people") }; Lab("border") { Seg(Policy.entries.map { it to it.label }, c.border) { c.border = it; g.touch() }; Mute(when (c.border) { Policy.open -> "anyone with a passport can come in"; Policy.visa -> "guests need a visa"; Policy.closed -> "nobody from outside comes in" }) }
            Lab("government") { for (k in Gov.entries) Opt(k.label, k.about, picked = c.gov == k) { if (k != c.gov) g.ask("become a ${k.label}?", "people don't like big changes. happiness drops by 15.", "change it") { c.gov = k; c.appr = max(0.0, c.appr - 15); c.vote = g.s.w.day + 30; g.s.news("${c.name} is a ${k.label} now"); g.play("stamp"); g.touch() } } }; Wide("step down") { g.ask("stop being president?", "somebody else will lead ${c.name}.", "yes, step down") { g.closeAll(); g.resign(); g.save() } } }
        2 -> { if (g.s.alive.size < 2) Mute("nobody else out there yet", size = 15); for (o in g.s.alive.filter { it.id != c.id }.sortedByDescending { g.s.atWar(c.id, it.id) }) Opt(o.name, if (g.s.atWar(c.id, o.id)) "at war with us" else if (g.s.allied(c.id, o.id)) "our ally" else mood(g.s.rel(c.id, o.id)), pic = { FlagOr(o) }) { diplomacy(g, o) } }
        else -> { Opt("flag", pic = { FlagArt(c.flag, 60.dp) }) { g.full { FlagMaker(c.flag, { g.close() }) { c.flag = it; g.close(); g.view?.reload(); g.save() } } }; Opt("coat of arms", pic = { CoatArt(c.coat, 60.dp) }) { g.full { CoatMaker(c.coat, c.flag, { g.close() }) { c.coat = it; g.close(); g.view?.reload(); g.save() } } }
            var n by remember { mutableStateOf(c.name) }; Lab("name") { Inp(n, "name of the country", max = 18) { n = it }; if (n.trim() != c.name && n.isNotBlank()) Wide("rename", Look2.main) { if (g.s.alive.any { it.id != c.id && it.name.equals(n.trim(), true) }) g.toast("that name is taken", true) else { g.s.news("${c.name} is called ${n.trim()} now"); c.name = n.trim(); g.play("stamp"); g.save(); g.touch() } } }; Lab("colour on the map") { Flow { for (t in Design.TINTS) Swatch(t, t == c.tint) { c.tint = t; g.touch() } } }; Wide("passport of ${c.name}") { g.passport(Subjects.country(g.s, c)) } }
    } } }
/** actions can start wars and end countries, so tell the player right away */
private fun flush(g: Game) { while (g.s.ev.isNotEmpty()) g.news(g.s.ev.removeFirst()); g.view?.recheck(); g.touch() }

fun diplomacy(g: Game, o: Country) = g.sheet(o.name) { val c = g.mine ?: return@sheet; val s = g.s; if (s.c(o.id) == null) { Mute("this country is gone"); return@sheet }; val war = s.atWar(c.id, o.id); val ally = s.allied(c.id, o.id); val b = s.budget(o.id); Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { FlagArt(o.flag, 84.dp); Column { Txt(o.full, w = FontWeight.SemiBold); Mute("led by ${o.leader}") } }
    Column { Line("soldiers", "${b.army}k"); Line("towns", "${s.provsOf(o.id).size}"); Line("feelings", mood(s.rel(c.id, o.id))); s.enemies(o.id).mapNotNull { s.c(it)?.name }.let { if (it.isNotEmpty()) Line("at war with", it.joinToString()) } }
    if (war) Wide("ask for peace", Look2.main) { if (s.wantsPeace(o.id, c.id)) { s.peace(c.id, o.id); g.play("stamp"); flush(g) } else g.toast("${o.leader} says no. try again later", true) }
    else { Opt("send a gift", "40 gold from the treasury", c.gold >= 40) { c.gold -= 40; o.gold += 40; s.addRel(c.id, o.id, 15); g.play("coin"); g.touch() }
        if (ally) Wide("end the alliance") { g.ask("end the alliance?", "they won't be happy.", "end it") { s.pact(c.id, o.id, false); g.touch() } } else { Wide("become allies") { if (s.wantsPact(o.id, c.id)) { s.pact(c.id, o.id, true); g.play("stamp"); g.touch() } else g.toast("they don't trust us enough yet", true) }; Wide("declare war", Look2.red) { g.ask("declare war on ${o.name}?", "their allies may join in, and people at home get nervous.", "declare war") { if (g.ok(s.declare(c.id, o.id))) flush(g) } } } }
    Wide("their passport") { g.passport(Subjects.country(s, o)) } }

fun map(g: Game) { var sel: Int? by mutableStateOf(null); g.full { MapScreen(g, sel) { i -> if (i < 0) sel = null else { sel = i; g.sheet(g.s.geo.lands[i].name, onClose = { sel = null }) { ProvinceSheet(g, i) } } } } }
@Composable private fun MapScreen(g: Game, sel: Int?, tap: (Int) -> Unit) {
    var terrain by remember { mutableStateOf(false) }; var speed by remember { mutableIntStateOf(0) }; val top = g.layers.size; val on by rememberUpdatedState(tap); val d = LocalDensity.current; val me = remember { g.layers.lastOrNull() }
    LaunchedEffect(speed, g.layers.size) { while (speed > 0 && g.layers.lastOrNull() === me) { delay(if (speed == 1) 4000 else 1500); if (g.layers.lastOrNull() === me) { g.me.sent = 0; g.nextDay() } } }
    Box(Modifier.fillMaxSize().background(Ui.paper)) {
        AndroidView({ MapView(it).apply { onTap = { i -> on(i) }; sim = g.s; padTop = with(d) { 110.dp.toPx() }; padBottom = with(d) { 90.dp.toPx() }; center(g.here) } }, Modifier.fillMaxSize(), update = { it.sim = g.s; it.night = Ui.night; it.sel = sel; it.terrain = terrain; it.me = g.here; it.invalidate() })
        Row(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(10.dp).clip(RoundedCornerShape(14.dp)).background(Ui.card).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Ico("back", "back") { g.close() }; Column(Modifier.weight(1f)) { Head(g.s.w.name, size = 19); Mute(g.s.date() + if (g.boss) ", ${g.mine!!.gold.toInt()} gold" else "") }; Ico("layers", "terrain") { terrain = !terrain }; if (g.boss) Ico("menu", "government") { if (g.layers.size > 1) g.close() else govern(g) } }
        if (g.boss) Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(14.dp).clip(RoundedCornerShape(14.dp)).background(Ui.card).padding(4.dp)) { for ((i, k) in listOf("pause", "play", "fast").withIndex()) Ico(k, k, bg = if (speed == i) Ui.soft else Color.Transparent) { speed = i } }
    }
}
@Composable private fun ProvinceSheet(g: Game, i: Int) {
    val s = g.s; val p = s.w.provs[i]; val l = s.geo.lands[i]; val o = s.ownerOf(i); val c = g.mine.takeIf { g.boss }; val own = c != null && p.o == c.id
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { FlagOr(o, 60.dp); Column { Txt(o?.full ?: "nobody's land", w = FontWeight.SemiBold); Mute(l.biome.label + (if (l.coast) ", by the sea" else "") + if (o?.cap == i) ", capital" else "") } }
    Column { Line("people", "${p.pop.toInt()}k"); if (p.o != 0) Line("soldiers", "${p.army}k"); val b = listOf("farm" to p.farm, "factory" to p.fact, "fort" to p.fort).filter { it.second > 0 }; if (b.isNotEmpty()) Line("built", b.joinToString { "${it.first} ${it.second}" }) }
    if (c != null) Mute("treasury ${c.gold.toInt()} gold", size = 15)
    if (own) { Lab("recruit soldiers") { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf(1, 3, 5)) Btn("+${n}k, ${n * 5} gold", Modifier.weight(1f), small = true, on = c!!.gold >= n * 5) { if (g.ok(s.recruit(c.id, i, n))) g.play("stamp") } } }
        Lab("build") { for (b in Build.entries) { val lv = s.level(p, b); Opt("${b.label} ${if (lv < 3) lv + 1 else 3}", if (lv >= 3) "max level" else "${s.buildCost(p, b)} gold. " + when (b) { Build.farm -> "people grow faster"; Build.factory -> "more gold every day"; Build.fort -> "harder to attack" }, lv < 3 && c!!.gold >= s.buildCost(p, b)) { if (g.ok(s.build(c!!.id, i, b))) g.play("stamp") } } }
        val from = s.near(i).filter { s.w.provs[it].o == c!!.id }; if (from.isNotEmpty()) Lab("bring soldiers from next door") { for (a in from) { val n = s.idle(a); Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ui.card).padding(14.dp, 7.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Txt(s.geo.lands[a].name, w = FontWeight.SemiBold); Mute(if (n == s.w.provs[a].army) "${n}k soldiers" else "${s.w.provs[a].army}k soldiers, $n can move") }; Btn("1", small = true, on = n > 0) { g.ok(s.move(c!!.id, a, i, 1)) }; Btn("all", small = true, on = n > 0) { g.ok(s.move(c!!.id, a, i, n)) } } } } }
    if (c != null && p.o == 0) Wide("claim this land, ${s.claimCost(c.id)} gold", Look2.main) { if (g.ok(s.claim(c.id, i))) { g.play("stamp"); g.buzz(); s.news("${c.name} claims ${l.name}"); g.view?.recheck(); g.touch() } }
    if (c != null && o != null && !own) { if (s.atWar(c.id, o.id)) { val ways = s.near(i).filter { s.w.provs[it].o == c.id }; if (ways.isEmpty()) Mute("we have no land next to it", size = 15); for (a in ways) { val no = s.canAttack(c.id, a, i); val od = s.odds(a, i); Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Ui.card).padding(14.dp), Arrangement.spacedBy(9.dp)) { Txt("attack from ${s.geo.lands[a].name}", w = FontWeight.SemiBold); Mute(no ?: "${s.w.provs[a].army}k soldiers, ${(od * 100).roundToInt()}% chance"); fun done(f: Fight?) { if (f == null) return; g.play(if (f.win) "win" else "lose"); g.buzz(50); while (g.layers.isNotEmpty() && g.layers.last().title == l.name) g.close(); flush(g); g.save(); g.tell(if (f.win) "${l.name} is ours" else "the attack failed", "we lost ${f.lossA}k, they lost ${f.lossD}k.") }
            if (no == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Btn("send them", Modifier.weight(1f), small = true) { done(s.attack(c.id, a, i)) }; Btn("lead them yourself", Modifier.weight(1.3f), Look2.red, small = true) { g.fight(a, i) { win, _ -> done(s.attack(c.id, a, i, win)) } } } } } }; Wide("talk to ${o.name}") { diplomacy(g, o) } }
    val here = g.here; if (i == here) Mute("you are here", size = 15) else if (p.o != 0 && p.o == s.w.provs[here].o) { val fee = if (g.boss) 0 else 5; Wide(if (fee == 0) "take the presidential train" else "take the train, $fee gold") { if (g.pay(fee)) { g.me.t = min(.98f, g.me.t + .08f); g.arrive(i) } } }
    Wide("passport of ${l.name}") { g.passport(Subjects.land(s, i)) }
}
