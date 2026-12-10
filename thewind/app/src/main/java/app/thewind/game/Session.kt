package app.thewind.game

import androidx.compose.ui.graphics.Color
import app.thewind.audio.Haptics
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.data.Save
import app.thewind.sky.Phase
import app.thewind.sky.Weather
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class RunStats {
    var time = 0f
    var distance = 0f        // meters
    var hooks = 0
    var slings = 0
    var erraticHalf = false
    var wetTime = 0f
    var snowTime = 0f
    var nightDist = 0f
    var trianDist = 0f
    var trianTime = 0f
    var trianSlings = 0
    var caught = 0
    var trianCaught = 0
    var photos = 0
    var trianPhotos = 0
    var likes = 0
    var storyDone = false
    var dailyTarget = false
}

class Toast(val title: String, val sub: String, var t: Float = 3.2f, val trian: Boolean = false)

/** options a mode can be started with (player counts, daily modifiers...) */
data class ModeOptions(val players: Int = 2)

/** one run of one mode. the base keeps the sky, the clock, trian, toasts and achievements in one place. */
abstract class Session(val modeId: String, weather: Weather, allowTrianSun: Boolean = true) {
    val env = Env(weather, allowTrianSun)
    abstract val world: World
    var camX = 0f
    var viewW = 1777f
    var time = 0f
    var over = false
        private set
    var overTitle = ""
    var overReason = ""
    var newBest = false
    val stats = RunStats()
    val toasts = ArrayList<Toast>()
    var banner: String? = null
    var bannerSub: String? = null
    var bannerT = 0f
    private var achTimer = 0f
    private val strokes = ArrayList<Input.Stroke>()

    abstract val score: Int
    abstract val scoreText: String
    open val hudExtra: String? get() = null
    /** 0..1 meter shown in the hud, with its label */
    open val meter: Pair<String, Float>? get() = null
    /** where the thing that can catch trian's sun is */
    open fun catcher(): Pair<Float, Float>? = null
    open val trackDistance get() = true
    open val cityVolume get() = if (world.cfg.humans) 0.5f else 0.15f

    fun step(dt: Float, input: Input) {
        if (over) { input.drain(dt, strokes); return }
        time += dt
        stats.time += dt
        input.drain(dt, strokes)
        env.update(dt, camX, viewW, gusts = gustsOn)
        if (env.gustEvent) SoundEngine.play(Sfx.GUST)
        if (env.thunderEvent) SoundEngine.play(Sfx.THUNDER)
        env.updateDrops(dt, windForFx())
        update(dt, strokes)
        world.update(dt, camX, camX + viewW)

        // weather/time stats for achievements
        if (env.weather == Weather.RAIN || env.weather == Weather.STORM) stats.wetTime += dt
        if (env.weather == Weather.SNOW) stats.snowTime += dt
        if (env.phase == Phase.TRIAN) stats.trianTime += dt

        // trian's sun
        val sun = env.trianSun
        val c = catcher()
        if (sun != null && c != null && hypot(sun.x - c.first, sun.y - c.second) < Physics.TRIAN_RADIUS + 26f) {
            env.catchTrian()
            val first = !Save.trianUnlocked
            Save.trianUnlocked = true
            showBanner("triantime!", "some people are awake, some others aren't...")
            SoundEngine.play(Sfx.TRIAN)
            Haptics.trian()
            world.burst(c.first, c.second, 40, Color(0xFF5CE065), speed = 420f, life = 1.4f, size = 8f, gravity = 40f)
            if (first) grant("trian_found")
        }

        for (t in toasts) t.t -= dt
        toasts.removeAll { it.t <= 0 }
        if (bannerT > 0) { bannerT -= dt; if (bannerT <= 0) { banner = null; bannerSub = null } }

        achTimer -= dt
        if (achTimer <= 0) { achTimer = 0.5f; checkAchievements() }

        SoundEngine.city = cityVolume
        SoundEngine.rain = if (env.weather == Weather.RAIN || env.weather == Weather.STORM) 1f else 0f
        SoundEngine.mood = when (env.phase) { Phase.DAY -> 0; Phase.NIGHT -> 1; Phase.TRIAN -> 2 }
    }

    open val gustsOn get() = true
    open fun windForFx() = 0f

    protected abstract fun update(dt: Float, strokes: List<Input.Stroke>)

    fun render(v: View) {
        Art.sky(v, env, time)
        Art.farCity(v, env, env.weather == Weather.FOG)
        drawWorld(v)
        Art.particles(v, world)
        env.trianSun?.let { Art.trianSun(v, it, time) }
        Art.weatherFront(v, env)
        drawOverlay(v)
    }

    protected open fun drawWorld(v: View) {
        Art.buildings(v, world, env)
        Art.street(v, env)
        Art.poles(v, world, env, null)
        Art.humans(v, world, env)
        Art.planes(v, world, env)
        drawActors(v)
    }

    protected abstract fun drawActors(v: View)
    protected open fun drawOverlay(v: View) {}

    fun showBanner(title: String, sub: String? = null, secs: Float = 3.5f) {
        banner = title; bannerSub = sub; bannerT = secs
    }

    fun grant(id: String) {
        if (!Save.grantAchievement(id)) return
        val a = Catalog.achievement(id) ?: return
        val skins = Catalog.unlockedSkinsFor(id)
        toasts += Toast(a.name, if (skins.isEmpty()) a.desc else "unlocked: " + skins.joinToString { it.name }, trian = a.trian)
        SoundEngine.play(Sfx.UNLOCK)
    }

