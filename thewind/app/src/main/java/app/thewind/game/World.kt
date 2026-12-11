package app.thewind.game

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class Building(val x: Float, val w: Float, val h: Float, val hotel: Boolean, val seed: Int, val color: Color) {
    val top get() = Physics.GROUND_Y - h
    val right get() = x + w
}

/** a street lamp, or with [hang] set, a lamp hanging on a chain from heaven with its light at y = hang */
class Pole(val x: Float, val hang: Float? = null) {
    val headX get() = if (hang != null) x else x + 34f
    val headY get() = hang ?: (Physics.GROUND_Y - Physics.POLE_HEIGHT)
    var cooldown = 0f
}

class Human(var x: Float, var speed: Float, val seed: Int) {
    var phase = Random.nextFloat() * 6f
}

class Plane(var x: Float, val y: Float, val speed: Float, val big: Boolean)

class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var life: Float, val maxLife: Float, val color: Color, val size: Float, val gravity: Float = 0f,
)

data class WorldCfg(
    val buildings: Boolean = true,
    val poles: Boolean = true,
    val humans: Boolean = true,
    val planes: Boolean = true,
    val hotelChance: Float = Physics.HOTEL_CHANCE,
    val buildingScale: Float = 1f,
    val poleSpacing: Float = 1f,
    val length: Float = Float.MAX_VALUE,  // story levels end somewhere
    val skyPoles: Boolean = false,        // endless sky: lamps hang from heaven instead of standing on a street
)

/** the endless city, generated just ahead of the camera and thrown away behind it */
class World(val cfg: WorldCfg, seed: Long) {
    val rng = Random(seed)
    val buildings = ArrayList<Building>()
    val poles = ArrayList<Pole>()
    val humans = ArrayList<Human>()
    val planes = ArrayList<Plane>()
    val particles = ArrayList<Particle>()

    private var nextBuildingX = Physics.SAFE_START
    private var nextPoleX = 520f
    private var nextHumanX = 200f
    var planeTimer = 4f
    /** stretches of street where nothing gets built or put up (story boss arenas) */
    val keepClear = ArrayList<ClosedFloatingPointRange<Float>>()
    private fun clear(a: Float, b: Float) = keepClear.none { a < it.endInclusive && b > it.start }

    private val palette = listOf(
        Color(0xFF5B6B7A), Color(0xFF6F7D8C), Color(0xFF7A6A5E), Color(0xFF5E6E66),
        Color(0xFF8A7F73), Color(0xFF4F5A6B), Color(0xFF6B5F70), Color(0xFF73807A),
    )

    /** while frozen the camera can wander off (story boss fights) without the city being built or thrown away */
    var frozen = false

