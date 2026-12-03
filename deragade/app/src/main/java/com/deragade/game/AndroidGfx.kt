package com.deragade.game

import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Font
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Paint
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import android.graphics.Paint as APaint
import android.graphics.Path as APath
import android.graphics.RectF as ARectF

/** the core's drawing api on top of an android Canvas. */
class AndroidGfx(private val display: Typeface?) : Gfx {
    var canvas: Canvas? = null
    private val c get() = canvas!!
    override val width get() = c.width.toFloat()
    override val height get() = c.height.toFloat()

    private val p = APaint(APaint.ANTI_ALIAS_FLAG)
    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
    // chakra petch (ofl) for everything when it loads, plain bold sans otherwise
    private val body = display ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val ap = APath()
    private val ar = ARectF()
    private val dark = APaint()

    private fun use(q: Paint): APaint {
        p.color = q.color
        p.style = if (q.style == Paint.Style.STROKE) APaint.Style.STROKE else APaint.Style.FILL
        p.strokeWidth = q.strokeWidth
        p.strokeCap = if (q.roundCap) APaint.Cap.ROUND else APaint.Cap.BUTT
        p.xfermode = if (q.additive) add else null
        p.textSize = q.textSize
        p.typeface = if (q.font == Font.DISPLAY && display != null) display else body
        p.textAlign = when (q.textAlign) { Align.LEFT -> APaint.Align.LEFT; Align.CENTER -> APaint.Align.CENTER; Align.RIGHT -> APaint.Align.RIGHT }
        return p
    }

    override fun clear(color: Int) = c.drawColor(color)
    override fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) = c.drawRect(l, t, r, b, use(p))
    override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, p: Paint) {
        ar.set(rect.left, rect.top, rect.right, rect.bottom); c.drawRoundRect(ar, rx, ry, use(p))
    }
    override fun drawCircle(x: Float, y: Float, r: Float, p: Paint) = c.drawCircle(x, y, r, use(p))
    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) = c.drawLine(x0, y0, x1, y1, use(p))
    override fun drawArc(rect: RectF, startDeg: Float, sweepDeg: Float, p: Paint) {
        ar.set(rect.left, rect.top, rect.right, rect.bottom); c.drawArc(ar, startDeg, sweepDeg, false, use(p))
    }
    override fun drawPath(path: Path, p: Paint) {
        ap.reset()
        for (pts in path.all()) {
            ap.moveTo(pts[0], pts[1])
            var i = 2
            while (i < pts.size) { ap.lineTo(pts[i], pts[i + 1]); i += 2 }
            ap.close()
        }
        for (cc in path.circles) ap.addCircle(cc[0], cc[1], cc[2], APath.Direction.CW)
        c.drawPath(ap, use(p))
    }
    override fun drawText(s: String, x: Float, y: Float, p: Paint) = c.drawText(s, x, y, use(p))
    override fun measureText(s: String, p: Paint) = use(p).measureText(s)
    override fun darkness(x: Float, y: Float, r: Float, alpha: Float) {
        val d = android.graphics.Color.argb((alpha.coerceIn(0f, 1f) * 255).toInt(), 0, 0, 0)
        dark.shader = RadialGradient(x, y, r, intArrayOf(0, 0, d), floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width, height, dark)
    }
    override fun save() { c.save() }
    override fun restore() = c.restore()
    override fun translate(dx: Float, dy: Float) = c.translate(dx, dy)
    override fun rotate(deg: Float, px: Float, py: Float) = c.rotate(deg, px, py)
    override fun scale(sx: Float, sy: Float, px: Float, py: Float) = c.scale(sx, sy, px, py)
    override fun clipRect(l: Float, t: Float, r: Float, b: Float) { c.clipRect(l, t, r, b) }
}
