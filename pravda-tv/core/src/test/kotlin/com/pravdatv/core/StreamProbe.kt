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
        if (p != null) for ((name, url) in listOf("video" to p.videoUrl, "audio" to p.audioUrl)) {
            if (url == null) continue
            // one open-ended request, like the player makes, then the same in 1 MB ranges
            fun speed(range: String): String {
                val t0 = System.currentTimeMillis()
                var got = 0L
                yt.http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", p.userAgent).header("Range", range).build()).execute().use { r ->
                    val src = r.body!!.byteStream()
                    val buf = ByteArray(65536)
                    while (got < 4_000_000 && System.currentTimeMillis() - t0 < 15_000) { val n = src.read(buf); if (n < 0) break; got += n }
                    return "${r.code} ${got / 1024} KB in ${System.currentTimeMillis() - t0} ms = ${got / 1024 * 1000 / maxOf(1, System.currentTimeMillis() - t0)} KB/s"
                }
            }
            println("  $name open-ended: ${speed("bytes=0-")}")
            println("  $name 1MB range:  ${speed("bytes=0-1048575")}")
        }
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
