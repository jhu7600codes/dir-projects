package com.pravdatv.core

import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.Instant

/**
 * ./gradlew :core:guide -- builds today's real plan from youtube, like the app does, prints it,
 * and resolves the stream of whatever's on правда тв right now.
 */
fun main(args: Array<String>) = runBlocking {
    val root = CoreTest.rootDir()
    val lineup = Lineup.parse(File(root, "app/src/main/assets/schedule.json").readText())
    val yt = YouTube()
    val dir = File(root, "build/guide-cache")
    val clock = TvClock(yt.http).also { it.sync() }
    println("clock offset: ${clock.offsetMs} ms")
    val today = { Slots.dayOf(clock.now(), lineup.zone).toString() }
    val catalog = NewPipeCatalog(yt, dir, today)
    val only = args.toSet()
    for ((id, src) in lineup.sources) {
        if (only.isNotEmpty() && id !in only) continue
        val v = runCatching { catalog.videos(id, src) }.onFailure { println("  !! $id: $it") }.getOrDefault(emptyList())
        val fit = v.count { it.durationSec in src.minSec..src.maxSec }
        println("%-18s %3d videos (%3d fit)  e.g. %s".format(id, v.size, fit, v.firstOrNull()?.let { "${it.title} [${it.uploader}]" } ?: "-"))
    }
    if (only.isNotEmpty()) return@runBlocking
    val store = System.getenv("PLANS_KEY")?.let { SupabasePlanStore(yt.http, "https://kicqdpzodcwiuzrdriie.supabase.co", it) }
    val key = SupabasePlanStore.lineupKey(File(root, "app/src/main/assets/schedule.json").readText())
    val b = Broadcast(lineup, catalog, dir, clock, yt, store, key)
    b.day(b.today()) { println("  planning: $it") }
    println("validate changed plan: ${b.validate(b.today())}")
    store?.let { println("shared plan in supabase: ${it.get(b.today(), key)?.size} channels") }
    val zone = lineup.zone
    fun t(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().toString().take(5)
    for (c in lineup.channels) {
        val on = b.onAir(c.id) ?: continue
        println("${c.number} ${c.name}: [${t(on.item.startMs)}-${t(on.item.endMs)}] ${on.item.type} ${on.item.label} (+${on.offsetMs / 1000}s) next ${t(on.next?.startMs ?: 0)} ${on.next?.label}")
    }
    val playing = lineup.channels.mapNotNull { b.onAir(it.id)?.item?.video }.firstOrNull()
    playing?.let { v ->
        val p = yt.resolve(v.id)
        println("stream for ${v.title}: video ${p.videoUrl.take(90)}... audio ${p.audioUrl?.take(60)}")
        val code = yt.http.newCall(okhttp3.Request.Builder().url(p.videoUrl).header("User-Agent", p.userAgent).header("Range", "bytes=0-1000").build()).execute().use { it.code }
        println("video range request: http $code")
    }
    val news = NewsFeed(yt.http, lineup.news).fetch()
    news.take(5).forEach { println("news: ${it.title} (${it.outlet})") }
}
