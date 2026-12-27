package app.inthisapp.press

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import org.json.JSONArray
import java.io.File
import kotlin.math.min

/** mixes voices, music and little noises into one track and encodes it as aac */
object SoundPress {
    const val RATE = 44100

    class Packet(val data: ByteArray, val timeUs: Long)
    class Track(val format: MediaFormat, val packets: List<Packet>)

    fun encode(clips: String, totalMs: Int): Track = toAac(mix(JSONArray(clips), totalMs))

    private fun mix(clips: JSONArray, totalMs: Int): ShortArray {
        val out = FloatArray((totalMs.toLong() * RATE / 1000).toInt())
        for (i in 0 until clips.length()) {
            val c = clips.getJSONObject(i)
            val wav = Wav.load(File(c.getString("path")))
            if (wav.samples.size < 2) continue
            val start = (c.getLong("start_ms") * RATE / 1000).toInt()
            val gain = c.optDouble("gain", 1.0).toFloat()
            val loop = c.optBoolean("loop", false)
            val fade = (c.optLong("fade_ms", 0) * RATE / 1000).toInt()
            val step = wav.rate.toDouble() / RATE
            val length = if (loop) out.size - start else (wav.samples.size / step).toInt()
            val end = min(out.size, start + length)
            for (o in start.coerceAtLeast(0) until end) {
                val at = (o - start) * step
                val whole = at.toInt()
                val part = (at - whole).toFloat()
                val n = wav.samples.size
                val a = wav.samples[whole % n]
                val b = if (loop) wav.samples[(whole + 1) % n] else wav.samples[min(whole + 1, n - 1)]
                val left = end - o
                val soft = if (fade > 0 && left < fade) left / fade.toFloat() else 1f
                out[o] += (a + (b - a) * part) * gain * soft
            }
        }
        // soft limit, so voice on top of music never crackles
        return ShortArray(out.size) {
            val x = out[it] / 32768f
            val y = if (x > 0.8f) 0.8f + 0.2f * (1 - 1 / (1 + (x - 0.8f) * 5))
            else if (x < -0.8f) -0.8f - 0.2f * (1 - 1 / (1 + (-x - 0.8f) * 5)) else x
            (y * 32767f).toInt().toShort()
        }
    }

    private fun toAac(pcm: ShortArray): Track {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val packets = ArrayList<Packet>()
            var outFormat: MediaFormat? = null
            var at = 0
            var fed = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!fed) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val buffer = codec.getInputBuffer(i)!!
                        buffer.clear()
                        val n = min(buffer.remaining() / 2, pcm.size - at)
                        buffer.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(pcm, at, n)
                        fed = at + n >= pcm.size
                        val flags = if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                        codec.queueInputBuffer(i, 0, n * 2, at * 1_000_000L / RATE, flags)
                        at += n
                    }
                }
                val o = codec.dequeueOutputBuffer(info, if (fed) 5_000 else 0)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outFormat = codec.outputFormat
                } else if (o >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val data = ByteArray(info.size)
                        codec.getOutputBuffer(o)!!.apply { position(info.offset); get(data) }
                        packets.add(Packet(data, info.presentationTimeUs))
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return Track(outFormat ?: error("the sound encoder gave no format"), packets)
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }
}
