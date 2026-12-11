package app.thewind.game

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2

/**
 * the shapes theBAG can take in a boss fight, like the gamemodes in geometry dash.
 * the arena scrolls on its own; you only steer up and down.
 */
enum class Vehicle(val label: String, val color: Color, val how: String) {
    DART("dart", Color(0xFF5CE1FF), "hold to go up, let go to go down"),
    BALL("bouncy ball", Color(0xFFFFA24C), "tap to jump, hold to jump higher, double tap to flip"),
    FAN("fan", Color(0xFFFF7EB6), "hold to fly up, let go to fall"),
    LEAF("leaf", Color(0xFF8BE36B), "tap to flip which way you fall"),
}

/** theBAG inside a boss arena: x always moves forward, y is yours */
class Rider(var mode: Vehicle) {
    var x = 0f
    var y = 500f
    var vy = 0f
    var grav = 1f            // +1 falls down, -1 falls up
    var grounded = false
    var holdLeft = 0f        // bouncy ball: how much longer holding still lifts
    var rot = 0f
    var flipFx = 0f          // a little pulse when gravity flips

    val r get() = when (mode) { Vehicle.DART -> 16f; Vehicle.BALL -> 28f; Vehicle.FAN -> 26f; Vehicle.LEAF -> 24f }

    fun switchTo(m: Vehicle) {
        if (m == mode) return
        mode = m
        vy *= 0.4f
        grounded = false
        if (m != Vehicle.LEAF) grav = 1f
    }

    fun step(dt: Float, speed: Float, held: Boolean, tap: Boolean, doubleTap: Boolean) {
        val top = Physics.FIGHT_TOP
        val bottom = Physics.FIGHT_BOTTOM
        x += speed * dt
        if (flipFx > 0) flipFx -= dt * 3f
        when (mode) {
            Vehicle.DART -> {
                vy = (if (held) -1f else 1f) * speed * Physics.DART_SLOPE
                y += vy * dt
                rot = atan2(vy, speed)
            }
            Vehicle.FAN -> {
                vy += (if (held) -Physics.FAN_LIFT else Physics.FAN_GRAVITY) * dt
                vy = vy.coerceIn(-Physics.FAN_MAX_VY, Physics.FAN_MAX_VY)
                y += vy * dt
                rot += ((vy / Physics.FAN_MAX_VY) * 0.5f - rot) * (1f - kotlin.math.exp(-10f * dt))
            }
            Vehicle.BALL -> {
                if (doubleTap) { grav = -grav; vy = grav * 260f; grounded = false; flipFx = 1f }
                else if (tap && grounded) { vy = -grav * Physics.BALL_JUMP; holdLeft = Physics.BALL_HOLD_TIME; grounded = false }
                if (held && holdLeft > 0f) { vy -= grav * Physics.BALL_HOLD * dt; holdLeft -= dt } else if (!held) holdLeft = 0f
                vy += grav * Physics.BALL_GRAVITY * dt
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
        if (mode == Vehicle.DART && abs(vy) > 0f && (y <= top + r + 0.5f || y >= bottom - r - 0.5f)) rot = 0f
    }
}
