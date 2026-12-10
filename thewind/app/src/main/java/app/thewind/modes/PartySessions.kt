package app.thewind.modes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import app.thewind.audio.Haptics
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Skin
import app.thewind.data.SkinKind
import app.thewind.game.Art
import app.thewind.game.Bag
import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.Pilot
import app.thewind.game.Session
import app.thewind.game.View
import app.thewind.game.Wind
import app.thewind.game.World
import app.thewind.game.WorldCfg
import app.thewind.sky.Weather
import kotlin.math.hypot
import kotlin.random.Random

val playerColors = listOf(Color(0xFFFF6B6B), Color(0xFF5CB8FF), Color(0xFFFFD23F), Color(0xFFB07CFF))

/** paper bags, one tint per player */
fun paperBag(i: Int): Skin = Skin("p$i", SkinKind.BAG, "p${i + 1}", playerColors[i].copy(alpha = 1f).let {
    androidx.compose.ui.graphics.lerp(Color(0xFFC79A63), it, 0.55f)
}, playerColors[i], print = 0)

private fun lanesOverlay(v: View, n: Int, top: Float) = with(v.scope) {
    val w = size.width / n
    for (i in 0 until n) {
        drawRect(playerColors[i].copy(alpha = 0.10f), Offset(i * w, size.height * top), Size(w, size.height * (1 - top)))
        Art.label(v, "p${i + 1}", Offset(i * w + w / 2, size.height - 26f * v.s), playerColors[i], 26f)
    }
}

/**
 * multiplayer: everyone gets a paper bag and a strip of the screen. every swipe feeds one shared
 * wind (everyone's bag feels it) plus a little push for your own bag. last bag flying wins.
 */
class MultiSession(weather: Weather, val n: Int) : Session("multi", weather) {
    override val world = World(WorldCfg(humans = false, planes = false), Random.nextLong())
    private val shared = Wind()
    private val bags = List(n) { Bag(300f + it * 30f, 300f + it * 90f, paperBag(it)) }
    private val pilots = bags.map { Pilot(it) }
    private val drag = List(n) { 0.9f + it * 0.07f }
    private val mine = Array(n) { ArrayList<Input.Stroke>() }
    private var winner = -1
    private var lead = 300f
    private val startX = 300f

    override val score get() = ((lead - startX) * Physics.SCORE_PER_UNIT).toInt()
    override val scoreText get() = "$score m"
    override val hudExtra get() = "${bags.count { it.alive }} of $n flying"
    override fun catcher() = bags.firstOrNull { it.alive }?.let { it.x to it.y }
    override fun windForFx() = shared.x

    init { shared.x = 160f; shared.y = -60f; camX = -300f }

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        mine.forEach { it.clear() }
        for (s in strokes) mine[(s.startFracX * n).toInt().coerceIn(0, n - 1)] += s
        val g = Physics.SWIPE_GAIN * app.thewind.data.Save.sensitivity
        for (s in strokes) if (hypot(s.frameX, s.frameY) / dt.coerceAtLeast(0.001f) > Physics.SWIPE_MIN_SPEED)
            shared.push(s.frameX, s.frameY, g * Physics.PARTY_SHARED_WEIGHT)
        shared.fade(dt, strokes.any { it.down })

