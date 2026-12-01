package com.deragade.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.deragade.game.logic.BeatClock
import com.deragade.game.logic.Fx
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * procedural music + sfx on a streaming AudioTrack. it is also the game's clock:
 * beat() maps the frames the speaker has actually played back to beats, so hazards
 * line up with what you hear even across tempo changes.
 */
class Synth : BeatClock {
    private val sr = 44100
    private val chunk = 256
    private val track: AudioTrack
    private val thread: Thread
    @Volatile private var running = true

    // tempo map: each segment starts at a frame with a beat + bpm
    private class Seg(val frame: Long, val beat: Double, val bpm: Double, val slow: Boolean)
    private class Pending(val bpm: Double, val at: Double, val slow: Boolean)
    private val segs = ArrayList<Seg>()
    private val pending = ArrayList<Pending>()
    private val lock = Any()

    private var written = 0L
    private var writeBeat = 0.0
    private var writeBpm = 120.0
    private var pitch = 1.0
    private var step = -1L

    private val sfxQ = ConcurrentLinkedQueue<Fx>()
    private val rnd = Random(7)

    // last seen head position, for smoothing the coarse playback head
    private var lastHead = -1L
    private var lastHeadNs = 0L

    // ------------------------------------------------------------ clock

    override val beat: Double
        get() {
            val head = track.playbackHeadPosition.toLong() and 0xffffffffL
            val now = System.nanoTime()
            if (head != lastHead) { lastHead = head; lastHeadNs = now }
            val extra = if (track.playState == AudioTrack.PLAYSTATE_PLAYING)
                min((now - lastHeadNs) * sr / 1e9, sr * 0.04) else 0.0
            val f = head + extra
            synchronized(lock) {
                var s = segs[0]
                for (x in segs) if (x.frame <= f) s = x else break
                return s.beat + (f - s.frame) / sr * s.bpm / 60.0
            }
        }

    override val bpm: Double
        get() {
            val f = track.playbackHeadPosition.toLong() and 0xffffffffL
            synchronized(lock) {
                var s = segs[0]
                for (x in segs) if (x.frame <= f) s = x else break
                return s.bpm
            }
        }

    override fun setTempo(bpm: Double, atBeat: Double, slow: Boolean) {
        synchronized(lock) {
            pending += Pending(bpm, atBeat, slow)
            pending.sortBy { it.at }
        }
    }

    fun sfx(e: Fx) { sfxQ += e }

    fun pause() { if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause() }
    fun resume() { if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play() }

    fun release() {
        running = false
        try { track.pause(); track.flush() } catch (_: Exception) {}
        thread.join(500)
        track.release()
    }

    // ------------------------------------------------------------ voices

    private enum class V { KICK, SNARE, HAT, BASS, LEAD, BLIP, NOISE, SWEEP_DOWN, ARP, ICE }

    private class Voice(val type: V, val freq: Double, val amp: Double, val len: Double) {
        var t = 0.0
        var phase = 0.0
        var lp = 0.0
        var prevNoise = 0.0
    }

    private val voices = ArrayList<Voice>()

    // pattern state, re-rolled every few bars
    private var kicks = BooleanArray(16)
    private var snares = BooleanArray(16)
    private var hats = BooleanArray(16)
    private var bassLine = IntArray(16)
    private var leadLine = IntArray(16)
    private var progression = intArrayOf(0, -4, 3, -2)
    private val scale = intArrayOf(0, 3, 5, 7, 10, 12, 15)

