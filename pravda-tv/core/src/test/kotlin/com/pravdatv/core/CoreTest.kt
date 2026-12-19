package com.pravdatv.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class CoreTest {
    private val lineup = Lineup.parse(File(rootDir(), "app/src/main/assets/schedule.json").readText())
    private val day = LocalDate.of(2026, 12, 20)

    /** a fake youtube: every source has 25 videos of 1.5 to 12 minutes */
    private val fake = Catalog { id, _ ->
        (1..25).map { n -> VideoRef("$id-$n", "$id видео $n", id, 90L + (n * 37L) % 630) }
    }

    @Test fun lineupParses() {
        assertEquals(7, lineup.channels.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), lineup.channels.map { it.number })
    }

    @Test fun slotsCoverTheWholeDay() {
        for (c in lineup.channels) {
            val slots = Slots.forDay(lineup, c, day)
            assertEquals(c.id, Slots.at(day, 0, lineup.zone), slots.first().startMs)
            assertEquals(c.id, Slots.at(day, 24 * 60, lineup.zone), slots.last().endMs)
            slots.zipWithNext().forEach { (a, b) -> assertEquals(c.id, a.endMs, b.startMs) }
        }
    }

    @Test fun detiOffAirWrapsPastMidnight() {
        val slots = Slots.forDay(lineup, lineup.channel("deti"), day)
        // 00:00-10:00 is the 22:00 "передачи окончены" slot carried over
        assertEquals(listOf("kids_offair"), slots.first().sourceIds)
        assertEquals(Slots.at(day, 10 * 60, lineup.zone), slots.first().endMs)
        assertEquals(listOf("kids_offair"), slots.last().sourceIds)
    }

    @Test fun horrorAlternatesEvenOdd() {
        val slots = Slots.forDay(lineup, lineup.channel("horror"), day)
        assertEquals(24, slots.size)
        slots.forEachIndexed { h, s -> assertEquals(if (h % 2 == 0) "errordan" else "frish", s.sourceIds.single()) }
    }

    @Test fun adRotatesEveryThreeHours() {
        val slots = Slots.forDay(lineup, lineup.channel("ad"), day)
        assertEquals(8, slots.size)
        assertEquals("ad_impossible", slots[0].sourceIds.single())
        assertEquals("ad_top", slots[7].sourceIds.single())
    }

    @Test fun planIsGaplessAndDeterministic() = runBlocking<Unit> {
        for (c in lineup.channels) {
            val a = Planner(lineup, fake).plan(c, day)
            val b = Planner(lineup, fake).plan(c, day)
            assertEquals(a, b)
            assertEquals(Slots.at(day, 0, lineup.zone), a.items.first().startMs)
            assertEquals(Slots.at(day, 24 * 60, lineup.zone), a.items.last().endMs)
            a.items.zipWithNext().forEach { (x, y) -> assertEquals(x.endMs, y.startMs) }
            assertTrue(a.items.all { it.durationMs > 0 })
        }
    }

    @Test fun differentDaysDifferentPicks() = runBlocking<Unit> {
        val c = lineup.channel("main")
        val a = Planner(lineup, fake).plan(c, day).items.mapNotNull { it.video?.id }
        val b = Planner(lineup, fake).plan(c, day.plusDays(1)).items.mapNotNull { it.video?.id }
        assertTrue(a != b)
    }

    @Test fun gdLevelsRespectLength() = runBlocking<Unit> {
        val p = Planner(lineup, fake).plan(lineup.channel("pled"), day)
        // last item of a slot can be cut short, the rest are full 90..180 s levels
        val vids = p.items.filter { it.type == ItemType.VIDEO }.map { it.video!!.durationSec }
        assertTrue(vids.all { it in 90..180 })
    }

    @Test fun adIntroOpensEachBlock() = runBlocking<Unit> {
        val p = Planner(lineup, fake).plan(lineup.channel("ad"), day)
        val intros = p.items.filter { it.type == ItemType.INTRO }
        assertEquals(8, intros.size)
        assertTrue(intros.all { it.video!!.id.startsWith("ad_music") })
    }

    @Test fun adBreaksComeBetweenVideos() = runBlocking<Unit> {
        val p = Planner(lineup, fake).plan(lineup.channel("main"), day)
        val ads = p.items.filter { it.type == ItemType.AD }
        assertTrue(ads.isNotEmpty())
        assertTrue(ads.all { it.durationMs == 15_000L })
    }

    @Test fun kidsBlockWordsApply() = runBlocking<Unit> {
        val scary = Catalog { id, _ -> listOf(VideoRef("$id-1", "страшная история", "x", 300), VideoRef("$id-2", "котики", "x", 300)) }
        val p = Planner(lineup, scary).plan(lineup.channel("deti"), day)
        assertTrue(p.items.none { it.video?.title?.contains("страшн") == true })
        val main = Planner(lineup, scary).plan(lineup.channel("main"), day)
        assertTrue(main.items.any { it.video?.title?.contains("страшн") == true })
    }

    @Test fun emptySourceFallsBackToBackup() = runBlocking<Unit> {
        val onlyKurz = Catalog { id, _ -> if (id == "kurzgesagt") listOf(VideoRef("k1", "space", "k", 600)) else emptyList() }
        val p = Planner(lineup, onlyKurz).plan(lineup.channel("main"), day)
        assertTrue(p.items.filter { it.type == ItemType.VIDEO }.all { it.video!!.id == "k1" })
        assertTrue(p.items.any { it.slotTitle.contains("замена") })
    }

    @Test fun nothingAtAllGoesOffAir() = runBlocking<Unit> {
        val p = Planner(lineup, Catalog { _, _ -> emptyList() }).plan(lineup.channel("horror"), day)
        assertTrue(p.items.all { it.type == ItemType.OFFAIR })
    }

    @Test fun broadcastFindsWhatsOnAir() = runBlocking<Unit> {
        val dir = kotlin.io.path.createTempDirectory("pravda").toFile()
        val clock = TvClock()
        val b = Broadcast(lineup, fake, dir, clock)
        val noon = Slots.at(day, 12 * 60 + 7, lineup.zone)
        val on = b.onAir("main", noon)!!
        assertTrue(noon in on.item)
        assertEquals(noon - on.item.startMs, on.offsetMs)
        assertEquals("kurzgesagt", on.item.slotTitle)
        assertEquals(on.item.endMs, on.next!!.startMs)
        // a second broadcast reads the same day back from disk
        val again = Broadcast(lineup, Catalog { _, _ -> emptyList() }, dir, clock).onAir("main", noon)!!
        assertEquals(on.item, again.item)
        dir.deleteRecursively()
    }

    @Test fun tvsShareTheFirstPlan() = runBlocking<Unit> {
        val mem = HashMap<String, List<ChannelDay>>()
        val store = object : PlanStore {
            override suspend fun get(day: LocalDate, lineup: String) = mem["$day/$lineup"]
            override suspend fun put(day: LocalDate, lineup: String, plans: List<ChannelDay>) { mem.putIfAbsent("$day/$lineup", plans) }
        }
        val clock = TvClock()
        val dirA = kotlin.io.path.createTempDirectory("a").toFile()
        val dirB = kotlin.io.path.createTempDirectory("b").toFile()
        // tv a builds and shares (validate shares even without youtube checks when there's a store)
        val a = Broadcast(lineup, fake, dirA, clock, store = store, lineupKey = "k")
        val planA = a.day(day)
        a.share(day)
        // tv b has a completely different youtube, but takes a's plan
        val other = Catalog { id, _ -> listOf(VideoRef("$id-other", "x", "x", 300)) }
        val b = Broadcast(lineup, other, dirB, clock, store = store, lineupKey = "k")
        assertEquals(planA, b.day(day))
        // a different schedule.json doesn't share
        val c = Broadcast(lineup, other, kotlin.io.path.createTempDirectory("c").toFile(), clock, store = store, lineupKey = "other")
        assertTrue(planA != c.day(day))
        dirA.deleteRecursively(); dirB.deleteRecursively()
    }

    @Test fun parentalRules() {
        val today = LocalDate.of(2026, 12, 19)
        val tenYearOld = today.minusYears(10)
        // matching photo: birthdate wins, lock until 14
        val v = Parental.evaluate(11.0, tenYearOld, today, 1) as Parental.Verdict.ParentsChoose
        assertEquals(today.minusYears(10).plusYears(14).year, v.expiresOn.year)
        // 15 by both: no lock
        assertTrue(Parental.evaluate(15.5, today.minusYears(15), today, 1) is Parental.Verdict.NoControls)
        // way off: retake, retake, then average (the 21-year-old on family link: 21 & 10 -> 15.5)
        assertTrue(Parental.evaluate(21.0, tenYearOld, today, 1) is Parental.Verdict.Retake)
        assertTrue(Parental.evaluate(21.0, tenYearOld, today, 2) is Parental.Verdict.Retake)
        val avg = Parental.evaluate(21.0, tenYearOld, today, 3)
        assertTrue(avg is Parental.Verdict.NoControls)
        // no age model on the device: birthdate alone
        assertTrue(Parental.evaluate(null, tenYearOld, today, 1) is Parental.Verdict.ParentsChoose)
        assertTrue(Parental.evaluate(null, today.plusDays(3), today, 1) is Parental.Verdict.Rejected)
    }

    @Test fun photoChecks() {
        val today = LocalDate.of(2026, 12, 19)
        val ok = Parental.PhotoMeta("Google", "Pixel 3a", "2026:12:19 14:02:11", "HDR+ 1.0")
        assertNull(Parental.checkPhoto(ok, today))
        assertNotNull(Parental.checkPhoto(ok.copy(make = null), today))
        assertNotNull(Parental.checkPhoto(ok.copy(takenAt = "2024:05:01 10:00:00"), today))
        assertNotNull(Parental.checkPhoto(ok.copy(takenAt = null), today))
        assertNotNull(Parental.checkPhoto(ok.copy(software = "Telegram"), today))
        val salt = Parental.newSalt()
        assertEquals(Parental.hashPin("1234", salt), Parental.hashPin("1234", salt))
        assertTrue(Parental.hashPin("1234", salt) != Parental.hashPin("1235", salt))
    }

    @Test fun newsRssAndBreaking() {
        val rss = """<?xml version="1.0" encoding="UTF-8"?><rss><channel>
            <item><title>Над городом сбиты беспилотники - РИА</title><link>a</link><pubDate>Sat, 19 Dec 2026 10:00:00 GMT</pubDate><source url="x">РИА</source></item>
            <item><title>Погода на выходные - ТАСС</title><link>b</link><pubDate>Sat, 19 Dec 2026 09:00:00 GMT</pubDate><source url="y">ТАСС</source></item>
            </channel></rss>"""
        val h = NewsFeed.parse(rss.byteInputStream())
        assertEquals("Над городом сбиты беспилотники", h[0].title)
        assertEquals("РИА", h[0].outlet)
        val cfg = NewsConfig()
        val det = BreakingDetector(cfg)
        val now = h[0].publishedMs + 5 * 60_000
        assertEquals("a", det.check(h, now)?.link)
        assertNull(det.check(h, now + 1000)) // cooldown + already shown
        assertTrue(BreakingDetector.isBreaking("Сбиты дроны над областью", cfg.breakingWords))
        assertTrue(!BreakingDetector.isBreaking("Андроновский рынок открылся", cfg.breakingWords))
        assertTrue(BreakingDetector.isBreaking("Роскомнадзор заблокировал сервис", cfg.breakingWords))
    }

    companion object {
        fun rootDir(): File {
            var d: File? = File("").absoluteFile
            while (d != null && !File(d, "settings.gradle.kts").exists()) d = d.parentFile
            return d!!
        }
    }
}
