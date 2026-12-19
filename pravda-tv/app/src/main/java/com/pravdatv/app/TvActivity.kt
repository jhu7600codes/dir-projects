package com.pravdatv.app

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.ui.PlayerView
import com.pravdatv.core.BreakingDetector
import com.pravdatv.core.Channel
import com.pravdatv.core.ChannelKind
import com.pravdatv.core.Headline
import com.pravdatv.core.ItemType
import com.pravdatv.core.OnAir
import com.pravdatv.core.PlanItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * the tv. one screen: the picture, the logo bug, the now-playing bar, the guide on top.
 * a tick every half second asks the broadcast what's on air and follows it.
 */
class TvActivity : AppCompatActivity() {
    private lateinit var app: PravdaApp
    private lateinit var player: ChannelPlayer
    private lateinit var speaker: Speaker

    private lateinit var screens: FrameLayout
    private lateinit var logo: LogoView
    private lateinit var badge: View
    private lateinit var status: TextView
    private lateinit var bar: View
    private lateinit var guide: GuideView
    private lateinit var testCard: TestCardView
    private lateinit var adView: AdView
    private lateinit var newsView: NewsView
    private lateinit var introView: IntroView
    private lateinit var breakingView: BreakingView

    private var channelId = "main"
    private var shown: PlanItem? = null
    private var onAir: OnAir? = null
    private var ready = false
    private var newsOnly = false
    /** the parents typed the code this session: the full app until it goes to the background */
    private var unlocked = false
    private var failedItem: PlanItem? = null

    private var headlines: List<Headline> = emptyList()
    private val detector by lazy { BreakingDetector(app.lineup.news) }
    private var breakingUntil = 0L
    private var newsSpoken: PlanItem? = null
    private var newsIndex = 0
    private var adSpoken: PlanItem? = null
    private var lastBack = 0L
    private var digits = ""
    private var digitsJob: Job? = null
    private var tomorrowAsked: LocalDate? = null