        for (i in 0 until n) {
            val b = bags[i]
            if (!b.alive) continue
            pilots[i].steer(dt, mine[i], gain = Physics.PARTY_PERSONAL_WEIGHT, trackErratic = false)
            pilots[i].update(dt, world, env, mine[i].any { it.down }, extraX = shared.x, extraY = shared.y)
            if (pilots[i].slingEvent) { stats.slings++; SoundEngine.play(Sfx.SLING); Haptics.sling() }
            if (pilots[i].hookedEvent) { stats.hooks++; SoundEngine.play(Sfx.HOOK) }
            // little differences in drag make the bags drift apart
            b.vx *= 1f - (drag[i] - 1f) * dt
            val dead = when {
                b.y + b.radius * 0.7f >= Physics.GROUND_Y -> "hit the street"
                b.y < Physics.CEILING_DEATH_Y -> "flew off into the sky"
                b.x < camX - 60f -> "got left behind"
                world.hitBuilding(b.x, b.y, b.radius * 0.72f) != null -> "hit a building"
                else -> null
            }
            if (dead != null) {
                b.alive = false
                world.burst(b.x.coerceAtLeast(camX + 20f), b.y.coerceIn(20f, Physics.GROUND_Y), 20, b.skin.body)
                SoundEngine.play(Sfx.OVER); Haptics.fail()
                showBanner("p${i + 1} is out", dead, 1.8f)
            }
        }
        val alive = bags.filter { it.alive }
        if (alive.isNotEmpty()) {
            val front = alive.maxOf { it.x }
            if (front > lead) { stats.distance += (front - lead) * Physics.SCORE_PER_UNIT; lead = front }
            val target = front - viewW * 0.55f
            camX += (target - camX) * (1f - kotlin.math.exp(-2f * dt))
        }
        SoundEngine.wind = (shared.strength / 700f).coerceIn(0f, 1f)
        if (alive.size <= 1) {
            winner = if (alive.size == 1) bags.indexOf(alive[0]) else -1
            if (winner >= 0) SoundEngine.play(Sfx.UNLOCK)
            finish(if (winner >= 0) "p${winner + 1} wins!" else "everyone's down", "the city is a little messier now")
        }
    }

    override fun onFinish() = grant("party")

    override fun drawActors(v: View) {
        for ((i, b) in bags.withIndex()) if (b.alive) {
            Art.bag(v, b.x, b.y, b.rot, b.squish, b.skin, b.radius, time = time)
            Art.label(v, "p${i + 1}", Offset((b.x - v.camX) * v.s, (b.y - 62f) * v.s), playerColors[i], 22f)
        }
    }

    override fun drawOverlay(v: View) = lanesOverlay(v, n, 0.8f)
}

/**
 * bag party: one player is the manager and owns the big wind (swipe in the top part of the screen),
 * everyone else steers their own bag in their strip below. bags drift on their own when it's calm.
 * grab the floating stars, most stars after 90 seconds wins.
 */
class BagPartySession(weather: Weather, val n: Int) : Session("party", weather) {
    override val world = World(WorldCfg(buildings = false, humans = false, planes = false, poleSpacing = 0.8f), Random.nextLong())
    private val manager = Wind()
    private val bags = List(n) { Bag(500f + it * 60f, 300f + it * 80f, paperBag(it)) }
    private val pilots = bags.map { Pilot(it) }
    private val starsGot = IntArray(n)
    private val wanderX = FloatArray(n)
    private val wanderY = FloatArray(n)
    private val wanderT = FloatArray(n)
    private val safe = FloatArray(n)
    private val mine = Array(n) { ArrayList<Input.Stroke>() }
    private val rng = Random(Random.nextLong())
    private class Star(var x: Float, var y: Float, var t: Float)
    private val stars = ArrayList<Star>()
    private val managerZone = 0.3f

    override val score get() = starsGot.maxOrNull() ?: 0
    override val scoreText get() = "${(Physics.PARTY_ROUND_SECONDS - time).coerceAtLeast(0f).toInt()} s"
    override val hudExtra get() = (0 until n).joinToString("  ") { "p${it + 1}: ${starsGot[it]}" }
    override fun catcher() = bags[0].x to bags[0].y
    override fun windForFx() = manager.x

    init { camX = 0f }

    private fun spawnStar() {
        stars += Star(camX + viewW * (0.3f + rng.nextFloat() * 0.8f), 160f + rng.nextFloat() * 520f, rng.nextFloat() * 6f)
    }

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        mine.forEach { it.clear() }
        val g = Physics.SWIPE_GAIN * app.thewind.data.Save.sensitivity
        for (s in strokes) {
            if (s.startFracY < managerZone) {
                if (hypot(s.frameX, s.frameY) / dt.coerceAtLeast(0.001f) > Physics.SWIPE_MIN_SPEED) manager.push(s.frameX, s.frameY, g * Physics.MANAGER_GAIN)
            } else mine[(s.startFracX * n).toInt().coerceIn(0, n - 1)] += s
        }
        manager.fade(dt, strokes.any { it.down && it.startFracY < managerZone })
        val calm = (1f - manager.strength / Physics.PARTY_LIGHT_WIND).coerceIn(0f, 1f)