    protected fun finish(title: String, reason: String) {
        if (over) return
        over = true
        overTitle = title
        overReason = reason
        onFinish()
        checkAchievements()
        newBest = Save.submit(modeId, score, env.isTrianTime())
        afterSubmit()
        Save.addStat("distance", stats.distance)
        Save.addStat("slings", stats.slings.toFloat())
        Save.addStat("runs", 1f)
        env.persist()
        SoundEngine.wind = 0f; SoundEngine.engine = 0f
    }

    /** quit from the pause menu: still counts the run */
    fun quit() { if (!over) finish("run ended", "you stopped the wind") }

    protected open fun onFinish() {}
    protected open fun afterSubmit() {}

    protected open fun checkAchievements() {
        val total = Save.stat("distance") + stats.distance
        if (total >= 10_000f) grant("total10k")
        if (stats.hooks > 0) grant("hook")
        if (stats.slings > 0) grant("sling")
        if (Save.stat("slings") + stats.slings >= 25) grant("sling25")
        if (stats.slings >= 3) grant("chain3")
        if (stats.wetTime >= 45f) grant("storm")
        if (stats.snowTime >= 45f) grant("snow")
        if (stats.nightDist >= 200f) grant("night")
        if (Save.trianUnlocked) {
            if (stats.trianDist >= 300f) grant("trian_fly")
            if (stats.trianSlings > 0) grant("trian_sling")
            if (stats.trianTime >= 90f && trackDistance) grant("trian_leaf")
            if (stats.trianCaught >= 3) grant("trian_bird")
            if (stats.trianPhotos >= 2) grant("trian_photo")
        }
    }
}

/**
 * turns finger strokes into wind for one bag, and handles hooking onto lamps and the slingshot.
 * shared by every mode where you are the wind.
 */
class Pilot(val bag: Bag) {
    val wind = Wind()
    var erratic = 0f
    private var lastDir = 0f
    private var lastDirTime = -10f
    private var clock = 0f
    private val used = HashSet<Long>()
    var hookedEvent = false
    var slingEvent = false
    var releasedEvent = false
    var nearPole: Pole? = null

    /** feed this pilot's strokes. gain lets party modes weaken or strengthen a player. */
    fun steer(dt: Float, strokes: List<Input.Stroke>, gain: Float = 1f, trackErratic: Boolean = true) {
        clock += dt
        val g = Physics.SWIPE_GAIN * Save.sensitivity * gain
        for (s in strokes) {
            val d = hypot(s.frameX, s.frameY)
            if (d > 0.01f && d / dt.coerceAtLeast(0.001f) >= Physics.SWIPE_MIN_SPEED) {
                wind.push(s.frameX, s.frameY, g)
                if (trackErratic && d > 6f) {
                    val a = atan2(s.frameY, s.frameX)
                    if (clock - lastDirTime < Physics.ERRATIC_SWIPE_WINDOW) {
                        var diff = abs(a - lastDir)
                        if (diff > Math.PI) diff = (2 * Math.PI - diff).toFloat()
                        erratic += (diff / Math.PI.toFloat()) * (d / 1000f) * Physics.ERRATIC_PER_TURN
                    }
                    lastDir = a; lastDirTime = clock
                }
            }
            // hooked: one clear stroke decides what happens
            if (bag.hooked != null && s.id !in used && hypot(s.totalX, s.totalY) > 70f) {
                used += s.id
                val forward = s.totalX > 0 && s.totalX > abs(s.totalY) * 0.7f
                if (forward) slingshot(s.totalX, s.totalY) else {
                    val m = hypot(s.totalX, s.totalY)
                    bag.release(s.totalX / m * Physics.UNHOOK_NUDGE, s.totalY / m * Physics.UNHOOK_NUDGE)
                    releasedEvent = true
                }
            }
            if (!s.down) used -= s.id
        }
    }

    private fun slingshot(dx: Float, dy: Float) {
        val m = hypot(dx, dy)
        var nx = dx / m; var ny = dy / m - Physics.SLINGSHOT_LIFT
        val n = hypot(nx, ny); nx /= n; ny /= n
        bag.release(nx * Physics.SLINGSHOT_SPEED, ny * Physics.SLINGSHOT_SPEED)
        wind.x = nx * Physics.SLINGSHOT_WIND; wind.y = ny * Physics.SLINGSHOT_WIND * 0.5f
        slingEvent = true
    }

    fun update(dt: Float, world: World, env: Env, anyFingerDown: Boolean, breeze: Float = Physics.AMBIENT_BREEZE,
               hooks: Boolean = true, extraX: Float = 0f, extraY: Float = 0f) {
        hookedEvent = false; slingEvent = false; releasedEvent = false
        wind.fade(dt, anyFingerDown)
        erratic = (erratic - Physics.ERRATIC_DECAY * dt).coerceAtLeast(0f)
        if (bag.hooked != null) {
            bag.hang(dt, wind.x + env.gustX)
            if (bag.hookTime > Physics.HOOK_TIMEOUT) { bag.release(200f, -120f); releasedEvent = true }
        } else {
            bag.fly(dt, wind.x + breeze + env.gustX + extraX, wind.y + env.gustY + extraY, env.extraGravity)
            val sp = bag.speed
            if (sp > Physics.ERRATIC_CALM_SPEED) erratic += (sp - Physics.ERRATIC_CALM_SPEED) * Physics.ERRATIC_PER_SPEED * dt
            nearPole = if (hooks) world.nearestPole(bag.x, bag.y, Physics.HOOK_RADIUS * 2.2f) else null
            if (hooks) {
                val p = world.nearestPole(bag.x, bag.y, Physics.HOOK_RADIUS)
                if (p != null && sp < Physics.HOOK_MAX_SPEED) {
                    bag.hookOnto(p)
                    hookedEvent = true
                    wind.x *= 0.3f; wind.y *= 0.3f
                }
            }
        }
    }
}
