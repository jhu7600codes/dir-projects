package com.pravdatv.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.pravdatv.core.Headline
import com.pravdatv.core.Product
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** the full-screen pictures the broadcast shows when no youtube video is on */
abstract class CanvasScreen(context: Context) : View(context) {
    var clock: () -> Long = { System.currentTimeMillis() }
    var zone: ZoneId = ZoneId.of("Europe/Moscow")

    protected val bold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    protected val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    protected val p = Paint(Paint.ANTI_ALIAS_FLAG)

    protected fun hm(ms: Long = clock()): String = Instant.ofEpochMilli(ms).atZone(zone).format(HM)

    /** wrapped text, returns its height */
    protected fun Canvas.block(text: String, x: Float, y: Float, width: Int, size: Float, color: Int, bold: Boolean = false, maxLines: Int = 3, center: Boolean = false): Float {
        tp.reset(); tp.isAntiAlias = true
        tp.textSize = size; tp.color = color; tp.textAlign = Paint.Align.LEFT
        tp.typeface = if (bold) this@CanvasScreen.bold else Typeface.SANS_SERIF
        val l = StaticLayout.Builder.obtain(text, 0, text.length, tp, width.coerceAtLeast(1))
            .setAlignment(if (center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build()
        save(); translate(x, y); l.draw(this); restore()
        return l.height.toFloat()
    }

    protected fun Canvas.line(text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) {
        tp.reset(); tp.isAntiAlias = true
        tp.textSize = size; tp.color = color; tp.textAlign = align
        tp.typeface = if (bold) this@CanvasScreen.bold else Typeface.SANS_SERIF
        drawText(text, x, y, tp)
    }

    /** keeps redrawing while shown (the clocks and animations) */
    override fun onDraw(canvas: Canvas) {
        draw2(canvas)
        if (visibility == VISIBLE) postInvalidateDelayed(frameMs)
    }

    protected open val frameMs = 33L
    abstract fun draw2(c: Canvas)

    companion object {
        val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
        val HMS: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
        const val BLUE = 0xFF0061FE.toInt()
    }
}

/**
 * a test card: what shows while tuning, when the kids channel is off the air, and when a video
 * can't be played ("технические неполадки")
 */
class TestCardView(context: Context) : CanvasScreen(context) {
    var caption = "настраиваемся…"
    var sub = ""
    override val frameMs = 500L

    private val bars = intArrayOf(0xFFC0C0C0.toInt(), 0xFFC0C000.toInt(), 0xFF00C0C0.toInt(), 0xFF00C000.toInt(), 0xFFC000C0.toInt(), 0xFFC00000.toInt(), 0xFF0000C0.toInt())

    override fun draw2(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xFF6E6E6E.toInt())
        // grid
        p.color = 0xFFDDDDDD.toInt(); p.strokeWidth = h / 260
        val step = h / 10
        var x = (w % step) / 2
        while (x < w) { c.drawLine(x, 0f, x, h, p); x += step }
        var y = step / 2
        while (y < h) { c.drawLine(0f, y, w, y, p); y += step }
        // the circle with the bars inside
        val r = h * 0.37f
        val cx = w / 2; val cy = h * 0.44f
        c.save()
        val clip = android.graphics.Path().apply { addCircle(cx, cy, r, android.graphics.Path.Direction.CW) }
        c.clipPath(clip)
        c.drawColor(0xFF202020.toInt())
        val bw = 2 * r / bars.size
        bars.forEachIndexed { i, col -> p.color = col; c.drawRect(cx - r + i * bw, cy - r * 0.55f, cx - r + (i + 1) * bw, cy + r * 0.15f, p) }
        // greyscale steps
        for (i in 0 until 6) { val g = 255 * i / 5; p.color = Color.rgb(g, g, g); c.drawRect(cx - r + i * (2 * r / 6), cy + r * 0.15f, cx - r + (i + 1) * (2 * r / 6), cy + r * 0.45f, p) }
        p.color = Color.BLACK; c.drawRect(cx - r, cy + r * 0.45f, cx + r, cy + r, p)
        c.restore()
        p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = h / 150
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.FILL
        // the name box at the top of the circle
        p.color = BLUE
        val box = RectF(cx - r * 0.62f, cy - r * 0.86f, cx + r * 0.62f, cy - r * 0.6f)
        c.drawRoundRect(box, h / 80, h / 80, p)
        c.line("ПРАВДА ТВ", cx, box.bottom - box.height() * 0.24f, box.height() * 0.62f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
        // the clock in the black band
        c.line(Instant.ofEpochMilli(clock()).atZone(zone).format(HMS), cx, cy + r * 0.8f, r * 0.2f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
        // the caption on a black plate under the circle
        val capTop = cy + r + h * 0.03f
        val plateH = if (sub.isEmpty()) h * 0.08f else h * 0.13f
        p.color = 0xE6000000.toInt()
        c.drawRoundRect(RectF(w * 0.18f, capTop, w * 0.82f, capTop + plateH), h / 80, h / 80, p)
        c.block(caption, w * 0.2f, capTop + h * 0.012f, (w * 0.6f).toInt(), h * 0.045f, Color.WHITE, bold = true, maxLines = 1, center = true)
        if (sub.isNotEmpty()) c.block(sub, w * 0.2f, capTop + h * 0.07f, (w * 0.6f).toInt(), h * 0.03f, 0xFFDDDDDD.toInt(), maxLines = 1, center = true)
    }
}

/** an ad break slot: one of jhu's own products */
class AdView(context: Context) : CanvasScreen(context) {
    var product: Product? = null
    var startMs = 0L
    var lengthMs = 15_000L

    /** a product's pictures: assets/ads/<name without spaces>/icon.png, logo.png (a wordmark, drawn instead of icon and name) and shot*.png */
    private class Art(val icon: Bitmap?, val logo: Bitmap?, val shots: List<Bitmap>)
    private val art = HashMap<String, Art>()

    private fun art(pr: Product): Art = art.getOrPut(pr.name) {
        val dir = "ads/" + pr.name.lowercase().replace(" ", "")
        val am = context.assets
        fun load(f: String) = runCatching { am.open("$dir/$f").use { BitmapFactory.decodeStream(it) } }.getOrNull()
        val files = runCatching { am.list(dir)?.toList() }.getOrNull().orEmpty()
        Art(load("icon.png"), load("logo.png"), files.filter { it.startsWith("shot") }.sorted().mapNotNull { load(it) })
    }

    override fun draw2(c: Canvas) {
        val pr = product ?: return
        val w = width.toFloat(); val h = height.toFloat()
        val t = (clock() - startMs).coerceIn(0, lengthMs)
        val base = runCatching { Color.parseColor(pr.color) }.getOrDefault(BLUE)
        p.shader = LinearGradient(0f, 0f, w, h, base, darker(base), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // rays from the middle, slowly turning
        c.save(); c.rotate(t / 60f, w / 2, h / 2)
        p.color = 0x22FFFFFF
        for (i in 0 until 12) { c.drawRect(w / 2 - h / 40, -h, w / 2 + h / 40, h / 2, p); c.rotate(30f, w / 2, h / 2) }
        c.restore()
        c.line("РЕКЛАМА", h * 0.05f, h * 0.08f, h * 0.035f, 0xCCFFFFFF.toInt(), bold = true)
        c.line("скачать: dir-projects-site.vercel.app", w / 2, h * 0.93f, h * 0.035f, 0xCCFFFFFF.toInt(), align = Paint.Align.CENTER)
        // the fast-talked small print, like the real ones
        val a = art(pr)
        // (left of the phone when there is one)
        if (t > 4_000) pr.fine?.let {
            if (a.shots.isNotEmpty()) c.block(it, w * 0.07f, h * 0.8f, (w * 0.46f).toInt(), h * 0.022f, 0x99FFFFFF.toInt(), maxLines = 3, center = true)
            else c.block(it, w * 0.05f, h * 0.81f, (w * 0.9f).toInt(), h * 0.022f, 0x99FFFFFF.toInt(), maxLines = 3, center = true)
        }
        val pop = easeOut(min(1f, t / 400f))
        val breathe = 1f + 0.03f * sin(t / 250f)
        when {
            // icon and name on the left, the screenshots flipping in a phone on the right
            a.shots.isNotEmpty() -> {
                val cx = w * 0.3f
                // without an icon the name moves up to the middle
                val ny = if (a.icon != null || a.logo != null) h * 0.58f else h * 0.46f
                if (a.logo != null) logo(c, a.logo, cx, h * 0.34f, w * 0.38f * pop * breathe, h * 0.4f)
                else {
                    a.icon?.let { icon(c, it, cx, h * 0.3f, h * 0.24f * pop * breathe) }
                    c.line(pr.name, cx, ny, h * 0.12f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
                }
                if (t > 700) c.block(pr.tagline, w * 0.07f, ny + h * 0.06f, (w * 0.46f).toInt(), h * 0.045f, Color.WHITE, maxLines = 3, center = true)
                phone(c, a.shots, t, w * 0.74f, h * 0.47f, h * 0.72f, pop)
            }
            // the icon above the name
            a.icon != null -> {
                icon(c, a.icon, w / 2, h * 0.3f, h * 0.26f * pop * breathe)
                c.line(pr.name, w / 2, h * 0.6f, h * 0.13f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
                if (t > 700) c.block(pr.tagline, w * 0.12f, h * 0.66f, (w * 0.76f).toInt(), h * 0.05f, Color.WHITE, maxLines = 2, center = true)
            }
            // just the name, popping in and breathing
            else -> {
                val scale = (0.6f + 0.4f * pop) * breathe
                c.save(); c.scale(scale, scale, w / 2, h * 0.42f)
                c.line(pr.name, w / 2, h * 0.48f, h * 0.2f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
                c.restore()
                if (t > 700) c.block(pr.tagline, w * 0.12f, h * 0.58f, (w * 0.76f).toInt(), h * 0.055f, Color.WHITE, maxLines = 2, center = true)
            }
        }
    }

    /** a wordmark, as wide as [maxW] allows without getting taller than [maxH] */
    private fun logo(c: Canvas, b: Bitmap, cx: Float, cy: Float, maxW: Float, maxH: Float) {
        if (maxW <= 1f) return
        val k = min(maxW / b.width, maxH / b.height)
        val bw = b.width * k; val bh = b.height * k
        p.color = Color.WHITE
        p.isFilterBitmap = true
        c.drawBitmap(b, null, RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2), p)
    }

    private fun icon(c: Canvas, b: Bitmap, cx: Float, cy: Float, size: Float) {
        if (size <= 1f) return
        // a soft shadow under it
        p.color = 0x44000000
        c.drawRoundRect(RectF(cx - size / 2, cy - size / 2 + size * 0.05f, cx + size / 2, cy + size / 2 + size * 0.05f), size * 0.22f, size * 0.22f, p)
        p.color = Color.WHITE
        p.isFilterBitmap = true
        c.drawBitmap(b, null, RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2), p)
    }

    /** a phone, slightly tilted, flipping through the screenshots across the break */
    private fun phone(c: Canvas, shots: List<Bitmap>, t: Long, cx: Float, cy: Float, ph: Float, pop: Float) {
        val first = shots[0]
        val landscape = first.width > first.height
        // the frame follows the first shot's shape
        val ratio = first.width.toFloat() / first.height
        val sh = if (landscape) ph * 0.5f else ph
        val sw = sh * ratio
        val bezel = sh * 0.035f
        c.save()
        c.translate(cx, cy + (1 - pop) * ph * 0.6f)
        c.rotate(-6f)
        val outer = RectF(-sw / 2 - bezel, -sh / 2 - bezel, sw / 2 + bezel, sh / 2 + bezel)
        p.color = 0x55000000
        c.drawRoundRect(RectF(outer.left + bezel, outer.top + bezel * 1.5f, outer.right + bezel, outer.bottom + bezel * 1.5f), bezel * 3, bezel * 3, p)
        p.color = 0xFF111111.toInt()
        c.drawRoundRect(outer, bezel * 3, bezel * 3, p)
        val screen = RectF(-sw / 2, -sh / 2, sw / 2, sh / 2)
        val per = lengthMs / shots.size
        val i = (t / per).toInt().coerceIn(0, shots.size - 1)
        val into = t - i * per
        c.save()
        c.clipRect(screen)
        p.isFilterBitmap = true
        p.alpha = 255
        // the previous shot under the new one while it fades in
        if (i > 0 && into < 400) c.drawBitmap(shots[i - 1], null, fit(shots[i - 1], screen), p)
        p.alpha = if (i > 0) (min(1f, into / 400f) * 255).toInt() else 255
        c.drawBitmap(shots[i], null, fit(shots[i], screen), p)
        p.alpha = 255
        c.restore()
        c.restore()
    }

    /** cover the screen, cropping what sticks out */
    private fun fit(b: Bitmap, r: RectF): RectF {
        val k = maxOf(r.width() / b.width, r.height() / b.height)
        val bw = b.width * k; val bh = b.height * k
        return RectF(r.centerX() - bw / 2, r.centerY() - bh / 2, r.centerX() + bw / 2, r.centerY() + bh / 2)
    }

    private fun easeOut(x: Float) = 1 - (1 - x) * (1 - x)
    private fun darker(c: Int) = Color.rgb(Color.red(c) / 3, Color.green(c) / 3, Color.blue(c) / 3)
}

/** правда тв: новости: the synth voice reads headlines over this picture */
class NewsView(context: Context) : CanvasScreen(context) {
    var headlines: List<Headline> = emptyList()
    var index = 0
    var bulletin = ""

    override fun draw2(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val t = clock()
        // the studio: deep blue, a slowly turning globe of rings, light stripes
        p.shader = LinearGradient(0f, 0f, w, h, 0xFF001A4D.toInt(), 0xFF000814.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.72f, h * 0.4f, h * 0.55f, 0x660061FE, 0x000061FE, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = h / 400; p.color = 0x553D8BFF
        val gx = w * 0.72f; val gy = h * 0.4f; val gr = h * 0.33f
        c.drawCircle(gx, gy, gr, p)
        for (i in 0 until 6) {
            val k = ((t / 40 + i * 30) % 180) / 180f
            val rx = abs(gr * kotlin.math.cos(k * PI)).toFloat()
            c.drawOval(gx - rx, gy - gr, gx + rx, gy + gr, p)
        }
        for (i in 1 until 6) { val yy = gy - gr + i * gr / 3; val half = kotlin.math.sqrt((gr * gr - (yy - gy) * (yy - gy)).coerceAtLeast(0f)); c.drawLine(gx - half, yy, gx + half, yy, p) }
        p.style = Paint.Style.FILL

        // the label
        p.color = BLUE
        c.drawRoundRect(RectF(h * 0.05f, h * 0.06f, h * 0.05f + h * 0.42f, h * 0.15f), h / 90, h / 90, p)
        c.line("НОВОСТИ", h * 0.05f + h * 0.21f, h * 0.13f, h * 0.06f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
        c.line(bulletin, h * 0.05f, h * 0.21f, h * 0.035f, 0xCCFFFFFF.toInt())

        // lower third with the headline being read
        val boxTop = h * 0.6f
        p.color = 0xEEFFFFFF.toInt()
        c.drawRect(0f, boxTop, w, h * 0.86f, p)
        p.color = BLUE
        c.drawRect(0f, boxTop, h * 0.02f, h * 0.86f, p)
        val hl = headlines.getOrNull(index)
        if (hl != null) {
            c.block(hl.title, h * 0.06f, boxTop + h * 0.025f, (w - h * 0.4f).toInt(), h * 0.055f, 0xFF0A0A0A.toInt(), bold = true, maxLines = 3)
            c.line(hl.outlet, w - h * 0.05f, h * 0.83f, h * 0.032f, 0xFF555555.toInt(), align = Paint.Align.RIGHT)
        } else {
            c.block("загружаем новости…", h * 0.06f, boxTop + h * 0.03f, (w * 0.8f).toInt(), h * 0.055f, 0xFF0A0A0A.toInt(), bold = true)
        }
        // the clock box and the ticker
        p.color = BLUE
        c.drawRect(0f, h * 0.86f, h * 0.22f, h * 0.94f, p)
        c.line(hm(t), h * 0.11f, h * 0.918f, h * 0.05f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
        p.color = 0xFF0B1630.toInt()
        c.drawRect(h * 0.22f, h * 0.86f, w, h * 0.94f, p)
        if (headlines.isNotEmpty()) {
            val tick = headlines.joinToString("   •   ") { it.title } + "   •   "
            tp.textSize = h * 0.038f; tp.typeface = Typeface.SANS_SERIF
            val tw = tp.measureText(tick)
            val off = ((t / 8) % tw.toLong()).toFloat()
            c.save(); c.clipRect(h * 0.22f, h * 0.86f, w, h * 0.94f)
            var x = h * 0.24f - off
            while (x < w) { c.line(tick, x, h * 0.912f, h * 0.038f, Color.WHITE); x += tw }
            c.restore()
        }
    }
}

/** ад's music between blocks: the song plays (audio only) over this */
class IntroView(context: Context) : CanvasScreen(context) {
    var channelName = "ад"
    var track = ""

    override fun draw2(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val t = clock()
        c.drawColor(Color.BLACK)
        val pulse = 0.5f + 0.5f * sin(t / 300f)
        p.shader = RadialGradient(w / 2, h * 1.1f, h * (0.9f + 0.1f * pulse), 0xAAFF1500.toInt(), 0x00000000, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        c.line(channelName.uppercase(), w / 2, h * 0.52f, h * 0.34f, 0xFFFF2A1A.toInt(), bold = true, align = Paint.Align.CENTER)
        // equaliser
        val n = 24
        val bw = w * 0.5f / n
        for (i in 0 until n) {
            val v = 0.3f + 0.7f * abs(sin(t / (180f + i * 17) + i))
            p.color = 0xFFFF5A3A.toInt()
            c.drawRect(w * 0.25f + i * bw + bw * 0.15f, h * 0.75f - v * h * 0.1f, w * 0.25f + (i + 1) * bw - bw * 0.15f, h * 0.75f, p)
        }
        c.line("сейчас звучит", w / 2, h * 0.82f, h * 0.035f, 0x99FFFFFF.toInt(), align = Paint.Align.CENTER)
        c.block(track, w * 0.1f, h * 0.84f, (w * 0.8f).toInt(), h * 0.045f, Color.WHITE, bold = true, maxLines = 1, center = true)
    }
}

/** срочно: a breaking headline cutting into whatever channel is on */
class BreakingView(context: Context) : CanvasScreen(context) {
    var headline: Headline? = null

    override fun draw2(c: Canvas) {
        val hl = headline ?: return
        val w = width.toFloat(); val h = height.toFloat()
        val t = clock()
        p.color = 0xF0000000.toInt()
        c.drawRect(0f, 0f, w, h, p)
        val on = (t / 500) % 2 == 0L
        p.color = if (on) 0xFFE00000.toInt() else 0xFFA00000.toInt()
        c.drawRect(0f, h * 0.28f, w, h * 0.42f, p)
        c.line("СРОЧНО", h * 0.06f, h * 0.385f, h * 0.1f, Color.WHITE, bold = true)
        c.line("правда тв: новости  •  ${hm(t)}", w - h * 0.06f, h * 0.375f, h * 0.035f, Color.WHITE, align = Paint.Align.RIGHT)
        p.color = Color.WHITE
        c.drawRect(0f, h * 0.42f, w, h * 0.7f, p)
        c.block(hl.title, h * 0.06f, h * 0.45f, (w - h * 0.12f).toInt(), h * 0.06f, 0xFF0A0A0A.toInt(), bold = true, maxLines = 3)
        c.line(hl.outlet, w - h * 0.06f, h * 0.68f, h * 0.032f, 0xFF555555.toInt(), align = Paint.Align.RIGHT)
    }
}
