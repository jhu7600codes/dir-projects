package app.foreverbeats

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/** one song at a time, straight from the apk's assets */
class Music(private val ctx: Context) {
    private var mp: MediaPlayer? = null
    private var loaded: String? = null

    /** loads a song (if it isn't already) and returns its length in seconds */
    fun load(asset: String): Double {
        if (loaded != asset) {
            release()
            val p = MediaPlayer()
            p.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            ctx.assets.openFd(asset).use { fd -> p.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            p.prepare()
            mp = p
            loaded = asset
        }
        return (mp?.duration ?: 0) / 1000.0
    }

    fun play(fromSec: Double) {
        val p = mp ?: return
        try {
            p.seekTo((fromSec * 1000).toInt())
            p.setVolume(1f, 1f)
            p.start()
        } catch (_: IllegalStateException) {}
    }

    fun pause() = try { mp?.takeIf { it.isPlaying }?.pause(); Unit } catch (_: IllegalStateException) {}
    fun resume() = try { mp?.start(); Unit } catch (_: IllegalStateException) {}
    fun volume(v: Float) = try { mp?.setVolume(v, v); Unit } catch (_: IllegalStateException) {}

    fun release() {
        mp?.release(); mp = null; loaded = null
    }
}
