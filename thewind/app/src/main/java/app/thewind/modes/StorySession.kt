package app.thewind.modes

import androidx.compose.ui.graphics.Color
import app.thewind.audio.Haptics
import app.thewind.audio.Music
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.data.Save
import app.thewind.game.Art
import app.thewind.game.BossHud
import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.Pole
import app.thewind.game.StoryArt
import app.thewind.game.View
import app.thewind.game.WorldCfg
import app.thewind.sky.Weather
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private const val CHARS_PER_S = 45f

/**
 * story mode: god made theBAG to learn how people live in cities; the devil wants it gone.
 * six chapters, cutscenes between them and four boss fights, geometry dash style (see [BossFight]).
 * crashing just sends you back to the last checkpoint.
 */
class StorySession(weather: Weather, startChapter: Int = 0) : NormalSession(
    "story", weather, seed = 2200L, cfg = WorldCfg(length = LENGTH - 600f), ghostKey = null,
) {
    // ------------------------------------------------------------------ the script

    class Line(val who: String?, val text: String)

    private fun n(t: String) = Line(null, t)
    private fun b(t: String) = Line("bag", t)
    private fun god(t: String) = Line("god", t)
    private fun devil(t: String) = Line("the devil", t)

    private val speakerColor = mapOf(
        "bag" to Color(0xFF9FD3FF), "god" to Color(0xFFFFE9A8), "the devil" to Color(0xFFFF3B4E),
        "chronophage" to Color(0xFFFFB13B), "the null" to Color(0xFF7DF9FF), "stalemate" to Color(0xFFE8E8F0),
        "society" to Color(0xFF5DA9FF), "old trash bag" to Color(0xFFB39DDB),
    )

    companion object {
        const val LENGTH = 40000f
        const val BOSS1_X = 9000f
        const val BOSS2_X = 18500f
        const val MENTOR_X = 24000f
        const val BOSS3_X = 28500f
        const val BOSS4_X = 37000f
        val BOSSES = floatArrayOf(BOSS1_X, BOSS2_X, BOSS3_X, BOSS4_X)
        const val STORM_FROM = 12500f
        const val STORM_TO = 19200f

        val chapters = listOf(
            0f to "chapter 1: a bag with a mind",
            6000f to "chapter 2: hotel row",
            12500f to "chapter 3: the storm",
            19500f to "chapter 4: above the rooftops",
            25500f to "chapter 5: the board",
            31000f to "chapter 6: the last street",
        )

        /** little things the bag notices about people, when it first passes x */
        private val script = listOf(
            900f to "ok, god of wind. you push, i watch. god wants to know how people live down here.",
            1700f to "see that light pole? let me grab it. poles are stable. i like stable.",
            2700f to "everyone's walking so fast. nobody's looking at anybody.",
            3700f to "do NOT let me touch the street. the street is where bags give up.",
            4700f to "a checkpoint flag! if i crash we come back here. not that i'll crash.",
            6600f to "hotel row. people sleep here so they don't have to be anywhere. weird.",
            7600f to "the planes up top eat bags like me. stay low-ish. low-ish!",
            8500f to "something's ticking. a lot of somethings.",
            13300f to "the rain makes everyone look down at their shoes.",
            15000f to "a wet bag is a heavy bag. help me out here, wind.",
            17000f to "thunder! i'm not scared. you're scared.",
            17900f to "it's getting quiet. too quiet. like something's missing from the air.",
            20500f to "from up here the city looks like a circuit board.",
            22500f to "every window has a screen glowing in it. every single one.",
            26000f to "i'm writing all of this down for god. in my head. do i have a head?",
            27500f to "the streets down there are laid out like a board game...",
            32000f to "people look so tired here. like they're losing a game nobody told them the rules to.",
            34000f to "the billboards are watching us. i can feel it.",
            36000f to "whatever's at the end of this street, it's the big one.",
            38400f to "trees!! i see trees! keep going!",
        )
        private val onHook = listOf("got it! hanging out.", "pole buddy!", "drag forward. trust me.", "comfy.")
        private val onSling = listOf("WHEEEE", "launch!!", "i am a rocket now", "faster than a shopping cart")
        private val onCrash = listOf("ow. again.", "that did not happen. checkpoint please.", "i'm fine. i'm plastic.", "let's never speak of that.")
        private val onHurt = listOf("ouch!", "hey!!", "not the face!", "that one stung.")
        private val onBossHit = listOf("direct hit!", "god's light!", "take that!", "it felt that one!")
    }

    private val intro = listOf(
        n("before the city woke up, god looked down at it and wondered."),
        god("they build these places and pack themselves in. i want to know what it does to them."),
        n("so god made something small. something nobody would look at twice."),
        n("a plastic bag, with a mind of its own."),
        b("...hello? oh. i'm a bag. i can think, but i can't move. great design."),
        god("you can't move. but the wind can. the god of wind will carry you. watch them. remember everything."),
        b("ok, god of wind. i guess it's you and me."),
        n("far below, someone else was watching too."),
        devil("a little spy. if god learns what these cities really do... no. i won't have that."),
    )
    private val bossIntros = listOf(
        listOf(
            n("every clock on the street stops at once. then something crawls out of the clock tower."),
            Line("chronophage", "tick. tock. i eat the hours they waste. there are so many."),
            b("what ARE you?"),
            Line("chronophage", "the devil sends his regards. your time is up, little bag."),
            b("wind, i'm changing shape for this. fly me through god's light, those glowing orbs. every one hurts it."),
        ),
        listOf(
            n("in the middle of the storm, the rain stops falling. there's a hole in the air where the city should be."),
            Line("the null", "........"),
            b("hello? is that... nothing? a walking nothing?"),
            Line("the null", "i am what they feel when the noise stops. empty. you will be empty too."),
            b("i'm a bag. empty is kind of my thing. you don't scare me."),
        ),
        listOf(
            n("the street turns into a chessboard. a black king the size of a building rises out of the asphalt."),
            Line("stalemate", "every move they make, i have already blocked. no win. no loss. just stuck. forever."),
            b("that sounds awful."),
            Line("stalemate", "it is. that is the point. now. your move."),
            b("wind, let's break the board."),
        ),
        listOf(
            n("at the end of the street, every screen in the city turns to face the bag."),
            Line("society", "WELCOME. YOU ARE BEING WATCHED. YOU ARE BEING RATED. YOU ARE NEVER ENOUGH."),
            b("so you're the big one."),
            Line("society", "I AM WHAT THEY BUILT. I TELL THEM WHAT TO WANT. I TELL THEM WHO TO BE. AND WHEN THEY ARE TIRED, I TELL THEM THEY ARE ALONE."),
            devil("and i collect whatever is left. go on, little bag. show god this. it changes nothing."),
            b("it changes everything. god of wind: all of it. everything we've got."),
        ),
    )
    private val bossOutros = listOf(
        listOf(
            Line("chronophage", "no... more... minutes..."),
            n("the clock tower starts ticking again. down on the street, a man looks up from his watch for the first time all day."),
            b("note for god, number one: they spend all day racing the clock. and the clock always wins."),
        ),
        listOf(
            Line("the null", "something... from... nothing..."),
            n("the hole closes. the rain comes back, and for once it sounds kind of nice."),
            b("note number two: when it gets quiet, they feel hollow. so they keep the noise on all the time."),
        ),
        listOf(
            Line("stalemate", "check. i did not see that move coming."),
            n("the board cracks. somewhere, a woman quits the job she's hated for ten years, and laughs."),
            b("note number three: they feel stuck. but they're not. somebody just has to make a move."),
        ),
        listOf(
            Line("society", "SIGNAL... LOST..."),
            n("one by one, the screens go dark. people blink. they look around. some of them look up."),
            devil("...this isn't over."),
            b("it is for today."),
        ),
    )
    private val mentor = listOf(
        n("an old black trash bag sits on the curb, like it's been there forever."),
        Line("old trash bag", "you're the one god made. word travels on the wind, kid."),
        b("you know about god? and the devil?"),
        Line("old trash bag", "i've seen what he does. he doesn't break people. he just wears them down, slow, until they give up."),
        Line("old trash bag", "two of his creatures are still waiting up ahead. the king. and the big one. society."),
        b("i've got the wind. and the wind's got me."),
        Line("old trash bag", "...heh. then go. and hold your shape, kid."),
    )
    private val ending = listOf(
        n("the park. green grass, a big old tree, and people sitting in the sun with their phones in their pockets."),
        b("god? did you see all of it?"),
        god("i saw. the clocks. the quiet. the stuck. the screens. i understand them now."),
        god("and now that i understand, i can help them."),
        b("so... what happens to me?"),
        god("you stay. someone has to keep watching. and the wind will keep you company."),
        n("the wind keeps going. it always does."),
    )

    // ------------------------------------------------------------------ state

    private var line: String? = null
    private var lineT = 0f
    private var scriptIndex = 0
    private var chapterIndex = 0
    private var checkpoint = 300f
    private var crashes = 0
    private val rnd = Random(Random.nextLong())
    private val baseWeather = weather
    private val trashSkin = Catalog.skin("trash")

    // cutscene
    private var scene: List<Line>? = null
    private var sceneI = 0
    private var sceneT = 0f
    private var sceneK = 0f
    private var sceneFocus: Float? = null
    private var afterScene: (() -> Unit)? = null
    private val seen = HashSet<Long>()

    // bosses: the fight lives in its own space; the city waits, frozen, until it's over
    private var bossesDone = 0          // 0..4
    private var mentorDone = false
    /** drawn from the boss's intro until its outro ends */
    private var fight: BossFight? = null
    /** true while the fight is actually running */
    private var fighting = false
    private var ended = false

    // for the achievements
    private var fightKOs = 0
    private var fightHurts = 0

    init {
        Music.stop()
        grant("story_start")
        if (startChapter <= 0) play(intro) { showBanner(chapters[0].second, "drag anywhere to move the bag", 3f) }
        else {
            // chapter select: jump straight in
            chapterIndex = startChapter.coerceAtMost(chapters.size - 1)
            val x0 = chapters[chapterIndex].first
            checkpoint = x0
            bag.x = x0 + 300f; bag.y = 380f
            lastX = bag.x
            camX = bag.x - 600f
            while (scriptIndex < script.size && script[scriptIndex].first < bag.x) scriptIndex++
            bossesDone = BOSSES.count { it < x0 }
            mentorDone = MENTOR_X < x0
            if (x0 in STORM_FROM..STORM_TO) env.weather = Weather.STORM
            showBanner(chapters[chapterIndex].second, "drag anywhere to move the bag", 3f)
        }
    }

    override val score get() = ((bag.x - 300f) / (LENGTH - 300f) * 100f).toInt().coerceIn(0, 100)
    override val scoreText get() = "$score%"
    override val hudExtra: String? get() = if (fight != null) null else chapters[chapterIndex].second
    override val cinematic get() = scene != null
    override val bossHud get() = fight?.takeIf { fighting }?.let { BossHud(it.name, it.hpFrac, it.hearts, Physics.FIGHT_HEARTS) }
    override fun catcher(): Pair<Float, Float>? = if (fight != null) null else super.catcher()

    private fun say(s: String, secs: Float = 4.2f) { line = s; lineT = secs }

    private fun play(lines: List<Line>, focus: Float? = null, then: () -> Unit = {}) {
        scene = lines; sceneI = 0; sceneT = 0f; sceneFocus = focus; afterScene = then
        lineT = 0f
    }

    // ------------------------------------------------------------------ update

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        val sc = scene
        if (sc != null) { updateScene(dt, sc, strokes); return }
        if (sceneK > 0f) sceneK = (sceneK - dt * 2.5f).coerceAtLeast(0f)
        if (lineT > 0) lineT -= dt

        val f = fight
        if (f != null && fighting) { updateFight(dt, f, strokes); return }
        for (s in strokes) seen += s.id

        super.update(dt, strokes)
        if (over) return
        if (pilot.hookedEvent && rnd.nextFloat() < 0.5f) say(onHook.random(rnd), 2.5f)
        if (pilot.slingEvent) say(onSling.random(rnd), 2f)

        while (scriptIndex < script.size && bag.x >= script[scriptIndex].first) { say(script[scriptIndex].second); scriptIndex++ }
        while (chapterIndex + 1 < chapters.size && bag.x >= chapters[chapterIndex + 1].first) {
            chapterIndex++
            checkpoint = chapters[chapterIndex].first
            showBanner(chapters[chapterIndex].second, "checkpoint saved", 3f)
            SoundEngine.play(Sfx.CHECKPOINT)
        }
        // the storm chapter brings its own weather
        val wantStorm = bag.x in STORM_FROM..STORM_TO
        if (wantStorm && env.weather != Weather.STORM) env.weather = Weather.STORM
        if (!wantStorm && env.weather == Weather.STORM && baseWeather != Weather.STORM) env.weather = baseWeather

        when {
            bossesDone < 4 && bag.x >= BOSSES[bossesDone] && (bossesDone != 2 || mentorDone) -> startBoss(bossesDone + 1)
            !mentorDone && bag.x >= MENTOR_X -> { mentorDone = true; play(mentor, MENTOR_X + 150f) }
            !ended && bag.x >= LENGTH -> { ended = true; play(ending, LENGTH + 200f) {
                stats.storyDone = true
                SoundEngine.play(Sfx.UNLOCK)
                finish("the end", "god knows now. thank you, wind.")
            } }
        }
    }

    private fun updateScene(dt: Float, sc: List<Line>, strokes: List<Input.Stroke>) {
        sceneK = (sceneK + dt * 2.5f).coerceAtMost(1f)
        sceneT += dt
        pilot.wind.x = 0f; pilot.wind.y = 0f
        SoundEngine.wind = 0.05f
        val f = fight
        if (f != null) {
            // in the arena: the boss idles while it talks
            f.viewW = viewW
            camX = f.camX
            f.bossY = 500f + sin(time * 0.8f) * 60f
        } else {
            // the bag just floats while people talk
            bag.vx = 0f; bag.vy = 0f
            if (bag.hooked == null) bag.y += sin(time * 2f) * 8f * dt
            val focus = sceneFocus
            val target = if (focus != null) focus - viewW * 0.5f else bag.x - viewW * Physics.CAMERA_LEAD
            camX += (target - camX) * (1f - kotlin.math.exp(-2.5f * dt))
        }
        var tapped = false
        for (s in strokes) if (s.id !in seen) { seen += s.id; tapped = true }
        if (!tapped || sceneK < 0.9f) return
        val full = sc[sceneI].text.length
        if ((sceneT * CHARS_PER_S).toInt() < full) { sceneT = full / CHARS_PER_S + 0.01f; return }
        sceneI++; sceneT = 0f
        SoundEngine.play(Sfx.TICK)
        if (sceneI >= sc.size) {
            scene = null
            if (fight == null) { pilot.wind.x = 160f; pilot.wind.y = -60f }
            lastX = maxOf(lastX, bag.x)
            afterScene?.invoke()
        }
    }

    // ------------------------------------------------------------------ bosses

    private fun startBoss(n: Int) {
        val f = BossFight(n, 7100L + n)
        fightKOs = 0; fightHurts = 0
        f.viewW = viewW
        f.camX = f.rider.x - viewW * 0.3f
        fight = f
        world.frozen = true
        bag.vx = 0f; bag.vy = 0f
        if (bag.hooked != null) bag.release(0f, 0f)
        camX = f.camX
        SoundEngine.engine = 0f
        play(bossIntros[n - 1]) {
            fighting = true
            Music.boss(n)
            showBanner(f.name, "fly through god's light. portals change your shape", 3.2f)
            say("${f.rider.mode.label}! ${f.rider.mode.how}", 4f)
        }
    }

    private fun updateFight(dt: Float, f: BossFight, strokes: List<Input.Stroke>) {
        f.viewW = viewW
        f.update(dt, strokes)
        for (s in strokes) seen += s.id
        camX = f.camX
        SoundEngine.wind = 0.25f
        val r = f.rider
        f.portalEvent?.let {
            SoundEngine.play(Sfx.CHECKPOINT); Haptics.tick()
            showBanner(it.label, it.how, 2.4f)
            world.burst(r.x, r.y, 16, it.color, speed = 320f, life = 0.6f, size = 5f, gravity = 0f)
        }
        if (f.orbEvent) {
            SoundEngine.play(Sfx.CATCH); Haptics.catch()
            world.burst(r.x, r.y, 14, Color(0xFFFFF3B0), speed = 300f, life = 0.6f, size = 5f, gravity = 0f)
        }
        if (f.hitEvent) {
            SoundEngine.play(Sfx.SLING); Haptics.sling()
            world.burst(f.bossX, f.bossY, 22, Color(0xFFFFF3B0), speed = 460f, life = 0.8f, size = 6f, gravity = 60f)
            if (rnd.nextFloat() < 0.4f) say(onBossHit.random(rnd), 1.6f)
        }
        if (f.gravEvent) { SoundEngine.play(Sfx.TICK); Haptics.tick() }
        if (f.hurtEvent) {
            fightHurts++
            SoundEngine.play(Sfx.OVER); Haptics.fail()
            world.burst(r.x, r.y, 12, bag.skin.body, speed = 260f, life = 0.6f, size = 5f)
            if (!f.knockoutEvent) say(onHurt.random(rnd), 1.4f)
        }
        if (f.knockoutEvent) {
            crashes++
            fightKOs++
            say("ok, ok, i'm fine. again!", 2.5f)
            showBanner("knocked out", "back to the last portal. it keeps its damage", 2.2f)
        }
        if (f.done) winBoss(f)
    }

    /** for tests: end the running fight as if the last orb hit */
    internal fun debugWinFight() { fight?.takeIf { fighting }?.let { it.hp = 0; it.done = true; winBoss(it) } }
    internal val inFight get() = fighting

    private fun winBoss(f: BossFight) {
        val which = f.n
        fighting = false
        bossesDone = which
        Music.stop()
        SoundEngine.engine = 0f
        SoundEngine.play(Sfx.UNLOCK)
        grant("boss$which")
        if (fightKOs == 0) grant("flawless")
        if (fightHurts == 0) grant("untouched")
        if (Save.chaptersUnlocked) grant("all_bosses")
        play(bossOutros[which - 1]) {
            fight = null
            world.frozen = false
            world.particles.clear()
            checkpoint = bag.x - 200f
            camX = bag.x - viewW * Physics.CAMERA_LEAD
            pilot.wind.x = 180f; pilot.wind.y = -80f
            showBanner("boss beaten!", "checkpoint saved", 2.5f)
            lastX = maxOf(lastX, bag.x)
        }
    }

    // ------------------------------------------------------------------ crashing

    override fun crash(title: String, why: String) {
        SoundEngine.play(Sfx.OVER)
        Haptics.fail()
        world.burst(bag.x, bag.y, 20, bag.skin.body, speed = 300f, life = 1f, size = 6f)
        crashes++
        say(onCrash.random(rnd) + "  ($why)", 3f)
        world.clearAround(checkpoint + 200f)
        bag.hooked = null
        bag.x = checkpoint + 200f; bag.y = 380f; bag.vx = 0f; bag.vy = 0f
        pilot.wind.x = 160f; pilot.wind.y = -60f
        lastX = maxOf(lastX, bag.x)
        camX = bag.x - viewW * Physics.CAMERA_LEAD
    }

    override fun onFinish() {
        Music.stop()
        if (stats.storyDone) grant("story")
    }

    // ------------------------------------------------------------------ drawing

    override fun drawWorld(v: View) {
        val f = fight
        if (f != null) FightArt.draw(v, f, bag.skin, time) else super.drawWorld(v)
    }

    override fun drawActors(v: View) {
        StoryArt.cart(v, 150f)
        for ((x, _) in chapters.drop(1)) Art.checkpoint(v, x, bag.x >= x)
        StoryArt.tree(v, LENGTH + 260f, env)
        trashSkin?.let { Art.bag(v, MENTOR_X + 120f, Physics.GROUND_Y - 62f, 0.1f, 0.2f, it, 62f, time = time) }
        super.drawActors(v)
    }

    override fun drawStoryBits(v: View) {
        val sc = scene
        if (sc == null && sceneK <= 0f) {
            if (lineT > 0) line?.let {
                val f = fight
                val (x, y) = if (f != null) f.rider.x to f.rider.y - f.rider.r - 10f else bag.x to bag.y - bag.radius
                Art.bubble(v, it, x, y, (lineT * 2f).coerceAtMost(1f))
            }
            return
        }
        val l = sc?.getOrNull(sceneI)
        if (l == null) { StoryArt.cutscene(v, sceneK, null, Color.White, "", 0, time, false); return }
        val chars = (sceneT * CHARS_PER_S).toInt()
        StoryArt.cutscene(v, sceneK, l.who, speakerColor[l.who] ?: Color.White, l.text, chars, time, chars >= l.text.length)
    }
}
