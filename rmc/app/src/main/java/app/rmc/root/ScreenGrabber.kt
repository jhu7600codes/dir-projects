package app.rmc.root

import app.rmc.engine.RawFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * polls the screen with `screencap` (raw rgba) through one long-lived su shell.
 * raw output = header (w, h, format, and a dataspace int on newer android) + w*h*4 bytes,
 * so the first one-shot capture tells us the total size and the header length.
 */
class ScreenGrabber {
    private var shell: RootShell? = null
    private var buf = ByteArray(0)
    private var total = 0
    private var header = 0

    fun open(): String? {
        val probe = Su.exec("screencap", 30)
        if (!probe.ok || probe.out.size < 16) return "screencap failed: ${probe.err.trim()}"
        val bb = ByteBuffer.wrap(probe.out).order(ByteOrder.LITTLE_ENDIAN)
        val w = bb.getInt(0)
        val h = bb.getInt(4)
        val px = w.toLong() * h * 4
        val hdr = probe.out.size - px
        if (w <= 0 || h <= 0 || hdr !in 8..32) return "unexpected screencap output (${probe.out.size} bytes for ${w}x$h)"
        total = probe.out.size
        header = hdr.toInt()
        buf = ByteArray(total)
        shell?.close()
        shell = try { RootShell() } catch (t: Throwable) { return "can't open root shell: ${t.message}" }
        return null
    }

    /**
     * one frame. screencap grabs the screen and only then starts writing, so the capture moment is
     * taken as just before the first byte shows up. the buffer is reused, so use the frame before the next grab.
     */
    fun grab(): RawFrame? {
        val sh = shell ?: return null
        val t0 = System.nanoTime()
        sh.send("screencap 2>/dev/null")
        val first = sh.stdout.read(buf, 0, total)
        if (first <= 0) return null
        val tFirst = System.nanoTime()
        var off = first
        while (off < total) {
            val n = sh.stdout.read(buf, off, total - off)
            if (n < 0) return null
            off += n
        }
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        val w = bb.getInt(0)
        val h = bb.getInt(4)
        if (w.toLong() * h * 4 + header != total.toLong()) return null
        return RawFrame(buf, header, w, h, tFirst - minOf(8_000_000L, (tFirst - t0) / 4))
    }

    fun close() {
        shell?.close()
        shell = null
    }
}
