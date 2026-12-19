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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * runs until stopped, all by watching the screen:
 * - waits for a start (play button gone + the level moving, or a manual start), clicks from frame 0
 * - gd paused / player dead (screen stops) -> clicks mute at once
 * - unpaused (moves again, same place) -> the timeline is shifted by the pause and goes on
 * - restarted from the pause menu or respawned (screen jumps back to the level start, then moves)
 *   -> clicks start over from 0 at that exact frame
 * - left the level (play button visible again) or the macro finished -> waits for the next start
 * realistic mode rides on top: the death tap kills, the respawn is caught like any other restart.
 * in calibration mode it only measures manual start -> level moving and stores that.
 */
class Session(
    private val ctx: Context,
    private val s: Settings,
    private val macro: Macro,
    private val calibrate: Boolean,
    /** the 60 fps projection capture, if the user allowed it; else root screencap is used */
    private val hub: CaptureHub?,
    private val onNotify: (String) -> Unit,
    private val onFinished: () -> Unit = {},
) {
    @Volatile private var stopped = false
    private var worker: Thread? = null
    private val manualTrigger = AtomicLong(0)
    private val realignAsked = AtomicBoolean(false)
    private var volKey: Process? = null

    private var player: ClickPlayer? = null
    private var frames: FrameSource? = null
    private var tap: TapInjector? = null
    @Volatile private var timeline: Timeline? = null

    private val playTpl = Template.deserialize(s.playTemplate)
    private val eclipseTpl = Template.deserialize(s.eclipseTemplate)
    private val useTemplate = s.trigger == TriggerMode.TEMPLATE && !calibrate && playTpl != null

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
    }

    /** manual start: big button, overlay, notification action or volume key */
    fun trigger(atNs: Long = System.nanoTime()) {
        manualTrigger.compareAndSet(0, atNs)
    }

    /** overlay "realign": drop the clicks and start over from 0 at the next level start */
    fun realign() = realignAsked.set(true)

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

    fun untilFirstClickNs(): Long? {
        val tl = timeline ?: return null
        val ev = events ?: return null
        if (ev.size == 0) return null
        return ev.atNs[0] - tl.levelNs()
    }

    fun percent(): Float? {
        val tl = timeline ?: return null
        if (lengthNs <= 0) return null
        return (tl.levelNs().toFloat() / lengthNs * 100f).coerceIn(0f, 100f)
    }

    // ---- setup ----

    private fun run() {
        phase(Phase.PREPARING, "preparing")
        if (Su.check() != RootStatus.READY) return fail("no root (magisk su denied or missing)")

        frames = hub ?: ScreenGrabber().also { g -> g.open()?.let { return fail(it) } }
        if (s.trigger == TriggerMode.TEMPLATE && playTpl == null && !calibrate) {
            onNotify("no play template, using manual start")
        }
        if (s.realistic && !calibrate) {
            tap = TapInjector(ctx.cacheDir, s.fastTap).also { t -> t.prepare()?.let { return fail(it) } }
        }
        if (s.volumeKeyStart) startVolumeKeyWatch()

        if (calibrate) return runCalibration()

        val p = ClickPlayer(ctx)
        val (down, up) = ClickPlayer.prepared(ctx, s.samplePack, s.clickBoostDb)
        p.load(down, up)
        p.volume = s.volume
        p.humanize = s.humanize
        p.p2Pan = s.p2Pan
        player = p

        events = Schedule.build(macro, s.includeP2)
        lengthNs = (macro.lengthSec * 1e9).toLong()
        loop()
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

    // ---- frame tracking ----

    /** per frame facts the state machine works on */
    private inner class Tracker {
        val src = frames!!
        val interval = src.frameIntervalMs
        /** how long the screen has to stand still to count as paused / dead */
        val stillNs = maxOf(150L, interval * 5 / 2) * 1_000_000L
        var prev: Strips? = null
        var cur: Strips? = null
        var frame: RawFrame? = null
        var alive = false
        var lastAliveNs = 0L
        /** start of the current run of alive pairs (0 = not moving) */
        var aliveRunStart = 0L
        var aliveRun = 0
        var spike = false
        private var n = 0L

        /** next frame; false if the source died */
        fun step(): Boolean {
            val f = src.next(if (src is ScreenGrabber) 1000 else 60)
            if (f == null) {
                if (src is ScreenGrabber || stopped) return false
                // the projection only sends frames when something changes: no frame = standing still
                alive = false; aliveRun = 0; spike = false
                return true
            }
            Engine.overlayRect?.let { r -> if (f.w > f.h) f.mask(r[0], r[1], r[2], r[3]) }
            frame = f
            n++
            val c = Vision.strips(f)
            val p = cur
            prev = p
            cur = c
            if (p == null) return true
            val m = Vision.motion(p, c)
            alive = m.moving || m.local
            spike = Vision.change(p, c) > SPIKE
            if (alive) {
                lastAliveNs = c.atNs
                if (aliveRun == 0) aliveRunStart = (p.atNs + c.atNs) / 2
                aliveRun++
            } else aliveRun = 0
            return true
        }

        /** the moment movement began, once it's been moving for 2 pairs in a row */
        fun movingSince(): Long? = if (aliveRun >= 2) aliveRunStart else null

        fun stillFor(): Long = System.nanoTime() - lastAliveNs

        /** template checks are slow-ish, so not on every 60 fps frame */
        fun checkTemplates(): Boolean = interval >= 100 || n % 3 == 0L
    }

    // ---- main loop ----

    private fun loop() {
        val t = Tracker()
        while (!stopped) {
            val start = waitStart(t) ?: return
            playLevel(t, start)
        }
    }

    /** frame 0 of the next run, from the play button or a manual start */
    private fun waitStart(t: Tracker): Long? {
        manualTrigger.set(0)
        realignAsked.set(false)
        timeline = null
        val how = if (useTemplate) "waiting for play" else if (s.volumeKeyStart) "press start or volume down" else "press start"
        phase(Phase.WAITING_TRIGGER, how)
        var seenAt = 0L
        var seenCount = 0
        var goneSince = 0L
        var goneCount = 0
        while (!stopped) {
            val m = manualTrigger.getAndSet(0)
            if (m != 0L) return m + manualOffsetMs() * 1_000_000L + fineTuneMs * 1_000_000L
            if (!t.step()) return null.also { fail("screen capture stopped") }
            if (!useTemplate || !t.checkTemplates()) continue
            val f = t.frame ?: continue
            if (playTpl!!.score(f) < s.matchThreshold) {
                seenAt = f.atNs; seenCount++; goneSince = 0L; goneCount = 0
            } else if (seenCount >= 2) {
                // gd's play button pulses and grows when pressed: it has to stay gone a while
                if (goneSince == 0L) goneSince = f.atNs
                goneCount++
                if (goneCount >= 2 && f.atNs - goneSince > 120_000_000L) {
                    phase(Phase.WAITING_TRIGGER, "play pressed, waiting for the level")
                    val moved = waitMoving(t, 20_000) ?: return waitStart(t)
                    return moved + fineTuneMs * 1_000_000L
                }
            }
            if (seenAt != 0L && f.atNs - seenAt > 30_000_000_000L) { seenCount = 0; seenAt = 0L }
        }
        return null
    }

    /** waits until the screen has been moving for 2 pairs and returns when that started */
    private fun waitMoving(t: Tracker, timeoutMs: Long): Long? {
        val end = System.nanoTime() + timeoutMs * 1_000_000L
        while (!stopped && System.nanoTime() < end) {
            if (!t.step()) return null
            t.movingSince()?.let { return it }
        }
        return null
    }

    private fun manualOffsetMs(): Long {
        if (!s.autoOffset) return s.manualOffsetMs.toLong()
        return SettingsStore.calibration(ctx, TriggerMode.MANUAL)?.toLong() ?: s.manualOffsetMs.toLong()
    }

    /**
     * one level: attempts until it's finished, left, or the session stops.
     * everything here is driven by the frames in [t].
     */
    private fun playLevel(t: Tracker, firstStart: Long) {
        val p = player!!
        val ev = events!!
        val planner = AttemptPlanner(s.realisticConfig(), lengthNs)
        var startNs = firstStart
        // what the level looks like shortly after frame 0, to tell a restart from an unpause
        var signature: Strips? = null

        while (!stopped) {
            val plan = planner.next()
            Engine.set { it.copy(attempt = plan.attempt, fakeDeaths = planner.fakeDeaths) }
            phase(Phase.PLAYING, if (plan.deathAtNs != null) "attempt ${plan.attempt}" else "attempt ${plan.attempt} (final)")

            val cutAt = AtomicLong(0)
            val ended = AtomicBoolean(false)
            p.muted = false
            val tl = Timeline(
                ev, startNs, plan.deathAtNs,
                click = { d, p2 ->
                    p.click(d, p2)
                    if (d) lastClickNs = System.nanoTime()
                },
                onCut = {
                    p.muted = true
                    p.cut()
                    tap?.tap()
                    cutAt.set(System.nanoTime())
                },
                onEnd = { ended.set(true) },
            )
            timeline = tl
            tl.start()

            var still = false
            var everAlive = false
            var stillSince = 0L
            var sawSpike = false
            var eclipseOk = eclipseTpl == null
            var tapResolved = false
            // a restart candidate: started fresh at [candStart], checked against the signature later
            var candidate: Timeline? = null
            var candStart = 0L
            var candPause = 0L
            var next: Long? = null

            while (!stopped && next == null) {
                if (realignAsked.getAndSet(false)) {
                    // drop everything, start over at the next time the level starts moving after a stop
                    tl.stop(); candidate?.stop(); p.cut()
                    phase(Phase.WAITING_RESTART, "realign: restart the level")
                    val r = waitRestart(t) ?: return
                    startNs = r + fineTuneMs * 1_000_000L
                    next = startNs
                    break
                }
                if (!t.step()) return fail("screen capture stopped")
                val f = t.frame ?: continue
                val now = System.nanoTime()
                if (t.alive && now >= tl.startNs - 200_000_000L) everAlive = true

                // signature: the first frame ~150 ms into the level
                if (signature == null && now - tl.startNs > 150_000_000L && t.alive && candidate == null) signature = t.cur

                // eclipse has to show its playback label early in each attempt
                if (!eclipseOk && t.checkTemplates()) {
                    if (eclipseTpl!!.score(f) < s.matchThreshold) eclipseOk = true
                    else if (tl.levelNs() > 3_000_000_000L) {
                        tl.stop(); p.cut()
                        phase(Phase.WAITING_TRIGGER, "eclipse isn't in playback mode")
                        return
                    }
                }

                // the death tap: survived if the screen never stops within the timeout
                val cut = cutAt.get()
                if (cut != 0L && !tapResolved && !still && System.nanoTime() - cut > s.restartTimeoutMs * 1_000_000L) {
                    tapResolved = true
                    p.muted = false
                    tl.resume()
                    phase(Phase.PLAYING, "attempt ${plan.attempt}: survived the tap")
                }

                // checking a restart candidate: same place as frame 0 -> restart, else it was an unpause
                candidate?.let { c ->
                    if (now - candStart > 150_000_000L) {
                        val sig = signature
                        val isRestart = sig == null || Vision.distance(sig, t.cur!!) < SAME_PLACE
                        if (isRestart) {
                            tl.stop()
                            if (cut != 0L && !tapResolved) planner.confirmDeath()
                            Engine.set { it.copy(fakeDeaths = planner.fakeDeaths) }
                            c.stop()
                            // the new attempt's timeline starts at the same frame 0
                            next = candStart + fineTuneMs * 1_000_000L
                        } else {
                            c.stop()
                            tl.silent = false
                            tl.shift(candPause)
                            timeline = tl
                            p.muted = false
                            phase(Phase.PLAYING, "attempt ${plan.attempt}")
                        }
                        candidate = null
                    }
                }
                if (next != null) break

                if (everAlive && !t.alive && !still && t.stillFor() > t.stillNs) {
                    // paused or dead: mute at once
                    still = true
                    stillSince = t.lastAliveNs
                    sawSpike = false
                    p.muted = true
                    p.cut()
                    phase(Phase.WAITING_RESTART, "attempt ${plan.attempt}: stopped")
                }
                if (still) {
                    if (t.spike) sawSpike = true
                    // back on the level page: they left
                    if (useTemplate && t.checkTemplates() && playTpl!!.score(f) < s.matchThreshold) {
                        tl.stop(); p.cut()
                        return
                    }
                    val since = t.movingSince()
                    if (since != null) {
                        still = false
                        if (sawSpike) {
                            // looks like a restart: start clicking from 0 right away, verify in 150 ms
                            candStart = since
                            candPause = since - stillSince
                            val c = Timeline(ev, since + fineTuneMs * 1_000_000L, null,
                                click = { d, p2 -> p.click(d, p2); if (d) lastClickNs = System.nanoTime() },
                                onCut = {}, onEnd = {})
                            p.muted = false
                            // the old one keeps time silently in case this turns out to be an unpause
                            tl.silent = true
                            candidate = c
                            timeline = c
                            c.start()
                        } else {
                            // unpaused in place: shift by the pause, the silent clicks come back
                            tl.shift(since - stillSince)
                            if (cut == 0L || tapResolved) p.muted = false
                            phase(Phase.PLAYING, "attempt ${plan.attempt}")
                        }
                    }
                }

                if (ended.get() && candidate == null) {
                    Engine.set { it.copy(fakeDeaths = planner.fakeDeaths) }
                    phase(Phase.WAITING_TRIGGER, "done, ${planner.fakeDeaths} fake deaths. waiting for the next run")
                    return
                }
            }
            if (next == null) return
            startNs = next!!
        }
    }

    /** after a realign: wait for the screen to stop and then move again */
    private fun waitRestart(t: Tracker): Long? {
        var stoppedSeen = false
        while (!stopped) {
            if (!t.step()) return null
            if (!t.alive && t.stillFor() > t.stillNs) stoppedSeen = true
            if (stoppedSeen) t.movingSince()?.let { return it }
        }
        return null
    }

    private fun runCalibration() {
        val t = Tracker()
        manualTrigger.set(0)
        phase(Phase.WAITING_TRIGGER, "calibrating: press start, then start the level")
        var t0 = 0L
        while (!stopped && t0 == 0L) {
            t0 = manualTrigger.get()
            if (t0 == 0L && !t.step()) return fail("screen capture stopped")
        }
        if (stopped) return
        phase(Phase.CALIBRATING, "calibrating: waiting for the level to move")
        // whatever was moving before the start doesn't count
        t.aliveRun = 0
        var moved: Long? = null
        val end = System.nanoTime() + 20_000_000_000L
        while (!stopped && moved == null && System.nanoTime() < end) {
            if (!t.step()) return fail("screen capture stopped")
            t.movingSince()?.let { if (it > t0) moved = it }
        }
        val m = moved ?: return fail("calibration: no level movement seen")
        val ms = ((m - t0) / 1_000_000L).toInt()
        SettingsStore.setCalibration(ctx, TriggerMode.MANUAL, ms)
        Engine.set { it.copy(phase = Phase.DONE, message = "calibrated: $ms ms", calibrating = false) }
        onNotify("calibrated: $ms ms")
    }

    private fun cleanup() {
        timeline?.stop()
        player?.release()
        // the hub belongs to the service (recording may still use it)
        if (frames !== hub) frames?.close()
        tap?.close()
        volKey?.destroy()
        if (Engine.state.value.phase.busy) Engine.set { it.copy(phase = Phase.IDLE, message = "stopped") }
        if (Engine.session === this) Engine.session = null
        onFinished()
    }

    companion object {
        /** strip change (0..255 mean) that counts as the picture jumping (respawn, menu, cut) */
        const val SPIKE = 18f
        /** strip distance under which two moments are the same spot of the level */
        const val SAME_PLACE = 14f
    }
}
