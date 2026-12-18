package app.rmc.engine

import android.content.Context
import app.rmc.audio.ClickPlayer
import app.rmc.data.Settings
import app.rmc.data.SettingsStore
import app.rmc.data.TriggerMode
import app.rmc.macro.Macro
import app.rmc.root.RootStatus
import app.rmc.root.ScreenGrabber
import app.rmc.root.Su
import app.rmc.root.TapInjector
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

/**
 * one armed run, on its own thread:
 * wait for the start (manual button / volume key / play-button template) -> start the timeline at
 * trigger + offset -> per attempt maybe inject a death tap, cut the clicks, wait for the restart on
 * screen and replay from 0 with a fresh offset -> the final attempt has no tap and just plays out.
 * in calibration mode it only measures trigger -> level moving and stores that.
 */
class Session(
    private val ctx: Context,
    private val s: Settings,
    private val macro: Macro,
    private val calibrate: Boolean,
    private val onNotify: (String) -> Unit,
    private val onFinished: () -> Unit = {},
) {
    @Volatile private var stopped = false
    private var worker: Thread? = null
    private val manualTrigger = AtomicLong(0)
    private var volKey: Process? = null

    private var player: ClickPlayer? = null
    private var grabber: ScreenGrabber? = null
    private var tap: TapInjector? = null
    private var timeline: Timeline? = null

    private val playTpl = Template.deserialize(s.playTemplate)
    /** auto detect finds frame 0 itself, so calibration (a manual-start thing) always waits for a manual start */
    private val useTemplate = s.trigger == TriggerMode.TEMPLATE && !calibrate
    private val eclipseTpl = Template.deserialize(s.eclipseTemplate)

    fun start() {
        worker = thread(name = "rmc-session") {
            try {
                run()
            } catch (t: Throwable) {
                if (!stopped) fail(t.message ?: t.toString())
            } finally {
                cleanup()
            }
        }
    }

    fun stop() {
        stopped = true
        timeline?.stop()
        player?.cut()
        worker?.let { LockSupport.unpark(it) }
    }

    /** manual start: big button, notification action or volume key */
    fun trigger(atNs: Long = System.nanoTime()) {
        manualTrigger.compareAndSet(0, atNs)
    }

    private fun phase(p: Phase, msg: String) {
        Engine.set { it.copy(phase = p, message = msg, calibrating = calibrate) }
        onNotify(msg)
    }

    private fun fail(msg: String) {
        timeline?.stop()
        player?.cut()
        Engine.set { it.copy(phase = Phase.ERROR, message = msg) }
        onNotify(msg)
    }

    private fun run() {
        phase(Phase.PREPARING, "preparing")
        if (Su.check() != RootStatus.READY) return fail("no root (magisk su denied or missing)")

        val needScreen = calibrate || s.trigger == TriggerMode.TEMPLATE || s.realistic || eclipseTpl != null
        if (needScreen) {
            grabber = ScreenGrabber().also { g -> g.open()?.let { return fail(it) } }
        }
        if (useTemplate && playTpl == null) return fail("auto start needs a play button template")
        if (s.realistic && !calibrate) {
            tap = TapInjector(ctx.cacheDir, s.fastTap).also { t -> t.prepare()?.let { return fail(it) } }
        }
        if (s.volumeKeyStart) startVolumeKeyWatch()

        if (!calibrate) {
            val p = ClickPlayer(ctx)
            val (down, up) = ClickPlayer.prepared(ctx, s.samplePack, s.clickBoostDb)
            p.load(down, up)
            p.volume = s.volume
            p.humanize = s.humanize
            p.p2Pan = s.p2Pan
            player = p
        }

        val (t0, byTemplate) = waitTrigger() ?: return
        if (calibrate) return runCalibration(t0)

        val levelStart = if (byTemplate) {
            // play is gone: frame 0 is when the level (or the icon) actually starts moving
            phase(Phase.WAITING_TRIGGER, "play pressed, waiting for the level to move")
            waitMotion(20_000) ?: return fail("play vanished but the level never moved")
        } else t0 + manualOffsetMs() * 1_000_000L
        runAttempts(levelStart + fineTuneMs * 1_000_000L)
    }

    /** manual start: the calibrated delay (if auto is on and it exists), else the manual slider */
    private fun manualOffsetMs(): Long {
        if (!s.autoOffset) return s.manualOffsetMs.toLong()
        val cal = SettingsStore.calibration(ctx, TriggerMode.MANUAL)
        if (cal == null) {
            onNotify("not calibrated yet, using the manual offset")
            return s.manualOffsetMs.toLong()
        }
        return cal.toLong()
    }

    // ---- live info + nudge, for the overlay ----

    @Volatile private var fineTuneMs = s.fineTuneMs
    @Volatile var lastClickNs = 0L
        private set
    @Volatile private var events: LongArrayEvents? = null
    @Volatile private var lengthNs = 0L

    fun fineTune() = fineTuneMs

    /** moves the running clicks and remembers it as the new fine tune */
    fun nudge(ms: Int) {
        fineTuneMs += ms
        timeline?.nudge(ms)
        SettingsStore.addFineTune(ctx, ms)
    }

    /** ns until the first click of this attempt (negative once it's past), or null when not playing */
    fun untilFirstClickNs(): Long? {
        val tl = timeline ?: return null
        val ev = events ?: return null
        if (ev.size == 0) return null
        return ev.atNs[0] - tl.levelNs()
    }

    /** 0..100 through the macro, or null */
    fun percent(): Float? {
        val tl = timeline ?: return null
        if (lengthNs <= 0) return null
        return (tl.levelNs().toFloat() / lengthNs * 100f).coerceIn(0f, 100f)
    }

    // ---- start detection ----

    /** returns (trigger time, came from the play template) */
    private fun waitTrigger(): Pair<Long, Boolean>? {
        manualTrigger.set(0)
        val how = if (useTemplate) "waiting for play" else if (s.volumeKeyStart) "press start or volume down" else "press start"

        phase(Phase.WAITING_TRIGGER, if (calibrate) "calibrating: $how" else how)
        var seen = 0
        var gone = 0
        while (!stopped) {
            val m = manualTrigger.get()
            if (m != 0L) return m to false
            if (useTemplate) {
                val f = grabber?.grab() ?: return null.also { fail("screen capture stopped") }
                val visible = playTpl!!.score(f) < s.matchThreshold
                if (visible) { seen++; gone = 0 }
                else if (seen >= 2) {
                    // gd's play button pulses and grows when pressed, so one missed frame means
                    // nothing: it has to stay gone for a few captures in a row
                    gone++
                    if (gone >= 3) return f.atNs to true
                }
            } else {
                LockSupport.parkNanos(2_000_000L)
            }
        }
        return null
    }

    private fun startVolumeKeyWatch() {
        val p = try { ProcessBuilder("su", "-c", "getevent -lq").start() } catch (_: Throwable) { return }
        volKey = p
        thread(isDaemon = true, name = "rmc-volkey") {
            try {
                p.inputStream.bufferedReader().forEachLine { line ->
                    if (line.contains("KEY_VOLUMEDOWN") && line.contains("DOWN")) trigger(System.nanoTime())
                }
            } catch (_: Throwable) {}
        }
    }

    // ---- motion ----

    /**
     * grabs until the level is scrolling. the motion started somewhere between the last still frame
     * and the first moving one, so the middle of that gap is returned. two moving pairs in a row are
     * needed so a single glitchy frame doesn't count.
     */
    private fun waitMotion(timeoutMs: Long): Long? {
        val g = grabber ?: return null
        val end = System.nanoTime() + timeoutMs * 1_000_000L
        var prev: Strips? = null
        var candidate = 0L
        while (!stopped && System.nanoTime() < end) {
            val f = g.grab() ?: return null
            val cur = Vision.strips(f)
            val p = prev
            if (p != null) {
                val m = Vision.motion(p, cur)
                if (m.moving || m.local) {
                    if (candidate != 0L) return candidate
                    candidate = (p.atNs + cur.atNs) / 2
                } else candidate = 0L
            }
            prev = cur
        }
        return null
    }

    private fun runCalibration(t0: Long) {
        phase(Phase.CALIBRATING, "calibrating: waiting for the level to move")
        val moved = waitMotion(20_000) ?: return fail("calibration: no level movement seen")
        val ms = ((moved - t0) / 1_000_000L).toInt()
        SettingsStore.setCalibration(ctx, TriggerMode.MANUAL, ms)
        Engine.set { it.copy(phase = Phase.DONE, message = "calibrated: $ms ms", calibrating = false) }
        onNotify("calibrated: $ms ms")
    }

    // ---- attempts ----

    private fun runAttempts(firstStartNs: Long) {
        val events = Schedule.build(macro, s.includeP2)
        val lengthNs = (macro.lengthSec * 1e9).toLong()
        this.events = events
        this.lengthNs = lengthNs
        val planner = AttemptPlanner(s.realisticConfig(), lengthNs)
        val p = player!!
        var startNs = firstStartNs
        var eclipseChecked = eclipseTpl == null

        while (!stopped) {
            val plan = planner.next()
            Engine.set { it.copy(attempt = plan.attempt, fakeDeaths = planner.fakeDeaths) }
            phase(Phase.PLAYING, if (plan.deathAtNs != null) "attempt ${plan.attempt}" else "attempt ${plan.attempt} (final)")

            val cut = java.util.concurrent.atomic.AtomicLong(0)
            val ended = java.util.concurrent.atomic.AtomicBoolean(false)
            p.muted = false
            val tl = Timeline(
                events, startNs, plan.deathAtNs,
                click = { d, p2 ->
                    p.click(d, p2)
                    if (d) lastClickNs = System.nanoTime()
                },
                onCut = {
                    p.muted = true
                    p.cut()
                    tap?.tap()
                    cut.set(System.nanoTime())
                    worker?.let { LockSupport.unpark(it) }
                },
                onEnd = {
                    ended.set(true)
                    worker?.let { LockSupport.unpark(it) }
                },
            )
            timeline = tl
            tl.start()

            var resumed = false
            while (!stopped) {
                if (ended.get()) {
                    Engine.set { it.copy(phase = Phase.DONE, message = "done, ${planner.fakeDeaths} fake deaths", fakeDeaths = planner.fakeDeaths) }
                    onNotify("done")
                    return
                }
                if (!eclipseChecked) {
                    // eclipse's playback label has to show up in the first seconds, else the bot
                    // isn't driving and the clicks would be fake over a dead run
                    val f = grabber?.grab()
                    if (f != null && eclipseTpl!!.score(f) < s.matchThreshold) eclipseChecked = true
                    else if (tl.levelNs() > 3_000_000_000L) {
                        tl.stop(); p.cut()
                        return fail("eclipse isn't in playback mode")
                    }
                    continue
                }
                if (cut.get() != 0L && !resumed) {
                    phase(Phase.WAITING_RESTART, "attempt ${plan.attempt}: waiting for restart")
                    when (val r = waitRestart()) {
                        is Restart.Died -> {
                            tl.stop()
                            planner.confirmDeath()
                            Engine.set { it.copy(fakeDeaths = planner.fakeDeaths) }
                            startNs = r.levelStartNs + fineTuneMs * 1_000_000L
                            break
                        }
                        Restart.Survived -> {
                            // the tap didn't kill: unmute and keep going, this attempt has no more taps
                            p.muted = false
                            tl.resume()
                            resumed = true
                            phase(Phase.PLAYING, "attempt ${plan.attempt}: survived the tap")
                        }
                        Restart.Lost -> {
                            tl.stop()
                            return fail("lost the level after the death tap")
                        }
                    }
                    continue
                }
                LockSupport.parkNanos(20_000_000L)
            }
        }
    }

    private sealed class Restart {
        class Died(val levelStartNs: Long) : Restart()
        object Survived : Restart()
        object Lost : Restart()
    }

    /**
     * after the tap: if the level keeps scrolling for [Settings.restartTimeoutMs] the player survived.
     * a death stops the camera; the respawn snaps the level back and it scrolls again. that first
     * scroll is the new frame 0 (the fresh offset), same estimate as calibration uses.
     */
    private fun waitRestart(): Restart {
        val g = grabber ?: return Restart.Lost
        val tapAt = System.nanoTime()
        var prev: Strips? = null
        var stoppedSeen = false
        var candidate = 0L
        while (!stopped) {
            val now = System.nanoTime()
            if (!stoppedSeen && now - tapAt > s.restartTimeoutMs * 1_000_000L) return Restart.Survived
            if (now - tapAt > 12_000_000_000L) return Restart.Lost
            val f = g.grab() ?: return Restart.Lost
            val cur = Vision.strips(f)
            val p = prev
            if (p != null) {
                val m = Vision.motion(p, cur)
                if (!stoppedSeen) {
                    if (!m.moving) stoppedSeen = true
                } else if (m.moving) {
                    if (candidate != 0L) return Restart.Died(candidate)
                    candidate = (p.atNs + cur.atNs) / 2
                } else candidate = 0L
            }
            prev = cur
        }
        return Restart.Lost
    }

    private fun cleanup() {
        timeline?.stop()
        player?.release()
        grabber?.close()
        tap?.close()
        volKey?.destroy()
        if (Engine.state.value.phase.busy) Engine.set { it.copy(phase = Phase.IDLE, message = "stopped") }
        if (Engine.session === this) Engine.session = null
        onFinished()
    }
}
