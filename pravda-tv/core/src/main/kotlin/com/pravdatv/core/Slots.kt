package com.pravdatv.core

import java.time.LocalDate
import java.time.ZoneId

/** one slot of one channel on one tv day, in real time (epoch millis) */
data class ResolvedSlot(
    val channelId: String,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val sourceIds: List<String>,
    val backup: String?,
) {
    val key get() = "$channelId@$startMs"
}

/**
 * turns a channel's "HH:mm" slots or its rotation into real slots for one tv day
 * (00:00 to 24:00 on the tv clock). a slot runs until the next one starts; the last one of the
 * day wraps into the start of the day, so "22:00 передачи окончены" also covers 00:00 to 10:00.
 */
object Slots {
    fun forDay(lineup: Lineup, channel: Channel, day: LocalDate): List<ResolvedSlot> {
        val zone = lineup.zone
        if (channel.kind == ChannelKind.NEWS) {
            return (0 until 24).map { h ->
                ResolvedSlot(channel.id, at(day, h * 60, zone), at(day, (h + 1) * 60, zone), "выпуск новостей ${"%02d".format(h)}:00", emptyList(), null)
            }
        }
        channel.rotate?.let { r ->
            require(r.everyHours in 1..24 && r.sources.isNotEmpty())
            val out = ArrayList<ResolvedSlot>()
            var i = 0
            var h = 0
            while (h < 24) {
                val src = r.sources[i % r.sources.size]
                val end = minOf(h + r.everyHours, 24)
                out += ResolvedSlot(channel.id, at(day, h * 60, zone), at(day, end * 60, zone), lineup.source(src).name, listOf(src), channel.backup)
                h = end
                i++
            }
            return out
        }
        val sorted = channel.slots.sortedBy { parseHm(it.at) }
        // the day starts with whatever was on at 23:59 the day before, unless a slot starts at 00:00
        val wrap = sorted.last()
        val bounds = ArrayList<Pair<Int, Slot>>()
        if (parseHm(sorted.first().at) != 0) bounds += 0 to wrap
        sorted.forEach { bounds += parseHm(it.at) to it }
        return bounds.mapIndexed { i, (min, slot) ->
            val endMin = if (i + 1 < bounds.size) bounds[i + 1].first else 24 * 60
            ResolvedSlot(
                channelId = channel.id,
                startMs = at(day, min, zone),
                endMs = at(day, endMin, zone),
                title = slot.title ?: slot.sourceIds().joinToString(" + ") { lineup.source(it).name },
                sourceIds = slot.sourceIds(),
                backup = slot.backup ?: channel.backup,
            )
        }
    }

    /** the tv day a moment belongs to */
    fun dayOf(ms: Long, zone: ZoneId): LocalDate = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun at(day: LocalDate, minutes: Int, zone: ZoneId): Long =
        if (minutes >= 24 * 60) day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        else day.atStartOfDay(zone).plusMinutes(minutes.toLong()).toInstant().toEpochMilli()
}