    private val touch by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) && !packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = PravdaApp.of(this)
        setContentView(R.layout.activity_tv)
        immersive()
        newsOnly = intent?.component?.className?.endsWith(".NewsOnly") == true

        screens = findViewById(R.id.screens)
        logo = findViewById(R.id.logo)
        logo.onWaveDone = { flipToTitle() }
        badge = findViewById(R.id.badge)
        status = findViewById(R.id.status)
        bar = findViewById(R.id.bar)
        speaker = Speaker(this)
        app.lastCrash()?.let { crash ->
            val lines = crash.lines().filter { it.isNotBlank() }
            val short = (lines.take(2) + lines.filter { "pravdatv" in it }.take(3)).distinct().joinToString("\n")
            android.widget.Toast.makeText(this, "в прошлый раз упало:\n$short", android.widget.Toast.LENGTH_LONG).show()
        }

        fun <T : CanvasScreen> add(v: T, parent: ViewGroup = screens): T {
            v.clock = app.clock::now; v.zone = app.lineup.zone; v.visibility = View.GONE
            parent.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            return v
        }
        testCard = add(TestCardView(this))
        adView = add(AdView(this))
        newsView = add(NewsView(this))
        introView = add(IntroView(this))
        val top = findViewById<FrameLayout>(R.id.top)
        breakingView = add(BreakingView(this), top)
        guide = add(GuideView(this), top)
        guide.onPick = { c -> hideGuide(); tune(c.id) }
        guide.onClose = { hideGuide() }
        guide.onWindow = { from, to -> loadGuide(from, to) }

        player = ChannelPlayer(this, app, lifecycleScope, onStatus = ::setStatus, onFailed = { item ->
            if (player.current == item) {
                failedItem = item
                player.stop()
                showOnly(testCard)
                testCard.caption = "технические неполадки"
                testCard.sub = "приносим извинения. скоро вернёмся"
            }
        })
        findViewById<PlayerView>(R.id.player).player = player.exo

        sizeLogo()
        setupTouch()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })

        channelId = if (newsOnly) newsChannel()?.id ?: "news" else app.settings.lastChannel
        if (app.lineup.channels.none { it.id == channelId }) channelId = app.lineup.channels.first().id
        showOnly(testCard)
        testCard.caption = "настраиваемся…"

        lifecycleScope.launch { start() }
    }

    private suspend fun start() {
        app.clock.sync()
        val today = app.broadcast.today()
        runCatching {
            app.broadcast.day(today) { msg -> runOnUiThread { testCard.sub = msg } }
        }.onFailure {
            testCard.caption = "нет связи"
            testCard.sub = "проверьте интернет. пробуем ещё раз…"
            delay(10_000)
            start()
            return
        }
        ready = true
        if (!allowed(channel(channelId))) channelId = available().first().id
        tune(channelId, announce = true)
        // checks the day's videos still exist, re-plans around gone ones
        lifecycleScope.launch { runCatching { app.broadcast.validate(today) }; app.frontends.update() }
        lifecycleScope.launch { tickLoop() }
        lifecycleScope.launch { newsLoop() }
    }

    // ------------------------------------------------------------------ the tick

    private suspend fun tickLoop() {
        var lastShareCheck = 0L
        while (lifecycleScope.isActive) {
            runCatching { tick() }
            runCatching { newYear() }
            // a tv that planned on its own switches to the shared plan once another tv put one up
            if (System.currentTimeMillis() - lastShareCheck > 10 * 60_000L) {
                lastShareCheck = System.currentTimeMillis()
                lifecycleScope.launch { runCatching { app.broadcast.adoptShared(app.broadcast.today()) } }
            }
            delay(500)
        }
    }

    private val newYearLive by lazy { NewYearLive(this, app.yt.http, lifecycleScope, findViewById(R.id.newYearLive)) }

    /**
     * dec 31 from 19:00 (tv time): a countdown on top of every channel. the last 3 minutes and the
     * first minute of the year: россия 1 live for the куранты, or, if it won't load, the last minute
     * in big numbers and "с новым годом!".
     */
    private fun newYear() {
        val small = findViewById<TextView>(R.id.newYear)
        val big = findViewById<TextView>(R.id.newYearBig)
        val nowMs = app.clock.now()
        val now = Instant.ofEpochMilli(nowMs).atZone(app.lineup.zone)
        val midnight = LocalDate.of(now.year + 1, 1, 1).atStartOfDay(app.lineup.zone).toInstant().toEpochMilli()
        val left = (midnight - nowMs + 999) / 1000
        val afterMs = nowMs - LocalDate.of(now.year, 1, 1).atStartOfDay(app.lineup.zone).toInstant().toEpochMilli()
        val eve = now.monthValue == 12 && now.dayOfMonth == 31 && now.hour >= 19
        val firstMinute = now.monthValue == 1 && now.dayOfMonth == 1 && afterMs < 60_000
        val kuranty = (eve && left <= 180) || firstMinute

        if (kuranty && !newYearLive.failed) {
            if (!newYearLive.on) { newYearLive.start(); player.muted = true; speaker.stop() }
        } else if (newYearLive.on) {
            // back to the channel; the news starts reading again
            newYearLive.stop(); player.muted = false; newsSpoken = null
        }
        if (!eve && !firstMinute && newYearLive.failed) newYearLive.reset()
        val live = newYearLive.on

        when {
            firstMinute && live -> { big.visibility = View.GONE; small.text = "с новым годом!"; small.visibility = View.VISIBLE }
            firstMinute -> {
                small.visibility = View.GONE
                big.textSize = 64f
                big.text = "с новым годом!\n${now.year}"
                big.visibility = View.VISIBLE
            }
            eve && left <= 60 && !live -> {
                small.visibility = View.GONE
                big.textSize = 140f
                big.text = left.coerceAtLeast(0).toString()
                big.visibility = View.VISIBLE
            }
            eve -> {
                big.visibility = View.GONE
                small.text = "до нового года: %d:%02d:%02d".format(left / 3600, left / 60 % 60, left % 60)
                small.visibility = View.VISIBLE
            }
            else -> { small.visibility = View.GONE; big.visibility = View.GONE }
        }
    }

    private suspend fun tick() {
        val now = app.clock.now()
        // parental lock can expire, or be switched on in settings
        if (!allowed(channel(channelId))) { tune(available().first().id, announce = true); return }
        val on = app.broadcast.onAir(channelId, now) ?: return
        onAir = on
        if (on.item != shown) show(on)
        else when (on.item.type) {
            ItemType.VIDEO, ItemType.INTRO -> player.keepInSync()
            ItemType.NEWS -> keepReadingNews(on)
            else -> {}
        }
        // the next video's link, a minute early
        on.next?.let { n -> if (n.startMs - now < 60_000) player.prefetch(n) }
        if (bar.visibility == View.VISIBLE) fillBar(on)
        if (breakingUntil in 1 until now) endBreaking()
        // tomorrow's plan, built in the evening so midnight is seamless
        val zoneNow = Instant.ofEpochMilli(now).atZone(app.lineup.zone)
        if (zoneNow.hour >= 23) {
            val tomorrow = zoneNow.toLocalDate().plusDays(1)
            if (tomorrowAsked != tomorrow) {
                tomorrowAsked = tomorrow
                lifecycleScope.launch { runCatching { app.broadcast.day(tomorrow); app.broadcast.validate(tomorrow) } }
            }
        }
    }

    private fun show(on: OnAir) {
        val item = on.item
        shown = item
        failedItem = null
        speaker.stop()
        when (item.type) {
            ItemType.VIDEO -> {
                showOnly(null)
                player.play(item)
            }
            ItemType.INTRO -> {
                showOnly(introView)
                introView.channelName = on.channel.name
                introView.track = item.video?.title.orEmpty()
                player.play(item, audioOnly = true)
            }
            ItemType.AD -> {
                player.stop()
                showOnly(adView)
                val products = app.lineup.ads.products
                adView.product = products.getOrNull(item.adIndex % products.size.coerceAtLeast(1))
                adView.startMs = item.startMs
                adView.lengthMs = item.durationMs
                // the voice only from the start, and never over the куранты
                if (app.clock.now() - item.startMs < 2_000 && adSpoken != item && !newYearLive.on) {
                    adSpoken = item
                    adView.product?.let { pr ->
                        speaker.say(pr.voice ?: "${pr.name}. ${pr.tagline}.") {
                            // then the small print, as fast as the voice goes
                            if (shown == item) pr.fine?.let { speaker.say(it, rate = 3.4f) }
                        }
                    }
                }
            }
            ItemType.OFFAIR -> {
                player.stop()
                showOnly(testCard)
                testCard.caption = item.text ?: "передачи окончены"
                testCard.sub = on.next?.let { "эфир продолжится в ${hm(it.startMs)}" } ?: ""
            }
            ItemType.NEWS -> {
                player.stop()
                showOnly(newsView)
                newsView.headlines = headlines
                newsView.bulletin = item.slotTitle
                newsSpoken = null
                keepReadingNews(on)
            }
        }
        (on.channel.logo != "deti").let { if (logo.main != it) logo.main = it }
        sizeLogo()
    }

    /**
     * the hourly bulletin: the voice reads the headlines one after another, looping. joining
     * mid-hour starts about where the bulletin would be by now.
     */
    private fun keepReadingNews(on: OnAir) {
        if (newsSpoken == on.item || headlines.isEmpty() || breakingUntil > 0) {
            newsView.headlines = headlines
            return
        }
        newsSpoken = on.item
        newsView.headlines = headlines
        newsIndex = ((on.offsetMs / 14_000) % headlines.size).toInt()
        val intro = if (on.offsetMs < 15_000) "Правда ТВ. ${on.item.slotTitle.replaceFirstChar { it.uppercase() }}. " else ""
        readHeadline(on.item, intro)
    }

    private fun readHeadline(item: PlanItem, prefix: String = "") {
        if (shown != item || breakingUntil > 0 || newYearLive.on) return
        val h = headlines.getOrNull(newsIndex) ?: return
        newsView.index = newsIndex
        speaker.say(prefix + h.title + ".") {
            lifecycleScope.launch {
                delay(1_200)
                newsIndex = (newsIndex + 1) % headlines.size.coerceAtLeast(1)
                readHeadline(item)
            }
        }
    }

    private suspend fun newsLoop() {
        var first = true
        while (lifecycleScope.isActive) {
            runCatching { app.news.fetch() }.onSuccess { list ->
                if (list.isNotEmpty()) headlines = list
                if (first) { detector.prime(list); first = false }
                else detector.check(list, app.clock.now())?.let { breaking(it) }
            }
            delay(3 * 60_000L)
        }
    }

    // ------------------------------------------------------------------ breaking news

    private fun breaking(h: Headline) {
        if (!app.settings.breakingNews || newsOnly || newYearLive.on) return
        val ch = channel(channelId)
        if (ch.kind == ChannelKind.NEWS) return
        // дети: only if the parents allow the news
        if (kidMode() && !app.settings.kidNews) return
        breakingView.headline = h
        breakingView.visibility = View.VISIBLE
        player.muted = true
        speaker.stop()
        breakingUntil = app.clock.now() + 60_000
        speaker.say("Срочная новость. ${h.title}. ${h.outlet}.") {
            lifecycleScope.launch { delay(4_000); endBreaking() }
        }
    }

    private fun endBreaking() {
        breakingUntil = 0
        breakingView.visibility = View.GONE
        player.muted = false
        // back to the channel at the moment it's at now (the video kept running underneath)
        newsSpoken = null
    }

    // ------------------------------------------------------------------ channels

    private fun channel(id: String): Channel = app.lineup.channel(id)
    private fun newsChannel() = app.lineup.channels.firstOrNull { it.kind == ChannelKind.NEWS }

    private fun kidMode() = !unlocked && app.settings.locked(LocalDate.now(app.lineup.zone))

    private fun allowed(c: Channel): Boolean = when {
        newsOnly -> c.kind == ChannelKind.NEWS
        kidMode() -> c.kids || (c.kind == ChannelKind.NEWS && app.settings.kidNews)
        else -> true
    }

    private fun available(): List<Channel> = app.lineup.channels.filter(::allowed).sortedBy { it.number }.ifEmpty { listOf(app.lineup.channels.first()) }

    private fun tune(id: String, announce: Boolean = true) {
        val c = channel(id)
        if (!allowed(c)) {
            // only-news mode never leaves the news; the kids lock asks for the parents' code
            if (!newsOnly) askPin { tune(id, announce) }
            return
        }
        channelId = id
        if (!newsOnly) app.settings.lastChannel = id
        shown = null
        onAir = null
        player.stop()
        speaker.stop()
        if (announce) showBadge(c)
        lifecycleScope.launch {
            runCatching { tick() }
            if (announce) onAir?.let { fillBar(it); showBar() }
        }
    }

    private fun step(dir: Int) {
        if (!ready) return
        val list = available()
        if (newsOnly) return
        if (kidMode() && list.size == 1) {
            // the kid is locked to дети: switching needs the parents' code
            askPin { step(dir) }
            return
        }
        val i = list.indexOfFirst { it.id == channelId }
        val next = list[Math.floorMod(i + dir, list.size)]
        tune(next.id)
    }

    private fun askPin(then: () -> Unit) {
        PinDialog.ask(this, "полная версия: код родителей") { pin ->
            if (app.settings.checkPin(pin)) { unlocked = true; then(); true } else false
        }
    }

    // ------------------------------------------------------------------ overlays

    private fun showOnly(v: View?) {
        for (s in listOf(testCard, adView, newsView, introView)) s.visibility = if (s == v) View.VISIBLE else View.GONE
        v?.invalidate()
    }

    private fun showBadge(c: Channel) {
        findViewById<TextView>(R.id.badgeNum).text = c.number.toString()
        findViewById<TextView>(R.id.badgeName).text = c.name
        badge.visibility = View.VISIBLE
        badge.removeCallbacks(hideBadge)
        badge.postDelayed(hideBadge, 3_500)
    }

    private val hideBadge = Runnable { badge.visibility = View.GONE }
    private val hideBar = Runnable { bar.visibility = View.GONE }

    private fun showBar() {
        onAir?.let { fillBar(it) }
        bar.visibility = View.VISIBLE
        bar.removeCallbacks(hideBar)
        bar.postDelayed(hideBar, if (touch) 7_000 else 5_000)
    }

    private fun toggleBar() = if (bar.visibility == View.VISIBLE) { bar.removeCallbacks(hideBar); hideBar.run() } else showBar()

    private fun fillBar(on: OnAir) {
        val item = on.item
        val now = app.clock.now()
        findViewById<TextView>(R.id.barNum).text = on.channel.number.toString()
        findViewById<TextView>(R.id.barChannel).text = listOfNotNull(on.channel.name, item.slotTitle.takeIf { it != on.channel.name }).joinToString("  •  ")
        findViewById<TextView>(R.id.barClock).text = hm(now)
        findViewById<TextView>(R.id.barTitle).text = when (item.type) {
            ItemType.NEWS -> headlines.getOrNull(newsIndex)?.title ?: item.slotTitle
            else -> item.label
        }
        findViewById<TextView>(R.id.barMeta).text = when (item.type) {
            ItemType.VIDEO -> listOfNotNull(
                "видео ${item.index} из ${item.total}",
                item.video?.uploader?.takeIf { it.isNotBlank() },
                player.via.takeIf { it == "frontend" }?.let { "через зеркало" },
            ).joinToString("  •  ")
            ItemType.INTRO -> "музыка  •  ${item.video?.uploader.orEmpty()}"
            ItemType.AD -> "реклама  •  " + (adView.product?.name ?: "")
            ItemType.NEWS -> "выпуск новостей  •  синтезированный голос"
            ItemType.OFFAIR -> "эфир не ведётся"
        }
        findViewById<TextView>(R.id.barStart).text = hm(item.startMs)
        findViewById<TextView>(R.id.barEnd).text = hm(item.endMs)
        findViewById<ProgressBar>(R.id.barProgress).progress = (((now - item.startMs).toDouble() / item.durationMs.coerceAtLeast(1)) * 1000).toInt().coerceIn(0, 1000)
        findViewById<TextView>(R.id.barNext).text = on.next?.let { "далее в ${hm(it.startMs)}:  ${it.label}" } ?: ""
    }

    private fun showGuide() {
        if (!ready) return
        bar.visibility = View.GONE
        val now = app.clock.now()
        guide.show(channelId)
        loadGuide(GuideView.floorHalfHour(now) - 1800_000L, GuideView.floorHalfHour(now) - 1800_000L + guide.spanMs)
    }

    private fun loadGuide(from: Long, to: Long) {
        lifecycleScope.launch {
            val window = runCatching { app.broadcast.window(from - 3600_000L, to + 3600_000L) }.getOrNull() ?: return@launch
            val now = app.clock.now()
            guide.rows = available().map { c -> GuideView.Row(c, GuideView.cells(window[c.id].orEmpty(), now)) }
            guide.focus = guide.rows.indexOfFirst { it.channel.id == channelId }.coerceAtLeast(0).let { if (guide.visibility == View.VISIBLE) guide.focus else it }
            guide.invalidate()
        }
    }

    private fun hideGuide() { guide.visibility = View.GONE }

    private fun openSettings() {
        val go = { startActivity(Intent(this, SettingsActivity::class.java)) }
        if (kidMode()) askPin(go) else go()
    }

    private fun setStatus(s: String?) {
        status.text = s
        status.visibility = if (s == null) View.GONE else View.VISIBLE
    }

    /** after the wave: the logo flips over to a long black card with the video's title, then back */
    private fun flipToTitle() {
        val item = onAir?.item ?: return
        if (item.type != ItemType.VIDEO || logo.visibility != View.VISIBLE) return
        val card = findViewById<TextView>(R.id.logoCard)
        val w = resources.displayMetrics.widthPixels
        val lp = logo.layoutParams as FrameLayout.LayoutParams
        card.layoutParams = (card.layoutParams as FrameLayout.LayoutParams).apply {
            height = logo.height; topMargin = lp.topMargin; marginEnd = lp.marginEnd
        }
        card.minWidth = logo.width
        card.maxWidth = (w * 0.45f).toInt()
        card.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, logo.height * 0.36f)
        card.text = item.label
        val d = resources.displayMetrics.density * 8000
        logo.cameraDistance = d; card.cameraDistance = d
        fun flip(out: View, into: View, then: () -> Unit) {
            out.animate().rotationX(90f).setDuration(220).withEndAction {
                out.visibility = if (out === logo) View.INVISIBLE else View.GONE
                out.rotationX = 0f
                into.rotationX = -90f
                into.visibility = View.VISIBLE
                into.animate().rotationX(0f).setDuration(220).withEndAction(then).start()
            }.start()
        }
        flip(logo, card) {
            card.postDelayed({ flip(card, logo) {} }, 6_000)
        }
    }

    private fun sizeLogo() {
        // about a ninth of the screen wide, like a real channel's bug
        val w = resources.displayMetrics.widthPixels
        logo.layoutParams = (logo.layoutParams as FrameLayout.LayoutParams).apply {
            width = (w * 0.11f).toInt()
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            topMargin = (w * 0.025f).toInt()
            marginEnd = (w * 0.03f).toInt()
        }
    }

    // ------------------------------------------------------------------ input

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (guide.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN) guide.onKeyDown(event.keyCode, event)
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        // the bar's own buttons take the d-pad while one is focused
        if (bar.visibility == View.VISIBLE && currentFocus?.parent == findViewById(R.id.touchButtons)) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> step(+1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> step(-1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_INFO -> toggleBar()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV_DATA_SERVICE -> if (!newsOnly) showGuide()
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> openSettings()
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> digit(event.keyCode - KeyEvent.KEYCODE_0)
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> digit(event.keyCode - KeyEvent.KEYCODE_NUMPAD_0)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    /** typing a channel number: waits a moment for a second digit, like a real tv */
    private fun digit(d: Int) {
        digits += d
        digitsJob?.cancel()
        digitsJob = lifecycleScope.launch {
            delay(1_200)
            val n = digits.toIntOrNull()
            digits = ""
            app.lineup.channels.firstOrNull { it.number == n }?.let { tune(it.id) }
        }
    }

    private fun back() {
        when {
            guide.visibility == View.VISIBLE -> hideGuide()
            bar.visibility == View.VISIBLE -> hideBar.run()
            System.currentTimeMillis() - lastBack < 2_000 -> finish()
            else -> {
                lastBack = System.currentTimeMillis()
                Toast.makeText(this, "нажмите «назад» ещё раз, чтобы выключить", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouch() {
        if (touch) findViewById<LinearLayout>(R.id.touchButtons).visibility = View.VISIBLE
        findViewById<View>(R.id.btnUp).setOnClickListener { step(+1) }
        findViewById<View>(R.id.btnDown).setOnClickListener { step(-1) }
        findViewById<View>(R.id.btnGuide).setOnClickListener { showGuide() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { openSettings() }
        // phones: swipe up / down changes channel, tap shows the bar, double tap the guide
        val g = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { toggleBar(); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { if (!newsOnly) showGuide(); return true }
            override fun onLongPress(e: MotionEvent) = openSettings()
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                val dy = e2.y - (e1?.y ?: e2.y)
                if (abs(vy) > abs(vx) && abs(dy) > 80) { step(if (dy < 0) +1 else -1); return true }
                return false
            }
        })
        findViewById<View>(R.id.root).setOnTouchListener { _, ev -> g.onTouchEvent(ev) }
    }

    private fun immersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onResume() {
        super.onResume()
        immersive()
        player.exo.playWhenReady = true
        // coming back: whatever's on now, at the moment it's at now
        if (ready) { shown = null; player.stop() }
    }

    override fun onPause() {
        super.onPause()
        player.exo.playWhenReady = false
        speaker.stop()
    }

    override fun onStop() {
        super.onStop()
        // the parents' unlock lasts until the app leaves the screen
        unlocked = false
    }

    override fun onDestroy() {
        newYearLive.stop()
        player.release()
        speaker.release()
        super.onDestroy()
    }

    private fun hm(ms: Long) = Instant.ofEpochMilli(ms).atZone(app.lineup.zone).format(HM)

    companion object {
        private val HM = DateTimeFormatter.ofPattern("HH:mm")
    }
}
