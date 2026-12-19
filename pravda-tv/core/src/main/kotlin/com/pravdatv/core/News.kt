package com.pravdatv.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import java.io.InputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory

data class Headline(
    val title: String,
    val outlet: String,
    val publishedMs: Long,
    val link: String,
) {
    /** google news titles end in " - outlet"; the synth voice reads it without that */
    val spoken get() = title
}

/** google news rss (russian edition) for the правда тв: новости bulletins */
class NewsFeed(private val http: OkHttpClient, private val config: NewsConfig) {

    suspend fun fetch(): List<Headline> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(config.feed).header("User-Agent", YouTube.UA).build()
        http.newCall(req).execute().use { r ->
            check(r.isSuccessful) { "news feed: http ${r.code}" }
            parse(r.body!!.byteStream()).take(config.maxHeadlines)
        }
    }

    companion object {
        fun parse(input: InputStream): List<Headline> {
            val f = DocumentBuilderFactory.newInstance()
            runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            val doc = f.newDocumentBuilder().parse(input)
            val items = doc.getElementsByTagName("item")
            return (0 until items.length).mapNotNull { i ->
                val e = items.item(i) as Element
                fun tag(n: String) = e.getElementsByTagName(n).item(0)?.textContent?.trim()
                val raw = tag("title") ?: return@mapNotNull null
                val outlet = tag("source") ?: raw.substringAfterLast(" - ", "")
                val title = if (outlet.isNotEmpty() && raw.endsWith(" - $outlet")) raw.removeSuffix(" - $outlet") else raw
                val ms = tag("pubDate")?.let { runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull() } ?: 0L
                Headline(title, outlet, ms, tag("link") ?: "")
            }.sortedByDescending { it.publishedMs }
        }
    }
}

/**
 * decides when something big enough happened to cut into every channel (drone strikes, a new
 * block): a fresh headline with one of the breaking words that we haven't cut in for yet,
 * and not more often than the cooldown.
 */
class BreakingDetector(private val config: NewsConfig) {
    private val shown = LinkedHashSet<String>()
    private var lastCutInMs = 0L

    fun check(headlines: List<Headline>, nowMs: Long): Headline? {
        if (nowMs - lastCutInMs < config.breakingCooldownMinutes * 60_000L) return null
        val words = config.breakingWords.map { it.lowercase() }
        val hit = headlines.firstOrNull { h ->
            h.link !in shown &&
                nowMs - h.publishedMs in 0..config.breakingMaxAgeMinutes * 60_000L &&
                isBreaking(h.title, words)
        } ?: return null
        shown += hit.link
        if (shown.size > 500) shown.remove(shown.first())
        lastCutInMs = nowMs
        return hit
    }

    /** marks everything already in the feed as seen, so starting the app doesn't cut in with old news */
    fun prime(headlines: List<Headline>) { headlines.forEach { shown += it.link } }

    companion object {
        /** word-start match, so "дрон" hits "дроны" and "дронов" but not "андрона" */
        fun isBreaking(title: String, words: List<String>): Boolean {
            val tokens = title.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
            return words.any { w -> if (' ' in w) w in title.lowercase() else tokens.any { it.startsWith(w) } }
        }
    }
}
