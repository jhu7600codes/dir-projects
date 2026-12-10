package app.thewind.game

import app.thewind.data.Save
import app.thewind.sky.Clock
import app.thewind.sky.Phase
import app.thewind.sky.Weather
import app.thewind.sky.WeatherRepo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** a tiny green triangle that drifts through the sky. very rare. very secret. */
class TrianSun(var x: Float, var y: Float) {
    var vx = -Physics.TRIAN_DRIFT
    var vy = 0f
    var t = 0f
    var life = 28f
}

/** everything about the sky for one run: the 36h clock, weather, gusts, trian */
class Env(var weather: Weather, val allowTrianSun: Boolean = true) {
    var hour = Save.clockHours
    val rng = Random(Random.nextLong())

    val trianUnlocked get() = Save.trianUnlocked
    val phase get() = Clock.phase(hour, trianUnlocked)
    val look get() = Clock.look(hour, trianUnlocked)

    // gusts
    var gustX = 0f
    var gustY = 0f
    private var gustTimer = 4f
    private var gustT = -1f
    private var gustDirX = 0f
    private var gustDirY = 0f
    var gustFlash = 0f               // for the streak effect

    // storms
    var lightning = 0f
    private var lightningTimer = 6f
    var thunderEvent = false

    // trian sun
    var trianSun: TrianSun? = null
    private var trianRoll = Physics.TRIAN_ROLL_EVERY
    var trianCaughtEvent = false

    // screen-space weather particles, positions as 0..1 fractions
    val drops = FloatArray(2 * 220)
    init { for (i in drops.indices) drops[i] = rng.nextFloat() }

    // parallax clouds, in parallax world units
    class Cloud(var x: Float, val y: Float, val s: Float)
    val clouds = ArrayList<Cloud>().apply {
        repeat(9) { add(Cloud(rng.nextFloat() * 3000f, 60f + rng.nextFloat() * 300f, 0.6f + rng.nextFloat() * 0.9f)) }
    }

    val extraGravity get() = when (weather) {
        Weather.RAIN -> Physics.RAIN_GRAVITY
        Weather.STORM -> Physics.RAIN_GRAVITY
        Weather.SNOW -> Physics.SNOW_GRAVITY
        else -> 0f
    }

    private val gustMult get() = when (weather) {
        Weather.STORM -> Physics.STORM_GUST_MULT
        Weather.CLOUDY, Weather.RAIN -> Physics.CLOUDY_GUST_MULT
        else -> 1f
    } * (1f + WeatherRepo.windKmh * Physics.REAL_WIND_GUST_PER_KMH).coerceAtMost(1.8f)

    var gustEvent = false

    fun update(dt: Float, camX: Float, viewW: Float, gusts: Boolean = true) {
        hour = Clock.wrap(hour + dt / Physics.GAME_SECONDS_PER_HOUR)
        gustEvent = false; thunderEvent = false; trianCaughtEvent = false

        // gusts: a soft swell and fade, mostly sideways
        if (gusts) {
            if (gustT < 0) {
                gustTimer -= dt
                if (gustTimer <= 0) {
                    gustT = 0f
                    val a = (rng.nextFloat() - 0.5f) * 0.9f + if (rng.nextFloat() < 0.7f) 0f else PI.toFloat()
                    gustDirX = cos(a); gustDirY = sin(a) * 0.6f - 0.15f
                    gustEvent = true
                }
            } else {
                gustT += dt
                val k = (gustT / Physics.GUST_DURATION).coerceIn(0f, 1f)
                val env = sin(k * PI.toFloat())
                gustX = gustDirX * Physics.GUST_STRENGTH * gustMult * env
                gustY = gustDirY * Physics.GUST_STRENGTH * gustMult * env
                gustFlash = env
                if (gustT >= Physics.GUST_DURATION) {
                    gustT = -1f; gustX = 0f; gustY = 0f; gustFlash = 0f
                    gustTimer = Physics.GUST_INTERVAL_MIN + rng.nextFloat() * (Physics.GUST_INTERVAL_MAX - Physics.GUST_INTERVAL_MIN)
                    if (weather == Weather.STORM) gustTimer *= 0.5f
                }
            }
        }

        if (weather == Weather.STORM) {
            lightning = (lightning - dt * 3f).coerceAtLeast(0f)
            lightningTimer -= dt
            if (lightningTimer <= 0) {
                lightningTimer = 4f + rng.nextFloat() * 9f
                lightning = 1f
                thunderEvent = true
            }
        }

        for (c in clouds) {
            c.x -= dt * (12f + gustX * 0.05f)
        }

        // trian sun: only ever before trian is found, and only rarely
        if (allowTrianSun && !trianUnlocked) {
            val s = trianSun
            if (s == null) {
                trianRoll -= dt
                if (trianRoll <= 0) {
                    trianRoll = Physics.TRIAN_ROLL_EVERY
                    if (rng.nextFloat() < Physics.TRIAN_CHANCE) {
                        trianSun = TrianSun(camX + viewW + 80f, 220f + rng.nextFloat() * 260f)
                    }
                }
            } else {
                s.t += dt; s.life -= dt
                s.x += (s.vx + gustX * 0.2f) * dt
                s.y += (sin(s.t * 1.3f) * 40f) * dt
                if (s.life <= 0 || s.x < camX - 200f) trianSun = null
            }
        }
    }

    fun updateDrops(dt: Float, windX: Float) {
        val fall = when (weather) { Weather.SNOW -> 0.12f; Weather.RAIN -> 1.3f; Weather.STORM -> 1.7f; else -> 0f }
        if (fall == 0f) return
        val side = (windX + gustX) * if (weather == Weather.SNOW) 0.00025f else 0.00015f
        for (i in 0 until drops.size / 2) {
            var x = drops[i * 2]; var y = drops[i * 2 + 1]
            y += fall * dt * (0.7f + (i % 7) * 0.06f)
            x += (side + if (weather == Weather.SNOW) sin((y + i) * 9f) * 0.03f else 0f) * dt * 10f
            if (y > 1f) { y -= 1f; x = rng.nextFloat() }
            if (x > 1f) x -= 1f
            if (x < 0f) x += 1f
            drops[i * 2] = x; drops[i * 2 + 1] = y
        }
    }

    /** the bag caught the triangle */
    fun catchTrian() {
        trianSun = null
        hour = Clock.TRIAN_START
        trianCaughtEvent = true
    }

    fun isTrianTime() = phase == Phase.TRIAN
    fun isNight() = phase == Phase.NIGHT

    fun persist() { Save.clockHours = hour }
}
