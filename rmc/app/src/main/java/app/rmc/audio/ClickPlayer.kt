package app.rmc.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * plays click samples through soundpool (low latency game stream).
 * down and up have separate sample sets, each set can have several files; one is picked at random
 * per click, with a little random volume/pitch so it doesn't sound like a loop.
 */
class ClickPlayer(private val ctx: Context) {
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(12)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private var downIds = IntArray(0)
    private var upIds = IntArray(0)
    private val recent = IntArray(16)
    private var recentPos = 0
    private val rnd = Random(System.nanoTime())

    @Volatile var volume = 1f
    @Volatile var humanize = true
    @Volatile var p2Pan = 0f
    @Volatile var muted = false

    /** blocks until every sample is decoded, so the first click isn't late */
    fun load(down: List<File>, up: List<File>) {
        unloadAll()
        val all = down.size + up.size
        val latch = CountDownLatch(all)
        pool.setOnLoadCompleteListener { _, _, _ -> latch.countDown() }
        downIds = IntArray(down.size) { pool.load(down[it].absolutePath, 1) }
        upIds = IntArray(up.size) { pool.load(up[it].absolutePath, 1) }
        latch.await(5, TimeUnit.SECONDS)
    }

    private fun unloadAll() {
        for (id in downIds) pool.unload(id)
        for (id in upIds) pool.unload(id)
        downIds = IntArray(0); upIds = IntArray(0)
    }

    fun click(down: Boolean, player2: Boolean) {
        if (muted) return
        val ids = if (down) downIds else upIds
        if (ids.isEmpty()) return
        val id = ids[if (ids.size == 1) 0 else rnd.nextInt(ids.size)]
        var v = volume
        var rate = 1f
        if (humanize) {
            v *= 0.82f + rnd.nextFloat() * 0.18f
            rate = 0.97f + rnd.nextFloat() * 0.06f
        }
        var l = v
        var r = v
        if (player2 && p2Pan != 0f) {
            if (p2Pan > 0) l *= 1f - p2Pan else r *= 1f + p2Pan
        }
        val stream = pool.play(id, l, r, 1, 0, rate)
        if (stream != 0) {
            recent[recentPos] = stream
            recentPos = (recentPos + 1) % recent.size
        }
    }

    /** cuts every click that's still ringing */
    fun cut() {
        for (i in recent.indices) {
            if (recent[i] != 0) pool.stop(recent[i])
            recent[i] = 0
        }
    }

    fun release() {
        cut()
        pool.release()
    }

    companion object {
        fun defaultDir(ctx: Context) = File(ctx.filesDir, "samples/default")
        fun userDir(ctx: Context) = File(ctx.filesDir, "samples/user")

        /** bundled packs (assets/packs/<id>, cc0, see CREDITS.txt). "synth" = generated in code */
        val packs = listOf("mouse" to "real mouse", "kenney" to "kenney", "snap" to "snap", "synth" to "synth")

        /** copies a bundled pack out of the apk once, soundpool wants files */
        private fun packDir(ctx: Context, pack: String): File {
            if (pack == "synth") return defaultDir(ctx).also { ClickSynth.ensureDefaults(it) }
            val dir = File(ctx.filesDir, "samples/packs/$pack")
            val names = runCatching { ctx.assets.list("packs/$pack") }.getOrNull().orEmpty()
            if (names.isEmpty()) return defaultDir(ctx).also { ClickSynth.ensureDefaults(it) }
            dir.mkdirs()
            for (n in names) {
                val f = File(dir, n)
                if (!f.exists()) ctx.assets.open("packs/$pack/$n").use { i -> f.outputStream().use { i.copyTo(it) } }
            }
            return dir
        }

        /** user samples win when there are any, per slot; else the chosen pack */
        fun resolve(ctx: Context, pack: String = "mouse"): Pair<List<File>, List<File>> {
            val base = packDir(ctx, pack)
            val user = userDir(ctx)
            fun pick(prefix: String): List<File> {
                val u = user.listFiles { f -> f.isFile && f.name.startsWith(prefix) }?.sortedBy { it.name }.orEmpty()
                if (u.isNotEmpty()) return u
                return base.listFiles { f -> f.isFile && f.name.startsWith(prefix) }?.sortedBy { it.name }.orEmpty()
            }
            return pick("down_") to pick("up_")
        }

        /** the files to load: pack or user samples, with the click boost baked in */
        fun prepared(ctx: Context, pack: String, boostDb: Float): Pair<List<File>, List<File>> {
            val (d, u) = resolve(ctx, pack)
            val dir = File(ctx.cacheDir, "boosted")
            return d.map { SampleProc.boosted(it, dir, boostDb) } to u.map { SampleProc.boosted(it, dir, boostDb) }
        }
    }
}
