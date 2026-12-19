package com.pravdatv.core

import kotlinx.coroutines.runBlocking
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo

/** prints every stream newpipe offers for a video and whether a range request on it works */
fun main(args: Array<String>) = runBlocking<Unit> {
    val yt = YouTube()
    val streams = Streams(yt, Frontends(yt.http))
    for (id in args.toList().ifEmpty { listOf("dQw4w9WgXcQ") }) {
        val t = System.currentTimeMillis()
        val p = streams.get(id, 720)
        println("$id -> ${p?.via} ${p?.videoUrl?.take(60)} (${System.currentTimeMillis() - t} ms)")
    }
}

private fun probeOne(yt: YouTube, id: String) {
    val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
    fun probe(url: String, ua: String): Int = yt.http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", ua).header("Range", "bytes=0-1000").build()).execute().use { it.code }
    val all = info.videoStreams.map { "muxed ${it.height}p ${it.format}" to it.content } +
        info.videoOnlyStreams.take(4).map { "vonly ${it.height}p ${it.format} ${it.codec} ${it.deliveryMethod}" to it.content } +
        info.audioStreams.take(3).map { "audio ${it.format} ${it.averageBitrate} ${it.deliveryMethod}" to it.content }
    for ((label, url) in all) {
        val c = Regex("[?&]c=([^&]+)").find(url)?.groupValues?.get(1)
        println("$id ${info.uploaderName.take(15)} $label c=$c -> ${probe(url, YouTube.UA)}")
        break
    }
}
