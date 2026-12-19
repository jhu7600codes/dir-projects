package com.pravdatv.app

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.pravdatv.core.Playable
import com.pravdatv.core.PlanItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * plays the youtube part of the broadcast: the stream urls go straight into exoplayer (separate
 * video and audio, like newpipe), joined at the moment the tv clock says, and kept there: after
 * buffering it snaps back to what's on air right now instead of running behind.
 */
@OptIn(UnstableApi::class)
class ChannelPlayer(
    context: Context,
    private val app: PravdaApp,
    private val scope: CoroutineScope,
    /** status line: null when all is fine, else what's going on ("буферизация", an error) */
    private val onStatus: (String?) -> Unit,
    /** the stream for the item on air can't be had at all */
    private val onFailed: (PlanItem) -> Unit,
) {
    val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setLoadControl(
            DefaultLoadControl.Builder()
                // start fast (it's live tv), keep a good buffer once going
                .setBufferDurationsMs(15_000, 60_000, 1_200, 2_500)
                .build()
        )
        .build()

    private var item: PlanItem? = null
    private var audioOnly = false
    private var job: Job? = null
    private var retries = 0
    private val cache = HashMap<String, Pair<Playable, Long>>()
    private val prefetching = HashSet<String>()

    var via: String = ""
        private set

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                onStatus(if (state == Player.STATE_BUFFERING && item != null) "буферизация…" else null)
            }

            override fun onPlayerError(error: PlaybackException) {
                val it = item ?: return
                // links can expire or get refused halfway: drop it and fetch a fresh one, twice at most
                it.video?.id?.let { id -> cache.remove(id) }
                if (retries++ < 2) {
                    onStatus("переподключение…")
                    start(it, audioOnly)
                } else {
                    onFailed(it)
                }
            }
        })
    }

    val current get() = item

    fun play(item: PlanItem, audioOnly: Boolean = false) {
        if (this.item == item) return
        this.item = item
        this.audioOnly = audioOnly
        retries = 0
        start(item, audioOnly)
    }

    private fun start(item: PlanItem, audioOnly: Boolean) {
        job?.cancel()
        exo.stop()
        exo.clearMediaItems()
        val id = item.video?.id ?: return
        onStatus("настраиваемся…")
        job = scope.launch {
            val p = stream(id)
            if (this@ChannelPlayer.item != item) return@launch
            if (p == null) { onFailed(item); return@launch }
            via = p.via
            exo.setMediaSource(source(p, audioOnly))
            exo.prepare()
            // the moment on air now, after however long the link took to get
            exo.seekTo(live(item))
            exo.playWhenReady = true
        }
    }

    private fun source(p: Playable, audioOnly: Boolean): MediaSource {
        val data = ChunkedDataSource.Factory(OkHttpDataSource.Factory(app.yt.http).setUserAgent(p.userAgent))
        val f = ProgressiveMediaSource.Factory(data)
        val video = f.createMediaSource(MediaItem.fromUri(Uri.parse(p.videoUrl)))
        val audio = p.audioUrl?.let { f.createMediaSource(MediaItem.fromUri(Uri.parse(it))) }
        return when {
            audioOnly && audio != null -> audio
            audio != null -> MergingMediaSource(true, video, audio)
            else -> video
        }
    }

    private suspend fun stream(id: String): Playable? {
        cache[id]?.let { (p, at) -> if (System.currentTimeMillis() - at < LINK_TTL) return p }
        val p = app.streams.get(id, app.settings.maxHeight) ?: return null
        cache[id] = p to System.currentTimeMillis()
        if (cache.size > 30) cache.keys.take(cache.size - 30).forEach { cache.remove(it) }
        return p
    }

    /** gets the next video's link early, so the cut to it is instant */
    fun prefetch(next: PlanItem) {
        val id = next.video?.id ?: return
        if (cache[id]?.let { System.currentTimeMillis() - it.second < LINK_TTL } == true || !prefetching.add(id)) return
        scope.launch {
            runCatching { stream(id) }
            prefetching.remove(id)
        }
    }

    /** where the video should be right now */
    private fun live(item: PlanItem) = (app.clock.now() - item.startMs).coerceAtLeast(0)

    /**
     * called every tick: if the player fell behind (buffering, a slow start) or ran ahead, it
     * jumps to the moment that's on air now. small drift is left alone so it doesn't stutter.
     */
    fun keepInSync() {
        val it = item ?: return
        if (exo.playbackState != Player.STATE_READY) return
        val want = live(it)
        val dur = exo.duration
        if (dur != C.TIME_UNSET && want >= dur) return
        if (abs(exo.currentPosition - want) > MAX_DRIFT_MS) exo.seekTo(want)
    }

    fun stop() {
        job?.cancel()
        item = null
        exo.stop()
        exo.clearMediaItems()
        onStatus(null)
    }

    var muted: Boolean = false
        set(v) { field = v; exo.volume = if (v) 0f else 1f }

    fun release() {
        job?.cancel()
        exo.release()
    }

    companion object {
        /** youtube links last ~6 h; refetch well before */
        const val LINK_TTL = 2 * 3600_000L
        const val MAX_DRIFT_MS = 2_500L
    }
}
