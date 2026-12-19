package com.pravdatv.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * the tv clock. a phone's clock can be a few seconds off, which would put two tvs on different
 * frames, so the offset to a real server clock (google's Date header, halfway through the
 * round trip) is measured once and added to every reading.
 */
class TvClock(private val http: OkHttpClient? = null) {
    @Volatile var offsetMs = 0L
        private set

    fun now(): Long = System.currentTimeMillis() + offsetMs

    suspend fun sync() = withContext(Dispatchers.IO) {
        val client = http ?: return@withContext
        runCatching {
            // two tries, keep the one with the shorter round trip
            val samples = (0 until 2).mapNotNull {
                val t0 = System.currentTimeMillis()
                client.newCall(Request.Builder().url("https://www.google.com/generate_204").head().build()).execute().use { r ->
                    val t1 = System.currentTimeMillis()
                    val date = r.header("Date") ?: return@mapNotNull null
                    val server = ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                    // the Date header is whole seconds: on average 500 ms behind the real moment
                    (t1 - t0) to (server + 500 - (t0 + t1) / 2)
                }
            }
            samples.minByOrNull { it.first }?.let { offsetMs = it.second }
        }
    }
}

/** where a channel is right now: the item on air and how far into it */
data class OnAir(val channel: Channel, val item: PlanItem, val offsetMs: Long, val next: PlanItem?)

/**
 * the day's plan for every channel, built once per tv day and kept on disk. building checks the
 * picked videos still exist and re-plans around the ones that are gone.
 */
class Broadcast(
    val lineup: Lineup,
    private val catalog: Catalog,
    private val dir: File,
    val clock: TvClock,
    private val yt: YouTube? = null,
) {
    private val mutex = Mutex()
    private val days = HashMap<String, Map<String, ChannelDay>>()

    fun today(): LocalDate = Slots.dayOf(clock.now(), lineup.zone)

    suspend fun day(day: LocalDate, onProgress: (String) -> Unit = {}): Map<String, ChannelDay> = mutex.withLock {
        days[day.toString()]?.let { return it }
        val file = File(dir, "plan/$day.json")
        val cached = if (file.exists()) runCatching {
            Lineup.json.decodeFromString<List<ChannelDay>>(file.readText()).associateBy { it.channelId }
        }.getOrNull() else null
        val built = if (cached != null && cached.keys == lineup.channels.map { it.id }.toSet()) cached else {
            var gone = emptySet<String>()
            var plans: Map<String, ChannelDay>
            var round = 0
            while (true) {
                val filtered = Catalog { id, src -> catalog.videos(id, src).filter { it.id !in gone } }
                val planner = Planner(lineup, filtered)
                plans = lineup.channels.associate { c ->
                    onProgress(c.name)
                    c.id to planner.plan(c, day)
                }
                if (yt == null || round >= 2) break
                onProgress("проверка видео")
                val missing = missingVideos(yt, plans.values.toList())
                if (missing.isEmpty()) break
                gone = gone + missing
                round++
            }
            file.parentFile.mkdirs()
            file.writeText(Lineup.json.encodeToString(plans.values.toList()))
            plans
        }
        days[day.toString()] = built
        // drop old days from memory and disk
        val keep = setOf(day.toString(), day.plusDays(1).toString(), day.minusDays(1).toString())
        days.keys.retainAll(keep)
        File(dir, "plan").listFiles()?.filter { it.nameWithoutExtension !in keep }?.forEach { it.delete() }
        built
    }

    /** what [channelId] is showing at [ms] (default: now) */
    suspend fun onAir(channelId: String, ms: Long = clock.now()): OnAir? {
        val channel = lineup.channel(channelId)
        val d = Slots.dayOf(ms, lineup.zone)
        val plan = day(d)[channelId] ?: return null
        val item = plan.at(ms) ?: return null
        val next = plan.after(item) ?: runCatching { day(d.plusDays(1))[channelId]?.items?.firstOrNull() }.getOrNull()
        return OnAir(channel, item, ms - item.startMs, next)
    }

    /** the guide: every channel's items overlapping [fromMs, toMs) */
    suspend fun window(fromMs: Long, toMs: Long): Map<String, List<PlanItem>> {
        val zone = lineup.zone
        val days = generateSequence(Slots.dayOf(fromMs, zone)) { it.plusDays(1) }
            .takeWhile { !it.isAfter(Slots.dayOf(toMs - 1, zone)) }.toList()
        val plans = days.map { day(it) }
        return lineup.channels.associate { c ->
            c.id to plans.flatMap { it[c.id]?.items.orEmpty() }.filter { it.endMs > fromMs && it.startMs < toMs }
        }
    }
}
