package app.deanara.ui

import android.content.Context
import android.os.*
import androidx.compose.runtime.*
import app.deanara.core.*
import app.deanara.draw.*
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.*

class Layer(val title: String?, val full: Boolean, val must: Boolean, val onClose: (() -> Unit)?, val body: @Composable (Int) -> Unit)
class Toast(val text: String, val bad: Boolean)

/** saves on disk, one file per world */
class Saves(ctx: Context) {
    private val dir = File(ctx.filesDir, "worlds").apply { mkdirs() }; private val json = Json { ignoreUnknownKeys = true }
    fun list(): List<World> = dir.listFiles().orEmpty().filter { it.extension == "json" }.sortedByDescending { it.lastModified() }.mapNotNull { f -> runCatching { json.decodeFromString<World>(f.readText()) }.getOrNull()?.takeIf { it.me != null } }
    /** write next to it first, so a dead battery can't eat a world */
    fun put(w: World) { val t = File(dir, "${w.id}.tmp"); t.writeText(json.encodeToString(World.serializer(), w)); t.renameTo(File(dir, "${w.id}.json")) }
    fun remove(id: String) { File(dir, "$id.json").delete() }
}

/** everything that happens between the simulation and the screen */
class Game(private val ctx: Context) : TownHost {
    var rev by mutableIntStateOf(0); private set
    val layers = mutableStateListOf<Layer>(); val toasts = mutableStateListOf<Toast>(); var sim by mutableStateOf<Sim?>(null); var act by mutableStateOf<Action?>(null)
    var view: SceneView? = null; val saves = Saves(ctx); val sfx = Sfx(); private val prefs = ctx.getSharedPreferences("deanara", 0)
    var vibe = prefs.getBoolean("vibe", true); private val rnd = Rng(System.nanoTime().toInt())
    val s get() = sim!!; val me get() = s.me!!; val here get() = me.prov; val land get() = s.ownerOf(here); val mine get() = s.c(me.cit); val boss get() = me.role == Role.president
    init { sfx.on = prefs.getBoolean("sound", true); Ui.night = prefs.getBoolean("night", ctx.resources.configuration.uiMode and 48 == 32); Ui.click = { play("tap") } }
    fun setting(k: String, v: Boolean) { prefs.edit().putBoolean(k, v).apply(); when (k) { "sound" -> sfx.on = v; "vibe" -> vibe = v; "night" -> Ui.night = v }; touch() }
    fun touch() { rev++ }
    fun play(k: String) = sfx.play(k)
    fun buzz(ms: Long = 18) { if (vibe) runCatching { @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } }

    // screens on top of the town
    fun sheet(title: String, must: Boolean = false, onClose: (() -> Unit)? = null, body: @Composable (Int) -> Unit) { layers += Layer(title, false, must, onClose, body); pause() }
    fun full(must: Boolean = false, onClose: (() -> Unit)? = null, body: @Composable (Int) -> Unit) { layers += Layer(null, true, must, onClose, body); pause() }
    fun close() { val l = layers.removeLastOrNull() ?: return; pause(); touch(); l.onClose?.invoke() }
    fun closeAll() { layers.clear(); pause(); touch() }
    fun back(): Boolean { val l = layers.lastOrNull() ?: return if (sim != null) { menu(this); true } else false; if (!l.must) close(); return true }
    private var awake = true
    fun pause(on: Boolean = awake) { awake = on; view?.running = on && layers.isEmpty() && sim != null }
    fun toast(t: String, bad: Boolean = false) { toasts.removeAll { it.text == t }; while (toasts.size > 2) toasts.removeAt(0); toasts += Toast(t, bad); if (bad) play("bad") }
    /** shows an error if there is one. true = it worked */
    fun ok(err: String?): Boolean { if (err != null) toast(err, true); touch(); return err == null }
    fun ask(title: String, text: String, yes: String, fn: () -> Unit) = sheet(title) { Txt(text); Wide(yes, Look2.red) { close(); fn() }; Wide("never mind") { close() } }
    fun tell(title: String, text: String, then: (() -> Unit)? = null) = sheet(title, onClose = then) { Txt(text); Wide("okay", Look2.main) { close() } }
    fun pay(n: Int): Boolean { if (me.gold < n) { toast("you need $n gold, you have ${me.gold}", true); return false }; me.gold -= n; if (n > 0) play("coin"); touch(); return true }
    fun earn(n: Int, why: String) { me.gold += n; play("coin"); toast("+$n gold, $why"); touch() }

    // worlds
    fun start(w: World) { layers.clear(); sim = Sim(w); view?.load(s, me.prov); save(); pause(); touch() }
    fun quit() { save(); layers.clear(); act = null; view?.running = false; view = null; sim = null; touch() }
    fun save() { sim?.w?.let { w -> runCatching { saves.put(w) }.onFailure { toast("could not save. is the storage full?", true) } } }

