package app.rmc.engine

import android.os.Process
import java.util.concurrent.locks.LockSupport

/**
 * plays click events on its own thread and its own clock (System.nanoTime), not tied to the ui.
 * [startNs] is the nanoTime of level frame 0; it can be in the past (events already due are
 * skipped, not bunched up) or in the future.
 * [cutAtNs] (relative to frame 0) is where the death tap goes: [onCut] runs there and nothing after
 * it plays unless [resume] is called.
 */
class Timeline(
    private val events: LongArrayEvents,
    startNs: Long,
    private val cutAtNs: Long?,
    private val click: (down: Boolean, p2: Boolean) -> Unit,
    private val onCut: () -> Unit,
    private val onEnd: () -> Unit,
) {
    /** nanoTime of frame 0; the overlay's nudge moves it while playing */
    @Volatile var startNs: Long = startNs
        private set
    @Volatile private var stopped = false
    @Volatile private var resumeLatch = false
    @Volatile private var reseek = false
    /** keeps time but plays nothing (while a restart is being checked) */
    @Volatile var silent = false
    private var thread: Thread? = null

    /** level time right now, in ns from frame 0 */
    fun levelNs(): Long = System.nanoTime() - startNs

    fun start() {
        val t = Thread({ run() }, "rmc-timeline")
        t.priority = Thread.MAX_PRIORITY
        thread = t
        t.start()
    }

    fun stop() {
        stopped = true
        thread?.let { LockSupport.unpark(it) }
    }

    /** shifts the whole timeline later (+) or earlier (-) */
    fun nudge(ms: Int) {
        startNs += ms * 1_000_000L
        thread?.let { LockSupport.unpark(it) }
    }

    /**
     * the level was paused for [ns]: move frame 0 later by that much and pick up at the right event
     * again (the ones that ran silently while muted come back)
     */
    fun shift(ns: Long) {
        startNs += ns
        reseek = true
        thread?.let { LockSupport.unpark(it) }
    }

    /** the player survived the tap: keep clicking from where the level is now */
    fun resume() {
        resumeLatch = true
        thread?.let { LockSupport.unpark(it) }
    }

    private fun run() {
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) } catch (_: Throwable) {}
        // skip anything that's already more than 15 ms late when we begin
        var i = events.firstAtOrAfter(levelNs() - 15_000_000L)
        var cutPending = cutAtNs != null
        while (!stopped) {
            val nextEvent = if (i < events.size) events.atNs[i] else Long.MAX_VALUE
            val target = if (cutPending) minOf(nextEvent, cutAtNs!!) else nextEvent
            if (target == Long.MAX_VALUE) break
            if (!waitUntil(target)) break
            if (reseek) {
                reseek = false
                i = events.firstAtOrAfter(levelNs() - 15_000_000L)
                continue
            }
            if (cutPending && cutAtNs!! <= nextEvent) {
                cutPending = false
                onCut()
                // wait until resumed (survived) or stopped (died / restart)
                while (!stopped && !resumeLatch) LockSupport.parkNanos(50_000_000L)
                if (stopped) break
                // jump over whatever played silently while we waited
                i = events.firstAtOrAfter(levelNs() - 15_000_000L)
                continue
            }
            // a backwards nudge can leave events in the past: drop them instead of a burst
            if (!silent && levelNs() - events.atNs[i] < 30_000_000L) click(events.down(i), events.p2(i))
            i++
        }
        if (!stopped) onEnd()
    }

    /** coarse park, then spin the last ~1.5 ms. re-reads startNs so a nudge takes effect at once. false if stopped */
    private fun waitUntil(levelTarget: Long): Boolean {
        while (true) {
            if (stopped) return false
            if (reseek) return true
            val left = startNs + levelTarget - System.nanoTime()
            if (left <= 0) return true
            if (left > 2_000_000L) LockSupport.parkNanos(minOf(left - 1_500_000L, 20_000_000L))
            else Thread.onSpinWait()
        }
    }
}
