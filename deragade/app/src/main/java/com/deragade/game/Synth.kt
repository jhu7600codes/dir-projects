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
 *
 * every mode has its own style (drums, bass, chords, lead, groove). a style plays as a
 * song: intro, main groove, drop with lead and sidechain pump, and a short break every 16 bars.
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
    private class PendingStyle(val style: String, val seed: Long, val at: Double)
    private val segs = ArrayList<Seg>()
    private val pending = ArrayList<Pending>()
    private val pendingStyles = ArrayList<PendingStyle>()
    private val lock = Any()

    private var written = 0L
    private var writeBeat = 0.0
    private var writeBpm = 118.0
    private var pitch = 1.0
    private var step = -1L

    private val sfxQ = ConcurrentLinkedQueue<Fx>()
    private val rnd = Random(7)

    @Volatile var musicVol = 0.8
    @Volatile var sfxVol = 0.8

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

    override fun music(style: String, seed: Long, atBeat: Double) {
        synchronized(lock) {
            pendingStyles += PendingStyle(style, seed, atBeat)
            pendingStyles.sortBy { it.at }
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

    // ------------------------------------------------------------ styles

    private enum class Bass { SAW, SQUARE, SUB, ACID }
    private enum class Lead { SQUARE, PLUCK, BELL, NONE }

    private class Style(
        val kick: String,        // 16 steps, x = hit
        val snare: String,
        val hat: String,         // x closed, o open
        val bass: Bass,
        val bassRhythm: String,  // x = note, - = rest
        val lead: Lead,
        val scale: IntArray,     // semitones
        val progression: IntArray,
        val key: Int,            // semitone offset from A
        val pad: Boolean,
        val pump: Boolean,
        val swing: Double = 0.0,
        val introBars: Int = 2,
        val dropBar: Int = 8,
    )

    private val minor = intArrayOf(0, 3, 5, 7, 10, 12, 15)
    private val major = intArrayOf(0, 4, 7, 9, 12, 14, 16)
    private val phryg = intArrayOf(0, 1, 5, 7, 8, 12, 13)
    private val dorian = intArrayOf(0, 2, 3, 7, 9, 12, 14)

    private val styles = mapOf(
        "menu" to Style("x-------x-------", "----x-------x---", "--x---x---x---x-", Bass.SUB, "x-------x---x---",
            Lead.BELL, dorian, intArrayOf(0, -4, -2, -5), 0, pad = true, pump = false, introBars = 0, dropBar = 4),
        "countdown" to Style("x---x---x---x---", "----------------", "x-x-x-x-x-x-x-x-", Bass.SUB, "x---x---x---x---",
            Lead.NONE, minor, intArrayOf(0, 0, 0, 0), 0, pad = false, pump = false, introBars = 0, dropBar = 99),
        "slasher" to Style("x--x--x---x--x--", "----x-------x--x", "x-x-xx-xx-x-xx-x", Bass.SAW, "x-xx-x-xx-x-xx-x",
            Lead.SQUARE, phryg, intArrayOf(0, 1, 0, -2), -2, pad = true, pump = true),
        "crown" to Style("x---x---x---x---", "----x-------x---", "-x-x-x-x-x-x-x-x", Bass.SQUARE, "x-x-x-x-x-x-x-x-",
            Lead.BELL, major, intArrayOf(0, 5, 7, 3), 3, pad = true, pump = true),
        "infection" to Style("x---x---x---x-x-", "----x-------x---", "xxx-xxx-xxx-xxx-", Bass.ACID, "x-xxx-x-x-xx-x-x",
            Lead.PLUCK, minor, intArrayOf(0, 0, -4, -2), 5, pad = false, pump = true),
        "freeze" to Style("x-------x-------", "----x-------x---", "x-x-x-x-x-x-x-x-", Bass.SUB, "x---x---x---x---",
            Lead.BELL, dorian, intArrayOf(0, -2, -4, -5), 7, pad = true, pump = false, swing = 0.12),
        "juggernaut" to Style("x-x---x-x-x---x-", "----x-------x---", "x---x---x---x---", Bass.SAW, "xx--xx--xx--xx--",
            Lead.SQUARE, phryg, intArrayOf(0, 0, 1, -2), -5, pad = false, pump = true),
        "hot potato" to Style("x---x---x---x---", "--x---x---x---x-", "-x-x-x-x-x-x-x-x", Bass.SQUARE, "x-x-xx-xx-x-xx-x",
            Lead.PLUCK, major, intArrayOf(0, 7, 5, 4), 2, pad = false, pump = true, swing = 0.18),
        "blackout" to Style("x-------x-------", "--------x-------", "----x-------x---", Bass.SUB, "x-------x-------",
            Lead.BELL, minor, intArrayOf(0, -4, -2, -7), -1, pad = true, pump = false, dropBar = 12),
        "mirror" to Style("x---x---x---x---", "----x-------x---", "x-x-x-x-x-x-x-x-", Bass.ACID, "-x-x-x-x-x-x-x-x",
            Lead.PLUCK, dorian, intArrayOf(0, 3, -2, 5), 4, pad = false, pump = true),
        "sniper" to Style("x------x--x-----", "----x-------x---", "x-x-x-x-x-x-x-x-", Bass.SAW, "x------x--x-----",
            Lead.SQUARE, minor, intArrayOf(0, -2, -4, -2), 1, pad = true, pump = false),
        "chaos" to Style("x-x-x-x-x-x-x-x-", "----x--x----x--x", "xxxxxxxxxxxxxxxx", Bass.ACID, "x-xxx-xxx-xxx-xx",
            Lead.SQUARE, phryg, intArrayOf(0, 1, -2, 1), 6, pad = true, pump = true, introBars = 1, dropBar = 4),
        "boss" to Style("x--xx--xx--xx-x-", "----x--x----x--x", "x-xxx-xxx-xxx-xx", Bass.SAW, "xxx-xxx-xxx-xxx-",
            Lead.SQUARE, phryg, intArrayOf(0, 1, 3, 1), -3, pad = true, pump = true, introBars = 1, dropBar = 4),
        "tutorial" to Style("x-------x-------", "----x-------x---", "--x---x---x---x-", Bass.SUB, "x-------x-------",
            Lead.BELL, major, intArrayOf(0, 5, 3, 4), 0, pad = true, pump = false, introBars = 1, dropBar = 4),
    )

    private var style = styles.getValue("menu")
    private var styleStartBar = 0L
    private var bassLine = IntArray(16)
    private var leadLine = IntArray(16)
    private var songRng = Random(0)

    private fun applyStyle(name: String, seed: Long) {
        style = styles[name] ?: styles.getValue("menu")
        styleStartBar = floor(writeBeat / 4).toLong()
        songRng = Random(seed xor name.hashCode().toLong())
        newLines()
    }

    /** the riffs, re-rolled every 8 bars from the song's seed so a level always sounds the same */
    private fun newLines() {
        val sc = style.scale
        bassLine = IntArray(16) { i ->
            if (style.bassRhythm[i] != 'x') -99
            else if (i % 4 == 0) 0 else listOf(0, 0, 12, sc[2], sc[3], -12)[songRng.nextInt(6)]
        }
        var prev = 2
        leadLine = IntArray(16) {
            if (songRng.nextInt(3) == 0) -99 else {
                prev = (prev + songRng.nextInt(5) - 2).coerceIn(0, sc.size - 1)
                sc[prev] + 12
            }
        }
    }

    // ------------------------------------------------------------ voices

    private enum class V { KICK, SNARE, HAT, OPENHAT, BASS, LEAD, PAD, PLUCK, BELL, SUB, RISER,
        BLIP, NOISE, SWEEP_DOWN, ARP, ICE }

    private class Voice(val type: V, val freq: Double, val amp: Double, val len: Double, val music: Boolean = true) {
        var t = 0.0
        var phase = 0.0
        var phase2 = 0.0
        var lp = 0.0
        var prevNoise = 0.0
        var wave = 0
    }

    private val voices = ArrayList<Voice>()
    private var duckT = 1.0

    private fun note(semi: Int, base: Double) = base * 2.0.pow((semi + style.key) / 12.0) * pitch

    private fun trigger(s: Long) {
        val st = (s % 16).toInt()
        val bar = s / 16
        val songBar = bar - styleStartBar
        if (st == 0 && songBar > 0 && songBar % 8 == 0L) newLines()
        val root = style.progression[(songBar.coerceAtLeast(0) % style.progression.size).toInt()]
        val cycle = songBar % 16
        val intro = songBar < style.introBars
        val brk = songBar >= style.dropBar && cycle >= 14
        val drop = songBar >= style.dropBar && !brk

        if (style.kick[st] == 'x' && !brk) { voices += Voice(V.KICK, 0.0, if (intro) 0.6 else 0.9, 0.35); duckT = 0.0 }
        if (style.snare[st] == 'x' && !intro && !brk) voices += Voice(V.SNARE, 0.0, 0.45, 0.2)
        when (style.hat[st]) {
            'x' -> voices += Voice(V.HAT, 0.0, if (st % 4 == 2) 0.2 else 0.12, 0.05)
            'o' -> voices += Voice(V.OPENHAT, 0.0, 0.14, 0.18)
        }
        val bl = bassLine[st]
        if (bl > -99 && !intro) {
            val len = 60.0 / writeBpm / 4 * 0.9
            val type = if (style.bass == Bass.SUB) V.SUB else V.BASS
            voices += Voice(type, note(root + bl, 55.0), if (style.bass == Bass.SUB) 0.45 else 0.3, len).also {
                it.wave = style.bass.ordinal
            }
        }
        if (style.pad && st == 0) {
            val chordLen = 60.0 / writeBpm * 4
            for (iv in intArrayOf(0, style.scale[1], style.scale[3])) voices += Voice(V.PAD, note(root + iv, 220.0), 0.045, chordLen)
        }
        val ll = leadLine[st]
        if (drop && ll > -99 && style.lead != Lead.NONE) {
            val f = note(root + ll, 440.0)
            voices += when (style.lead) {
                Lead.SQUARE -> Voice(V.LEAD, f, 0.07, 0.12)
                Lead.PLUCK -> Voice(V.PLUCK, f, 0.1, 0.18)
                else -> Voice(V.BELL, f, 0.07, 0.35)
            }
        }
        // riser into the drop and out of the break
        if (st == 0 && (songBar == style.dropBar - 1L || (songBar >= style.dropBar && cycle == 15L))) {
            voices += Voice(V.RISER, 0.0, 0.12, 60.0 / writeBpm * 4)
        }
    }

    private fun startSfx(e: Fx) {
        fun sfx(type: V, f: Double, a: Double, len: Double) { voices += Voice(type, f, a, len, music = false) }
        when (e) {
            Fx.PERFECT -> sfx(V.BLIP, 1320.0, 0.16, 0.06)
            Fx.DASH -> sfx(V.NOISE, 0.0, 0.08, 0.05)
            Fx.HIT -> { sfx(V.NOISE, 0.0, 0.5, 0.25); sfx(V.SWEEP_DOWN, 300.0, 0.3, 0.25) }
            Fx.SLASH -> { sfx(V.NOISE, 0.0, 0.7, 0.4); sfx(V.SWEEP_DOWN, 900.0, 0.35, 0.4) }
            Fx.DEATH -> { sfx(V.SWEEP_DOWN, 440.0, 0.45, 1.2); sfx(V.NOISE, 0.0, 0.4, 0.6) }
            Fx.FREEZE -> sfx(V.ICE, 2000.0, 0.15, 0.3)
            Fx.THAW -> sfx(V.ARP, 660.0, 0.12, 0.15)
            Fx.PICKUP -> sfx(V.ARP, 523.0, 0.15, 0.2)
            Fx.KILL -> sfx(V.BLIP, 880.0, 0.14, 0.08)
            Fx.MODE -> sfx(V.SWEEP_DOWN, 1600.0, 0.18, 0.5)
            Fx.SHIELD_POP -> sfx(V.ICE, 1200.0, 0.2, 0.25)
            Fx.START -> sfx(V.ARP, 392.0, 0.15, 0.3)
            Fx.WIN -> { sfx(V.ARP, 523.0, 0.18, 0.6); sfx(V.ARP, 784.0, 0.12, 0.6) }
            Fx.BOMB -> sfx(V.SWEEP_DOWN, 700.0, 0.2, 0.2)
            Fx.UNLOCK -> sfx(V.ARP, 880.0, 0.14, 0.4)
            Fx.CLICK -> sfx(V.BLIP, 660.0, 0.1, 0.04)
            Fx.NEAR -> sfx(V.BLIP, 1760.0, 0.08, 0.05)
            Fx.BOSS -> { sfx(V.SWEEP_DOWN, 220.0, 0.4, 0.8); sfx(V.NOISE, 0.0, 0.4, 0.5) }
        }
    }

    private fun saw(p: Double) = 2 * (p - floor(p)) - 1
    private fun sq(p: Double) = if (p - floor(p) < 0.5) 1.0 else -1.0

    private fun sample(v: Voice): Double {
        val t = v.t
        val dt = 1.0 / sr
        v.t += dt
        return when (v.type) {
            V.KICK -> {
                val f = (46 + 130 * exp(-t * 34)) * pitch
                v.phase += f * dt
                sin(2 * PI * v.phase) * exp(-t * 8.5) * v.amp
            }
            V.SNARE -> {
                v.phase += 190 * pitch * dt
                ((rnd.nextDouble() * 2 - 1) * exp(-t * 22) * 0.8 + sin(2 * PI * v.phase) * exp(-t * 30) * 0.5) * v.amp
            }
            V.HAT, V.OPENHAT -> {
                val n = rnd.nextDouble() * 2 - 1
                val hp = n - v.prevNoise
                v.prevNoise = n
                hp * exp(-t * (if (v.type == V.HAT) 70.0 else 14.0)) * v.amp
            }
            V.BASS -> {
                v.phase += v.freq * dt
                val raw = if (v.wave == Bass.SQUARE.ordinal) sq(v.phase) else saw(v.phase)
                // acid: the filter opens and snaps shut on every note
                val cut = if (v.wave == Bass.ACID.ordinal) 0.05 + 0.4 * exp(-t * 18) else 0.12
                v.lp += (raw - v.lp) * cut
                v.lp * min(1.0, t * 400) * exp(-t * 5) * v.amp
            }
            V.SUB -> {
                v.phase += v.freq * dt
                sin(2 * PI * v.phase) * min(1.0, t * 200) * (1 - t / v.len).coerceAtLeast(0.0) * v.amp
            }
            V.LEAD -> {
                v.phase += v.freq * dt
                sq(v.phase) * exp(-t * 14) * v.amp
            }
            V.PLUCK -> {
                v.phase += v.freq * dt
                v.lp += (saw(v.phase) - v.lp) * (0.04 + 0.5 * exp(-t * 30))
                v.lp * exp(-t * 11) * v.amp
            }
            V.BELL -> {
                v.phase += v.freq * dt
                v.phase2 += v.freq * 2.76 * dt
                (sin(2 * PI * v.phase) + 0.4 * sin(2 * PI * v.phase2) * exp(-t * 12)) * exp(-t * 6) * v.amp
            }
            V.PAD -> {
                // two detuned saws, soft attack, gentle low-pass
                v.phase += v.freq * dt
                v.phase2 += v.freq * 1.007 * dt
                v.lp += ((saw(v.phase) + saw(v.phase2)) * 0.5 - v.lp) * 0.05
                val env = min(1.0, t / 0.25) * min(1.0, (v.len - t) / 0.2).coerceAtLeast(0.0)
                v.lp * env * v.amp
            }
            V.RISER -> {
                val n = rnd.nextDouble() * 2 - 1
                val k = t / v.len
                v.lp += (n - v.lp) * (0.02 + 0.5 * k)
                v.lp * k * k * v.amp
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
                saw(v.phase) * (1 - t / v.len).coerceAtLeast(0.0) * v.amp
            }
            V.ARP -> {
                val stepN = (t / 0.05).toInt()
                val f = v.freq * 2.0.pow(intArrayOf(0, 4, 7, 12)[stepN % 4] / 12.0)
                v.phase += f * dt
                sq(v.phase) * exp(-t * 8) * v.amp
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
            val mv = musicVol
            val sv = sfxVol
            for (i in 0 until chunk) {
                applyPending()
                // swing pushes every second 16th late
                val sw = style.swing
                val q = writeBeat * 4
                val s16 = floor(q).toLong()
                val inStep = q - s16
                val s = if (s16 % 2 == 1L && inStep < sw) s16 - 1 else s16
                if (s != step) { step = s; trigger(s) }
                duckT += 1.0 / sr
                val duck = if (style.pump) 1 - 0.55 * exp(-duckT * 14) else 1.0
                var music = 0.0
                var fx = 0.0
                for (v in voices) {
                    val x = sample(v)
                    if (!v.music) fx += x
                    else if (v.type == V.KICK) music += x
                    else music += x * duck
                }
                val mix = music * mv + fx * sv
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
        if (pending.isEmpty() && pendingStyles.isEmpty()) return
        synchronized(lock) {
            while (pending.isNotEmpty() && writeBeat >= pending[0].at) {
                val p = pending.removeAt(0)
                writeBpm = p.bpm
                pitch = if (p.slow) 0.8 else 1.0
                segs += Seg(written, writeBeat, writeBpm, p.slow)
                if (segs.size > 64) segs.subList(1, segs.size - 32).clear()
            }
            while (pendingStyles.isNotEmpty() && writeBeat >= pendingStyles[0].at) {
                val p = pendingStyles.removeAt(0)
                applyStyle(p.style, p.seed)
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
        applyStyle("menu", 0)
        thread = Thread(::run, "deragade-synth").apply { priority = Thread.MAX_PRIORITY; start() }
        track.play()
    }
}
