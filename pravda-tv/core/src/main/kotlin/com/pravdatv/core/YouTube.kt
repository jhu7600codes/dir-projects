package com.pravdatv.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request as OkRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * youtube through NewPipeExtractor (what newpipe / pipepipe use): no youtube player, no youtube
 * ads, anonymous. one instance per app.
 */
class YouTube(val http: OkHttpClient = defaultClient()) {

    init {
        synchronized(YouTube::class.java) {
            if (!initDone) {
                NewPipe.init(Okhttp(http), Localization("ru", "RU"), ContentCountry("RU"))
                initDone = true
            }
        }
    }

    private val yt get() = ServiceList.YouTube

    suspend fun channelVideos(url: String, take: Int): List<VideoRef> = io {
        val info = ChannelInfo.getInfo(yt, url)
        val tab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
            ?: return@io emptyList()
        val first = ChannelTabInfo.getInfo(yt, tab)
        val out = first.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toRef(info.name) }.toMutableList()
        var next: Page? = first.nextPage
        while (out.size < take && next != null && Page.isValid(next)) {
            val more = ChannelTabInfo.getMoreItems(yt, tab, next)
            out += more.items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toRef(info.name) }
            next = more.nextPage
        }
        out.take(take)
    }

    /** the first channel youtube finds for [query] */
    suspend fun findChannel(query: String): String? = io {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.CHANNELS), "")
        SearchInfo.getInfo(yt, handler).relatedItems.filterIsInstance<ChannelInfoItem>().firstOrNull()?.url
    }

    suspend fun search(query: String, pages: Int = 2): List<VideoRef> = io {
        val handler = yt.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        val first = SearchInfo.getInfo(yt, handler)
        val out = first.relatedItems.filterIsInstance<StreamInfoItem>().mapNotNull { it.toRef(null) }.toMutableList()
        var next = first.nextPage
        var n = 1
        while (n < pages && next != null && Page.isValid(next)) {
            val more = SearchInfo.getMoreItems(yt, handler, next)
            out += more.items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toRef(null) }
            next = more.nextPage
            n++
        }
        out
    }

    /** cheap "is this video still there" check (oembed). blocked-from-embedding videos still count. */
    suspend fun exists(id: String): Boolean = io {
        val req = OkRequest.Builder().url("https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=$id")
            .header("User-Agent", UA).build()
        runCatching { http.newCall(req).execute().use { it.code == 200 || it.code == 401 || it.code == 403 } }.getOrDefault(true)
    }

    /** the actual stream urls for a video: separate video and audio, like newpipe plays them */
    suspend fun resolve(id: String, maxHeight: Int = 1080): Playable = io {
        val info = StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$id")
        // the video's own voice, never youtube's auto-dub into some other language
        val audio = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            .let { a -> a.filter { it.audioTrackType == AudioTrackType.ORIGINAL }.ifEmpty { a.filter { it.audioTrackType == null } }.ifEmpty { a } }
            .let { a -> a.filter { it.format?.suffix == "m4a" }.maxByOrNull { it.averageBitrate } ?: a.maxByOrNull { it.averageBitrate } }
        val videoOnly = info.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl && it.height in 1..maxHeight }
        // avc (mp4) first: every tv box decodes it in hardware. then vp9/av1 if that's all there is.
        val video = bestOf(videoOnly.filter { it.format?.suffix == "mp4" && it.codec?.startsWith("avc") == true })
            ?: bestOf(videoOnly.filter { it.format?.suffix == "mp4" })
            ?: bestOf(videoOnly)
        val muxed = info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }.maxByOrNull { it.height }
        val vUrl = video?.content ?: muxed?.content ?: error("no playable stream for $id")
        Playable(
            videoUrl = vUrl,
            audioUrl = if (video != null) audio?.content else null,
            userAgent = uaFor(vUrl),
            durationSec = info.duration,
            title = info.name,
            uploader = info.uploaderName ?: "",
        )
    }

    private fun bestOf(list: List<VideoStream>) = list.maxWithOrNull(compareBy<VideoStream>({ it.height }, { it.fps }))

    private fun StreamInfoItem.toRef(uploader: String?): VideoRef? {
        if (streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM) return null
        if (isShortFormContent) return null
        val id = runCatching { YoutubeStreamLinkHandlerFactory.getInstance().getId(url) }.getOrNull() ?: return null
        return VideoRef(
            id = id,
            title = name,
            uploader = uploaderName ?: uploader ?: "",
            durationSec = duration,
            thumb = thumbnails.maxByOrNull { it.width }?.url,
        )
    }

    /** NewPipeExtractor brings no networking; this is newpipe's DownloaderImpl on okhttp */
    private class Okhttp(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val builder = OkRequest.Builder()
                .method(request.httpMethod(), request.dataToSend()?.toRequestBody(null))
                .url(request.url())
                .addHeader("User-Agent", UA)
            for ((name, values) in request.headers()) {
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            client.newCall(builder.build()).execute().use { r ->
                if (r.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string() ?: "", r.request.url.toString())
            }
        }
    }

    companion object {
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
        @Volatile private var initDone = false

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

        /** the streaming servers want the same app identity the link was made for */
        fun uaFor(url: String): String = when {
            YoutubeParsingHelper.isVisionOsStreamingUrl(url) -> YoutubeParsingHelper.getVisionOsUserAgent(Localization.DEFAULT)
            else -> UA
        }

        private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
    }
}

