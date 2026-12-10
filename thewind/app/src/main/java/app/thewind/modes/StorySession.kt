package app.thewind.modes

import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.game.Art
import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.View
import app.thewind.game.WorldCfg
import app.thewind.sky.Phase
import app.thewind.sky.Weather
import kotlin.random.Random

/**
 * story mode: a set path through the city, and the bag finally gets to talk.
 * crashing just sends you back to the last checkpoint, the bag complains about it.
 */
class StorySession(weather: Weather) : NormalSession(
    "story", weather, seed = 2200L, cfg = WorldCfg(length = LENGTH - 600f), ghostKey = null,
) {
    companion object {
        const val LENGTH = 15600f
        private val chapters = listOf(
            0f to "chapter 1: out of the cart",
            5200f to "chapter 2: hotel row",
            10400f to "chapter 3: the long way home",
        )
        /** scripted lines, said when the bag first passes x */
        private val script = listOf(
            350f to "wait. WAIT. i'm flying??",
            900f to "ok ok. so you're the wind. hi wind. be gentle, i'm 12 microns thick.",
            1700f to "see that light pole? let me grab it. i like poles. poles are stable.",
            2600f to "fun fact: i was supposed to hold three oranges. now look at me.",
            3600f to "do NOT let me touch the street. the street is where bags go to give up.",
            4600f to "a checkpoint! if i crash we come back here. not that i'll crash.",
            5600f to "hotel row. fancy. if i hit one they'll put me in a lost and found.",
            6600f to "those humans down there. if you fling me around like crazy they'll freak out.",
            7700f to "the planes up top eat bags like me. stay low-ish. low-ish!",
            8900f to "i saw a trash bag once. huge. so confident. i want that energy.",
            10000f to "almost there. you know, for a gust of air you're pretty ok.",
            10800f to "the long way home. where is home for a bag? good question.",
            12000f to "maybe home is wherever the wind drops you.",
            13200f to "that was deep. i'm a deep bag. i contain things.",
            14400f to "i can see the end! is that... a recycling center? no. a park! a park!!",
        )
        private val onHook = listOf("got it! hanging out.", "pole buddy!", "swipe forward. trust me.", "comfy.")
        private val onSling = listOf("WHEEEE", "launch!!", "i am a rocket now", "faster than a shopping cart")
        private val onCrash = listOf("ow. again.", "that did not happen. checkpoint please.", "i'm fine. i'm plastic.", "let's never speak of that.")
        private val onRain = listOf("rain. great. now i'm a wet bag. heavier. sadder.")
        private val onTrian = listOf("why is everything green. why do i like it.")
    }

    private var line: String? = null
    private var lineT = 0f
    private var scriptIndex = 0
    private var chapterIndex = 0
    private var checkpoint = 300f
    private var saidRain = false
    private var saidTrian = false
    private var crashes = 0
    private val rnd = Random(Random.nextLong())

    init { say("hello? is someone pushing me?") }

    override val score get() = ((bag.x - 300f) / (LENGTH - 300f) * 100f).toInt().coerceIn(0, 100)
    override val scoreText get() = "$score%"
    override val meter get() = "jitter" to pilot.erratic.coerceIn(0f, 1f)
    override val hudExtra: String get() = chapters[chapterIndex].second

    private fun say(s: String, secs: Float = 4.2f) { line = s; lineT = secs }

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        super.update(dt, strokes)
        if (over) return
        if (lineT > 0) lineT -= dt
        if (pilot.hookedEvent && rnd.nextFloat() < 0.6f) say(onHook.random(rnd), 2.5f)
        if (pilot.slingEvent) say(onSling.random(rnd), 2f)
        if (!saidRain && (env.weather == Weather.RAIN || env.weather == Weather.STORM) && time > 8f) { saidRain = true; say(onRain[0]) }
        if (!saidTrian && env.phase == Phase.TRIAN) { saidTrian = true; say(onTrian[0]) }
        while (scriptIndex < script.size && bag.x >= script[scriptIndex].first) { say(script[scriptIndex].second); scriptIndex++ }
        while (chapterIndex + 1 < chapters.size && bag.x >= chapters[chapterIndex + 1].first) {
            chapterIndex++
            checkpoint = chapters[chapterIndex].first
            showBanner(chapters[chapterIndex].second, "checkpoint saved", 3f)
            SoundEngine.play(Sfx.CHECKPOINT)
        }
        if (bag.x >= LENGTH) {
            stats.storyDone = true
            say("we made it. thank you, wind.", 10f)
            SoundEngine.play(Sfx.UNLOCK)
            finish("the end", "the bag made it to the park. it says thanks.")
        }
    }

    override fun crash(title: String, why: String) {
        SoundEngine.play(Sfx.OVER)
        app.thewind.audio.Haptics.fail()
        world.burst(bag.x, bag.y, 20, bag.skin.body, speed = 300f, life = 1f, size = 6f)
        crashes++
        say(onCrash.random(rnd) + "  ($why)", 3f)
        // back to the checkpoint, hovering, everything calm
        world.clearAround(checkpoint + 200f)
        bag.hooked = null
        bag.x = checkpoint + 200f; bag.y = 380f; bag.vx = 0f; bag.vy = 0f
        pilot.wind.x = 160f; pilot.wind.y = -60f
        pilot.erratic = 0f
        lastX = bag.x
        camX = bag.x - viewW * Physics.CAMERA_LEAD
    }

    override fun onFinish() {
        if (stats.storyDone) grant("story")
    }

    override fun drawStoryBits(v: View) {
        if (lineT > 0) line?.let { Art.bubble(v, it, bag.x, bag.y - bag.radius, (lineT * 2f).coerceAtMost(1f)) }
    }

    override fun drawActors(v: View) {
        for ((x, _) in chapters.drop(1)) Art.checkpoint(v, x, bag.x >= x)
        Art.finishLine(v, LENGTH)
        super.drawActors(v)
    }

}
