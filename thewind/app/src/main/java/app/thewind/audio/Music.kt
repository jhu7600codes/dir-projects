package app.thewind.audio

import android.content.Context
import android.media.MediaPlayer

/**
 * custom boss songs. drop a file named boss1 / boss2 / boss3 / boss4 (.mp3, .m4a or .ogg) into
 * app/src/main/assets/music/ and that fight plays it instead of the synth boss theme.
 */
object Music {
    private var app: Context? = null
    private var player: MediaPlayer? = null
    private var paused = false

    fun init(ctx: Context) { app = ctx.applicationContext }

    /** start boss [n]'s music: the custom file if there is one, otherwise the synth theme */
    fun boss(n: Int) {
        stop()
        val ctx = app
        val custom = if (ctx == null || android.os.Build.FINGERPRINT == "robolectric") null else runCatching {
            val f = ctx.assets.list("music")?.firstOrNull { it.startsWith("boss$n.") } ?: return@runCatching null
            val afd = ctx.assets.openFd("music/$f")
            MediaPlayer().apply {
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = true
                setVolume(SoundEngine.musicVolume, SoundEngine.musicVolume)
                prepare()
                if (!paused) start()
            }
        }.getOrNull()
        player = custom
        SoundEngine.boss = if (custom != null) 2 else 1
    }

    fun stop() {
        runCatching { player?.stop(); player?.release() }
        player = null
        SoundEngine.boss = 0
    }

    fun setPaused(p: Boolean) {
        paused = p
        runCatching { player?.let { if (p && it.isPlaying) it.pause() else if (!p && !it.isPlaying) it.start() } }
    }
}
