package app.rmc.engine

import kotlin.math.abs

/**
 * a screen frame as small luminance: one byte per [sc]x[sc] block of the real screen, so 1080p costs
 * ~0.6 mb at sc=2 and ~0.1 mb at the 60 fps capture's sc=4..5. coords passed to [lum] stay full-res
 * (w x h), so templates cut from real screenshots still line up. [atNs] = capture moment (nanoTime base).
 */
class RawFrame(val w: Int, val h: Int, val atNs: Long, val sc: Int = 2) {
    val cols = (w + sc - 1) / sc
    val rows = (h + sc - 1) / sc
    val lumBuf = ByteArray(cols * rows)

    fun lum(x: Int, y: Int): Int = lumBuf[(y / sc).coerceIn(0, rows - 1) * cols + (x / sc).coerceIn(0, cols - 1)].toInt() and 0xff
    fun cell(c: Int, r: Int): Int = lumBuf[r * cols + c].toInt() and 0xff

    /** blanks a full-res rect (the overlay), so its flashing never looks like motion */
    fun mask(x0: Int, y0: Int, x1: Int, y1: Int) {
        val c0 = (x0 / sc).coerceIn(0, cols); val c1 = ((x1 + sc - 1) / sc).coerceIn(0, cols)
        val r0 = (y0 / sc).coerceIn(0, rows); val r1 = ((y1 + sc - 1) / sc).coerceIn(0, rows)
        for (r in r0 until r1) java.util.Arrays.fill(lumBuf, r * cols + c0, r * cols + c1, 0)
    }

    companion object {
        fun lumOf(r: Int, g: Int, b: Int) = (r * 77 + g * 150 + b * 29) shr 8

        /** from a full rgba8888 buffer (tests, one-off captures) */
        fun fromRgba(buf: ByteArray, off: Int, w: Int, h: Int, atNs: Long, sc: Int = 2): RawFrame {
            val f = RawFrame(w, h, atNs, sc)
            for (y in 0 until h step sc) fillRow(f, y, buf, off + y * w * 4)
            return f
        }

        /** writes one full-res rgba row (y a multiple of sc) into the small buffer */
        fun fillRow(f: RawFrame, y: Int, row: ByteArray, rowOff: Int) {
            val base = (y / f.sc) * f.cols
            var x = 0
            var c = 0
            while (x < f.w) {
                val i = rowOff + x * 4
                f.lumBuf[base + c] = lumOf(row[i].toInt() and 0xff, row[i + 1].toInt() and 0xff, row[i + 2].toInt() and 0xff).toByte()
                x += f.sc; c++
            }
        }
    }
}

/** a few 1d luminance strips along the long (scroll) axis */
class Strips(val bands: Array<FloatArray>, val atNs: Long)

data class MotionResult(val moving: Boolean, val shift: Int, val diff: Float, val local: Boolean = false)

/**
 * motion detection for "has the level started moving". gd scrolls along the long axis, so each band
 * is averaged across the short axis and the best 1d shift between two frames is searched.
 * a fade (menu -> level transition) changes brightness but has no shift, so it doesn't count.
 */
object Vision {
    private val bandCenters = floatArrayOf(0.25f, 0.5f, 0.82f)
    private const val BAND_HALF = 0.06f

    /** one strip per band along the long axis, one value per grid cell, averaged across the band */
    fun strips(f: RawFrame): Strips {
        val landscape = f.w >= f.h
        val long = if (landscape) f.cols else f.rows
        val short = if (landscape) f.rows else f.cols
        val bands = Array(bandCenters.size) { bi ->
            val c = bandCenters[bi]
            val a = ((c - BAND_HALF) * short).toInt().coerceIn(0, short - 1)
            val b = ((c + BAND_HALF) * short).toInt().coerceIn(a + 1, short)
            val step = maxOf(1, (b - a) / 6)
            var cnt = 0
            for (r in a until b step step) cnt++
            FloatArray(long) { l ->
                var sum = 0
                var r = a
                while (r < b) { sum += if (landscape) f.cell(l, r) else f.cell(r, l); r += step }
                sum.toFloat() / cnt
            }
        }
        return Strips(bands, f.atNs)
    }

    /** how alike two moments look, allowing a small scroll: mean abs diff, 0 = same */
    fun distance(a: Strips, b: Strips): Float {
        var sum = 0f
        for (i in a.bands.indices) sum += bestShift(a.bands[i], b.bands[i], a.bands[i].size / 8).second
        return sum / a.bands.size
    }

    /** mean abs diff with no shift, how much changed at all */
    fun change(a: Strips, b: Strips): Float {
        var sum = 0f
        for (i in a.bands.indices) sum += sad(a.bands[i], b.bands[i], 0)
        return sum / a.bands.size
    }

    /** mean abs diff between a and b with b shifted by s */
    fun sad(a: FloatArray, b: FloatArray, s: Int): Float {
        var sum = 0f
        var cnt = 0
        val from = maxOf(0, -s)
        val to = minOf(a.size, b.size - s)
        for (i in from until to) { sum += abs(a[i] - b[i + s]); cnt++ }
        return if (cnt == 0) Float.MAX_VALUE else sum / cnt
    }

