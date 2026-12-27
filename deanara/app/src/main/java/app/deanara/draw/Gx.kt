package app.deanara.draw

import android.content.Context
import android.graphics.*
import androidx.core.content.res.ResourcesCompat
import app.deanara.R

/** thin helper around android's canvas so the art code stays short */
class Gx(var c: Canvas = Canvas()) {
    val f = Paint(Paint.ANTI_ALIAS_FLAG); val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }; val b = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val p = Path(); private val r = RectF()
    fun fill(col: Int) = f.apply { color = col }
    fun rect(x: Float, y: Float, w: Float, h: Float, col: Int) = c.drawRect(x, y, x + w, y + h, fill(col))
    fun rr(x: Float, y: Float, w: Float, h: Float, rad: Float, col: Int) = c.drawRoundRect(x, y, x + w, y + h, rad, rad, fill(col))
    /** round rect with its own top and bottom corner radius */
    fun rr2(x: Float, y: Float, w: Float, h: Float, top: Float, bot: Float, col: Int) { p.rewind(); r.set(x, y, x + w, y + h); p.addRoundRect(r, floatArrayOf(top, top, top, top, bot, bot, bot, bot), Path.Direction.CW); c.drawPath(p, fill(col)) }
    fun ell(x: Float, y: Float, a: Float, b: Float, col: Int, rot: Float = 0f) { if (rot == 0f) c.drawOval(x - a, y - b, x + a, y + b, fill(col)) else at(x, y, rot) { c.drawOval(-a, -b, a, b, fill(col)) } }
    fun line(x: Float, y: Float, x2: Float, y2: Float, w: Float, col: Int) { s.color = col; s.strokeWidth = w; c.drawLine(x, y, x2, y2, s) }
    fun ring(x: Float, y: Float, rad: Float, w: Float, col: Int) { s.color = col; s.strokeWidth = w; c.drawCircle(x, y, rad, s) }
    fun poly(col: Int, vararg v: Float) { p.rewind(); p.moveTo(v[0], v[1]); for (i in 2 until v.size step 2) p.lineTo(v[i], v[i + 1]); p.close(); c.drawPath(p, fill(col)) }
    inline fun path(col: Int, d: Path.() -> Unit) { p.rewind(); p.d(); c.drawPath(p, fill(col)) }
    inline fun curve(col: Int, w: Float, d: Path.() -> Unit) { p.rewind(); p.d(); s.color = col; s.strokeWidth = w; c.drawPath(p, s) }
    inline fun at(x: Float, y: Float, rot: Float = 0f, sx: Float = 1f, sy: Float = sx, d: () -> Unit) { val k = c.save(); c.translate(x, y); if (rot != 0f) c.rotate(rot); if (sx != 1f || sy != 1f) c.scale(sx, sy); d(); c.restoreToCount(k) }
    inline fun mirror(w: Float, d: () -> Unit) { d(); val k = c.save(); c.translate(w, 0f); c.scale(-1f, 1f); d(); c.restoreToCount(k) }
    /** y is the middle of the text */
    fun text(str: String, x: Float, y: Float, size: Float, col: Int, face: Typeface? = Fonts.semi, halo: Int = 0) {
        t.typeface = face; t.textSize = size; val by = y - (t.ascent() + t.descent()) / 2
        if (halo != 0) { t.style = Paint.Style.STROKE; t.strokeWidth = size * 0.28f; t.strokeJoin = Paint.Join.ROUND; t.color = halo; c.drawText(str, x, by, t); t.style = Paint.Style.FILL }
        t.color = col; c.drawText(str, x, by, t)
    }
    fun width(str: String, size: Float, face: Typeface? = Fonts.semi): Float { t.typeface = face; t.textSize = size; return t.measureText(str) }
}
object Fonts {
    var disp: Typeface? = null; var semi: Typeface? = null; var body: Typeface? = null
    fun load(c: Context) { disp = ResourcesCompat.getFont(c, R.font.oranienbaum); semi = ResourcesCompat.getFont(c, R.font.golos_semi); body = ResourcesCompat.getFont(c, R.font.golos) }
}
fun shade(c: Int, k: Float): Int { fun f(v: Int) = (if (k < 0) v * (1 + k) else v + (255 - v) * k).toInt().coerceIn(0, 255)
     return Color.argb(c ushr 24, f(c shr 16 and 255), f(c shr 8 and 255), f(c and 255)) }
fun alpha(c: Int, a: Float) = (c and 0xffffff) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
fun inkOn(c: Int) = if (app.deanara.core.lum(c) > 0.58) 0xff1e2b4a.toInt() else 0xfffffaf0.toInt()