    private fun newPattern() {
        kicks = BooleanArray(16) { it % 4 == 0 }
        if (rnd.nextBoolean()) kicks[14] = true
        if (rnd.nextInt(3) == 0) kicks[10] = true
        snares = BooleanArray(16) { it == 4 || it == 12 }
        if (rnd.nextBoolean()) snares[15] = true
        hats = BooleanArray(16) { it % 2 == 1 || rnd.nextInt(4) == 0 }
        bassLine = IntArray(16) { i -> if (i % 4 == 0) 0 else listOf(0, 0, 12, 7, -1)[rnd.nextInt(5)] }
        leadLine = IntArray(16) { if (rnd.nextInt(3) == 0) -99 else scale[rnd.nextInt(scale.size)] + 12 }
        val progs = listOf(intArrayOf(0, -4, 3, -2), intArrayOf(0, 3, -2, -4), intArrayOf(0, 0, -4, -5), intArrayOf(0, 5, 3, -2))
        progression = progs[rnd.nextInt(progs.size)]
    }

    private fun note(semi: Int, base: Double) = base * 2.0.pow(semi / 12.0) * pitch

    private fun trigger(s: Long) {
        val st = (s % 16).toInt()
        val bar = (s / 16)
        if (st == 0 && bar % 4 == 0L) newPattern()
        val root = progression[(bar % 4).toInt()]
        if (kicks[st]) voices += Voice(V.KICK, 0.0, 0.9, 0.35)
        if (snares[st]) voices += Voice(V.SNARE, 0.0, 0.5, 0.2)
        if (hats[st]) voices += Voice(V.HAT, 0.0, if (st % 4 == 2) 0.22 else 0.14, 0.06)
        val bl = bassLine[st]
        if (bl >= 0) voices += Voice(V.BASS, note(root + bl, 55.0), 0.32, 60.0 / writeBpm / 4 * 0.9)
        val ll = leadLine[st]
        if (ll > -99 && bar % 8 >= 4) voices += Voice(V.LEAD, note(root + ll, 220.0), 0.09, 0.12)
    }

    private fun startSfx(e: Fx) {
        when (e) {
            Fx.PERFECT -> voices += Voice(V.BLIP, 1320.0, 0.16, 0.06)
            Fx.DASH -> voices += Voice(V.NOISE, 0.0, 0.08, 0.05)
            Fx.HIT -> { voices += Voice(V.NOISE, 0.0, 0.5, 0.25); voices += Voice(V.SWEEP_DOWN, 300.0, 0.3, 0.25) }
            Fx.SLASH -> { voices += Voice(V.NOISE, 0.0, 0.7, 0.4); voices += Voice(V.SWEEP_DOWN, 900.0, 0.35, 0.4) }
            Fx.DEATH -> voices += Voice(V.SWEEP_DOWN, 440.0, 0.45, 1.2)
            Fx.FREEZE -> voices += Voice(V.ICE, 2000.0, 0.15, 0.3)
            Fx.THAW -> voices += Voice(V.ARP, 660.0, 0.12, 0.15)
            Fx.PICKUP -> voices += Voice(V.ARP, 523.0, 0.15, 0.2)
            Fx.KILL -> voices += Voice(V.BLIP, 880.0, 0.14, 0.08)
            Fx.MODE -> voices += Voice(V.SWEEP_DOWN, 1600.0, 0.2, 0.5)
            Fx.SHIELD_POP -> voices += Voice(V.ICE, 1200.0, 0.2, 0.25)
            Fx.START -> voices += Voice(V.ARP, 392.0, 0.15, 0.3)
            Fx.WIN -> { voices += Voice(V.ARP, 523.0, 0.18, 0.6); voices += Voice(V.ARP, 784.0, 0.12, 0.6) }
            Fx.BOMB -> voices += Voice(V.SWEEP_DOWN, 700.0, 0.2, 0.2)
            Fx.UNLOCK -> voices += Voice(V.ARP, 880.0, 0.14, 0.4)
            Fx.CLICK -> voices += Voice(V.BLIP, 660.0, 0.1, 0.04)
        }
    }

