package com.pravdatv.app

import android.content.Context
import android.net.Uri
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * the куранты: for the last 3 minutes of the year (and the first minute of the new one) россия 1
 * itself plays on top of every channel, live from smotrim.ru. if it doesn't load, [failed] goes
 * true and the big countdown takes over.
 */
@OptIn(UnstableApi::class)
class NewYearLive(
    private val context: Context,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val view: PlayerView,
) {
    private var exo: ExoPlayer? = null
    private var job: Job? = null
    var failed = false
        private set
    val on get() = exo != null

    fun start() {
        if (exo != null || failed) return
        val p = ExoPlayer.Builder(context).build()
        exo = p
        view.player = p
        view.useController = false
        view.visibility = View.VISIBLE
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { fail() }
        })
        job = scope.launch {
            val url = withContext(Dispatchers.IO) { runCatching { streamUrl() }.getOrNull() } ?: FALLBACK
            if (exo !== p) return@launch
            p.setMediaSource(HlsMediaSource.Factory(OkHttpDataSource.Factory(http)).createMediaSource(MediaItem.fromUri(Uri.parse(url))))
            p.prepare()
            p.playWhenReady = true
        }
    }

    /** the channel api gives the current stream link; the known one is the backup */
    private fun streamUrl(): String? {
        http.newCall(Request.Builder().url(API).build()).execute().use { r ->
            if (!r.isSuccessful) return null
            val data = Json.parseToJsonElement(r.body!!.string()).jsonObject["data"]?.jsonObject ?: return null
            return data["streams"]?.jsonObject?.get("m3u8")?.jsonPrimitive?.content
        }
    }

    private fun fail() {
        failed = true
        stop()
    }

    fun stop() {
        job?.cancel()
        exo?.release()
        exo = null
        view.player = null
        view.visibility = View.GONE
    }

    /** a new night, a new try */
    fun reset() { stop(); failed = false }

    companion object {
        private const val API = "https://player-api.smotrim.ru/api/v1/channel/1"
        private const val FALLBACK = "https://live.smotrim.ru/vgtrk/0/russia1-hd/index.m3u8"
    }
}
