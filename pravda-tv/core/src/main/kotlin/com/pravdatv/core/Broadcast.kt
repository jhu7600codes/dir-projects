package com.pravdatv.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    /** the shared plans (supabase); null = every tv plans on its own */
    private val store: PlanStore? = null,
    /** which schedule.json the plans are made from, see [SupabasePlanStore.lineupKey] */
    private val lineupKey: String = "",
) {
    /** days whose plan came from the store (already checked by whoever made it) */
    private val shared = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** one lock per day: building tomorrow at 23:00 must not hold up what's on today */
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private val days = java.util.concurrent.ConcurrentHashMap<String, Map<String, ChannelDay>>()
    private fun lockFor(day: LocalDate) = locks.getOrPut(day.toString()) { Mutex() }

    fun today(): LocalDate = Slots.dayOf(clock.now(), lineup.zone)

    /**
     * the plan for [day]: from memory, else from disk, else built (all sources fetched a few at a
     * time, then planned). videos found gone by [validate] stay out of it.
     */
    suspend fun day(day: LocalDate, onProgress: (String) -> Unit = {}): Map<String, ChannelDay> {
        days[day.toString()]?.let { return it }
        return lockFor(day).withLock { dayLocked(day, onProgress) }
    }

    private suspend fun dayLocked(day: LocalDate, onProgress: (String) -> Unit): Map<String, ChannelDay> {
        days[day.toString()]?.let { return it }
        val file = planFile(day)
        if (File(dir, "plan/$day.shared").exists()) shared += day.toString()
        val cached = if (file.exists()) runCatching {
            Lineup.json.decodeFromString<List<ChannelDay>>(file.readText()).associateBy { it.channelId }
        }.getOrNull() else null
        val fromStore = if (cached == null) fetchShared(day) else null
        val built = if (cached != null && cached.keys == lineup.channels.map { it.id }.toSet()) cached else fromStore ?: run {
            onProgress("загрузка каналов")
            val sources = lineup.sources.values.count { it.kind != SourceKind.OFFAIR }
            val failed = prefetch(onProgress)
            if (failed * 3 > sources) throw java.io.IOException("нет связи с youtube ($failed из $sources источников)")
            // with a few sources failing, the day is planned but not saved: the next start tries again
            build(day, goneFor(day), onProgress, save = failed == 0)
        }
        remember(day, built)
        return built
    }

    /**
     * checks every video picked for [day] still exists (the plan's "before the day starts"
     * check) and re-plans around the ones that are gone. true when the plan changed.
     */
    suspend fun validate(day: LocalDate): Boolean {
        val plans = day(day)
        if (day.toString() in shared) return false
        val yt = yt
        val missing = if (yt == null) emptySet() else missingVideos(yt, plans.values.toList())
        val changed = missing.isNotEmpty() && lockFor(day).withLock {
            val gone = goneFor(day) + missing
            File(dir, "plan/$day.gone").writeText(gone.joinToString("\n"))
            remember(day, build(day, gone, {}))
            true
        }
        share(day)
        return changed
    }

    /** puts this tv's checked plan in the store, unless another tv was faster (then takes theirs) */
    suspend fun share(day: LocalDate) {
        val store = store ?: return
        if (adoptShared(day)) return
        val mine = days[day.toString()] ?: return
        runCatching { store.put(day, lineupKey, mine.values.toList()) }
        adoptShared(day)
    }

    /**
     * switches to the shared plan for [day] if there is one and this tv isn't on it yet.
     * true when this tv now plays the shared plan.
     */
    suspend fun adoptShared(day: LocalDate): Boolean {
        if (day.toString() in shared) return true
        val plans = fetchShared(day) ?: return false
        lockFor(day).withLock {
            savePlan(day, plans)
            remember(day, plans)
        }
        return true
    }

    private suspend fun fetchShared(day: LocalDate): Map<String, ChannelDay>? {
        val s = store ?: return null
        val list = runCatching { s.get(day, lineupKey) }.getOrNull() ?: return null
        val plans = list.associateBy { it.channelId }
        if (plans.keys != lineup.channels.map { it.id }.toSet()) return null
        shared += day.toString()
        if (days[day.toString()] == null) savePlan(day, plans)
        return plans
    }

    private fun savePlan(day: LocalDate, plans: Map<String, ChannelDay>) {
        val file = planFile(day)
        file.parentFile.mkdirs()
        file.writeText(Lineup.json.encodeToString(plans.values.toList()))
        File(dir, "plan/$day.shared").writeText("1")
    }

    /**
     * fetches every source's video list, a few at a time. returns how many failed (network,
     * youtube errors); too many and there's no point planning a day of "технический перерыв".
     */
    private suspend fun prefetch(onProgress: (String) -> Unit): Int = coroutineScope {
        val gate = Semaphore(4)
        var done = 0
        var failed = 0
        lineup.sources.filter { it.value.kind != SourceKind.OFFAIR }.map { (id, src) ->
            async {
                val ok = gate.withPermit { runCatching { catalog.videos(id, src) }.isSuccess }
                synchronized(this@Broadcast) { done++; if (!ok) failed++ }
                onProgress("каналы: $done из ${lineup.sources.size}")
            }
        }.awaitAll()
        failed
    }

    private suspend fun build(day: LocalDate, gone: Set<String>, onProgress: (String) -> Unit, save: Boolean = true): Map<String, ChannelDay> {
        val filtered = Catalog { id, src -> catalog.videos(id, src).filter { it.id !in gone } }
        val planner = Planner(lineup, filtered)
        val plans = lineup.channels.associate { c ->
            onProgress(c.name)
            c.id to planner.plan(c, day)
        }
        if (save) {
            val file = planFile(day)
            file.parentFile.mkdirs()
            file.writeText(Lineup.json.encodeToString(plans.values.toList()))
            File(dir, "plan/$day.shared").delete()
        }
        return plans
    }

    private fun planFile(day: LocalDate) = File(dir, "plan/$day.json")

    private fun goneFor(day: LocalDate): Set<String> =
        File(dir, "plan/$day.gone").takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    private fun remember(day: LocalDate, plans: Map<String, ChannelDay>) {
        days[day.toString()] = plans
        // drop old days from memory and disk
        val keep = setOf(day.toString(), day.plusDays(1).toString(), day.minusDays(1).toString())
        days.keys.retainAll(keep)
        locks.keys.retainAll(keep)
        shared.retainAll(keep)
        File(dir, "plan").listFiles()?.filter { it.name.substringBefore('.') !in keep }?.forEach { it.delete() }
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
