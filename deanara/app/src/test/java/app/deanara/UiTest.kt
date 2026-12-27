package app.deanara

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.deanara.core.*
import app.deanara.draw.*
import app.deanara.ui.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

/** opens the real app and walks through its screens. pictures land in app/build/shots */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w393dp-h808dp-440dpi")
class UiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val g get() = rule.activity.g
    @Before fun manual() { rule.mainClock.autoAdvance = false }
    private fun pass(ms: Long = 900) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    /** for things that load off the main thread */
    private fun until(what: String, ok: () -> Boolean) { repeat(150) { pass(100); if (ok()) { pass(300); return }; Thread.sleep(80) }; fail("never happened: $what") }
    private fun seen(t: String) = rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()
    private fun shot(name: String) { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); rule.runOnUiThread { v.draw(Canvas(b)) }; File("build/shots").mkdirs(); File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun tap(t: String) { val n = rule.onAllNodesWithText(t).onLast(); runCatching { n.performScrollTo() }; n.performClick(); settle() }
    private fun icon(t: String) { rule.onAllNodesWithContentDescription(t).onLast().performClick(); settle() }
    private fun run(f: Game.() -> Unit) { rule.runOnUiThread { g.f(); }; settle() }
    private fun settle() { rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; rule.waitForIdle(); pass() }
    /** straight into a world, without the creation screens */
    private fun play(role: Role, war: Boolean = false, seed: String = "7") { until("home") { seen("new world") }; val w = Sim.create("t", "Testia", seed, Size.small, 40, false); val s = Sim(w); val c = s.alive.first().apply { gov = Gov.republic }; val r = Rng(3)
        w.me = Player("Mika Varov", Design.look(r), "03 feb 1902", "AB1234567", "10 may 1950", role, "", c.id, c.cap, gold = 400); if (role == Role.president) c.leader = "Mika Varov"; c.gold = 500.0
        if (war) s.provsOf(c.id).flatMap { s.near(it) }.mapNotNull { s.ownerOf(it)?.id }.firstOrNull { it != c.id }?.let { s.declare(c.id, it) }; for (i in s.provsOf(c.id)) w.provs[i].army = 9; run { start(w) } }

    @Test fun creation() { until("home") { seen("new world") }; until("map") { true }; Thread.sleep(1500); pass(); shot("home"); tap("new world"); until("world") { seen("countries already exist") && !seen("drawing the map") }; shot("new-world"); tap("next"); tap("president"); shot("person"); tap("next"); shot("place"); tap("make my own country"); shot("country")
        tap("edit the flag"); shot("flag-layout"); tap("symbols"); shot("flag-symbols"); tap("colours"); shot("flag-colours"); tap("done"); tap("edit the coat"); shot("coat-shield"); tap("motto and extras"); shot("coat-extras"); tap("done"); tap("next"); shot("spot"); tap("this is the place"); pass(2000); shot("my-passport"); assertEquals(Role.president, g.me.role); assertTrue(g.boss); tap("start"); pass(600); shot("first-day"); assertEquals(0, g.layers.size); assertEquals(1, g.saves.list().size) }
    @Test fun ruling() { play(Role.president, war = true); shot("town"); run { govern(this) }; shot("govern-state"); tap("laws"); shot("govern-laws"); tap("world"); shot("govern-world"); tap("look"); shot("govern-look"); run { closeAll(); map(this) }; shot("map"); val c = g.mine!!; run { val v = find(); v.onTap!!(c.cap) }; shot("province"); val army = g.s.w.provs[c.cap].army; tap("+1k, 5 gold"); shot("province-after"); assertEquals(army + 1, g.s.w.provs[c.cap].army); assertTrue("sheet did not refresh", seen("${army + 1}k")); run { close() }
        val f = g.s.front(c.id).firstOrNull(); if (f != null) { run { find().onTap!!(f.second) }; shot("attack"); tap("send them"); shot("attack-result") } }
    private fun find(): MapView { fun walk(v: android.view.View): MapView? = v as? MapView ?: (v as? android.view.ViewGroup)?.let { p -> (0 until p.childCount).reversed().firstNotNullOfOrNull { walk(p.getChildAt(it)) } }
        return walk(rule.activity.window.decorView)!! }
    @Test fun townPanels() { play(Role.resident); val t = g.view!!.town; for (b in t.blds.distinctBy { it.k }) { run { closeAll(); enter(b) }; shot("panel-${b.k}") }; run { closeAll(); talk(t.npcs.first { it.p != null && !it.p.lead }) }; shot("talk"); tap("see the passport"); pass(2000); shot("npc-passport"); run { closeAll(); inspect(t.objs.first { it.t == "pole" }) }; pass(2000); shot("pole-passport"); run { closeAll(); inspect(t.npcs.first { it.pet != null }) }; pass(2000); shot("pet-passport"); run { closeAll(); inspect(t.blds.first { it.k == Kind.house }) }; pass(2000); shot("house-passport")
        run { closeAll(); pier(this) }; shot("boats"); tap("go fishing"); shot("fishing"); run { closeAll(); fireplace(this) }; shot("campfire"); run { closeAll(); menu(this) }; shot("menu"); run { closeAll() }; val e = t.exits.firstOrNull { it.border }; if (e != null) { run { cross(e) }; shot("crossing") }
        val day = g.s.w.day; run { closeAll(); sleep() }; assertEquals(day + 1, g.s.w.day); run { quit() }; until("back home") { seen("new world") }; shot("home-saved") }
    @Test fun townAtNight() { play(Role.soldier); run { me.t = .97f; setting("night", true) }; shot("night-town"); run { map(this) }; shot("night-map"); run { closeAll(); setting("night", false) } }
    @Test fun borderDesk() { play(Role.border); run { mine!!.border = Policy.visa; me.shifts = 4; desk(this) }; shot("desk-rules"); tap("open the window"); shot("desk"); tap("let in"); pass(400); shot("desk-stamp"); tap("next"); tap("rules"); shot("rule-book"); icon("back"); repeat(130) { pass(1000) }; assertTrue(seen("shift done")); shot("shift-done"); tap("go home"); assertEquals(5, g.me.shifts) }
    @Test fun fighting() { play(Role.soldier, war = true); var result: Boolean? = null; run { battle(this, "training", BattleInfo(mine!!.flag, mine!!.tint, Design.flag(Rng(4)), Design.TINTS[2], Biome.plains, .5)) { w, _ -> result = w } }; shot("battle-start"); tap("go"); val v = battleView(); repeat(1100) { if (it == 160) shot("battle"); rule.runOnUiThread { v.update(.05f) } }; settle(); shot("battle-mid"); repeat(2600) { rule.runOnUiThread { v.update(.05f) } }; settle(); shot("battle-end"); tap("okay"); assertNotNull(result); assertEquals(0, g.layers.size) }
    private fun battleView(): BattleView { fun walk(v: android.view.View): BattleView? = v as? BattleView ?: (v as? android.view.ViewGroup)?.let { p -> (0 until p.childCount).firstNotNullOfOrNull { walk(p.getChildAt(it)) } }
        return walk(rule.activity.window.decorView)!! }

    /** a player who does nothing should lose a fair fight more often than not, and odds have to matter */
    @Test fun oddsMatter() { val f = Design.flag(Rng(1)); fun wins(q: Double) = (1..24).count { var r: Boolean? = null; val v = BattleView(rule.activity, BattleView.Setup(f, 0, f, 0, Biome.plains, q, Design.look(Rng(it)), {}, { _, _, _ -> }, {}, { w, _ -> r = w })); var n = 0; while (r == null && n++ < 4000) v.update(.05f); r!! }
        val a = wins(.25); val b = wins(.5); val c = wins(.75); println("idle wins of 24: weak $a, even $b, strong $c"); assertTrue(a < c) }
    private fun touch(v: android.view.View, action: Int, vararg p: Pair<Float, Float>) { val t = android.os.SystemClock.uptimeMillis(); val e = android.view.MotionEvent.obtain(t, t, action, p.size, Array(p.size) { i -> android.view.MotionEvent.PointerProperties().apply { id = i } }, Array(p.size) { i -> android.view.MotionEvent.PointerCoords().apply { x = p[i].first; y = p[i].second; pressure = 1f; size = 1f } }, 0, 0, 1f, 1f, 0, 0, 0, 0); rule.runOnUiThread { v.dispatchTouchEvent(e) } }
    @Test fun fingers() { play(Role.resident); val v = g.view!!; assertTrue(v.running); val x0 = g.me.x; touch(v, 0, 300f to 1500f); touch(v, 2, 100f to 1500f); rule.runOnUiThread { repeat(20) { v.update(.03f) } }; assertTrue("did not walk left", g.me.x < x0 - 1); touch(v, 1, 100f to 1500f); val x1 = g.me.x; rule.runOnUiThread { repeat(10) { v.update(.03f) } }; assertEquals(x1, g.me.x, .001f)
        run { battle(this, "training", BattleInfo(mine!!.flag, 0, mine!!.flag, 0, Biome.plains, .5)) { _, _ -> } }; assertFalse("town keeps running under a fight", v.running); tap("go"); val b = battleView(); val f = b.width - 200f to b.height - 270f
        fun held(n: String) = BattleView::class.java.getDeclaredField(n).apply { isAccessible = true }.getBoolean(b)
        touch(b, 0, f); assertTrue(held("firing")); touch(b, 5 or (1 shl 8), f, 300f to 1500f); touch(b, 2, f, 300f to 1200f); assertTrue(held("firing")); val j = PlayView::class.java.getDeclaredField("jy").apply { isAccessible = true }.getFloat(b); assertTrue("steering while firing", j < -.9f); touch(b, 6, f, 300f to 1200f); assertFalse(held("firing")) }
    @Test fun artSheet() { val b = Bitmap.createBitmap(1400, 1500, Bitmap.Config.ARGB_8888); val x = Gx(Canvas(b)); x.c.drawColor(Design.CREAM); val r = Rng(11); Fonts.load(rule.activity)
        Design.SYMBOLS.forEachIndexed { i, k -> Heraldry.symbol(x, k, 45f + i % 17 * 80, 45f + i / 17 * 80, 34f, Design.INK) }; Design.LAYOUTS.keys.forEachIndexed { i, l -> x.at(10f + i % 11 * 126, 180f + i / 11 * 86) { Heraldry.flag(x, FlagSpec(l, listOf(Design.RED, Design.CREAM, Design.INK)), 114f) } }
        repeat(8) { i -> x.at(10f + i * 172, 370f) { val f = Design.flag(r); Heraldry.coat(x, Design.coat(r, f), 160f, if (i == 7) Design.RED else 0) } }; Design.STYLES.forEachIndexed { i, h -> x.at(10f + i * 150, 570f) { PeopleArt.photo(x, 130f, Design.look(r).copy(hair = h, hat = Design.HATS.getOrElse(i - 4) { "none" })) }; for (d in 0..3) PeopleArt.sprite(x, 40f + i * 150 + d * 32, 830f + d % 2 * 80, 70f, Design.look(r).copy(hair = h), d, 1f) }
        TownArt(x).run { listOf("tree", "pine", "snowpine", "cactus", "rock", "lamp", "bags", "fire", "tent", "booth").forEachIndexed { i, t -> obj(Obj(t, 0f, 0f, 1f, Design.RED), 70f + i * 135, 1060f, 60f, null) } }; listOf("cat", "dog", "chicken").forEachIndexed { i, k -> PeopleArt.animal(x, 80f + i * 110, 1180f, 100f, Pet(k, Town.FUR[i], "x", "x"), false, 1f) }
        File("build/shots").mkdirs(); File("build/shots/art.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
}