    fun bestShift(a: FloatArray, b: FloatArray, maxShift: Int): Pair<Int, Float> {
        var best = 0
        var bestV = sad(a, b, 0)
        for (s in -maxShift..maxShift) {
            if (s == 0) continue
            val v = sad(a, b, s)
            if (v < bestV) { bestV = v; best = s }
        }
        return best to bestV
    }

    /**
     * prev -> cur. moving when most bands find a real shift that explains the change much better
     * than no shift at all.
     */
    fun motion(prev: Strips, cur: Strips, noiseFloor: Float = 1.5f): MotionResult {
        var votes = 0
        var shiftSum = 0
        var diffSum = 0f
        val segDiffs = ArrayList<Float>()
        for (i in prev.bands.indices) {
            val a = prev.bands[i]
            val b = cur.bands[i]
            val maxShift = a.size / 8
            val d0 = sad(a, b, 0)
            diffSum += d0
            val (s, v) = bestShift(a, b, maxShift)
            if (s != 0 && d0 > noiseFloor && v < d0 * 0.7f) { votes++; shiftSum += s }
            // per segment diffs, to spot something small moving on a still background
            val seg = maxOf(1, a.size / SEGMENTS)
            for (k in 0 until SEGMENTS) {
                var sum = 0f
                val from = k * seg
                val to = minOf(a.size, from + seg)
                for (j in from until to) sum += abs(a[j] - b[j])
                if (to > from) segDiffs += sum / (to - from)
            }
        }
        val n = prev.bands.size
        segDiffs.sort()
        val median = if (segDiffs.isEmpty()) 0f else segDiffs[segDiffs.size / 2]
        val top = segDiffs.lastOrNull() ?: 0f
        // a fade or flash changes every segment, a moving icon only a couple
        val local = top > LOCAL_MIN && median < noiseFloor * 1.5f
        return MotionResult(votes * 2 > n, if (votes > 0) shiftSum / votes else 0, diffSum / n, local)
    }

    private const val SEGMENTS = 12
    private const val LOCAL_MIN = 10f
}

/**
 * a small grayscale patch cut out of a screenshot, with where it was on screen.
 * matched only around that spot (+- [margin] px) since gd's ui doesn't move.
 */
class Template(val x: Int, val y: Int, val w: Int, val h: Int, val screenW: Int, val screenH: Int, val pix: IntArray) {
    companion object {
        const val STEP = 2

        fun fromLum(lum: (Int, Int) -> Int, x: Int, y: Int, w: Int, h: Int, screenW: Int, screenH: Int): Template {
            val tw = w / STEP
            val th = h / STEP
            val p = IntArray(tw * th) { i -> lum(x + (i % tw) * STEP, y + (i / tw) * STEP) }
            return Template(x, y, w, h, screenW, screenH, p)
        }

        fun serialize(t: Template): String =
            listOf(t.x, t.y, t.w, t.h, t.screenW, t.screenH).joinToString(",") + ";" +
                android.util.Base64.encodeToString(ByteArray(t.pix.size) { t.pix[it].toByte() }, android.util.Base64.NO_WRAP)

        fun deserialize(s: String): Template? = try {
            val (head, body) = s.split(";", limit = 2)
            val n = head.split(",").map { it.toInt() }
            val b = android.util.Base64.decode(body, android.util.Base64.NO_WRAP)
            Template(n[0], n[1], n[2], n[3], n[4], n[5], IntArray(b.size) { b[it].toInt() and 0xff })
        } catch (_: Throwable) { null }
    }

    /** mean abs diff (0..255) of the best placement near the stored spot; lower = better */
    fun score(f: RawFrame, margin: Int = 24): Float {
        // screenshot and capture can differ in size (or be rotated the same way), so scale the spot
        val sx = f.w.toFloat() / screenW
        val sy = f.h.toFloat() / screenH
        val tw = w / STEP
        val th = h / STEP
        var best = Float.MAX_VALUE
        val posStep = maxOf(4, f.sc)
        val baseX = (x * sx).toInt()
        val baseY = (y * sy).toInt()
        var dy = -margin
        while (dy <= margin) {
            var dx = -margin
            while (dx <= margin) {
                val ox = baseX + dx
                val oy = baseY + dy
                if (ox >= 0 && oy >= 0 && ox + (w * sx).toInt() <= f.w && oy + (h * sy).toInt() <= f.h) {
                    var sum = 0L
                    var n = 0
                    // no point sampling finer than the frame itself
                    val k = maxOf(1, f.sc / STEP)
                    var ty = 0
                    while (ty < th) {
                        val py = oy + (ty * STEP * sy).toInt()
                        var tx = 0
                        while (tx < tw) {
                            sum += abs(f.lum(ox + (tx * STEP * sx).toInt(), py) - pix[ty * tw + tx])
                            n++
                            tx += k
                        }
                        ty += k
                    }
                    val v = sum.toFloat() / maxOf(1, n)
                    if (v < best) best = v
                }
                dx += posStep
            }
            dy += posStep
        }
        return best
    }
}
