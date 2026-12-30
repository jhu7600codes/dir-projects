package app.romorse

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * a sine tone that can be switched on and off right away. a small thread keeps the audio
 * track fed while it's in use and goes to sleep after two silent seconds.
 */
class Beeper {
    private val lock = Object()
    @Volatile private var on = false
    @Volatile private var dead = false
    @Volatile private var pitch = 600
    private var started = false

    fun key(down: Boolean, hz: Int = pitch) = synchronized(lock) {
        if (dead) return@synchronized
        pitch = hz
        on = down
        if (down && !started) {
            started = true
            thread(name = "beeper", isDaemon = true) { runCatching { run() } }
        }
        lock.notifyAll()
    }

    fun release() = synchronized(lock) {
        dead = true
        lock.notifyAll()
    }

    private fun run() {
        val rate = AudioTrack.getNativeOutputSampleRate(android.media.AudioManager.STREAM_MUSIC)
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
            )
            .setBufferSizeInBytes(maxOf(min, 1024))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.play()
            val buf = ShortArray(rate / 200)
            val ramp = 1f / (rate * 0.005f) // 5 ms fade, so it doesn't click
            var level = 0f
            var phase = 0.0
            var silent = 0
            while (!dead) {
                if (silent > rate * 2) {
                    track.pause()
                    track.flush()
                    synchronized(lock) { while (!on && !dead) lock.wait() }
                    if (dead) break
                    track.play()
                    silent = 0
                }
                val step = 2 * PI * pitch / rate
                for (i in buf.indices) {
                    level = if (on) minOf(1f, level + ramp) else maxOf(0f, level - ramp)
                    buf[i] = (sin(phase) * level * 0.6 * Short.MAX_VALUE).toInt().toShort()
                    phase = (phase + step) % (2 * PI)
                }
                silent = if (level == 0f) silent + buf.size else 0
                if (track.write(buf, 0, buf.size) < 0) break
            }
        } finally {
            track.release()
            synchronized(lock) { started = false }
        }
    }
}
