package com.pravdatv.app

import android.app.Application
import android.content.Context
import com.pravdatv.core.Broadcast
import com.pravdatv.core.Frontends
import com.pravdatv.core.Lineup
import com.pravdatv.core.NewPipeCatalog
import com.pravdatv.core.NewsFeed
import com.pravdatv.core.Slots
import com.pravdatv.core.Streams
import com.pravdatv.core.SupabasePlanStore
import com.pravdatv.core.TvClock
import com.pravdatv.core.YouTube
import java.io.File
import java.time.LocalDate

/** the app's single set of everything: the lineup, youtube, the clock and the broadcast */
class PravdaApp : Application() {
    lateinit var lineup: Lineup
        private set
    lateinit var yt: YouTube
        private set
    lateinit var clock: TvClock
        private set
    lateinit var broadcast: Broadcast
        private set
    lateinit var streams: Streams
        private set
    lateinit var frontends: Frontends
        private set
    lateinit var news: NewsFeed
        private set
    lateinit var settings: Settings
        private set

    override fun onCreate() {
        super.onCreate()
        VoiceLog.init(this)
        // a crash leaves its reason behind, shown on the next start so it can be screenshotted
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { VoiceLog.add("краш в ${t.name}: ${e.stackTraceToString().lines().take(6).joinToString(" | ")}") }
            runCatching { File(filesDir, "last-crash.txt").writeText("${t.name}: ${e.stackTraceToString().take(1500)}") }
            before?.uncaughtException(t, e)
        }
        val scheduleText = assets.open("schedule.json").bufferedReader().use { it.readText() }
        lineup = Lineup.parse(scheduleText)
        yt = YouTube()
        clock = TvClock(yt.http)
        val dir = File(filesDir, "tv")
        val catalog = NewPipeCatalog(yt, dir) { Slots.dayOf(clock.now(), lineup.zone).toString() }
        val store = SupabasePlanStore(yt.http, BuildConfig.PLANS_URL, BuildConfig.PLANS_KEY).takeIf { BuildConfig.PLANS_URL.isNotEmpty() }
        broadcast = Broadcast(lineup, catalog, dir, clock, yt, store, SupabasePlanStore.lineupKey(scheduleText))
        frontends = Frontends(yt.http, File(dir, "frontends.json"))
        streams = Streams(yt, frontends)
        news = NewsFeed(yt.http, lineup.news)
        settings = Settings(getSharedPreferences("pravda", MODE_PRIVATE))
        // past days' catalogs
        val today = LocalDate.now(lineup.zone)
        catalog.prune(setOf(today.toString(), today.minusDays(1).toString(), today.plusDays(1).toString()))
    }

    /** what killed the last run, once, or null */
    fun lastCrash(): String? {
        val f = File(filesDir, "last-crash.txt")
        if (!f.exists()) return null
        return runCatching { f.readText() }.getOrNull().also { f.delete() }
    }

    companion object {
        fun of(c: Context) = c.applicationContext as PravdaApp
    }
}