    private fun sample(v: Voice): Double {
        val t = v.t
        val dt = 1.0 / sr
        v.t += dt
        return when (v.type) {
            V.KICK -> {
                val f = (48 + 120 * exp(-t * 32)) * pitch
                v.phase += f * dt
                sin(2 * PI * v.phase) * exp(-t * 9) * v.amp
            }
            V.SNARE -> {
                v.phase += 190 * pitch * dt
                ((rnd.nextDouble() * 2 - 1) * exp(-t * 22) * 0.8 + sin(2 * PI * v.phase) * exp(-t * 30) * 0.5) * v.amp
            }
            V.HAT -> {
                val n = rnd.nextDouble() * 2 - 1
                val hp = n - v.prevNoise
                v.prevNoise = n
                hp * exp(-t * 70) * v.amp
            }
            V.BASS -> {
                v.phase += v.freq * dt
                val saw = 2 * (v.phase - floor(v.phase)) - 1
                v.lp += (saw - v.lp) * 0.12
                v.lp * min(1.0, t * 400) * exp(-t * 5) * v.amp
            }
            V.LEAD -> {
                v.phase += v.freq * dt
                val sq = if (v.phase - floor(v.phase) < 0.5) 1.0 else -1.0
                sq * exp(-t * 14) * v.amp
            }
            V.BLIP -> {
                v.phase += v.freq * (1 + t * 8) * dt
                sin(2 * PI * v.phase) * exp(-t * 40) * v.amp
            }
            V.NOISE -> {
                val n = rnd.nextDouble() * 2 - 1
                v.lp += (n - v.lp) * 0.3
                v.lp * exp(-t * 12) * v.amp
            }
            V.SWEEP_DOWN -> {
                v.phase += v.freq * exp(-t * 3) * dt
                val saw = 2 * (v.phase - floor(v.phase)) - 1
                saw * (1 - t / v.len).coerceAtLeast(0.0) * v.amp
            }
            V.ARP -> {
                val stepN = (t / 0.05).toInt()
                val f = v.freq * 2.0.pow(intArrayOf(0, 4, 7, 12)[stepN % 4] / 12.0)
                v.phase += f * dt
                (if (v.phase - floor(v.phase) < 0.5) 1.0 else -1.0) * exp(-t * 8) * v.amp
            }
            V.ICE -> {
                v.phase += v.freq * (1 + 0.3 * sin(t * 90)) * dt
                sin(2 * PI * v.phase) * exp(-t * 14) * v.amp
            }
        }
    }

    // ------------------------------------------------------------ render loop

    private fun run() {
        val buf = ShortArray(chunk)
        while (running) {
            while (true) { startSfx(sfxQ.poll() ?: break) }
            for (i in 0 until chunk) {
                applyPending()
                val s = floor(writeBeat * 4).toLong()
                if (s != step) { step = s; trigger(s) }
                var mix = 0.0
                for (v in voices) mix += sample(v)
                buf[i] = (tanh(mix * 0.9) * 30000).toInt().toShort()
                writeBeat += writeBpm / 60.0 / sr
                written++
            }
            voices.removeAll { it.t >= it.len }
            val r = track.write(buf, 0, chunk)
            if (r < 0) break
        }
    }

    private fun applyPending() {
        if (pending.isEmpty()) return
        synchronized(lock) {
            while (pending.isNotEmpty() && writeBeat >= pending[0].at) {
                val p = pending.removeAt(0)
                writeBpm = p.bpm
                pitch = if (p.slow) 0.8 else 1.0
                segs += Seg(written, writeBeat, writeBpm, p.slow)
                if (segs.size > 64) segs.subList(1, segs.size - 32).clear()
            }
        }
    }

    // must stay last: kotlin runs initializers top to bottom, and the audio thread
    // started here touches every field above.
    init {
        val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(sr)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, chunk * 2 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        segs += Seg(0, 0.0, writeBpm, false)
        newPattern()
        thread = Thread(::run, "deragade-synth").apply { priority = Thread.MAX_PRIORITY; start() }
        track.play()
    }
}
