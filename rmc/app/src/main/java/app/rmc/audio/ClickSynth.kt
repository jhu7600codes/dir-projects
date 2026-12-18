package app.rmc.audio

import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * makes the built-in mechanical click samples, so the apk ships no audio files.
 * a down click is a sharp noisy transient + two damped plastic resonances + a low thump,
 * an up click is shorter, quieter and higher. a few variants each so repeats don't sound looped.
 */
object ClickSynth {
    const val RATE = 48000

    fun ensureDefaults(dir: File, variants: Int = 4) {
        dir.mkdirs()
        for (i in 0 until variants) {
            val d = File(dir, "down_$i.wav")
            val u = File(dir, "up_$i.wav")
            if (!d.exists()) writeWav(d, render(down = true, seed = 100 + i))
            if (!u.exists()) writeWav(u, render(down = false, seed = 200 + i))
        }
    }

    fun render(down: Boolean, seed: Int): ShortArray {
        val r = Random(seed)
        val ms = if (down) 45 else 32
        val n = RATE * ms / 1000
        val out = FloatArray(n)
        val f1 = (if (down) 2300f else 3400f) * (0.92f + r.nextFloat() * 0.16f)
        val f2 = (if (down) 4700f else 6200f) * (0.92f + r.nextFloat() * 0.16f)
        val thumpF = 140f + r.nextFloat() * 60f
        val amp = if (down) 1f else 0.55f
        // tiny second contact a few ms later, like the switch bouncing
        val bounceAt = (RATE * (if (down) 0.0035 else 0.0022) * (0.8 + r.nextDouble() * 0.4)).toInt()
        for (i in 0 until n) {
            val t = i.toFloat() / RATE
            var s = 0f
            for ((start, gain) in listOf(0 to 1f, bounceAt to 0.35f)) {
                if (i < start) continue
                val tt = (i - start).toFloat() / RATE
                val noise = (r.nextFloat() * 2f - 1f) * exp(-tt * 1400f)
                val res1 = sin(2 * PI.toFloat() * f1 * tt) * exp(-tt * (if (down) 160f else 230f))
                val res2 = sin(2 * PI.toFloat() * f2 * tt) * exp(-tt * 320f) * 0.5f
                s += gain * (noise * 0.9f + res1 * 0.55f + res2)
            }
            if (down) s += sin(2 * PI.toFloat() * thumpF * t) * exp(-t * 90f) * 0.45f
            out[i] = s * amp
        }
        // short fade out so the tail never clicks itself
        val fade = RATE / 500
        for (k in 0 until fade) out[n - 1 - k] *= k.toFloat() / fade
        var peak = 1e-6f
        for (v in out) peak = maxOf(peak, kotlin.math.abs(v))
        val norm = 0.85f / peak * amp
        return ShortArray(n) { (out[it] * norm * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort() }
    }

    fun writeWav(f: File, pcm: ShortArray, rate: Int = RATE) {
        val data = pcm.size * 2
        val bb = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + data).put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(data)
        for (s in pcm) bb.putShort(s)
        FileOutputStream(f).use { it.write(bb.array()) }
    }
}
