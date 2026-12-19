package com.pravdatv.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * the fallback when youtube refuses newpipe's links (bot checks, a vpn, the russian slowdown):
 * community youtube frontends (invidious / piped), the same list stash uses. their servers
 * fetch the video, so youtube never sees this device. instances that work are tried first.
 */
class Frontends(http: OkHttpClient, private val cacheFile: File? = null) {
    data class Instance(val kind: String, val api: String)

    private val http = http.newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    private val lastOk = ConcurrentHashMap<String, Long>()
    private val fails = ConcurrentHashMap<String, Int>()
    @Volatile private var instances: List<Instance> = emptyList()

    private fun load(): List<Instance> {
        if (instances.isNotEmpty()) return instances
        val text = cacheFile?.takeIf { it.exists() }?.readText()
            ?: Frontends::class.java.getResourceAsStream("/frontends.json")?.bufferedReader()?.use { it.readText() }
            ?: return emptyList()
        instances = parse(text)
        return instances
    }

    /** refreshes the community list, at most every few hours */
    suspend fun update() = withContext(Dispatchers.IO) {
        val f = cacheFile ?: return@withContext
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 6 * 3600_000L) return@withContext
        runCatching {
            val text = http.newCall(Request.Builder().url(LIST_URL).build()).execute().use { r -> if (r.isSuccessful) r.body!!.string() else null }
            if (text != null && parse(text).isNotEmpty()) { f.parentFile?.mkdirs(); f.writeText(text); instances = parse(text) }
        }
    }

    suspend fun resolve(id: String, maxHeight: Int): Playable? {
        val ordered = load().sortedWith(compareByDescending<Instance> { lastOk[it.api] ?: 0L }.thenBy { fails[it.api] ?: 0 })
        for (wave in ordered.chunked(4)) {
            val hit = firstOf(wave.map { inst ->
                suspend {
                    runCatching { fromInstance(inst, id, maxHeight) }.getOrNull().also {
                        if (it != null) { lastOk[inst.api] = System.currentTimeMillis(); fails.remove(inst.api) } else fails.merge(inst.api, 1, Int::plus)
                    }
                }
            })
            if (hit != null) return hit
        }
        return null
    }

    private suspend fun fromInstance(inst: Instance, id: String, maxHeight: Int): Playable? = withContext(Dispatchers.IO) {
        when (inst.kind) {
            "invidious" -> {
                val o = get("${inst.api}/api/v1/videos/$id?local=true") ?: return@withContext null
                fun abs(u: String) = if (u.startsWith("http")) u else inst.api + u
                val formats = o.list("adaptiveFormats")
                val video = formats.filter { it.str("type").orEmpty().startsWith("video/mp4") && it.str("type").orEmpty().contains("avc") }
                    .filter { (it.str("resolution")?.removeSuffix("p")?.toIntOrNull() ?: 0) in 1..maxHeight }
                    .maxByOrNull { it.str("resolution")?.removeSuffix("p")?.toIntOrNull() ?: 0 }
                // the original voice: multi-language videos mark it isDefault, plain ones have no audioTrack
                val audios = formats.filter { it.str("type").orEmpty().startsWith("audio/") }
                    .let { a -> a.filter { f -> f.toString().let { "\"isDefault\":true" in it.replace(" ", "") || "audioTrack" !in it } }.ifEmpty { a } }
                val audio = audios.firstOrNull { it.str("itag")?.startsWith("140") == true } ?: audios.firstOrNull { it.str("type").orEmpty().startsWith("audio/mp4") } ?: audios.firstOrNull()
                val muxed = o.list("formatStreams").lastOrNull()
                val (v, a) = if (video != null && audio != null) abs(video.str("url")!!) to abs(audio.str("url")!!)
                else abs(muxed?.str("url") ?: return@withContext null) to null
                if (!plays(v) || (a != null && !plays(a))) return@withContext null
                Playable(v, a, YouTube.UA, o.num("lengthSeconds")?.toLong() ?: 0, o.str("title").orEmpty(), o.str("author").orEmpty())
            }
            "piped" -> {
                val o = get("${inst.api}/streams/$id") ?: return@withContext null
                val video = o.list("videoStreams").filter { it.str("videoOnly") == "true" && it.str("codec").orEmpty().startsWith("avc") }
                    .filter { (it.num("height")?.toInt() ?: 0) in 1..maxHeight }.maxByOrNull { it.num("height") ?: 0.0 }
                val audios = o.list("audioStreams").let { a -> a.filter { it.str("audioTrackType").let { t -> t == null || t == "ORIGINAL" } }.ifEmpty { a } }
                val audio = audios.filter { it.str("mimeType").orEmpty().contains("mp4") }.maxByOrNull { it.num("bitrate") ?: 0.0 }
                    ?: audios.maxByOrNull { it.num("bitrate") ?: 0.0 }
                val v = video?.str("url") ?: return@withContext null
                val a = audio?.str("url") ?: return@withContext null
                if (!plays(v) || !plays(a)) return@withContext null
                Playable(v, a, YouTube.UA, o.num("duration")?.toLong() ?: 0, o.str("title").orEmpty(), o.str("uploader").orEmpty())
            }
            else -> null
        }
    }

    private fun get(url: String): JsonObject? = http.newCall(Request.Builder().url(url).header("User-Agent", YouTube.UA).build()).execute().use { r ->
        if (!r.isSuccessful) null else runCatching { Lineup.json.parseToJsonElement(r.body!!.string()).jsonObject }.getOrNull()
    }

    /** asked the way a player asks: from the start and from further in, and real bytes come back */
    fun plays(url: String, ua: String = YouTube.UA): Boolean = streamPlays(http, url, ua)

    companion object {
        const val LIST_URL = "http://144.31.189.129/notPipe.json"

        fun parse(text: String): List<Instance> {
            val root = runCatching { Lineup.json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptyList()
            fun urls(key: String) = (root[key] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.orEmpty()
            return urls("invidious").map { Instance("invidious", it.trimEnd('/')) } +
                urls("piped").map { Instance("piped", it.substringBefore(',').trim().trimEnd('/')) }
        }

        private fun JsonObject.str(k: String) = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content
        private fun JsonObject.num(k: String) = str(k)?.toDoubleOrNull()
        private fun JsonObject.list(k: String) = (this[k] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

        /** the first non-null answer of several tries running at once, or null after [ms] */
        suspend fun <T : Any> firstOf(tries: List<suspend () -> T?>, ms: Long = 12_000): T? = coroutineScope {
            val done = CompletableDeferred<T?>()
            var left = tries.size
            val jobs = tries.map { t ->
                launch {
                    val r = runCatching { t() }.getOrNull()
                    synchronized(done) { left--; if (r != null) done.complete(r) else if (left == 0) done.complete(null) }
                }
            }
            val r = withTimeoutOrNull(ms) { done.await() }
            jobs.forEach { it.cancel() }
            r
        }
    }
}

/** does a stream link really play? some answer a tiny probe but refuse once playback starts */
fun streamPlays(http: OkHttpClient, url: String, ua: String): Boolean =
    listOf("bytes=0-", "bytes=1000000-").all { range ->
        runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", ua).header("Range", range).build()).execute().use { r ->
                when (r.code) {
                    206, 200 -> r.body?.byteStream()?.readNBytes(4096)?.isNotEmpty() == true
                    416 -> range != "bytes=0-"
                    else -> false
                }
            }
        }.getOrDefault(false)
    }