    fun update(dt: Float, camLeft: Float, camRight: Float) {
        if (!frozen) {
            generate(camRight + 1600f)
            // cull behind
            buildings.removeAll { it.right < camLeft - 600f }
            poles.removeAll { it.x < camLeft - 600f }
            humans.removeAll { it.x < camLeft - 800f }
            planes.removeAll { it.x < camLeft - 1200f || it.x > camRight + 4000f }
        }
        for (p in poles) if (p.cooldown > 0) p.cooldown -= dt
        for (h in humans) { h.x += h.speed * dt; h.phase += dt * 6f }
        for (pl in planes) pl.x += pl.speed * dt
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.life -= dt
            if (p.life <= 0) { it.remove(); continue }
            p.vy += p.gravity * dt
            p.x += p.vx * dt; p.y += p.vy * dt
        }
        if (cfg.planes && !frozen) {
            planeTimer -= dt
            if (planeTimer <= 0) {
                planeTimer = 7f + rng.nextFloat() * 9f
                val leftToRight = rng.nextBoolean()
                val y = 40f + rng.nextFloat() * 90f
                val speed = (500f + rng.nextFloat() * 300f) * if (leftToRight) 1 else -1
                planes += Plane(if (leftToRight) camLeft - 500f else camRight + 500f, y, speed, rng.nextFloat() < 0.4f)
            }
        }
    }

    private fun generate(until: Float) {
        if (cfg.buildings) {
            while (nextBuildingX < until && nextBuildingX < cfg.length) {
                val hotel = rng.nextFloat() < cfg.hotelChance
                val w = if (hotel) range(200f, 260f) else range(Physics.BUILDING_W_MIN, Physics.BUILDING_W_MAX)
                val h = (if (hotel) range(Physics.HOTEL_H_MIN, Physics.HOTEL_H_MAX)
                else range(Physics.BUILDING_H_MIN, Physics.BUILDING_H_MAX)) * cfg.buildingScale
                if (clear(nextBuildingX, nextBuildingX + w))
                    buildings += Building(nextBuildingX, w, min(h, 640f), hotel, rng.nextInt(), palette[rng.nextInt(palette.size)])
                nextBuildingX += w + range(Physics.BUILDING_GAP_MIN, Physics.BUILDING_GAP_MAX)
            }
        }
        if (cfg.poles) {
            while (nextPoleX < until && nextPoleX < cfg.length) {
                val x = nextPoleX
                // poles stand in the gaps, never inside a building
                val blocked = buildings.any { x + 60f > it.x - 40f && x < it.right + 40f }
                if (!blocked && clear(x - 40f, x + 80f)) poles += if (cfg.skyPoles) Pole(x, range(Physics.SKY_LAMP_MIN_Y, Physics.SKY_LAMP_MAX_Y)) else Pole(x)
                nextPoleX += range(Physics.POLE_SPACING_MIN, Physics.POLE_SPACING_MAX) * cfg.poleSpacing *
                    (if (blocked) 0.35f else 1f)
            }
        }
        if (cfg.humans) {
            while (nextHumanX < until) {
                humans += Human(nextHumanX, range(-40f, 50f), rng.nextInt())
                nextHumanX += range(140f, 520f)
            }
        }
    }

    private fun range(a: Float, b: Float) = a + rng.nextFloat() * (b - a)

    fun hitBuilding(x: Float, y: Float, r: Float): Building? {
        for (b in buildings) {
            val cx = max(b.x, min(x, b.right))
            val cy = max(b.top, min(y, Physics.GROUND_Y))
            val dx = x - cx; val dy = y - cy
            if (dx * dx + dy * dy < r * r) return b
        }
        return null
    }

    /**
     * buildings are solid but harmless: push the bag out of the wall and bounce it off.
     * @return the building it bumped, or null
     */
    fun bounceOffBuildings(bag: Bag): Building? {
        val r = bag.radius * 0.8f
        for (b in buildings) {
            val cx = max(b.x, min(bag.x, b.right))
            val cy = max(b.top, min(bag.y, Physics.GROUND_Y))
            var nx = bag.x - cx; var ny = bag.y - cy
            val d2 = nx * nx + ny * ny
            if (d2 >= r * r) continue
            var d = kotlin.math.sqrt(d2)
            if (d < 0.001f) {
                // center got inside: leave through the closest face
                val toLeft = bag.x - b.x; val toRight = b.right - bag.x; val toTop = bag.y - b.top
                when (minOf(toLeft, toRight, toTop)) {
                    toTop -> { nx = 0f; ny = -1f; d = 0f; bag.y = b.top }
                    toLeft -> { nx = -1f; ny = 0f; d = 0f; bag.x = b.x }
                    else -> { nx = 1f; ny = 0f; d = 0f; bag.x = b.right }
                }
            } else { nx /= d; ny /= d }
            bag.x += nx * (r - d); bag.y += ny * (r - d)
            val vn = bag.vx * nx + bag.vy * ny
            if (vn < 0) {
                bag.vx -= (1 + Physics.BUILDING_BOUNCE) * vn * nx
                bag.vy -= (1 + Physics.BUILDING_BOUNCE) * vn * ny
            }
            bag.vx += nx * Physics.BUILDING_BUMP; bag.vy += ny * Physics.BUILDING_BUMP
            return b
        }
        return null
    }

    fun nearestPole(x: Float, y: Float, radius: Float): Pole? {
        var best: Pole? = null
        var bd = radius * radius
        for (p in poles) {
            if (p.cooldown > 0) continue
            val dx = p.headX - x; val dy = p.headY - y
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = p }
        }
        return best
    }

    fun burst(x: Float, y: Float, n: Int, color: Color, speed: Float = 260f, life: Float = 0.8f, size: Float = 6f, gravity: Float = 200f) {
        repeat(n) {
            val a = rng.nextFloat() * 6.283f
            val s = speed * (0.3f + rng.nextFloat() * 0.7f)
            particles += Particle(x, y, kotlin.math.cos(a) * s, kotlin.math.sin(a) * s, life, life, color, size * (0.6f + rng.nextFloat() * 0.6f), gravity)
        }
    }

    fun clearAround(x: Float) {
        // used by story checkpoints: never respawn inside something
        buildings.removeAll { abs(it.x + it.w / 2 - x) < 500f }
    }
}
