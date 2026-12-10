package app.thewind.modes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import app.thewind.audio.Haptics
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.data.Skin
import app.thewind.game.Art
import app.thewind.game.Bag
import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.Session
import app.thewind.game.View
import app.thewind.game.Wind
import app.thewind.game.World
import app.thewind.game.WorldCfg
import app.thewind.sky.Phase
import app.thewind.sky.Weather
import kotlin.math.hypot
import kotlin.random.Random

/**
 * bird mode: you're a bird now. swipe to fly, snatch plastic bags out of the air.
 * every catch spawns a new bag. a bag hitting the street or drifting away costs a life.
 */
class BirdSession(weather: Weather) : Session("bird", weather) {
    override val world = World(WorldCfg(humans = true, planes = false, hotelChance = 0.1f), Random.nextLong())
    private val skin = Catalog.bird()
    private var x = 300f
    private var y = 400f
    private var vx = 120f
    private var vy = 0f
    private val wind = Wind()
    private var lives = Physics.BIRD_LIVES
    private var carry: Skin? = null
    private var carryT = 0f
    private val rng = Random(Random.nextLong())

    // the bag currently up for grabs, drifting on its own little breeze
    private var bag = spawnBag()
    private var bagWindX = 0f
    private var bagWindY = 0f
    private var bagWindT = 0f

    override val score get() = stats.caught
    override val scoreText get() = "${stats.caught} bags"
    override val hudExtra get() = "lives " + "o".repeat(lives) + "-".repeat((Physics.BIRD_LIVES - lives).coerceAtLeast(0))
    override fun catcher() = x to y
    override fun windForFx() = wind.x
    override val trackDistance get() = false

    private fun spawnBag(): Bag {
        val skins = Catalog.skins.filter { it.kind == app.thewind.data.SkinKind.BAG && !it.trian }
        val b = Bag(camX + viewW * (0.75f + rng.nextFloat() * 0.2f), 180f + rng.nextFloat() * 380f, skins[rng.nextInt(skins.size)])
        b.vx = -60f + rng.nextFloat() * 120f
        return b
    }

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        val g = Physics.BIRD_SWIPE_GAIN * app.thewind.data.Save.sensitivity
        for (s in strokes) if (hypot(s.frameX, s.frameY) / dt.coerceAtLeast(0.001f) > Physics.SWIPE_MIN_SPEED) wind.push(s.frameX, s.frameY, g)
        wind.fade(dt, strokes.any { it.down })

        // birds steer: they chase the wind much harder than a bag does
        vx += ((wind.x + 80f + env.gustX * 0.4f) - vx) * Physics.BIRD_DRAG * dt
        vy += ((wind.y + env.gustY * 0.4f) - vy) * Physics.BIRD_DRAG * dt + (Physics.BIRD_GRAVITY + env.extraGravity * 0.3f) * dt
        val sp = hypot(vx, vy)
        if (sp > Physics.BIRD_MAX_SPEED) { vx *= Physics.BIRD_MAX_SPEED / sp; vy *= Physics.BIRD_MAX_SPEED / sp }
        x += vx * dt; y += vy * dt
        if (y > Physics.GROUND_Y - 40f) { y = Physics.GROUND_Y - 40f; vy = -kotlin.math.abs(vy) * 0.4f - 60f }
        if (y < 40f) { y = 40f; vy = kotlin.math.abs(vy) * 0.3f }
        // buildings are just scenery for a bird, it flies around... mostly. a bonk costs speed
        world.hitBuilding(x, y, 22f)?.let { vx = -kotlin.math.abs(vx) * 0.4f - 100f; wind.x = 0f }

        val target = x - viewW * 0.4f
        camX += (target - camX) * (1f - kotlin.math.exp(-3f * dt))

        // the free bag wanders on a breeze of its own
        bagWindT -= dt
        if (bagWindT <= 0) {
            bagWindT = 1f + rng.nextFloat() * 1.5f
            bagWindX = -80f + rng.nextFloat() * 260f
            bagWindY = -170f + rng.nextFloat() * 220f
            // keep it roughly on screen and not glued to the street
            if (bag.y > 650f) bagWindY -= 160f
            if (bag.x > camX + viewW * 0.95f) bagWindX -= 200f
        }
        bag.fly(dt, bagWindX + env.gustX, bagWindY + env.gustY, env.extraGravity * 0.5f)

        if (hypot(bag.x - x, bag.y - y) < Physics.BIRD_CATCH_RADIUS) {
            stats.caught++
            if (env.phase == Phase.TRIAN) stats.trianCaught++
            carry = bag.skin; carryT = 1.2f
            SoundEngine.play(Sfx.CATCH); Haptics.catch()
            world.burst(bag.x, bag.y, 14, Color.White, speed = 220f, life = 0.6f, size = 5f, gravity = 0f)
            bag = spawnBag()
        } else if (bag.y > Physics.GROUND_Y - 10f || bag.x < camX - 300f || bag.x > camX + viewW + 900f) {
            lives--
            SoundEngine.play(Sfx.OVER); Haptics.fail()
            showBanner(if (bag.y > Physics.GROUND_Y - 10f) "it landed" else "it got away", "lives left: $lives", 1.6f)
            if (lives <= 0) { finish("out of lives", "too many bags got away"); return }
            bag = spawnBag()
        }
        if (carryT > 0) { carryT -= dt; if (carryT <= 0) carry = null }
        SoundEngine.wind = (wind.strength / 900f + sp / 2500f).coerceIn(0f, 1f)
        SoundEngine.engine = 0f
    }

    override fun checkAchievements() {
        super.checkAchievements()
        if (stats.caught >= 5) grant("bird5")
        if (stats.caught >= 20) grant("bird20")
    }

    override fun drawActors(v: View) {
        Art.bag(v, bag.x, bag.y, bag.rot, bag.squish, bag.skin, Physics.BAG_RADIUS, time = time)
        // a pointer when the bag is off screen
        if (bag.x > camX + v.viewW) Art.label(v, ">", Offset(v.scope.size.width - 30f * v.s, bag.y * v.s), sizeUnits = 40f)
        Art.bird(v, x, y, vx, vy, skin, time, carry)
    }
}
