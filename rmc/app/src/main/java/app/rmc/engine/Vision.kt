package app.rmc.engine

import kotlin.math.abs

/**
 * a screencap frame kept as half-res luminance (1 byte per 2x2 pixels), filled while the raw stream
 * is read, so a 1080p capture costs ~0.6 mb instead of ~10 mb. coords are still full-res.
 * [atNs] is the estimated capture moment.
 */
class RawFrame(val w: Int, val h: Int, val atNs: Long, val lumBuf: ByteArray = ByteArray(((w + 1) / 2) * ((h + 1) / 2))) {
    val hw = (w + 1) / 2

    fun lum(x: Int, y: Int): Int = lumBuf[(y shr 1) * hw + (x shr 1)].toInt() and 0xff

    companion object {
        fun lumOf(r: Int, g: Int, b: Int) = (r * 77 + g * 150 + b * 29) shr 8

        /** from a full rgba8888 buffer (tests, one-off captures) */
        fun fromRgba(buf: ByteArray, off: Int, w: Int, h: Int, atNs: Long): RawFrame {
            val f = RawFrame(w, h, atNs)
            for (y in 0 until h step 2) fillRow(f, y, buf, off + y * w * 4)
            return f
        }

        /** writes one even full-res row (rgba at [rowOff]) into the half-res buffer */
        fun fillRow(f: RawFrame, y: Int, row: ByteArray, rowOff: Int) {
            val base = (y shr 1) * f.hw
            var x = 0
            while (x < f.w) {
                val i = rowOff + x * 4
                f.lumBuf[base + (x shr 1)] = lumOf(row[i].toInt() and 0xff, row[i + 1].toInt() and 0xff, row[i + 2].toInt() and 0xff).toByte()
                x += 2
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
    const val STEP = 3
    private val bandCenters = floatArrayOf(0.25f, 0.5f, 0.82f)
    private const val BAND_HALF = 0.06f

    fun strips(f: RawFrame): Strips {
        val landscape = f.w >= f.h
        val long = if (landscape) f.w else f.h
        val short = if (landscape) f.h else f.w
        val n = long / STEP
        val bands = Array(bandCenters.size) { bi ->
            val c = bandCenters[bi]
            val a = ((c - BAND_HALF) * short).toInt().coerceIn(0, short - 1)
            val b = ((c + BAND_HALF) * short).toInt().coerceIn(a + 1, short)
            val rows = (a until b step maxOf(1, (b - a) / 6)).toList()
            FloatArray(n) { k ->
                val l = k * STEP
                var s = 0
                for (r in rows) s += if (landscape) f.lum(l, r) else f.lum(r, l)
                s.toFloat() / rows.size
            }
        }
        return Strips(bands, f.atNs)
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
            val maxShift = a.size / 4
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
                    var i = 0
                    for (ty in 0 until th) {
                        val py = oy + (ty * STEP * sy).toInt()
                        for (tx in 0 until tw) {
                            sum += abs(f.lum(ox + (tx * STEP * sx).toInt(), py) - pix[i++])
                        }
                    }
                    val v = sum.toFloat() / (tw * th)
                    if (v < best) best = v
                }
                dx += 4
            }
            dy += 4
        }
        return best
    }
}
