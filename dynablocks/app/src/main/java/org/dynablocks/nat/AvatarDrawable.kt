package org.dynablocks.nat

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import org.json.JSONObject

/**
 * flat blocky avatar drawn from the avatar's colors (the site renders a 3d model;
 * this is the cheap 2d stand-in): head, torso, arms, legs, optional hat color.
 */
class AvatarDrawable(avatar: JSONObject?) : Drawable() {
    private fun col(s: String?, def: Int): Int = runCatching { if (s.isNullOrEmpty()) def else Color.parseColor(s) }.getOrDefault(def)
    private fun idColor(id: String?, def: Int): Int = when {
        id == null -> def
        id.endsWith("white") -> 0xFFF2F2F2.toInt()
        id.endsWith("black") -> 0xFF1A1A1A.toInt()
        id.endsWith("yellow") -> 0xFFF5CD30.toInt()
        id.endsWith("blue") -> 0xFF2563EB.toInt()
        id.endsWith("red") -> 0xFFDC2626.toInt()
        id.endsWith("green") -> 0xFF16A34A.toInt()
        else -> def
    }
    private val head = col(avatar?.optString("headColor"), idColor(avatar?.optString("headId"), 0xFFF5CD30.toInt()))
    private val torso = col(avatar?.optString("color"), 0xFF0D69AC.toInt())
    private val arms = col(avatar?.optString("armColor"), idColor(avatar?.optString("armId"), head))
    private val legs = col(avatar?.optString("legColor"), idColor(avatar?.optString("legId"), 0xFFA3A2A5.toInt()))
    private val hat: Int? = avatar?.optString("shopHatId")?.takeIf { it.isNotEmpty() && it != "none" }
        ?.let { col(avatar.optString("shopHatColor"), 0xFF6B7280.toInt()) }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun draw(c: Canvas) {
        val b = bounds
        // figure is 4 units wide x 5.2 tall, centered
        val u = minOf(b.width() / 4.6f, b.height() / 5.8f)
        val ox = b.exactCenterX() - 2f * u
        val oy = b.exactCenterY() - 2.5f * u
        fun box(x: Float, y: Float, w: Float, h: Float, color: Int, rad: Float = 0.12f) {
            p.color = color; r.set(ox + x * u, oy + y * u, ox + (x + w) * u, oy + (y + h) * u)
            c.drawRoundRect(r, rad * u, rad * u, p)
        }
        box(1.25f, 0.15f, 1.5f, 1.2f, head, 0.35f)
        hat?.let { box(1.1f, -0.15f, 1.8f, 0.5f, it, 0.15f) }
        // face
        p.color = 0xFF1A1A1A.toInt()
        c.drawCircle(ox + 1.75f * u, oy + 0.65f * u, 0.09f * u, p)
        c.drawCircle(ox + 2.25f * u, oy + 0.65f * u, 0.09f * u, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 0.08f * u
        r.set(ox + 1.7f * u, oy + 0.7f * u, ox + 2.3f * u, oy + 1.1f * u)
        c.drawArc(r, 20f, 140f, false, p)
        p.style = Paint.Style.FILL
        box(1f, 1.4f, 2f, 2f, torso)
        box(0f, 1.4f, 0.95f, 2f, arms)
        box(3.05f, 1.4f, 0.95f, 2f, arms)
        box(1f, 3.45f, 0.97f, 1.75f, legs)
        box(2.03f, 3.45f, 0.97f, 1.75f, legs)
    }

    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
