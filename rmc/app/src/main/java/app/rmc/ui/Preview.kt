package app.rmc.ui

import android.content.Context
import app.rmc.audio.ClickPlayer
import app.rmc.data.Settings
import app.rmc.engine.Engine
import app.rmc.engine.Schedule
import app.rmc.engine.Timeline
import kotlin.concurrent.thread

/** in-app sound check: single clicks, or the whole macro played from now (no root, no game) */
object Preview {
    private var player: ClickPlayer? = null
    private var timeline: Timeline? = null

    private fun ensure(ctx: Context, s: Settings, then: (ClickPlayer) -> Unit) {
        thread {
            val p = player ?: ClickPlayer(ctx.applicationContext).also {
                val (d, u) = ClickPlayer.prepared(ctx, s.samplePack, s.clickBoostDb)
                it.load(d, u)
                player = it
            }
            p.volume = s.volume
            p.humanize = s.humanize
            p.p2Pan = s.p2Pan
            then(p)
        }
    }

    /** sample files may have changed (import / reset), so reload next time */
    fun reset() {
        timeline?.stop(); timeline = null
        player?.release(); player = null
    }

    fun test(ctx: Context, s: Settings, down: Boolean) {
        reset()
        ensure(ctx, s) { it.click(down, false) }
    }

    fun toggleDryRun(ctx: Context, s: Settings) {
        if (timeline != null) { reset(); return }
        val m = Engine.macro ?: return
        ensure(ctx, s) { p ->
            val tl = Timeline(
                Schedule.build(m, s.includeP2), System.nanoTime() + 300_000_000L, null,
                click = { d, p2 -> p.click(d, p2) }, onCut = {}, onEnd = { timeline = null },
            )
            timeline = tl
            tl.start()
        }
    }
}
