package app.thewind.modes

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import app.thewind.audio.Haptics
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.data.Save
import app.thewind.data.SkinKind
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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * human mode: you're a human with a phone. swipe to move the camera frame, keep the bag in it
 * long enough and the photo snaps and gets posted. likes keep your battery alive (somehow).
 */
class HumanSession(weather: Weather) : Session("human", weather) {
    override val world = World(WorldCfg(planes = true, hotelChance = 0.15f), Random.nextLong())
    private val me = Catalog.human()
    private val rng = Random(Random.nextLong())
    private val bag = Bag(500f, 380f, Catalog.skins.filter { it.kind == SkinKind.BAG && !it.trian }.random())
    private var bagWindX = 120f
    private var bagWindY = -60f
    private var bagWindT = 0f
    private var humanX = 200f

    // the viewfinder, in screen-relative world units (0..viewW, 0..VIEW_H)
    private var fx = 700f
    private var fy = 300f
    private val frameWind = Wind()
    private var hold = 0f
    private var flash = 0f
    private var cooldown = 0f
    private var battery = 100f
    private val feed = ArrayList<Pair<String, Float>>()   // floating "+123 likes"

    override val score get() = stats.likes
    override val scoreText get() = "${stats.likes} likes"
    override val hudExtra get() = "${stats.photos} posts"
    override val meter get() = "battery" to (battery / 100f).coerceIn(0f, 1f)
    override fun windForFx() = bagWindX
    /** point your camera at anything rare in the sky and you've got it */
    override fun catcher() = (camX + fx) to fy
    override val trackDistance get() = false

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        val g = Physics.FRAME_SWIPE_GAIN * Save.sensitivity
        for (s in strokes) if (hypot(s.frameX, s.frameY) / dt.coerceAtLeast(0.001f) > Physics.SWIPE_MIN_SPEED * 0.5f) frameWind.push(s.frameX, s.frameY, g)
        frameWind.fade(dt, strokes.any { it.down })
        fx += frameWind.x * dt * Physics.FRAME_DRAG * 0.5f
        fy += frameWind.y * dt * Physics.FRAME_DRAG * 0.5f
        fx = fx.coerceIn(Physics.FRAME_W / 2, viewW - Physics.FRAME_W / 2)
        fy = fy.coerceIn(Physics.FRAME_H / 2, Physics.GROUND_Y - Physics.FRAME_H / 2)

        // the bag does its own thing
        bagWindT -= dt
        if (bagWindT <= 0) {
            bagWindT = 0.8f + rng.nextFloat() * 1.6f
            bagWindX = 40f + rng.nextFloat() * 260f
            bagWindY = -220f + rng.nextFloat() * 260f
            if (bag.y > 640f) bagWindY -= 200f
            if (bag.y < 200f) bagWindY += 150f
        }
        bag.fly(dt, bagWindX + env.gustX, bagWindY + env.gustY, env.extraGravity * 0.4f)
        if (bag.y > Physics.GROUND_Y - 40f) { bag.y = Physics.GROUND_Y - 40f; bag.vy = -300f }
        if (bag.y < 60f) { bag.y = 60f; bag.vy = 100f }

        // you walk after it, the camera keeps you both in view
        humanX += ((bag.x - 380f) - humanX).coerceIn(-140f, 140f) * dt * 1.4f
        val target = (humanX + bag.x) / 2 - viewW * 0.45f
        camX += (target - camX) * (1f - kotlin.math.exp(-2.5f * dt))

        // framing
        val sx = bag.x - camX
        val inFrame = abs(sx - fx) < Physics.FRAME_W / 2 - 10f && abs(bag.y - fy) < Physics.FRAME_H / 2 - 10f
        if (cooldown > 0) cooldown -= dt
        hold = if (inFrame && cooldown <= 0) hold + dt else (hold - dt * 2f).coerceAtLeast(0f)
        if (hold >= Physics.SNAP_HOLD) snap(sx)
        flash = (flash - dt * 3f).coerceAtLeast(0f)

