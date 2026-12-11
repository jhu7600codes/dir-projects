package app.thewind.game

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2

/**
 * the shapes theBAG can take in a boss fight, like the gamemodes in geometry dash.
 * the arena scrolls on its own; you only steer up and down.
 */
enum class Vehicle(val label: String, val color: Color, val how: String) {
    DART("dart", Color(0xFF8FDBFF), "hold to go up, let go to go down"),
    BOUNCY("bouncy ball", Color(0xFFFFFFFF), "tap to jump, hold to jump higher"),
    VOLLEY("volley", Color(0xFFFF4545), "tap to flip to the other side"),
    FAN("fan", Color(0xFFFF7EB6), "hold to fly up, let go to fall"),
    LEAF("leaf", Color(0xFFFFE14D), "tap to flip which way you fall"),
}

/** gravity line colors: blue puts you back to normal, yellow turns you upside down */
val GRAV_NORMAL = Color(0xFF3D8BFF)
val GRAV_REVERSED = Color(0xFFFFC93D)

/** theBAG inside a boss arena: x always moves forward, y is yours */
class Rider(var mode: Vehicle) {
    var x = 0f
    var y = 500f
    var vy = 0f
    var grav = 1f            // +1 falls down, -1 falls up. upside down stays until a split or gravity line
    var grounded = false
    var airT = 0f            // seconds since last touching the floor/ceiling
    var holdLeft = 0f        // bouncy ball: how much longer holding still lifts
    var rot = 0f
    var flipFx = 0f          // a little pulse when gravity flips

    val r get() = when (mode) { Vehicle.DART -> 16f; Vehicle.BOUNCY -> 28f; Vehicle.VOLLEY -> 28f; Vehicle.FAN -> 26f; Vehicle.LEAF -> 24f }

    /** a plain mode line keeps gravity the way it is */
    fun switchTo(m: Vehicle) {
        if (m == mode) return
        mode = m
        vy *= 0.4f
        grounded = false
        holdLeft = 0f
        rot = 0f
    }

    fun gravTo(g: Float) {
        if (g == grav) return
        grav = g; flipFx = 1f
        if (mode == Vehicle.DART) return
        vy *= 0.3f
    }

    fun step(dt: Float, speed: Float, held: Boolean, tap: Boolean) {
        val top = Physics.FIGHT_TOP
        val bottom = Physics.FIGHT_BOTTOM
        x += speed * dt
        if (flipFx > 0) flipFx -= dt * 3f
        airT += dt
        when (mode) {
            Vehicle.DART -> {
                // upside down flips the controls, like a gd wave
                vy = (if (held) -1f else 1f) * grav * speed * Physics.DART_SLOPE
                y += vy * dt
                rot = atan2(vy, speed)
            }
            Vehicle.FAN -> {
                vy += grav * (if (held) -Physics.FAN_LIFT else Physics.FAN_GRAVITY) * dt
                vy = vy.coerceIn(-Physics.FAN_MAX_VY, Physics.FAN_MAX_VY)
                y += vy * dt
                rot += ((vy / Physics.FAN_MAX_VY) * 0.5f - rot) * (1f - kotlin.math.exp(-10f * dt))
            }
            Vehicle.BOUNCY -> {
                if (tap && grounded) { vy = -grav * Physics.BOUNCY_JUMP; holdLeft = Physics.BOUNCY_HOLD_TIME; grounded = false }
                if (held && holdLeft > 0f) { vy -= grav * Physics.BOUNCY_HOLD * dt; holdLeft -= dt } else if (!held) holdLeft = 0f
                vy += grav * Physics.BOUNCY_GRAVITY * dt
                y += vy * dt
                rot += (((if (grounded) 0f else -vy * 0.0006f)) - rot) * (1f - kotlin.math.exp(-12f * dt))
            }
            Vehicle.VOLLEY -> {
                if (tap && airT < Physics.VOLLEY_COYOTE) { grav = -grav; vy = grav * 240f; flipFx = 1f; airT = 9f }
                vy += grav * Physics.VOLLEY_GRAVITY * dt
                y += vy * dt
                rot += speed * dt / r * grav
            }
            Vehicle.LEAF -> {
                if (tap) { grav = -grav; flipFx = 1f }
                vy += grav * Physics.LEAF_GRAVITY * dt
                vy = vy.coerceIn(-Physics.LEAF_MAX_VY, Physics.LEAF_MAX_VY)
                y += vy * dt
                rot += ((vy / Physics.LEAF_MAX_VY) * 0.6f - rot) * (1f - kotlin.math.exp(-8f * dt))
            }
        }
        // floor and ceiling are safe to slide on, like in gd
        grounded = false
        if (y + r > bottom) { y = bottom - r; if (vy > 0) vy = 0f; if (grav > 0) grounded = true }
        if (y - r < top) { y = top + r; if (vy < 0) vy = 0f; if (grav < 0) grounded = true }
        if (grounded) airT = 0f
        if (mode == Vehicle.DART && abs(vy) > 0f && (y <= top + r + 0.5f || y >= bottom - r - 0.5f)) rot = 0f
    }
}
