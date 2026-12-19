package com.pravdatv.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.ZoneId

/**
 * the whole lineup, read from schedule.json (app assets). everything about what plays when lives
 * in that file, so changing a channel or a time is an edit there, not in code.
 */
@Serializable
data class Lineup(
    /** the tv clock. every device plays in this zone, so everyone sees the same moment. */
    val timezone: String = "Europe/Moscow",
    val sources: Map<String, Source>,
    val channels: List<Channel>,
    val news: NewsConfig = NewsConfig(),
    val ads: AdConfig = AdConfig(),
    /** words that throw a video out of any search, on every channel (title or uploader) */
    val blockWords: List<String> = emptyList(),
    /** extra words thrown out on kids channels (дети), on top of [blockWords] */
    val kidsBlockWords: List<String> = emptyList(),
) {
    val zone: ZoneId get() = ZoneId.of(timezone)

    fun channel(id: String) = channels.first { it.id == id }
    fun source(id: String) = sources[id] ?: error("schedule.json: no source '$id'")

    /** throws on anything that points nowhere, so a typo fails at startup and in the tests */
    fun validate() {
        require(channels.map { it.id }.toSet().size == channels.size) { "duplicate channel id" }
        for (c in channels) {
            c.slots.forEach { s -> s.sourceIds().forEach { source(it) }; s.backup?.let { source(it) } }
            c.rotate?.sources?.forEach { source(it) }
            c.backup?.let { source(it) }
            c.intro?.let { source(it) }
            require(c.slots.isNotEmpty() || c.rotate != null || c.kind != ChannelKind.VIDEO) { "${c.id}: no slots" }
            c.slots.forEach { parseHm(it.at) }
        }
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        fun parse(text: String): Lineup = json.decodeFromString(serializer(), text).also { it.validate() }
    }
}

@Serializable
enum class ChannelKind {
    /** normal channel: youtube videos in slots */
    @SerialName("video") VIDEO,
    /** правда тв: новости, an hourly bulletin read by the synth voice */
    @SerialName("news") NEWS,
}

@Serializable
data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    /** which logo bug sits in the corner: "main" or "deti" */
    val logo: String = "main",
    /** channels in the same group show under it in the guide (плед, ритм, ад live in правда тв) */
    val group: String? = null,
    val kind: ChannelKind = ChannelKind.VIDEO,
    /** a kids channel: what the parental lock keeps the kid on */
    val kids: Boolean = false,
    /** fixed times, "HH:mm" on the tv clock. a slot runs until the next one starts (wrapping at midnight). */
    val slots: List<Slot> = emptyList(),
    /** instead of fixed slots: every [Rotate.everyHours] hours the next source in the list, from 00:00 */
    val rotate: Rotate? = null,
    /** plays when a slot's own source and its backup both come up empty */
    val backup: String? = null,
    /** one video from this source opens every slot (ад's music), shown as audio over the channel card */
    val intro: String? = null,
    /** ad break after this many minutes of programme. 0 = never. */
    val adEveryMinutes: Int = 15,
    val description: String = "",
)

@Serializable
data class Slot(
    val at: String,
    val source: String? = null,
    /** several sources mixed together in one slot (ад's level lists) */
    val mix: List<String> = emptyList(),
    val backup: String? = null,
    /** what the guide calls this slot; defaults to the source's name */
    val title: String? = null,
) {
    fun sourceIds(): List<String> = listOfNotNull(source) + mix
}

@Serializable
data class Rotate(val everyHours: Int, val sources: List<String>)

@Serializable
enum class SourceKind {
    /** one youtube channel's uploads. [Source.url] if known, else the first channel search hit for [Source.query] */
    @SerialName("channel") CHANNEL,
    /** youtube search results for [Source.query] (and any [Source.queries]) */
    @SerialName("search") SEARCH,
    /** nothing plays, a still card with [Source.text] ("передачи окончены") */
    @SerialName("offair") OFFAIR,
}

@Serializable
data class Source(
    val kind: SourceKind,
    val name: String,
    val url: String? = null,
    val query: String? = null,
    val queries: List<String> = emptyList(),
    /** length filter in seconds, for the gd showcase channels (levels are 1 to 3 minutes) */
    val minSec: Int = 0,
    val maxSec: Int = 4 * 3600,
    /** extra words that throw a video out, on top of the lineup's [Lineup.blockWords] */
    val blockWords: List<String> = emptyList(),
    val text: String? = null,
    /** how many videos to pull from a channel (its newest uploads) */
    val take: Int = 60,
)

@Serializable
data class NewsConfig(
    /** google news rss, russian edition */
    val feed: String = "https://news.google.com/rss?hl=ru&gl=RU&ceid=RU:ru",
    val maxHeadlines: Int = 12,
    /** a new headline with any of these (lowercase, prefix match) cuts into every channel */
    val breakingWords: List<String> = listOf("беспилотник", "бпла", "дрон", "атак", "ракетн", "воздушная тревога", "блокир", "заблокир", "замедлен"),
    /** a breaking cut-in only for headlines newer than this */
    val breakingMaxAgeMinutes: Int = 45,
    /** at most one cut-in per this many minutes */
    val breakingCooldownMinutes: Int = 20,
)

@Serializable
data class AdConfig(
    val secondsEach: Int = 15,
    val perBreak: Int = 2,
    val products: List<Product> = emptyList(),
)

@Serializable
data class Product(
    val name: String,
    val tagline: String,
    val color: String = "#0066FF",
    /** what the narrator says (default: name and tagline) */
    val voice: String? = null,
    /** said right after, very fast, and shown as small print */
    val fine: String? = null,
)

/** "07:30" -> minutes after midnight */
fun parseHm(hm: String): Int {
    val (h, m) = hm.trim().split(":").map { it.toInt() }
    require(h in 0..23 && m in 0..59) { "bad time '$hm'" }
    return h * 60 + m
}
