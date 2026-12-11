package app.thewind.game

import app.thewind.data.Skin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** a wind vector you steer with an invisible joystick, it fades out on its own when you let go */
class Wind {
    var x = 0f
    var y = 0f
    // the invisible joystick: where the stick's center is for the finger steering right now
    private var stick = -1L
    private var ox = 0f
    private var oy = 0f

    /**
     * invisible joystick: put a finger down anywhere, that spot is the center. drag away from it and
     * the wind blows that way, harder the further you drag (up to [Physics.JOY_RADIUS]). drag past the
     * edge and the center follows your finger, so turning around is instant. let go and it fades.
     */
    fun steer(dt: Float, strokes: List<Input.Stroke>, gain: Float = 1f) {
        val s = strokes.filter { it.down && !it.consumed }.minByOrNull { it.id }
        if (s == null) { stick = -1L; return }
        if (s.id != stick) { stick = s.id; ox = s.totalX; oy = s.totalY }
        var dx = s.totalX - ox; var dy = s.totalY - oy
        val m = hypot(dx, dy)
        val r = Physics.JOY_RADIUS
        if (m > r) { ox += dx * (1f - r / m); oy += dy * (1f - r / m); dx *= r / m; dy *= r / m }
        // a little dead zone in the middle so a resting finger doesn't twitch
        val k = ((hypot(dx, dy) / r - Physics.JOY_DEAD) / (1f - Physics.JOY_DEAD)).coerceIn(0f, 1f)
        val len = hypot(dx, dy).coerceAtLeast(0.001f)
        val power = Physics.JOY_MAX * app.thewind.data.Save.sensitivity * gain * k
        val tx = dx / len * power; val ty = dy / len * power
        val e = 1f - kotlin.math.exp(-Physics.JOY_RESPONSE * dt)
        x += (tx - x) * e; y += (ty - y) * e
        val w = hypot(x, y)
        if (w > Physics.WIND_MAX) { x *= Physics.WIND_MAX / w; y *= Physics.WIND_MAX / w }
    }

    fun push(dx: Float, dy: Float, gain: Float) {
        x += dx * gain; y += dy * gain
        val m = hypot(x, y)
        if (m > Physics.WIND_MAX) { x *= Physics.WIND_MAX / m; y *= Physics.WIND_MAX / m }
    }

    fun fade(dt: Float, fingerDown: Boolean) {
        val k = if (fingerDown) Physics.WIND_HOLD_FADE else Physics.WIND_FADE
        val f = kotlin.math.exp(-k * dt)
        x *= f; y *= f
    }

    val strength get() = hypot(x, y)
}

class Bag(var x: Float, var y: Float, var skin: Skin) {
    var vx = 0f
    var vy = 0f
    var rot = 0f
    var spin = 0f
    var squish = 0f           // puffs up when the wind hits it
    var alive = true
    var radius = Physics.BAG_RADIUS

    var hooked: Pole? = null
    var hookTime = 0f
    var swing = 0f            // pendulum angle while hooked
    var swingV = 0f

    private var flutterX = 0f
    private var flutterY = 0f
    private var flutterT = 0f
    private val rnd = Random(Random.nextInt())

    // a short memory of where it was, for trails
    val trail = FloatArray(2 * 24)
    var trailCount = 0
    private var trailTimer = 0f

    val speed get() = hypot(vx, vy)

    /** free flight: the bag chases (wind + breeze) with some drag and falls gently */
    fun fly(dt: Float, windX: Float, windY: Float, extraGravity: Float, dragMult: Float = 1f) {
        flutterT -= dt
        if (flutterT <= 0) {
            flutterT = (0.4f + rnd.nextFloat()) / Physics.FLUTTER_RATE
            val a = rnd.nextFloat() * 6.283f
            flutterX = cos(a) * Physics.FLUTTER_FORCE
            flutterY = sin(a) * Physics.FLUTTER_FORCE
        }
        val drag = Physics.BAG_DRAG * dragMult
        val ax = (windX - vx) * drag + flutterX
        val ay = (windY - vy) * drag + Physics.BAG_GRAVITY + extraGravity + flutterY
        vx += ax * dt; vy += ay * dt
        val s = speed
        if (s > Physics.BAG_MAX_SPEED) { vx *= Physics.BAG_MAX_SPEED / s; vy *= Physics.BAG_MAX_SPEED / s }
        x += vx * dt; y += vy * dt

        // tumble with the sideways motion, settle back upright
        val targetRot = (vx / 1400f).coerceIn(-0.7f, 0.7f) + flutterX * 0.003f
        spin += ((targetRot - rot) * 14f - spin * Physics.BAG_SPIN_DAMP * 2f) * dt
        rot += spin * dt
        val target = (hypot(windX - vx, windY - vy) / 600f).coerceIn(0f, 1f)
        squish += (target - squish) * (1f - kotlin.math.exp(-6f * dt))
        recordTrail(dt)
    }

    fun hookOnto(p: Pole) {
        hooked = p
        hookTime = 0f
        swing = atan2(x - p.headX, y - p.headY).coerceIn(-1.2f, 1.2f)
        swingV = vx * 0.004f
        vx = 0f; vy = 0f
    }

    /** hanging off a lamp: a little pendulum that the wind can rock */
    fun hang(dt: Float, windX: Float) {
        val p = hooked ?: return
        hookTime += dt
        val acc = -Physics.HOOK_SWING_SPRING * sin(swing) - Physics.HOOK_SWING_DAMP * swingV + windX * 0.006f
        swingV += acc * dt
        swing += swingV * dt
        swing = swing.coerceIn(-1.4f, 1.4f)
        x = p.headX + sin(swing) * Physics.HOOK_LENGTH
        y = p.headY + cos(swing) * Physics.HOOK_LENGTH
        rot += (-swing * 0.6f - rot) * dt * 6f
        squish *= kotlin.math.exp(-3f * dt)
        recordTrail(dt)
    }

    fun release(vx0: Float, vy0: Float) {
        hooked?.cooldown = Physics.HOOK_COOLDOWN
        hooked = null
        vx = vx0; vy = vy0
    }

    private fun recordTrail(dt: Float) {
        trailTimer -= dt
        if (trailTimer > 0) return
        trailTimer = 0.03f
        System.arraycopy(trail, 0, trail, 2, trail.size - 2)
        trail[0] = x; trail[1] = y
        if (trailCount < trail.size / 2) trailCount++
    }
}