        battery -= Physics.BATTERY_DRAIN * dt
        for (i in feed.indices) feed[i] = feed[i].first to feed[i].second - dt
        feed.removeAll { it.second <= 0 }
        if (battery <= 0) { battery = 0f; SoundEngine.play(Sfx.OVER); Haptics.fail(); finish("phone died", "no battery, no posts") }
        SoundEngine.wind = (hypot(bagWindX, bagWindY) / 900f).coerceIn(0f, 0.6f)
        SoundEngine.engine = 0f
    }

    private fun snap(sx: Float) {
        hold = 0f; cooldown = 1.1f; flash = 1f
        val centered = 1f - (hypot(sx - fx, bag.y - fy) / (Physics.FRAME_W / 2)).coerceIn(0f, 1f)
        val trian = env.phase == Phase.TRIAN
        var likes = 40 + (centered * 160).toInt() + rng.nextInt(40) + stats.photos * 6
        if (env.weather != Weather.CLEAR) likes += 25               // moody weather does numbers
        if (trian) likes = (likes * 1.5f).toInt()                    // green filter goes viral
        stats.likes += likes
        stats.photos++
        if (trian) stats.trianPhotos++
        battery = (battery + Physics.BATTERY_PER_PHOTO).coerceAtMost(100f)
        feed += "+$likes likes" to 1.6f
        SoundEngine.play(Sfx.SHUTTER); Haptics.catch()
        // the bag gets spooked by the flash and blows off somewhere
        bagWindX = 300f + rng.nextFloat() * 250f
        bagWindY = -250f + rng.nextFloat() * 400f
        bagWindT = 1.2f
    }

    override fun checkAchievements() {
        super.checkAchievements()
        if (stats.photos >= 5) grant("photo5")
        if (stats.likes >= 1000) grant("likes1k")
    }

    override fun drawActors(v: View) {
        Art.bag(v, bag.x, bag.y, bag.rot, bag.squish, bag.skin, Physics.BAG_RADIUS, time = time)
        Art.human(v, humanX, me, time, true, Offset(fx * v.s, fy * v.s))
    }

    override fun drawOverlay(v: View) = with(v.scope) {
        val l = (fx - Physics.FRAME_W / 2) * v.s
        val t = (fy - Physics.FRAME_H / 2) * v.s
        val w = Physics.FRAME_W * v.s
        val h = Physics.FRAME_H * v.s
        val k = (hold / Physics.SNAP_HOLD).coerceIn(0f, 1f)
        val col = if (k > 0) Color(0xFF8BE0A4) else Color.White
        // viewfinder corners
        val c = 34f * v.s
        val sw = 5f * v.s
        for ((ox, oy, dx, dy) in listOf(
            arrayOf(l, t, 1f, 1f), arrayOf(l + w, t, -1f, 1f), arrayOf(l, t + h, 1f, -1f), arrayOf(l + w, t + h, -1f, -1f))) {
            drawLine(col, Offset(ox, oy), Offset(ox + c * dx, oy), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(col, Offset(ox, oy), Offset(ox, oy + c * dy), strokeWidth = sw, cap = StrokeCap.Round)
        }
        drawCircle(col.copy(alpha = 0.6f), 6f * v.s, Offset(l + w / 2, t + h / 2))
        if (k > 0) drawArc(Color(0xFF8BE0A4), -90f, 360f * k, false, Offset(l + w / 2 - 26f * v.s, t + h / 2 - 26f * v.s),
            Size(52f * v.s, 52f * v.s), style = Stroke(6f * v.s, cap = StrokeCap.Round))
        drawRoundRect(Color.Black.copy(alpha = 0.25f), Offset(l + 10f * v.s, t + 10f * v.s), Size(56f * v.s, 22f * v.s), CornerRadius(6f * v.s))
        drawCircle(Color.Red, 5f * v.s, Offset(l + 22f * v.s, t + 21f * v.s))
        if (flash > 0) drawRect(Color.White.copy(alpha = flash * 0.8f), size = size)
        feed.forEachIndexed { i, (txt, life) ->
            Art.label(v, txt, Offset(l + w / 2, t - (30f + (1.6f - life) * 80f + i * 34f) * v.s), Color(0xFFFF8FB1).copy(alpha = (life / 1.6f).coerceIn(0f, 1f)), 28f)
        }
    }
}