data class Playable(
    val videoUrl: String,
    /** null when [videoUrl] already has sound */
    val audioUrl: String?,
    val userAgent: String,
    val durationSec: Long,
    val title: String,
    val uploader: String,
    /** where it came from, for the debug line: "youtube" or "frontend" */
    val via: String = "",
)

/**
 * the catalog the planner reads, fetched at most once per tv day per source and kept on disk:
 * so the day's picks don't move when youtube reorders search results halfway through the day.
 * channel urls found by search are kept for good.
 */
class NewPipeCatalog(
    private val yt: YouTube,
    private val dir: File,
    private val today: () -> String,
) : Catalog {
    private val lock = kotlinx.coroutines.sync.Mutex()

    override suspend fun videos(sourceId: String, source: Source): List<VideoRef> {
        val file = File(dir, "catalog/${today()}/$sourceId.json")
        if (file.exists()) {
            runCatching { return Lineup.json.decodeFromString<List<VideoRef>>(file.readText()) }
        }
        val list = when (source.kind) {
            SourceKind.CHANNEL -> {
                val url = source.url ?: channelUrl(sourceId, source.query ?: source.name) ?: return emptyList()
                yt.channelVideos(url, source.take)
            }
            SourceKind.SEARCH -> {
                val queries = listOfNotNull(source.query) + source.queries
                val results = queries.map { q -> runCatching { yt.search(q, pages = if (source.queries.isEmpty()) 3 else 1) } }
                // all of them failing is a network problem, not an empty search
                if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
                results.flatMap { it.getOrDefault(emptyList()) }.distinctBy { it.id }
            }
            SourceKind.OFFAIR -> emptyList()
        }
        if (list.isNotEmpty()) {
            file.parentFile.mkdirs()
            file.writeText(Lineup.json.encodeToString(list))
        }
        return list
    }

    private suspend fun channelUrl(sourceId: String, query: String): String? = lock.withLock {
        val file = File(dir, "channels.json")
        val known: MutableMap<String, String> = if (file.exists())
            runCatching { Lineup.json.decodeFromString<Map<String, String>>(file.readText()).toMutableMap() }.getOrDefault(mutableMapOf())
        else mutableMapOf()
        known[sourceId]?.let { return it }
        val url = yt.findChannel(query) ?: return null
        known[sourceId] = url
        dir.mkdirs()
        file.writeText(Lineup.json.encodeToString(known as Map<String, String>))
        url
    }

    /** removes cached catalogs from past days */
    fun prune(keep: Set<String>) {
        File(dir, "catalog").listFiles()?.filter { it.name !in keep }?.forEach { it.deleteRecursively() }
    }
}

/** checks a day's videos still exist, a few at a time, and returns the ids that are gone */
suspend fun missingVideos(yt: YouTube, days: List<ChannelDay>, parallel: Int = 6): Set<String> = coroutineScope {
    val ids = days.flatMap { d -> d.items.mapNotNull { it.video?.id } }.toSet()
    val gate = Semaphore(parallel)
    ids.map { id -> async { gate.withPermit { if (yt.exists(id)) null else id } } }.awaitAll().filterNotNull().toSet()
}

/**
 * a playable stream for a video: newpipe first (straight from youtube), checked that youtube
 * really serves it; if not, the invidious / piped fallback.
 */
class Streams(private val yt: YouTube, private val frontends: Frontends) {
    suspend fun get(id: String, maxHeight: Int = 1080): Playable? {
        val direct = runCatching { yt.resolve(id, maxHeight) }.getOrNull()
        if (direct != null && withContext(Dispatchers.IO) {
                streamPlays(yt.http, direct.videoUrl, direct.userAgent) &&
                    (direct.audioUrl == null || streamPlays(yt.http, direct.audioUrl, direct.userAgent))
            }) return direct.copy(via = "youtube")
        return frontends.resolve(id, maxHeight)?.copy(via = "frontend")
    }
}
