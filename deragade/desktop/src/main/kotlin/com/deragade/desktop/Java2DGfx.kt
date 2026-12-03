package com.deragade.desktop

import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Font
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Paint
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.MultipleGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.util.ArrayDeque

/** the core's drawing api on java2d. */
class Java2DGfx(private val display: java.awt.Font?) : Gfx {
    lateinit var g: Graphics2D
    override var width = 1f
    override var height = 1f

    // chakra petch (ofl) for everything when it loads, plain bold sans otherwise
    private val body = display ?: java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD, 16)
    private val stack = ArrayDeque<Pair<AffineTransform, Shape?>>()
    private val fontCache = HashMap<Int, java.awt.Font>()
    private val displayCache = HashMap<Int, java.awt.Font>()
    private val rect = Rectangle2D.Float()
    private val ell = Ellipse2D.Float()
    private val line = Line2D.Float()

    fun begin(g: Graphics2D, w: Float, h: Float) {
        this.g = g
        width = w; height = h
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        stack.clear()
    }

    private fun color(c: Int) = Color((c shr 16) and 0xff, (c shr 8) and 0xff, c and 0xff, (c ushr 24) and 0xff)

    private fun font(p: Paint): java.awt.Font {
        val size = p.textSize.toInt().coerceAtLeast(1)
        return if (p.font == Font.DISPLAY && display != null) displayCache.getOrPut(size) { display.deriveFont(size.toFloat()) }
        else fontCache.getOrPut(size) { body.deriveFont(size.toFloat()) }
    }

    private fun paintWith(p: Paint, shape: Shape) {
        g.color = color(p.color)
        // java2d has no additive blend; a soft over-blend reads close enough for glows
        g.composite = AlphaComposite.SrcOver
        if (p.style == Paint.Style.STROKE) {
            g.stroke = BasicStroke(p.strokeWidth, if (p.roundCap) BasicStroke.CAP_ROUND else BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
            g.draw(shape)
        } else g.fill(shape)
    }

    override fun clear(color: Int) {
        g.color = color(color or (0xff shl 24))
        g.fillRect(-10000, -10000, 30000, 30000)
    }

    override fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) {
        rect.setRect(minOf(l, r), minOf(t, b), kotlin.math.abs(r - l), kotlin.math.abs(b - t)); paintWith(p, rect)
    }
    override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, p: Paint) =
        paintWith(p, RoundRectangle2D.Float(rect.left, rect.top, rect.width(), rect.height(), rx * 2, ry * 2))
    override fun drawCircle(x: Float, y: Float, r: Float, p: Paint) { ell.setFrame(x - r, y - r, r * 2, r * 2); paintWith(p, ell) }
    override fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint) {
        line.setLine(x0, y0, x1, y1)
        val q = if (p.style == Paint.Style.STROKE) p else Paint(Paint.Style.STROKE).also { it.color = p.color; it.strokeWidth = p.strokeWidth }
        paintWith(q, line)
    }
    override fun drawArc(rect: RectF, startDeg: Float, sweepDeg: Float, p: Paint) {
        // android measures angles clockwise from 3 o'clock, java2d counter-clockwise
        paintWith(p, Arc2D.Float(rect.left, rect.top, rect.width(), rect.height(), -startDeg, -sweepDeg, Arc2D.OPEN))
    }
    override fun drawPath(path: Path, p: Paint) {
        val p2 = Path2D.Float()
        for (pts in path.all()) {
            p2.moveTo(pts[0], pts[1])
            var i = 2
            while (i < pts.size) { p2.lineTo(pts[i], pts[i + 1]); i += 2 }
            p2.closePath()
        }
        for (c in path.circles) p2.append(Ellipse2D.Float(c[0] - c[2], c[1] - c[2], c[2] * 2, c[2] * 2), false)
        paintWith(p, p2)
    }
    override fun drawText(s: String, x: Float, y: Float, p: Paint) {
        g.font = font(p)
        g.color = color(p.color)
        g.composite = AlphaComposite.SrcOver
        val w = g.fontMetrics.stringWidth(s)
        val dx = when (p.textAlign) { Align.LEFT -> 0f; Align.CENTER -> -w / 2f; Align.RIGHT -> -w.toFloat() }
        g.drawString(s, x + dx, y)
    }
    override fun measureText(s: String, p: Paint): Float { g.font = font(p); return g.fontMetrics.stringWidth(s).toFloat() }
    override fun darkness(x: Float, y: Float, r: Float, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        g.paint = RadialGradientPaint(x, y, r, floatArrayOf(0f, 0.4f, 1f),
            arrayOf(Color(0, 0, 0, 0), Color(0, 0, 0, 0), Color(0, 0, 0, a)), MultipleGradientPaint.CycleMethod.NO_CYCLE)
        g.fill(Rectangle2D.Float(-10f, -10f, width + 20, height + 20))
    }

    override fun save() { stack.push(g.transform to g.clip) }
    override fun restore() { val (t, c) = stack.pop(); g.transform = t; g.clip = c }
    override fun translate(dx: Float, dy: Float) = g.translate(dx.toDouble(), dy.toDouble())
    override fun rotate(deg: Float, px: Float, py: Float) = g.rotate(Math.toRadians(deg.toDouble()), px.toDouble(), py.toDouble())
    override fun scale(sx: Float, sy: Float, px: Float, py: Float) {
        g.translate(px.toDouble(), py.toDouble()); g.scale(sx.toDouble(), sy.toDouble()); g.translate(-px.toDouble(), -py.toDouble())
    }
    override fun clipRect(l: Float, t: Float, r: Float, b: Float) = g.clip(Rectangle2D.Float(l, t, r - l, b - t))
}
