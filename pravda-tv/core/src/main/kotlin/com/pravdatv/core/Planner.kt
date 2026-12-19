package com.pravdatv.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.random.Random

@Serializable
data class VideoRef(
    val id: String,
    val title: String,
    val uploader: String = "",
    val durationSec: Long,
    val thumb: String? = null,
) {
    val url get() = "https://www.youtube.com/watch?v=$id"
}

@Serializable
enum class ItemType { VIDEO, INTRO, AD, OFFAIR, NEWS }

/** one thing on air, from [startMs] to [endMs] on the real clock */
@Serializable
data class PlanItem(
    val type: ItemType,
    val startMs: Long,
    val endMs: Long,
    val slotTitle: String,
    val video: VideoRef? = null,
    /** video number inside its slot, 1-based, and how many the slot has */
    val index: Int = 0,
    val total: Int = 0,
    /** which product an ad shows */
    val adIndex: Int = 0,
    val text: String? = null,
) {
    val durationMs get() = endMs - startMs
    operator fun contains(ms: Long) = ms in startMs until endMs
    val label: String
        get() = when (type) {
            ItemType.VIDEO, ItemType.INTRO -> video?.title ?: slotTitle
            ItemType.AD -> "реклама"
            ItemType.OFFAIR -> text ?: "передачи окончены"
            ItemType.NEWS -> slotTitle
        }
}

/** a channel's whole tv day, back to back with no gaps */
@Serializable
data class ChannelDay(val channelId: String, val day: String, val items: List<PlanItem>) {
    fun at(ms: Long): PlanItem? = items.firstOrNull { ms in it }
    fun after(item: PlanItem): PlanItem? = items.getOrNull(items.indexOf(item) + 1)
}

/** where youtube videos come from. the app uses [NewPipeCatalog] behind a day cache. */
fun interface Catalog {
    suspend fun videos(sourceId: String, source: Source): List<VideoRef>
}

/**
 * picks a channel's videos for a day. the picks are seeded by the date, channel and slot, so the
 * same catalog gives every device the same day, to the second: that's what makes it tv.
 *
 * each slot plays its source's videos back to back until the slot ends (the last one is cut, like
 * real tv); an ad break comes after every [Channel.adEveryMinutes] of programme.
 */
class Planner(private val lineup: Lineup, private val catalog: Catalog) {

    suspend fun plan(channel: Channel, day: LocalDate): ChannelDay {
        val items = ArrayList<PlanItem>()
        for (slot in Slots.forDay(lineup, channel, day)) items += planSlot(channel, slot)
        return ChannelDay(channel.id, day.toString(), items)
    }

    suspend fun planSlot(channel: Channel, slot: ResolvedSlot): List<PlanItem> {
        if (channel.kind == ChannelKind.NEWS) return listOf(PlanItem(ItemType.NEWS, slot.startMs, slot.endMs, slot.title))

        val offair = slot.sourceIds.map { lineup.source(it) }.firstOrNull { it.kind == SourceKind.OFFAIR }
        if (offair != null) return listOf(PlanItem(ItemType.OFFAIR, slot.startMs, slot.endMs, slot.title, text = offair.text ?: offair.name))

        val rnd = Random(seed(channel.id, slot.startMs))
        val extra = if (channel.kids) lineup.kidsBlockWords else emptyList()
        var pool = pool(slot.sourceIds, extra)
        var title = slot.title
        if (pool.isEmpty() && slot.backup != null) {
            pool = pool(listOf(slot.backup), extra)
            title = "${slot.title} (замена: ${lineup.source(slot.backup).name})"
        }
        if (pool.isEmpty()) {
            return listOf(PlanItem(ItemType.OFFAIR, slot.startMs, slot.endMs, slot.title, text = "технический перерыв"))
        }

        val out = ArrayList<PlanItem>()
        var t = slot.startMs
        channel.intro?.let { introId ->
            val intros = pool(listOf(introId), extra)
            if (intros.isNotEmpty()) {
                val v = intros[rnd.nextInt(intros.size)]
                val end = minOf(t + v.durationSec * 1000, slot.endMs)
                out += PlanItem(ItemType.INTRO, t, end, title, video = v)
                t = end
            }
        }

        val adEvery = channel.adEveryMinutes * 60_000L
        val ads = lineup.ads
        var order = pool.shuffled(rnd)
        var i = 0
        var sinceAd = 0L
        var lastId: String? = null
        while (t < slot.endMs) {
            if (i > 0 && i % order.size == 0) {
                order = pool.shuffled(rnd)
                // no same video twice in a row across a reshuffle
                if (order.size > 1 && order[0].id == lastId) order = order.drop(1) + order[0]
            }
            val v = order[i % order.size]
            val end = minOf(t + v.durationSec * 1000, slot.endMs)
            out += PlanItem(ItemType.VIDEO, t, end, title, video = v)
            lastId = v.id
            sinceAd += end - t
            t = end
            i++
            val breakMs = ads.secondsEach * 1000L * ads.perBreak
            if (adEvery > 0 && ads.products.isNotEmpty() && sinceAd >= adEvery && slot.endMs - t > breakMs + 60_000) {
                repeat(ads.perBreak) {
                    val e = t + ads.secondsEach * 1000L
                    out += PlanItem(ItemType.AD, t, e, title, adIndex = rnd.nextInt(ads.products.size))
                    t = e
                }
                sinceAd = 0
            }
        }
        val total = out.count { it.type == ItemType.VIDEO }
        var n = 0
        return out.map { if (it.type == ItemType.VIDEO) it.copy(index = ++n, total = total) else it }
    }

    private suspend fun pool(ids: List<String>, extraWords: List<String>): List<VideoRef> {
        val seen = HashSet<String>()
        val out = ArrayList<VideoRef>()
        for (id in ids) {
            val src = lineup.source(id)
            if (src.kind == SourceKind.OFFAIR) continue
            val words = (lineup.blockWords + src.blockWords + extraWords).map { it.lowercase() }
            val vids = runCatching { catalog.videos(id, src) }.getOrDefault(emptyList())
            for (v in vids) {
                if (v.durationSec < src.minSec || v.durationSec > src.maxSec || v.durationSec <= 0) continue
                val hay = (v.title + " " + v.uploader).lowercase()
                if (words.any { it in hay }) continue
                if (seen.add(v.id)) out += v
            }
        }
        // sorted first so the seeded shuffle doesn't depend on the order youtube returned them in
        return out.sortedBy { it.id }
    }

    companion object {
        /** stable across devices and jvm versions (fnv-1a), unlike hashCode() on a data class */
        fun seed(channelId: String, slotStart: Long): Long {
            var h = -0x340d631b7bdddcdbL
            for (b in "$channelId|$slotStart".toByteArray()) {
                h = h xor (b.toLong() and 0xff)
                h *= 0x100000001b3L
            }
            return h
        }
    }
}
