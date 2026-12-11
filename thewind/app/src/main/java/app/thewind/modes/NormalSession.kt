package app.thewind.modes

import androidx.compose.ui.graphics.Color
import app.thewind.audio.Haptics
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.data.Save
import app.thewind.game.Art
import app.thewind.game.Bag
import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.Pilot
import app.thewind.game.Session
import app.thewind.game.View
import app.thewind.game.World
import app.thewind.game.WorldCfg
import app.thewind.sky.Phase
import app.thewind.sky.Weather
import kotlin.random.Random

/**
 * normal/daily/story: the city, buildings just bounce you. free roam: open sky with lamps hanging from heaven
 * (the humans get disturbed), and don't go up where the planes are.
 * also runs the daily challenge (fixed seed + a modifier) and free roam (no fail state).
 */
open class NormalSession(
    modeId: String,
    weather: Weather,
    seed: Long = Random.nextLong(),
    cfg: WorldCfg = WorldCfg(),
    val freeRoam: Boolean = false,
    bagRadius: Float = Physics.BAG_RADIUS,
    val ghostKey: String? = modeId,
    val target: Int = 0,
    /** endless sky: no city, lamps hang from heaven, falling into the clouds ends the run */
    val sky: Boolean = false,
) : Session(modeId, weather) {
    override val world = World(cfg, seed)
    val bag = Bag(300f, 420f, Catalog.bag()).also { it.radius = bagRadius }
    val pilot = Pilot(bag)
    private val trail = Catalog.trail()
    protected var lastX = bag.x
    private var danger = 0f
    private var bumpCool = 0f

    // ghost: x,y pairs sampled at 30 hz
    private val ghost = ghostKey?.let { Save.loadGhost(it) }
    private var rec = FloatArray(4096)
    private var recN = 0
    private var recT = 0f

    init {
        pilot.wind.x = 180f; pilot.wind.y = -80f
        camX = bag.x - 600f
    }

    /** where the camera's left edge wants to be */
    protected open fun cameraTarget() = bag.x - viewW * Physics.CAMERA_LEAD

    override val score get() = stats.distance.toInt()
    override val scoreText get() = "${score} m"
    override val hudExtra: String? get() = if (target > 0) "target ${target} m" else null
    override fun catcher(): Pair<Float, Float>? = bag.x to bag.y
    override fun windForFx() = pilot.wind.x

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        pilot.steer(dt, strokes)
        pilot.update(dt, world, env, strokes.any { it.down })
        if (pilot.hookedEvent) {
            stats.hooks++
            SoundEngine.play(Sfx.HOOK); Haptics.hook()
            world.burst(bag.x, bag.y, 8, Color.White.copy(alpha = 0.8f), speed = 120f, life = 0.5f, size = 4f, gravity = 0f)
        }
        if (pilot.slingEvent) {
            stats.slings++
            if (env.phase == Phase.TRIAN) stats.trianSlings++
            SoundEngine.play(Sfx.SLING); Haptics.sling()
            world.burst(bag.x, bag.y, 18, Color(0xFFBFE6FF), speed = 380f, life = 0.6f, size = 5f, gravity = 0f)
            showBanner("slingshot!", null, 1.2f)
        }

        // camera: the bag leads, the city follows
        val target = cameraTarget()
        camX += (target - camX) * (1f - kotlin.math.exp(-Physics.CAMERA_FOLLOW * dt))

        // distance only counts forward
        if (bag.x > lastX) {
            val d = (bag.x - lastX) * Physics.SCORE_PER_UNIT
            stats.distance += d
            when (env.phase) {
                Phase.NIGHT -> stats.nightDist += d
                Phase.TRIAN -> stats.trianDist += d
                else -> {}
            }
            lastX = bag.x
        }

        // ghost recording
        recT += dt
        while (recT >= 1f / 30f) {
            recT -= 1f / 30f
            if (recN + 2 > rec.size && rec.size < 60_000) rec = rec.copyOf(rec.size * 2)
            if (recN + 2 <= rec.size) { rec[recN++] = bag.x; rec[recN++] = bag.y }
        }

        // sound
        SoundEngine.wind = (pilot.wind.strength / 700f + bag.speed / 2200f).coerceIn(0f, 1f)
        danger = if (freeRoam || !world.cfg.planes) 0f else ((Physics.CEILING_WARN_Y - bag.y) / (Physics.CEILING_WARN_Y - Physics.CEILING_DEATH_Y)).coerceIn(0f, 1f)
        val planeNear = world.planes.any { kotlin.math.abs(it.x - bag.x) < 900f }
        SoundEngine.engine = if (freeRoam || !world.cfg.planes) 0f else maxOf(danger, if (planeNear) 0.25f else 0f)

        if (target > 0 && score >= this.target && !stats.dailyTarget) {
            stats.dailyTarget = true
            showBanner("target reached!", "keep going for a better score", 2.5f)
            SoundEngine.play(Sfx.CHECKPOINT)
        }

        // buildings are solid but they don't end the run: you just bump off
        if (bumpCool > 0) bumpCool -= dt
        if (bag.hooked == null) world.bounceOffBuildings(bag)?.let {
            if (bumpCool <= 0) {
                bumpCool = 0.35f
                pilot.wind.x *= 0.3f; pilot.wind.y *= 0.3f
                SoundEngine.play(Sfx.TICK); Haptics.tick()
                world.burst(bag.x, bag.y, 6, Color.White.copy(alpha = 0.7f), speed = 120f, life = 0.4f, size = 4f, gravity = 0f)
            }
        }

        // the edges of the world
        if (sky) {
            if (bag.y < Physics.SKY_CEILING_Y) { bag.y = Physics.SKY_CEILING_Y; bag.vy = kotlin.math.abs(bag.vy) * 0.4f + 40f; pilot.wind.y = maxOf(pilot.wind.y, 0f) }
            if (freeRoam) {
                val floor = Physics.SKY_FLOOR_Y - 90f
                if (bag.y > floor) { bag.y = floor; bag.vy = -kotlin.math.abs(bag.vy) * 0.5f - 60f; pilot.wind.y = minOf(pilot.wind.y, 0f) }
            } else if (bag.y - bag.radius > Physics.SKY_FLOOR_Y) crash("fell", "the bag sank into the clouds")
            return
        }
        if (freeRoam) {
            if (bag.y > Physics.GROUND_Y - bag.radius) {
                bag.y = Physics.GROUND_Y - bag.radius
                bag.vy = -kotlin.math.abs(bag.vy) * 0.5f - 160f
                pilot.wind.y = minOf(pilot.wind.y, -120f)
            }
            if (bag.y < bag.radius + 30f) { bag.y = bag.radius + 30f; bag.vy = kotlin.math.abs(bag.vy) * 0.3f }
            return
        }
        when {
            bag.y + bag.radius * 0.7f >= Physics.GROUND_Y -> crash("splat", "the bag touched the ground")
            bag.y <= Physics.CEILING_DEATH_Y -> crash("whoosh", "sucked into a plane engine")
        }
    }

    /** something ended the flight. story mode overrides this to respawn at a checkpoint */
    protected open fun crash(title: String, why: String) {
        SoundEngine.play(Sfx.OVER); Haptics.fail()
        world.burst(bag.x, bag.y, 24, bag.skin.body, speed = 300f, life = 1f, size = 6f)
        bag.alive = false
        finish(title, why)
    }

    override fun onFinish() {
        if (modeId == "normal") grant("first_flight")
        if (stats.dailyTarget) grant("daily")
    }

    override fun afterSubmit() {
        if (newBest && ghostKey != null && recN > 60) Save.saveGhost(ghostKey, rec.copyOf(recN))
    }

    override fun checkAchievements() {
        super.checkAchievements()
        if (modeId == "normal" || modeId == "daily") {
            if (stats.distance >= 100f) grant("m100")
            if (stats.distance >= 500f) grant("m500")
            if (stats.distance >= 1500f) grant("m1500")
            if (stats.time >= 120f) grant("calm")
        }
        if (freeRoam && stats.time >= 180f) grant("freeroam")
    }

    override fun drawActors(v: View) {
        if (ghost != null && !freeRoam) {
            val i = ((time * 30f).toInt() * 2).coerceAtMost(ghost.size - 2)
            if (i >= 0) Art.ghost(v, ghost[i], ghost[i + 1], bag.skin)
        }
        Art.trail(v, bag, trail)
        if (bag.alive) Art.bag(v, bag.x, bag.y, bag.rot, bag.squish, bag.skin, bag.radius, time = time)
    }

    protected open fun drawStoryBits(v: View) {}

    override val cityVisible get() = !sky

    override fun drawWorld(v: View) {
        if (sky) {
            Art.heaven(v, env)
            Art.poles(v, world, env, if (bag.hooked == null) pilot.nearPole else null)
            drawActors(v)
            Art.cloudSea(v, env, time)
            return
        }
        Art.buildings(v, world, env)
        Art.street(v, env)
        Art.poles(v, world, env, if (bag.hooked == null) pilot.nearPole else null)
        Art.humans(v, world, env)
        Art.planes(v, world, env)
        drawActors(v)
    }

    override fun drawOverlay(v: View) {
        drawStoryBits(v)
        Art.dangerTop(v, danger)
        if (bag.hooked != null && bag.hookTime < 2.5f)
            Art.label(v, "swipe forward to slingshot", androidx.compose.ui.geometry.Offset((bag.x - v.camX) * v.s, (bag.y + 70f) * v.s),
                sizeUnits = 22f, bg = Color.Black.copy(alpha = 0.35f))
    }
}
