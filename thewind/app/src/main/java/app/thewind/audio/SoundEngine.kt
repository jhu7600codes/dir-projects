package app.thewind.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx { HOOK, SLING, OVER, CATCH, SHUTTER, TRIAN, UNLOCK, GUST, TICK, THUNDER, CHECKPOINT }

/**
 * everything you hear is synthesized on the fly, no audio files: wind whoosh that follows your
 * swipes, city hum with the odd car horn, plane engines, rain hiss, sfx and a chill generative tune.
 */
object SoundEngine {
    private const val RATE = 22050
    private const val BLOCK = 512

    @Volatile var wind = 0f        // 0..1
    @Volatile var city = 0f        // 0..1
    @Volatile var engine = 0f      // 0..1 plane danger
    @Volatile var rain = 0f        // 0..1
    @Volatile var musicOn = false
    @Volatile var mood = 0         // 0 day, 1 night, 2 trian
    @Volatile var musicVolume = 0.55f
    /** 0 = normal music, 1 = synth boss theme, 2 = a custom track is playing elsewhere, keep quiet */
    @Volatile var boss = 0
    @Volatile var sfxVolume = 0.8f

    private var thread: Thread? = null
    @Volatile private var running = false

    private class Voice(val sfx: Sfx, val len: Int) { var t = 0; val seed = Random.nextFloat() }
    private val pending = java.util.concurrent.ConcurrentLinkedQueue<Sfx>()

    fun play(s: Sfx) { if (running && sfxVolume > 0.01f) pending.add(s) }