        val centerX = bags.map { it.x }.average().toFloat()
        for (i in 0 until n) {
            val b = bags[i]
            wanderT[i] -= dt
            if (wanderT[i] <= 0) {
                wanderT[i] = 1f + rng.nextFloat() * 1.5f
                val a = rng.nextFloat() * 6.283f
                wanderX[i] = kotlin.math.cos(a) * Physics.PARTY_WANDER
                wanderY[i] = kotlin.math.sin(a) * Physics.PARTY_WANDER - 40f
            }
            // stragglers get a friendly push so nobody falls off screen
            val catchUp = ((centerX - b.x) * 0.25f).coerceIn(-200f, 200f)
            pilots[i].steer(dt, mine[i], gain = 0.55f, trackErratic = false)
            pilots[i].update(dt, world, env, mine[i].any { it.down }, breeze = 50f,
                extraX = manager.x + wanderX[i] * calm + catchUp, extraY = manager.y + wanderY[i] * calm)
            if (pilots[i].slingEvent) { SoundEngine.play(Sfx.SLING); Haptics.sling() }
            if (pilots[i].hookedEvent) SoundEngine.play(Sfx.HOOK)
            if (safe[i] > 0) safe[i] -= dt
            if (b.y > Physics.GROUND_Y - b.radius) {
                if (safe[i] <= 0) {
                    starsGot[i] = (starsGot[i] - 1).coerceAtLeast(0)
                    world.burst(b.x, Physics.GROUND_Y - 10f, 12, b.skin.body, gravity = 300f)
                    SoundEngine.play(Sfx.TICK)
                    safe[i] = 1.5f
                }
                b.y = Physics.GROUND_Y - b.radius; b.vy = -520f
            }
            if (b.y < 50f) { b.y = 50f; b.vy = 120f }
            val it = stars.iterator()
            while (it.hasNext()) {
                val st = it.next()
                if (hypot(st.x - b.x, st.y - b.y) < 54f) {
                    it.remove(); starsGot[i]++
                    world.burst(st.x, st.y, 10, Color(0xFFFFE066), speed = 200f, life = 0.5f, size = 5f, gravity = 0f)
                    SoundEngine.play(Sfx.CATCH)
                }
            }
        }
        stars.forEach { it.t += dt }
        stars.removeAll { it.x < camX - 100f }
        while (stars.size < 6) spawnStar()

        val target = centerX - viewW * 0.45f
        camX += (target - camX) * (1f - kotlin.math.exp(-2f * dt))
        stats.distance = (centerX - 500f).coerceAtLeast(0f) * Physics.SCORE_PER_UNIT
        SoundEngine.wind = (manager.strength / 700f).coerceIn(0f, 1f)

        if (time >= Physics.PARTY_ROUND_SECONDS) {
            val best = starsGot.maxOrNull() ?: 0
            val winners = (0 until n).filter { starsGot[it] == best }.map { "p${it + 1}" }
            SoundEngine.play(Sfx.UNLOCK)
            finish(if (winners.size == 1) "${winners[0]} wins!" else "tie: ${winners.joinToString(" & ")}", "the manager says thanks for coming")
        }
    }

    override fun onFinish() = grant("party")

    override fun drawActors(v: View) = with(v.scope) {
        for (st in stars) {
            val x = (st.x - v.camX) * v.s
            val y = (st.y + kotlin.math.sin(st.t * 2f) * 10f) * v.s
            drawCircle(Color(0xFFFFE066).copy(alpha = 0.3f), 26f * v.s, Offset(x, y))
            drawCircle(Color(0xFFFFE066), 12f * v.s, Offset(x, y))
        }
        for ((i, b) in bags.withIndex()) {
            val blink = if (safe[i] > 0 && (time * 10).toInt() % 2 == 0) 0.35f else 1f
            Art.bag(v, b.x, b.y, b.rot, b.squish, b.skin, b.radius, alpha = blink, time = time)
            Art.label(v, "p${i + 1}", Offset((b.x - v.camX) * v.s, (b.y - 62f) * v.s), playerColors[i], 22f)
        }
    }

    override fun drawOverlay(v: View) = with(v.scope) {
        val y = size.height * managerZone
        drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), strokeWidth = 2f * v.s,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f * v.s, 12f * v.s)))
        Art.label(v, "manager zone", Offset(size.width - 120f * v.s, y - 24f * v.s), Color.White.copy(alpha = 0.7f), 20f)
        lanesOverlay(v, n, 0.86f)
    }

}
