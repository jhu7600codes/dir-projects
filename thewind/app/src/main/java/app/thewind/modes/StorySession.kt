package app.thewind.modes

import androidx.compose.ui.graphics.Color
import app.thewind.audio.Haptics
import app.thewind.audio.Music
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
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
 * story mode: the bag's trip from a supermarket cart to the park.
 * six chapters, cutscenes between them and three boss fights. crashing just sends you back to
 * the last checkpoint; in a boss fight you have hearts instead, and the boss keeps its damage.
 */
class StorySession(weather: Weather) : NormalSession(
    "story", weather, seed = 2200L, cfg = WorldCfg(length = LENGTH - 600f), ghostKey = null,
) {
    // ------------------------------------------------------------------ the script

    class Line(val who: String?, val text: String)

    private fun n(t: String) = Line(null, t)
    private fun b(t: String) = Line("bag", t)

    private val speakerColor = mapOf(
        "bag" to Color(0xFF9FD3FF), "cart" to Color(0xFFB0BEC5), "gary" to Color(0xFFFFA45C),
        "the big intake" to Color(0xFFFF8A80), "old trash bag" to Color(0xFFB39DDB), "the sweeper" to Color(0xFFFFD54F),
    )

    companion object {
        const val LENGTH = 40000f
        const val BOSS1_X = 11000f
        const val BOSS2_X = 24500f
        const val BOSS3_X = 34000f
        const val MENTOR_X = 29000f
        const val STORM_FROM = 13600f
        const val STORM_TO = 19500f
        const val MAX_HEARTS = 3

        private val chapters = listOf(
            0f to "chapter 1: out of the cart",
            5200f to "chapter 2: hotel row",
            13000f to "chapter 3: the storm",
            19500f to "chapter 4: up where the planes are",
            26500f to "chapter 5: the long way home",
            35500f to "chapter 6: the park",
        )

        /** little things the bag says when it first passes x */
        private val script = listOf(
            900f to "ok. you push, i fly. be gentle, i'm 12 microns thick.",
            1700f to "see that light pole? let me grab it. poles are stable. i like stable.",
            2700f to "fun fact: i was supposed to hold three oranges. now look at me.",
            3700f to "do NOT let me touch the street. the street is where bags give up.",
            4700f to "a checkpoint flag! if i crash we come back here. not that i'll crash.",
            5600f to "hotel row. fancy. if i bump a hotel the doorman will glare at me.",
            7200f to "the planes up top eat bags like me. stay low-ish. low-ish!",
            8800f to "i saw a giant trash bag once. so confident. i want that energy.",
            10200f to "someone up ahead is making a LOT of noise.",
            14400f to "it's getting dark. and wet. why is it wet.",
            16000f to "a wet bag is a heavy bag. help me out here, wind.",
            18200f to "thunder! i'm not scared. you're scared.",
            20200f to "the rain stopped. the sky is huge up here.",
            22500f to "that shadow over the rooftops... that's not a cloud.",
            27200f to "the long way home. where is home for a bag, anyway?",
            28400f to "maybe home is wherever the wind drops you.",
            31000f to "that was deep. i'm a deep bag. i contain things.",
            32800f to "i hear brushes. big ones. scrubbing.",
            36400f to "trees!! actual trees! we're close!",
            38400f to "i can see the park gate. keep going, keep going!",
        )
        private val onHook = listOf("got it! hanging out.", "pole buddy!", "drag forward. trust me.", "comfy.")
        private val onSling = listOf("WHEEEE", "launch!!", "i am a rocket now", "faster than a shopping cart")
        private val onCrash = listOf("ow. again.", "that did not happen. checkpoint please.", "i'm fine. i'm plastic.", "let's never speak of that.")
        private val onHurt = listOf("ouch!", "hey!!", "not the face!", "that one stung.")
        private val onBossHit = listOf("bullseye!", "take that!", "direct hit!", "that's for the oranges!")
    }

    private val intro = listOf(
        n("a parking lot. tuesday. a shopping cart rolls along with one lonely plastic bag inside."),
        Line("cart", "end of the line, bag. they took the oranges. nobody needs you anymore."),
        b("rude. i held three oranges with dignity."),
        n("then the wind picked up."),
        b("oh. OH. hi?? are you... the wind?"),
        b("ok, wind. take me somewhere nice. somewhere with trees. i heard there's a park across town."),
    )
    private val boss1Intro = listOf(
        n("a man in a bright vest blocks the street. he's holding a leaf blower. he looks way too happy about it."),
        Line("gary", "another piece of litter on MY street? not on my watch."),
        b("i'm not litter, i'm a traveler!"),
        Line("gary", "you're a bag. and bags get cleaned up. say goodbye!"),
        b("wind, i have a plan. grab a pole, then slingshot me right into him. three times should do it."),
    )
    private val boss1Outro = listOf(
        Line("gary", "my blower... the battery's dead..."),
        b("go home, gary."),
        Line("gary", "...honestly? it's a nice day for a nap."),
        n("gary sits down on the curb. the street goes quiet. then the clouds roll in."),
    )
    private val boss2Intro = listOf(
        n("above the rooftops, something huge blocks out the sun."),
        Line("the big intake", "ATTENTION, SMALL DEBRIS. PLEASE REMAIN CLEAR OF THE ENGINE."),
        b("is it... talking? planes talk??"),
        Line("the big intake", "THIS IS YOUR FINAL BOARDING CALL. INTO THE ENGINE, PLEASE."),
        b("absolutely not. wind, see that yellow cargo door? slingshot me into it. it looks loose."),
    )
    private val boss2Outro = listOf(
        Line("the big intake", "CARGO DOOR... OPEN. PASSENGERS ARE ADVISED: SOCKS INCOMING."),
        n("a thousand socks rain down on the city."),
        b("it's raining socks. this is the best day of my life."),
    )
    private val mentor = listOf(
        n("a big black trash bag rests by the road, like it's been there forever."),
        Line("old trash bag", "kid. you're a long way from the cart."),
        b("whoa. you're the giant confident trash bag i saw once!"),
        Line("old trash bag", "the park's past the sweeper. nobody gets past the sweeper."),
        b("i've got the wind. and the wind's got me."),
        Line("old trash bag", "...heh. then go. and hold your shape, kid."),
    )
    private val boss3Intro = listOf(
        n("a giant street sweeper rumbles down the road. brushes spinning. lights flashing."),
        Line("the sweeper", "BEEP. BEEP. LITTER DETECTED. LITTER WILL BE SWEPT."),
        b("this is it, wind. the last one. hit the orange hatch on its roof. keep me away from that brush!"),
    )
    private val boss3Outro = listOf(
        Line("the sweeper", "beep... hatch... open... going home... for a wash..."),
        b("we did it. we actually did it."),
        b("look. trees."),
    )
    private val ending = listOf(
        n("the park. green grass, a big old tree, and a kid with nothing to carry their stuff in."),
        b("hey. hey, kid. need a bag?"),
        n("the kid picks the bag up and puts a single orange inside."),
        b("one orange. perfect."),
        b("thank you, wind. really. for everything."),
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

    // bosses
    private var bossesDone = 0          // 0..3
    private var mentorDone = false
    private var boss: Boss? = null
    private var shown: Boss? = null      // drawn: also during its intro and outro
    private var hearts = MAX_HEARTS
    private var invuln = 0f
    private var hurtFlash = 0f
    private var slingT = 9f             // seconds since the last slingshot
    private val shots = ArrayList<Shot>()
    private var arenaL = 0f
    private var arenaR = 0f
    private var socks = 0f
    private var ended = false

    class Shot(var x: Float, var y: Float, var vx: Float, var vy: Float, val r: Float, val kind: Int, var life: Float, val g: Float)

    init {
        Music.stop()
        play(intro) { showBanner(chapters[0].second, "drag anywhere to push the bag", 3f) }
    }

    override fun cameraTarget() = if (boss != null) arenaL else super.cameraTarget()

    override val score get() = ((bag.x - 300f) / (LENGTH - 300f) * 100f).toInt().coerceIn(0, 100)
    override val scoreText get() = "$score%"
    override val hudExtra: String? get() = if (boss != null) null else chapters[chapterIndex].second
    override val cinematic get() = scene != null
    override val bossHud get() = boss?.let { BossHud(it.name, it.hp.toFloat() / it.maxHp, hearts, MAX_HEARTS) }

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
        for (s in strokes) seen += s.id

        super.update(dt, strokes)
        if (over) return
        if (lineT > 0) lineT -= dt
        slingT += dt
        if (pilot.hookedEvent && rnd.nextFloat() < 0.5f && boss == null) say(onHook.random(rnd), 2.5f)
        if (pilot.slingEvent) { slingT = 0f; if (boss == null) say(onSling.random(rnd), 2f) }

        val b = boss
        if (b != null) { updateFight(dt, b); return }
        updateShots(dt)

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
            bossesDone == 0 && bag.x >= BOSS1_X -> startBoss(1)
            bossesDone == 1 && bag.x >= BOSS2_X -> startBoss(2)
            !mentorDone && bag.x >= MENTOR_X -> { mentorDone = true; play(mentor, MENTOR_X + 150f) }
            bossesDone == 2 && bag.x >= BOSS3_X -> startBoss(3)
            !ended && bag.x >= LENGTH -> { ended = true; play(ending, LENGTH + 200f) {
                stats.storyDone = true
                SoundEngine.play(Sfx.UNLOCK)
                finish("the end", "the bag made it to the park. it says thanks.")
            } }
        }
    }

    private fun updateScene(dt: Float, sc: List<Line>, strokes: List<Input.Stroke>) {
        sceneK = (sceneK + dt * 2.5f).coerceAtMost(1f)
        sceneT += dt
        // the bag just floats while people talk
        bag.vx = 0f; bag.vy = 0f
        if (bag.hooked == null) bag.y += sin(time * 2f) * 8f * dt
        pilot.wind.x = 0f; pilot.wind.y = 0f
        SoundEngine.wind = 0.05f
        val focus = sceneFocus
        val target = if (focus != null) focus - viewW * 0.5f else bag.x - viewW * Physics.CAMERA_LEAD
        camX += (target - camX) * (1f - kotlin.math.exp(-2.5f * dt))
        var tapped = false
        for (s in strokes) if (s.id !in seen) { seen += s.id; tapped = true }
        if (!tapped || sceneK < 0.9f) return
        val full = sc[sceneI].text.length
        if ((sceneT * CHARS_PER_S).toInt() < full) { sceneT = full / CHARS_PER_S + 0.01f; return }
        sceneI++; sceneT = 0f
        SoundEngine.play(Sfx.TICK)
        if (sceneI >= sc.size) {
            scene = null
            pilot.wind.x = 160f; pilot.wind.y = -60f
            lastX = maxOf(lastX, bag.x)
            afterScene?.invoke()
        }
    }

    // ------------------------------------------------------------------ bosses

    abstract inner class Boss(val name: String, val maxHp: Int) {
        var hp = maxHp
        var hurtT = 0f
        var t = 0f
        abstract fun step(dt: Float)
        /** weak spot: center x, center y, radius x, radius y */
        abstract fun weak(): FloatArray
        abstract fun draw(v: View)
        open fun touchesBag(): Boolean = false
        val hurting get() = hurtT > 0f && (hurtT * 12f).toInt() % 2 == 0
    }

    /** leaf blower guy: blasts you with air and leaves. slingshot into him */
    inner class Gary : Boss("gary and his leaf blower", 3) {
        val x = arenaR - 220f
        var blowing = 0f
        override fun step(dt: Float) {
            t += dt
            val angry = hp <= 1
            val cycle = if (angry) 3.2f else 4.5f
            val on = (t % cycle) > cycle * 0.45f
            blowing += ((if (on) 1f else 0f) - blowing) * (1f - kotlin.math.exp(-5f * dt))
            // the air cone pushes left
            val nx = x - 150f; val ny = Physics.GROUND_Y - 120f
            val dx = bag.x - nx; val dy = bag.y - ny
            if (dx < 0 && abs(dy) < 120f - dx * 0.35f) {
                val f = (1f - (-dx / 1100f)).coerceIn(0f, 1f)
                bag.vx -= 1500f * f * blowing * dt
            }
            if (on && rnd.nextFloat() < dt * (if (angry) 3.6f else 2.2f))
                shots += Shot(nx, ny, -420f - rnd.nextFloat() * 260f, -260f + rnd.nextFloat() * 260f, 18f, 0, 5f, 70f)
            SoundEngine.engine = blowing * 0.35f
        }
        override fun weak() = floatArrayOf(x, Physics.GROUND_Y - 130f, 70f, 130f)
        override fun draw(v: View) = StoryArt.gary(v, x, t, blowing, hurting)
    }

    /** the big intake: a jet that pulls you toward its engine and drops luggage. hit the cargo door */
    inner class Intake : Boss("the big intake", 4) {
        var x = arenaL + (arenaR - arenaL) * 0.6f
        val y = 210f
        var dir = 1f
        var suck = 0f
        override fun step(dt: Float) {
            t += dt
            val angry = hp <= 2
            x += dir * (if (angry) 150f else 100f) * dt
            if (x > arenaR - 250f) dir = -1f
            if (x < arenaL + 350f) dir = 1f
            val cycle = if (angry) 4f else 5.5f
            val on = (t % cycle) > cycle * 0.5f
            suck += ((if (on) 1f else 0.15f) - suck) * (1f - kotlin.math.exp(-3f * dt))
            val ex = x - 110f; val ey = y + 150f
            val dx = ex - bag.x; val dy = ey - bag.y
            val d = hypot(dx, dy).coerceAtLeast(40f)
            if (d < 700f) {
                val f = (1f - d / 700f) * 1300f * suck
                bag.vx += dx / d * f * dt; bag.vy += dy / d * f * dt
            }
            if (rnd.nextFloat() < dt * (if (angry) 0.9f else 0.55f))
                shots += Shot(x + 20f, y + 50f, dir * 60f, 40f, 26f, 1, 6f, 520f)
            world.planes.clear()
            SoundEngine.engine = 0.25f + suck * 0.6f
        }
        override fun weak() = floatArrayOf(x + 200f, y + 24f, 80f, 40f)
        override fun touchesBag() = hypot(bag.x - (x - 110f), bag.y - (y + 150f)) < 62f
        override fun draw(v: View) = StoryArt.intake(v, x, y, t, suck, hurting, if (slingT < 1.6f) 1f else 0.4f + 0.3f * sin(t * 4f))
    }

    /** the sweeper: drives back and forth, its brush pulls you down. hit the roof hatch */
    inner class Sweeper : Boss("the sweeper", 5) {
        var x = arenaR - 300f
        var dir = -1f
        override fun step(dt: Float) {
            t += dt
            val angry = hp <= 2
            x += dir * (if (angry) 230f else 160f) * dt
            if (x < arenaL + 260f) dir = 1f
            if (x > arenaR - 260f) dir = -1f
            val bx = x + dir * 220f; val by = Physics.GROUND_Y - 40f
            val dx = bx - bag.x; val dy = by - bag.y
            val d = hypot(dx, dy).coerceAtLeast(40f)
            if (d < 560f) {
                val f = (1f - d / 560f) * 950f
                bag.vx += dx / d * f * dt; bag.vy += dy / d * f * dt
            }
            if (rnd.nextFloat() < dt * (if (angry) 1.4f else 0.9f))
                shots += Shot(x - dir * 120f, Physics.GROUND_Y - 200f, -dir * (80f + rnd.nextFloat() * 160f), -520f - rnd.nextFloat() * 180f, 22f, 2, 4f, 300f)
            SoundEngine.engine = 0.3f
        }
        override fun weak() = floatArrayOf(x, Physics.GROUND_Y - 215f, 110f, 45f)
        override fun touchesBag() = hypot(bag.x - (x + dir * 220f), bag.y - (Physics.GROUND_Y - 40f)) < 75f
        override fun draw(v: View) = StoryArt.sweeper(v, x, dir, t, hurting, if (slingT < 1.6f) 1f else 0.4f + 0.3f * sin(t * 4f))
    }

    private fun startBoss(n: Int) {
        arenaL = bag.x - 180f
        arenaR = arenaL + viewW
        // clear the arena and hang up our own poles
        world.keepClear += (arenaL - 200f)..(arenaR + 200f)
        world.buildings.removeAll { it.right > arenaL - 200f && it.x < arenaR + 200f }
        world.poles.removeAll { it.x > arenaL - 200f && it.x < arenaR + 200f }
        world.planes.clear()
        val w = arenaR - arenaL
        when (n) {
            1 -> { world.poles += Pole(arenaL + w * 0.22f); world.poles += Pole(arenaL + w * 0.45f) }
            2 -> for (f in listOf(0.15f, 0.38f, 0.62f)) world.poles += Pole(arenaL + w * f, 560f)
            else -> for (f in listOf(0.12f, 0.36f, 0.6f, 0.84f)) world.poles += Pole(arenaL + w * f, 380f)
        }
        world.poles.sortBy { it.x }
        checkpoint = arenaL
        val (lines, focus) = when (n) {
            1 -> boss1Intro to (arenaR - 220f)
            2 -> boss2Intro to (arenaL + w * 0.6f)
            else -> boss3Intro to (arenaR - 300f)
        }
        val nb: Boss = when (n) { 1 -> Gary(); 2 -> Intake(); else -> Sweeper() }
        shown = nb
        play(lines, focus) {
            boss = nb
            hearts = MAX_HEARTS
            shots.clear()
            Music.boss(n)
            showBanner(nb.name, when (n) {
                1 -> "slingshot into him 3 times"
                2 -> "slingshot into the yellow cargo door"
                else -> "slingshot onto the orange hatch"
            }, 3f)
        }
    }

    private fun updateFight(dt: Float, b: Boss) {
        world.planes.clear()
        b.step(dt)
        if (b.hurtT > 0) b.hurtT -= dt
        if (invuln > 0) invuln -= dt
        if (hurtFlash > 0) hurtFlash -= dt * 2f
        // arena walls
        if (bag.x < arenaL + 50f) { bag.x = arenaL + 50f; bag.vx = abs(bag.vx) * 0.5f; pilot.wind.x = maxOf(pilot.wind.x, 0f) }
        if (bag.x > arenaR - 50f) { bag.x = arenaR - 50f; bag.vx = -abs(bag.vx) * 0.5f; pilot.wind.x = minOf(pilot.wind.x, 0f) }
        updateShots(dt)
        // hitting the weak spot right after a slingshot
        val w = b.weak()
        val nx = (bag.x - w[0]) / (w[2] + bag.radius); val ny = (bag.y - w[1]) / (w[3] + bag.radius)
        if (nx * nx + ny * ny < 1f && slingT < 1.6f && b.hurtT <= 0f) {
            b.hp--; b.hurtT = 1.1f; slingT = 9f
            bag.release(-abs(bag.vx) * 0.4f - 200f, -380f)
            pilot.wind.x = -200f; pilot.wind.y = -150f
            SoundEngine.play(Sfx.CATCH); Haptics.sling()
            world.burst(bag.x, bag.y, 26, Color(0xFFFFE082), speed = 420f, life = 0.8f, size = 6f, gravity = 100f)
            say(onBossHit.random(rnd), 1.8f)
            if (b.hp <= 0) { winBoss(); return }
        }
        if (b.touchesBag()) hurt()
    }

    private fun updateShots(dt: Float) {
        var hit = false
        val it = shots.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.vy += s.g * dt
            s.x += s.vx * dt; s.y += s.vy * dt
            s.life -= dt
            if (s.life <= 0f || s.y > Physics.GROUND_Y + 40f) { it.remove(); continue }
            if (s.kind != 3 && boss != null && hypot(s.x - bag.x, s.y - bag.y) < s.r + bag.radius * 0.8f) {
                it.remove()
                bag.vx += s.vx * 0.6f; bag.vy += s.vy * 0.3f - 150f
                hit = true
            }
        }
        if (hit) hurt()  // after the loop: a knockout clears the shot list
    }

    private fun hurt() {
        if (invuln > 0f) return
        invuln = 1.4f; hurtFlash = 1f
        hearts--
        SoundEngine.play(Sfx.OVER); Haptics.fail()
        world.burst(bag.x, bag.y, 12, bag.skin.body, speed = 260f, life = 0.6f, size = 5f)
        if (bag.hooked != null) bag.release(-150f, -200f)
        if (hearts <= 0) {
            crashes++
            say("ok, ok, i'm fine. again!", 2.5f)
            hearts = MAX_HEARTS
            shots.clear()
            bag.x = arenaL + 200f; bag.y = 380f; bag.vx = 0f; bag.vy = 0f
            pilot.wind.x = 120f; pilot.wind.y = -60f
        } else say(onHurt.random(rnd), 1.5f)
    }

    private fun winBoss() {
        val which = bossesDone + 1
        boss = null
        bossesDone = which
        shots.clear()
        invuln = 0f
        Music.stop()
        SoundEngine.engine = 0f
        SoundEngine.play(Sfx.UNLOCK)
        grant("boss$which")
        val outro = when (which) { 1 -> boss1Outro; 2 -> boss2Outro; else -> boss3Outro }
        play(outro) {
            shown = null
            checkpoint = arenaR - 300f
            showBanner("boss beaten!", "checkpoint saved", 2.5f)
            if (which == 2) socks = 6f
            lastX = maxOf(lastX, bag.x)
        }
    }

    // ------------------------------------------------------------------ crashing

    override fun crash(title: String, why: String) {
        if (boss != null) {
            // in a fight the street and the sky just bounce you and cost a heart
            hurt()
            if (bag.y > Physics.GROUND_Y - 100f) { bag.y = Physics.GROUND_Y - 120f; bag.vy = -480f; pilot.wind.y = -260f }
            else { bag.y = Physics.CEILING_DEATH_Y + 80f; bag.vy = 300f; pilot.wind.y = 150f }
            return
        }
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

    override fun drawActors(v: View) {
        StoryArt.cart(v, 150f)
        for ((x, _) in chapters.drop(1)) Art.checkpoint(v, x, bag.x >= x)
        StoryArt.tree(v, LENGTH + 260f, env)
        trashSkin?.let { Art.bag(v, MENTOR_X + 120f, Physics.GROUND_Y - 62f, 0.1f, 0.2f, it, 62f, time = time) }
        shown?.draw(v)
        if (socks > 0f) {
            socks -= 1f / 60f
            if (rnd.nextFloat() < 0.6f) shots += Shot(camX + rnd.nextFloat() * viewW, -20f, rnd.nextFloat() * 80f - 40f, 120f, 14f, 3, 6f, 90f)
        }
        for (s in shots) StoryArt.shot(v, s.x, s.y, s.r, s.kind, time)
        if (invuln > 0f && (invuln * 10f).toInt() % 2 == 0) return  // blink while invulnerable
        super.drawActors(v)
    }

    override fun drawStoryBits(v: View) {
        StoryArt.hurtFlash(v, hurtFlash)
        val sc = scene
        if (sc == null && sceneK <= 0f) {
            if (lineT > 0) line?.let { Art.bubble(v, it, bag.x, bag.y - bag.radius, (lineT * 2f).coerceAtMost(1f)) }
            return
        }
        val l = sc?.getOrNull(sceneI)
        if (l == null) { StoryArt.cutscene(v, sceneK, null, Color.White, "", 0, time, false); return }
        val chars = (sceneT * CHARS_PER_S).toInt()
        StoryArt.cutscene(v, sceneK, l.who, speakerColor[l.who] ?: Color.White, l.text, chars, time, chars >= l.text.length)
    }
}
