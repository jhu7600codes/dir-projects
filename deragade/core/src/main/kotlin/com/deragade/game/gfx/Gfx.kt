package com.deragade.game.gfx

/**
 * the tiny drawing api the whole game draws through. android implements it on Canvas,
 * the linux build on java2d. it mirrors the bits of android.graphics the game uses so
 * drawing code reads the same on both.
 */
interface Gfx {
    val width: Float
    val height: Float

    fun clear(color: Int)
    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint)
    fun drawRect(rect: RectF, p: Paint) = drawRect(rect.left, rect.top, rect.right, rect.bottom, p)
    fun drawRoundRect(rect: RectF, rx: Float, ry: Float, p: Paint)
    fun drawCircle(x: Float, y: Float, r: Float, p: Paint)
    fun drawLine(x0: Float, y0: Float, x1: Float, y1: Float, p: Paint)
    fun drawArc(rect: RectF, startDeg: Float, sweepDeg: Float, p: Paint)
    fun drawPath(path: Path, p: Paint)
    fun drawText(s: String, x: Float, y: Float, p: Paint)
    fun measureText(s: String, p: Paint): Float
    /** everything black except a soft hole of radius [r] around (x, y) */
    fun darkness(x: Float, y: Float, r: Float, alpha: Float)

    fun save()
    fun restore()
    fun translate(dx: Float, dy: Float)
    fun rotate(deg: Float, px: Float, py: Float)
    fun scale(sx: Float, sy: Float, px: Float, py: Float)
    fun clipRect(l: Float, t: Float, r: Float, b: Float)
}

enum class Align { LEFT, CENTER, RIGHT }
enum class Font { BODY, DISPLAY }

/** drawing style, like android's Paint but only what we use. */
class Paint(var style: Style = Style.FILL) {
    enum class Style { FILL, STROKE }
    var color: Int = Color.WHITE
    var strokeWidth = 1f
    var textSize = 16f
    var textAlign = Align.LEFT
    var font = Font.BODY
    /** additive blend, for glows */
    var additive = false
    var roundCap = true
    var alpha: Int
        get() = (color ushr 24) and 0xff
        set(v) { color = (color and 0x00ffffff) or (v.coerceIn(0, 255) shl 24) }
}

class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) {
    constructor(o: RectF) : this(o.left, o.top, o.right, o.bottom)
    fun set(l: Float, t: Float, r: Float, b: Float) { left = l; top = t; right = r; bottom = b }
    fun width() = right - left
    fun height() = bottom - top
    fun centerX() = (left + right) / 2
    fun centerY() = (top + bottom) / 2
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

/** polygon/circle path. only straight segments, which is all the game draws. */
class Path {
    /** each contour is a flat list of x,y pairs; a contour with a circle is stored separately */
    val contours = ArrayList<FloatArray>()
    val circles = ArrayList<FloatArray>()
    private var cur = FloatArrayBuilder()

    fun reset() { contours.clear(); circles.clear(); cur = FloatArrayBuilder() }
    fun moveTo(x: Float, y: Float) { flush(); cur.add(x); cur.add(y) }
    fun lineTo(x: Float, y: Float) { cur.add(x); cur.add(y) }
    fun close() = flush()
    fun addCircle(x: Float, y: Float, r: Float) { circles += floatArrayOf(x, y, r) }
    fun addRect(l: Float, t: Float, r: Float, b: Float) {
        flush(); cur.add(l); cur.add(t); cur.add(r); cur.add(t); cur.add(r); cur.add(b); cur.add(l); cur.add(b); flush()
    }
    /** contours including the one still being built */
    fun all(): List<FloatArray> { flush(); return contours }
    private fun flush() { if (cur.size >= 4) contours += cur.toArray(); cur = FloatArrayBuilder() }
}

class FloatArrayBuilder {
    private var a = FloatArray(16)
    var size = 0; private set
    fun add(v: Float) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v }
    fun toArray() = a.copyOf(size)
}

object Color {
    const val BLACK = 0xFF000000.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val TRANSPARENT = 0
    const val RED = 0xFFFF0000.toInt()
    const val CYAN = 0xFF00FFFF.toInt()
    const val GRAY = 0xFF888888.toInt()
    const val LTGRAY = 0xFFCCCCCC.toInt()
    fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
    fun argb(a: Int, r: Int, g: Int, b: Int) =
        (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    fun alpha(c: Int) = (c ushr 24) and 0xff
    fun red(c: Int) = (c shr 16) and 0xff
    fun green(c: Int) = (c shr 8) and 0xff
    fun blue(c: Int) = c and 0xff
}
