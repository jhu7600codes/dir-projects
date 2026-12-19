package app.rmc.root

import app.rmc.engine.FrameSource
import app.rmc.engine.RawFrame

/**
 * polls the screen with `screencap` (raw rgba) through one long-lived su shell.
 * raw output = header (w, h, format, and a dataspace int on newer android) + w*h*4 bytes.
 * the stream is read row by row into a half-res luminance frame, so only one row (~4 kb) and the
 * small frame live in memory, never the full 10 mb capture.
 */
class ScreenGrabber : FrameSource {
    override val frameIntervalMs = 200L

    override fun next(timeoutMs: Long): RawFrame? = grab()

    private var shell: RootShell? = null
    private var total = 0L
    private var header = 0
    private var row = ByteArray(0)
    private val head = ByteArray(32)

    fun open(): String? {
        // size only, as text: no capture is pulled into the app for this
        val sizeTxt = Su.text("screencap | wc -c", 30).trim()
        val dims = Su.text("screencap | head -c 8 | od -An -tu4", 30).trim().split(Regex("\\s+"))
        total = sizeTxt.toLongOrNull() ?: return "screencap failed (no output)"
        val w = dims.getOrNull(0)?.toLongOrNull() ?: return "screencap failed (no header)"
        val h = dims.getOrNull(1)?.toLongOrNull() ?: return "screencap failed (no header)"
        val hdr = total - w * h * 4
        if (w <= 0 || h <= 0 || hdr !in 8..32) return "unexpected screencap output ($total bytes for ${w}x$h)"
        header = hdr.toInt()
        shell?.close()
        shell = try { RootShell() } catch (t: Throwable) { return "can't open root shell: ${t.message}" }
        return null
    }

    /**
     * one frame. screencap grabs the screen and only then starts writing, so the capture moment is
     * taken as just before the first byte shows up.
     */
    fun grab(): RawFrame? {
        val sh = shell ?: return null
        val t0 = System.nanoTime()
        sh.send("screencap 2>/dev/null")
        val first = sh.stdout.read(head, 0, header)
        if (first <= 0) return null
        val tFirst = System.nanoTime()
        if (first < header && !sh.readFully(head, header - first, first)) return null
        val w = le(head, 0)
        val h = le(head, 4)
        if (w.toLong() * h * 4 + header != total) return null
        if (row.size != w * 4) row = ByteArray(w * 4)
        val f = RawFrame(w, h, tFirst - minOf(8_000_000L, (tFirst - t0) / 4))
        for (y in 0 until h) {
            if (!sh.readFully(row, row.size)) return null
            if (y and 1 == 0) RawFrame.fillRow(f, y, row, 0)
        }
        return f
    }

    private fun le(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or
            ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)

    override fun close() {
        shell?.close()
        shell = null
    }
}