    // time
    fun nextDay() {
        val r0 = me.role; s.tick(); val p = me
        if (p.role == Role.resident) p.gold += 4 else if (p.role == Role.soldier) p.gold += 3 + p.rank
        while (s.ev.isNotEmpty()) news(s.ev.removeFirst())
        if (p.quest != null && s.w.provs[p.quest!!.prov].o == 0) { p.quest = null; toast("nobody lives there anymore, the letter goes back") }
        if (r0 != p.role) view?.reload() else view?.recheck(); save(); touch()
    }
    fun news(e: Ev) { fun n(i: Int) = s.c(i)?.name ?: "a lost country"
         when (e) {
        is Ev.Fallen -> { play("lose"); view?.reload(); tell("${e.name} has fallen", "${n(e.by)} took the last of it. you are a citizen of ${n(e.by)} now, and your old passport is a souvenir.") }
        is Ev.WarStart -> { play("bell"); val foe = if (e.a == me.cit) e.b else e.a; toast("war with ${n(foe)}", true) }
        is Ev.Peace -> toast("peace with ${n(if (e.a == me.cit) e.b else e.a)}")
        is Ev.Raid -> toast("${e.by} attacked ${s.geo.lands[e.prov].name}. " + if (e.lost) "we lost it" else "we held it", e.lost)
        is Ev.Revolt -> toast("${n(e.c)} broke away from us", true)
        is Ev.Vote -> { play(if (e.win) "win" else "lose"); if (e.win) view?.reload(); tell(if (e.win) "you won the vote" else "you lost the vote", if (e.win) "${e.share}% voted for you. you are the president of ${n(e.c)}. the palace is waiting." else "only ${e.share}% voted for you. there is another vote in 30 days.") }
        is Ev.Reelect -> { play(if (e.win) "win" else "lose"); tell(if (e.win) "elected again" else "voted out", if (e.win) "people still trust you. next vote in 30 days." else "people wanted somebody else. you are a resident again, but you can always run once more.") }
    } }
    fun sleep() { closeAll(); me.t = .25f; me.sent = 0; nextDay(); toast("good morning. it's ${s.date()}") }

    // walking around
    override fun step() = play("step")
    override fun newDay() = nextDay()
    override fun action(a: Action?) { act = a }
    override fun inspect(o: Any) { val p = when (o) { is Player -> Subjects.me(s); is Npc -> o.p?.let { Subjects.person(s, it) } ?: Subjects.pet(s, o.pet!!, false); is Pet -> Subjects.pet(s, o, true); is Bld -> Subjects.bld(s, o); is Obj -> Subjects.obj(s, o); else -> return }; passport(p) }
    fun passport(p: Subject) { play("page"); sheet(p.title) { PassBook(p) } }
    override fun leave(to: Int) { val from = here; if (to == from) return; view?.load(s, to, from); s.geo.lands[to].let { l -> toast(l.name + (s.ownerOf(to)?.let { ", ${it.name}" } ?: ", nobody's land")) }; touch() }
    fun arrive(to: Int, boat: Boolean = false, from: Int? = null) { val old = land?.id; closeAll(); view?.load(s, to, from, boat); if (land != null && land!!.id != old && land!!.id != me.cit) toast("welcome to ${land!!.name}"); save() }
    override fun petIt(p: Pet) { buzz(10); toast(when (p.kind) { "cat" -> "${p.name} purrs"; "dog" -> "${p.name} is so happy"; else -> "${p.name} looks at you with one eye" }) }
    override fun harvest(c: Crop) { if (me.pickDay != s.w.day) { me.pickDay = s.w.day; me.picked.clear() }; me.picked += here * 100 + c.id; me.gold++; play("coin"); touch() }
    override fun deliver() { val q = me.quest ?: return; me.quest = null; earn(q.gold, "${q.to} got the letter") }
    override fun enter(b: Bld) = building(this, b)
    override fun cross(e: Exit) = crossing(this, e.to, false)
    override fun talk(n: Npc) = chat(this, n.p!!)
    override fun work() = desk(this)
    override fun boats() = pier(this)
    override fun campfire() = fireplace(this)

    /** hands the country to somebody else */
    fun resign() { mine?.let { it.leader = Names.person(rnd); it.look = Design.look(rnd) }; me.role = Role.resident; view?.reload(); touch() }
    fun become(r: Role, job: String = "") { fun go() { if (boss) resign(); me.camp = null; me.role = r; me.job = job; play("stamp"); buzz(); toast("you are a ${me.jobName} now"); view?.reload(); save(); touch() }; if (boss) ask("stop being president?", "somebody else will lead ${mine?.name}.", "yes, step down") { go() } else go() }
    val bag get() = me.cargo.values.sum(); val room get() = if (me.role == Role.trader) 40 else 10

    fun fight(a: Int, b: Int, then: (Boolean, Int) -> Unit) { val foe = s.ownerOf(b)!!; val us = mine!!; battle(this, "battle of ${s.geo.lands[b].name}", BattleInfo(us.flag, us.tint, foe.flag, foe.tint, s.geo.lands[b].biome, s.odds(a, b)), then) }
    /** what the red arrow is about, in words */
    fun goal(): String { val p = me; val c = mine; val q = p.quest; return when {
        q != null -> "bring the letter to ${q.to} in ${s.geo.lands[q.prov].name}"; p.camp != null && c != null -> "vote in ${max(0, c.vote - s.w.day)} days. talk to people"
        boss -> "run the country from the palace"; p.role == Role.soldier -> "go to a barracks"; p.role == Role.border -> if (p.shift == s.w.day) "shift done. free evening" else "start your shift at a border post"
        p.role == Role.trader -> "buy cheap, sell somewhere else"; p.role == Role.nomad -> "sit at a campfire, start a country"; else -> "find work at the post office" } }
}
