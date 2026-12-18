package app.rmc.macro

/**
 * one input from the macro. [frame] is a physics tick, so its time is frame / fps.
 * button: 1 jump, 2 left, 3 right (non platformer files don't store it, always 1).
 */
data class MacroInput(val frame: Long, val button: Int, val player2: Boolean, val down: Boolean)

data class Macro(
    val author: String,
    val description: String,
    val durationSec: Float,
    val gameVersion: Int,
    val fps: Double,
    val seed: Int,
    val coins: Int,
    val ldm: Boolean,
    val platformer: Boolean,
    val botName: String,
    val botVersion: Int,
    val levelId: Long,
    val levelName: String,
    val deaths: List<Long>,
    /** sorted by frame, p1 before p2 on the same frame */
    val inputs: List<MacroInput>,
) {
    val lastFrame: Long get() = inputs.lastOrNull()?.frame ?: 0L

    /** macro length in seconds: the header duration if it's sane, else the last input */
    val lengthSec: Double
        get() {
            val byInputs = lastFrame / fps
            val d = durationSec.toDouble()
            return if (d.isFinite() && d > 0 && d >= byInputs) d else byInputs
        }

    fun timeOf(frame: Long): Double = frame / fps
}

class MacroFormatException(msg: String) : Exception(msg)

/**
 * reader for GDReplayFormat v2 (.gdr2), following maxnut's gdr2 branch (gdr.hpp, binarystream.hpp):
 * - ints and bools: unsigned leb128
 * - strings: leb128 length + raw bytes
 * - float / double: ieee754 big endian
 * header order: "GDR", version, input tag, author, description, duration(f32), gameVersion,
 * framerate(f64), seed, coins, ldm, platformer, bot name, bot version, level id, level name,
 * extension (len + bytes), deaths (count + deltas), input count, p1 count, p1 inputs, p2 inputs.
 * an input is one leb128: (delta << 1 | down), or (delta << 3 | button << 1 | down) for platformer.
 * if the input tag isn't empty each input is followed by len + extension bytes.
 */
object Gdr2 {
    fun parse(bytes: ByteArray): Macro {
        val r = Reader(bytes)
        if (bytes.size < 4 || bytes[0] != 'G'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != 'R'.code.toByte()) {
            throw MacroFormatException("not a gdr file (no GDR magic)")
        }
        r.pos = 3
        val version = r.uleb().toInt()
        if (version != 2) throw MacroFormatException("gdr version $version, only gdr2 is supported")
        val tag = r.str()
        val author = r.str()
        val description = r.str()
        val duration = r.f32()
        val gameVersion = r.uleb().toInt()
        val fps = r.f64()
        val seed = r.uleb().toInt()
        val coins = r.uleb().toInt()
        val ldm = r.uleb() != 0L
        val platformer = r.uleb() != 0L
        val botName = r.str()
        val botVersion = r.uleb().toInt()
        val levelId = r.uleb()
        val levelName = r.str()
        r.skip(r.uleb())

        if (!(fps > 0 && fps < 100_000)) throw MacroFormatException("bad framerate $fps")

        val deathCount = r.uleb()
        if (deathCount > bytes.size) throw MacroFormatException("bad death count")
        val deaths = ArrayList<Long>(deathCount.toInt())
        var dp = 0L
        repeat(deathCount.toInt()) {
            dp += r.uleb()
            deaths += dp
        }

        val total = r.uleb()
        var p1Left = r.uleb()
        val inputs = ArrayList<MacroInput>(minOf(total, bytes.size.toLong()).toInt())
        var p = 0L
        var p2 = p1Left == 0L
        while (!r.atEnd()) {
            val packed = r.uleb()
            val down = packed and 1L == 1L
            val button: Int
            val delta: Long
            if (platformer) {
                button = ((packed shr 1) and 3L).toInt()
                delta = packed ushr 3
            } else {
                button = 1
                delta = packed ushr 1
            }
            p += delta
            inputs += MacroInput(p, button, p2, down)
            if (tag.isNotEmpty()) r.skip(r.uleb())
            if (!p2) {
                p1Left--
                if (p1Left <= 0L) {
                    p2 = true
                    p = 0L
                }
            }
        }
        // stable sort keeps p1 before p2 on the same frame
        inputs.sortWith(compareBy { it.frame })

        return Macro(
            author, description, duration, gameVersion, fps, seed, coins, ldm, platformer,
            botName, botVersion, levelId, levelName, deaths, inputs,
        )
    }

