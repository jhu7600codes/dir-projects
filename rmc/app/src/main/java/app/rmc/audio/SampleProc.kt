package app.rmc.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tanh

/**
 * makes clicks louder than the game. soundpool can't go past full scale and shares the media
 * stream with gd, so the gain is baked into the samples: decode (wav/mp3/ogg/...), mono, gain,
 * then a soft limiter so the transient gets fatter instead of hard clipping.
 */
object SampleProc {
    class Pcm(val data: FloatArray, val rate: Int)

    fun boosted(src: File, outDir: File, db: Float): File {
        if (db <= 0.05f) return src
        outDir.mkdirs()
        val out = File(outDir, "${src.parentFile?.name}_${src.nameWithoutExtension}_${(db * 10).toInt()}_${src.lastModified()}.wav")
        if (out.exists()) return out
        val pcm = runCatching { decode(src) }.getOrNull() ?: return src
        val g = 10f.pow(db / 20f)
        // normalize first so every sample starts from the same peak, then push into the limiter
        var peak = 1e-6f
        for (v in pcm.data) peak = maxOf(peak, abs(v))
        val k = 0.9f / peak * g
        val o = ShortArray(pcm.data.size) { (limit(pcm.data[it] * k) * 32767f).toInt().toShort() }
        ClickSynth.writeWav(out, o, pcm.rate)
        return out
    }

    /** linear up to 0.6, then a tanh knee up to 1.0 */
    fun limit(x: Float): Float {
        val a = abs(x)
        if (a <= 0.6f) return x
        val y = 0.6f + 0.4f * tanh((a - 0.6f) / 0.4f)
        return if (x < 0) -y else y
    }

    fun decode(f: File): Pcm = parseWav(f) ?: decodeCodec(f)

    /** 16-bit pcm wav, any channel count, straight from the bytes */
    private fun parseWav(f: File): Pcm? {
        val b = f.readBytes()
        if (b.size < 44 || String(b, 0, 4) != "RIFF" || String(b, 8, 4) != "WAVE") return null
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var ch = 1; var rate = 44100; var bits = 16; var fmt = 1
        while (pos + 8 <= b.size) {
            val id = String(b, pos, 4)
            val len = bb.getInt(pos + 4)
            val body = pos + 8
            if (id == "fmt ") {
                fmt = bb.getShort(body).toInt(); ch = bb.getShort(body + 2).toInt()
                rate = bb.getInt(body + 4); bits = bb.getShort(body + 14).toInt()
            } else if (id == "data") {
                if (fmt != 1 || bits != 16) return null
                val frames = minOf(len, b.size - body) / (2 * ch)
                val out = FloatArray(frames) { i ->
                    var s = 0f
                    for (c in 0 until ch) s += bb.getShort(body + (i * ch + c) * 2) / 32768f
                    s / ch
                }
                return Pcm(out, rate)
            }
            pos = body + len + (len and 1)
        }
        return null
    }

    private fun decodeCodec(f: File): Pcm {
        val ex = MediaExtractor()
        ex.setDataSource(f.absolutePath)
        val track = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0)
        codec.start()
        var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val out = ArrayList<Float>()
        val info = MediaCodec.BufferInfo()
        var inDone = false
        try {
            while (true) {
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    ch = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    val buf = codec.getOutputBuffer(o)!!.order(ByteOrder.LITTLE_ENDIAN)
                    buf.position(info.offset)
                    val sb = buf.asShortBuffer()
                    val frames = info.size / 2 / ch
                    for (k in 0 until frames) {
                        var s = 0f
                        for (c in 0 until ch) s += sb.get(k * ch + c) / 32768f
                        out += s / ch
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    if (out.size > rate * 2) break // a click never needs more than 2 s
                }
            }
        } finally {
            codec.stop(); codec.release(); ex.release()
        }
        return Pcm(out.toFloatArray(), rate)
    }
}