    fun start() {
        if (running) return
        if (android.os.Build.FINGERPRINT == "robolectric") return // headless tests have no speakers
        running = true
        thread = Thread({ loop() }, "thewind-audio").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun stop() {
        running = false
        thread?.join(300)
        thread = null
    }

    private fun loop() {
        val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minBuf, BLOCK * 4 * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: run { running = false; return }
        track.play()
        val buf = FloatArray(BLOCK)
        val voices = ArrayList<Voice>()
        val rnd = Random(7)

        // smoothed params
        var sWind = 0f; var sCity = 0f; var sEngine = 0f; var sRain = 0f; var sMusic = 0f
        // filters
        var windLp = 0f; var windLp2 = 0f; var brown = 0f; var rainHp = 0f; var rainPrev = 0f; var engLp = 0f
        var enginePhase = 0.0
        // horn
        var hornT = -1; var hornNext = RATE * 8
        // music
        var sample = 0L
        val padPhase = DoubleArray(4)
        var pluckT = 0; var pluckFreq = 440.0; var pluckPhase = 0.0
        var step = 0

        val scales = arrayOf(
            intArrayOf(0, 2, 4, 7, 9, 12, 14, 16),     // day: major pentatonic
            intArrayOf(0, 3, 5, 7, 10, 12, 15, 17),    // night: minor pentatonic
            intArrayOf(0, 2, 4, 6, 7, 11, 12, 14),     // trian: lydian, a bit strange
        )
        val chords = arrayOf(intArrayOf(0, 4, 7, 11), intArrayOf(-3, 0, 4, 7), intArrayOf(-7, -3, 0, 4), intArrayOf(-5, -1, 2, 7))
        fun midi(n: Int) = 220.0 * Math.pow(2.0, n / 12.0)

        while (running) {
            while (true) { val s = pending.poll() ?: break; if (voices.size < 10) voices += Voice(s, lengthOf(s)) }
            val sv = sfxVolume
            for (i in 0 until BLOCK) {
                sWind += (wind - sWind) * 0.0006f
                sCity += (city - sCity) * 0.0002f
                sEngine += (engine - sEngine) * 0.0008f
                sRain += (rain - sRain) * 0.0003f
                sMusic += ((if (musicOn && boss != 2) musicVolume else 0f) - sMusic) * 0.0002f

                val white = rnd.nextFloat() * 2f - 1f
                // wind: low passed noise whose brightness follows strength
                val cut = 0.01f + sWind * 0.09f
                windLp += (white - windLp) * cut
                windLp2 += (windLp - windLp2) * cut
                var out = windLp2 * (0.25f + sWind * 2.6f) * sv

                // city: brown rumble + horns now and then
                brown = (brown + white * 0.02f) * 0.995f
                out += brown * 0.9f * sCity * sv
                if (sCity > 0.05f) {
                    if (hornT < 0 && --hornNext <= 0) { hornT = 0; hornNext = RATE * (6 + rnd.nextInt(12)) }
                    if (hornT >= 0) {
                        val tt = hornT.toFloat() / RATE
                        val f = if (hornT < RATE / 5) 392f else 330f
                        val env = if (tt < 0.42f) 1f else 0f
                        out += (if (sin(2 * PI * f * tt) > 0) 1f else -1f) * 0.018f * env * sCity * sv
                        if (++hornT > RATE / 2) hornT = -1
                    }
                }
                // plane engine roar
                if (sEngine > 0.001f) {
                    enginePhase += 2 * PI * (70 + sEngine * 60) / RATE
                    engLp += (white - engLp) * 0.2f
                    out += (engLp * 0.6f + sin(enginePhase).toFloat() * 0.4f) * sEngine * 0.5f * sv
                }
                // rain hiss (high passed noise)
                rainHp = 0.9f * (rainHp + white - rainPrev); rainPrev = white
                out += rainHp * 0.06f * sRain * sv

                // music
                if (sMusic > 0.002f && boss == 1) {
                    // boss theme: driving minor bass, a kick and a stabby lead
                    val beat = (RATE * 0.25).toInt()
                    val pos = (sample % beat).toInt()
                    val n = (sample / beat).toInt()
                    val bassLine = intArrayOf(0, 0, 12, 0, 3, 3, 15, 3, -2, -2, 10, -2, -4, -4, 8, 5)
                    val bf = midi(bassLine[n % 16] - 24)
                    padPhase[0] += 2 * PI * bf / RATE
                    val saw = ((padPhase[0] / (2 * PI)) % 1.0 * 2 - 1).toFloat()
                    val be = exp(-pos / (RATE * 0.18)).toFloat()
                    out += saw * 0.05f * (0.4f + 0.6f * be) * sMusic
                    if (n % 4 == 0 || n % 16 == 10) {
                        val kt = pos.toFloat() / RATE
                        out += sin(2 * PI * (120 * exp(-kt * 22.0) + 45) * kt).toFloat() * exp(-kt * 14f) * 0.22f * sMusic
                    }
                    if (n % 2 == 1) out += white * exp(-pos / (RATE * 0.02)).toFloat() * 0.05f * sMusic
                    if (pos == 0 && rnd.nextFloat() < 0.55f) { pluckT = 0; pluckFreq = midi(bassLine[n % 16] + intArrayOf(12, 15, 19, 24)[rnd.nextInt(4)]) }
                    if (pluckT < RATE / 3) {
                        pluckPhase += 2 * PI * pluckFreq / RATE
                        val e = exp(-pluckT / (RATE * 0.08)).toFloat()
                        out += (if (sin(pluckPhase) > 0) 1f else -1f) * e * 0.035f * sMusic
                        pluckT++
                    }
                } else if (sMusic > 0.002f) {
                    val m = mood.coerceIn(0, 2)
                    val beat = (RATE * 0.42).toInt()
                    val bar = (sample / (beat * 8)).toInt()
                    val chord = chords[bar % chords.size]
                    var pad = 0f
                    for (k in 0 until 4) {
                        padPhase[k] += 2 * PI * midi(chord[k] - 12 + if (m == 2) 1 else 0) / RATE
                        pad += sin(padPhase[k]).toFloat()
                    }
                    val breathe = 0.75f + 0.25f * sin(2 * PI * sample / (RATE * 6.0)).toFloat()
                    out += pad * 0.022f * breathe * sMusic
                    if (sample % beat == 0L) {
                        step++
                        val sc = scales[m]
                        if (rnd.nextFloat() < if (m == 1) 0.5f else 0.75f) {
                            pluckT = 0
                            pluckFreq = midi(chord[0] + sc[(step * 3 + rnd.nextInt(3)) % sc.size] + 12)
                        }
                    }
                    if (pluckT < RATE) {
                        pluckPhase += 2 * PI * pluckFreq / RATE
                        val e = exp(-pluckT / (RATE * 0.25)).toFloat()
                        out += (sin(pluckPhase) + 0.3 * sin(pluckPhase * 2)).toFloat() * e * 0.07f * sMusic
                        pluckT++
                    }
                }

                // one shots
                var vi = 0
                while (vi < voices.size) {
                    val v = voices[vi]
                    out += voice(v, white) * sv
                    if (++v.t >= v.len) voices.removeAt(vi) else vi++
                }
                buf[i] = (out * 0.9f).coerceIn(-1f, 1f)
                sample++
            }
            track.write(buf, 0, BLOCK, AudioTrack.WRITE_BLOCKING)
        }
        runCatching { track.stop(); track.release() }
    }

    private fun lengthOf(s: Sfx) = (RATE * when (s) {
        Sfx.HOOK -> 0.25; Sfx.SLING -> 0.7; Sfx.OVER -> 1.2; Sfx.CATCH -> 0.5; Sfx.SHUTTER -> 0.18
        Sfx.TRIAN -> 1.6; Sfx.UNLOCK -> 0.8; Sfx.GUST -> 1.2; Sfx.TICK -> 0.04; Sfx.THUNDER -> 2.0
        Sfx.CHECKPOINT -> 0.5
    }).toInt()

    private fun voice(v: Voice, noise: Float): Float {
        val t = v.t.toFloat() / RATE
        val p = v.t.toFloat() / v.len
        fun s(f: Float) = sin(2 * PI.toFloat() * f * t)
        return when (v.sfx) {
            Sfx.HOOK -> (s(520f) + 0.5f * s(1040f)) * exp(-t * 18f) * 0.25f + noise * exp(-t * 60f) * 0.1f
            Sfx.SLING -> {
                val f = 200f + 1400f * p * p
                (sin(2 * PI.toFloat() * f * t * 0.5f) * 0.15f + noise * 0.35f) * sin(PI.toFloat() * p)
            }
            Sfx.OVER -> {
                val f = 440f * exp(-t * 1.6f)
                (s(f) * (0.7f + 0.3f * s(7f))) * (1f - p) * 0.28f
            }
            Sfx.CATCH -> (s(880f) * exp(-t * 6f) + s(1320f) * exp(-(t - 0.08f).coerceAtLeast(0f) * 6f) * (if (t > 0.08f) 1f else 0f)) * 0.18f
            Sfx.SHUTTER -> noise * (if (t < 0.03f || (t > 0.09f && t < 0.12f)) 0.5f else 0f)
            Sfx.TRIAN -> {
                val notes = floatArrayOf(392f, 523f, 659f, 784f, 1047f)
                val i = (t / 0.18f).toInt().coerceAtMost(4)
                val lt = t - i * 0.18f
                (s(notes[i]) + 0.4f * s(notes[i] * 1.5f)) * exp(-lt * 4f) * 0.16f * (1f - p * 0.5f)
            }
            Sfx.UNLOCK -> {
                val f = if (t < 0.12f) 660f else 990f
                s(f) * exp(-((t % 0.12f)) * 8f) * 0.2f * (1f - p)
            }
            Sfx.GUST -> noise * sin(PI.toFloat() * p) * 0.12f
            Sfx.TICK -> s(1800f) * (1f - p) * 0.15f
            Sfx.THUNDER -> noise * exp(-t * 2f) * 0.5f * (0.6f + 0.4f * s(9f))
            Sfx.CHECKPOINT -> (s(523f) + s(784f)) * exp(-t * 5f) * 0.14f
        }
    }
}