    private class Reader(val b: ByteArray) {
        var pos = 0
        fun atEnd() = pos >= b.size
        private fun byte(): Int {
            if (pos >= b.size) throw MacroFormatException("file ends too early")
            return b[pos++].toInt() and 0xff
        }

        fun uleb(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                val x = byte()
                if (shift < 64) result = result or ((x and 0x7f).toLong() shl shift)
                if (x and 0x80 == 0) return result
                shift += 7
                if (shift > 70) throw MacroFormatException("broken varint")
            }
        }

        fun str(): String {
            val len = uleb()
            if (len > 0xffff || pos + len > b.size) throw MacroFormatException("bad string length $len")
            val s = String(b, pos, len.toInt(), Charsets.UTF_8)
            pos += len.toInt()
            return s
        }

        fun skip(n: Long) {
            if (n < 0 || pos + n > b.size) throw MacroFormatException("bad extension length $n")
            pos += n.toInt()
        }

        fun f32(): Float {
            var v = 0
            repeat(4) { v = (v shl 8) or byte() }
            return Float.fromBits(v)
        }

        fun f64(): Double {
            var v = 0L
            repeat(8) { v = (v shl 8) or byte().toLong() }
            return Double.fromBits(v)
        }
    }
}

/** writer, used by tests and the "export test macro" debug path */
object Gdr2Writer {
    fun write(m: Macro, inputTag: String = "", inputExt: ByteArray = ByteArray(0)): ByteArray {
        val o = java.io.ByteArrayOutputStream()
        fun uleb(v0: Long) {
            var v = v0
            do {
                var x = (v and 0x7f).toInt()
                v = v ushr 7
                if (v != 0L) x = x or 0x80
                o.write(x)
            } while (v != 0L)
        }
        fun str(s: String) {
            val b = s.toByteArray()
            uleb(b.size.toLong()); o.write(b)
        }
        o.write("GDR".toByteArray())
        uleb(2)
        str(inputTag)
        str(m.author); str(m.description)
        val f = m.durationSec.toRawBits()
        for (i in 3 downTo 0) o.write((f ushr (i * 8)) and 0xff)
        uleb(m.gameVersion.toLong())
        val d = m.fps.toRawBits()
        for (i in 7 downTo 0) o.write(((d ushr (i * 8)) and 0xff).toInt())
        uleb(m.seed.toLong()); uleb(m.coins.toLong())
        uleb(if (m.ldm) 1 else 0); uleb(if (m.platformer) 1 else 0)
        str(m.botName); uleb(m.botVersion.toLong())
        uleb(m.levelId); str(m.levelName)
        uleb(0)
        uleb(m.deaths.size.toLong())
        var p = 0L
        for (x in m.deaths) { uleb(x - p); p = x }
        uleb(m.inputs.size.toLong())
        val p1 = m.inputs.filter { !it.player2 }.sortedBy { it.frame }
        val p2 = m.inputs.filter { it.player2 }.sortedBy { it.frame }
        uleb(p1.size.toLong())
        for (list in listOf(p1, p2)) {
            p = 0L
            for (i in list) {
                val delta = i.frame - p
                p = i.frame
                val down = if (i.down) 1L else 0L
                uleb(if (m.platformer) (delta shl 3) or (i.button.toLong() shl 1) or down else (delta shl 1) or down)
                if (inputTag.isNotEmpty()) { uleb(inputExt.size.toLong()); o.write(inputExt) }
            }
        }
        return o.toByteArray()
    }
}
