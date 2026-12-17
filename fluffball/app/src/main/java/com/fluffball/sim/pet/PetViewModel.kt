package com.fluffball.sim.pet

import android.app.Application
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fluffball.sim.data.AppSettings
import com.fluffball.sim.data.PetRepository
import com.fluffball.sim.data.SettingsRepository
import com.fluffball.sim.sensors.MicMonitor
import com.fluffball.sim.sensors.MotionLightSensors
import com.fluffball.sim.vision.Frames
import com.fluffball.sim.vision.GeminiClient
import com.fluffball.sim.vision.LocalVision
import com.fluffball.sim.vision.VisionException
import com.fluffball.sim.vision.VisionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

data class Bubble(val id: Long, val text: String, val saw: String? = null, val local: Boolean = false)

enum class MsgAction { OPEN_SETTINGS, OPEN_APP_SETTINGS }

data class UiMessage(val text: String, val action: MsgAction? = null)

data class PetUiState(
    val loaded: Boolean = false,
    val stats: PetStats = PetStats(),
    val mood: Mood = Mood.HAPPY,
    val sleeping: Boolean = false,
    val bubble: Bubble? = null,
    val lastSaw: String? = null,
    val looking: Boolean = false,
    val dark: Boolean = false,
    val lux: Float? = null,
    val micLevel: Float = 0f,
    val hasLightSensor: Boolean = false,
    val hasAccelerometer: Boolean = false,
)

sealed interface TestState {
    data object Idle : TestState
    data object Running : TestState
    data class Ok(val reply: String) : TestState
    data class Failed(val reason: String) : TestState
}

class PetViewModel(app: Application) : AndroidViewModel(app) {
    private val petRepo = PetRepository(app)
    private val settingsRepo = SettingsRepository(app)
    private val gemini = GeminiClient()
    private val localVision = LocalVision()
    private val sensors = MotionLightSensors(app, onShake = { onShake() }, onLux = { onLux(it) })
    private val mic = MicMonitor(app)

    val settings: StateFlow<AppSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _state = MutableStateFlow(
        PetUiState(hasLightSensor = sensors.hasLight, hasAccelerometer = sensors.hasAccel)
    )
    val state: StateFlow<PetUiState> = _state.asStateFlow()

    private val _anims = MutableSharedFlow<Anim>(extraBufferCapacity = 8)
    val anims: SharedFlow<Anim> = _anims.asSharedFlow()

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiMessage> = _messages.asSharedFlow()

    private val _test = MutableStateFlow<TestState>(TestState.Idle)
    val test: StateFlow<TestState> = _test.asStateFlow()

    private var foreground = false
    private var moodOverride: Mood? = null
    private var overrideUntil = 0L
    private var lastInteraction = SystemClock.elapsedRealtime()
    private var lastBubbleAt = 0L
    private var nextIdleGap = 60_000L
    private val taps = ArrayDeque<Long>()
    private var darkSince = 0L
    private var darkReacted = false
    private var lastSave = 0L
    private var bubbleSeq = 0L
    private var tickJob: Job? = null
    private var hideJob: Job? = null
    private var testJob: Job? = null
    private var noKeyHintShown = false
    private val lastMessageAt = HashMap<String, Long>()

    init {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val saved = petRepo.load()
            val stats: PetStats
            val greeting: String
            if (saved == null) {
                stats = PetStats(bornAt = now, lastUpdated = now)
                greeting = Reactions.hello()
            } else {
                val hours = (now - saved.lastUpdated) / 3_600_000f
                stats = PetRules.offline(saved, now)
                greeting = if (hours >= 0.5f) Reactions.welcomeBack(hours, PetRules.moodOf(stats, false)) else Reactions.hello()
            }
            _state.update { it.copy(loaded = true, stats = stats, mood = PetRules.moodOf(stats, false)) }
            petRepo.save(stats)
            say(greeting)
            if (foreground) startTicking()
        }
        viewModelScope.launch {
            settings.collect { syncEars(it) }
        }
    }

    // ---- lifecycle -------------------------------------------------------------------------

    fun onForeground() {
        if (foreground) return
        foreground = true
        val s = _state.value
        if (s.loaded) {
            val now = System.currentTimeMillis()
            val away = now - s.stats.lastUpdated
            if (away > 60_000) {
                val stats = PetRules.offline(s.stats, now)
                _state.update { it.copy(stats = stats, sleeping = false, mood = PetRules.moodOf(stats, false)) }
                val hours = away / 3_600_000f
                if (hours >= 0.5f) say(Reactions.welcomeBack(hours, PetRules.moodOf(stats, false)))
            } else {
                _state.update { it.copy(stats = it.stats.copy(lastUpdated = now)) }
            }
            startTicking()
        }
        sensors.start()
        syncEars(settings.value)
    }

    fun onBackground() {
        if (!foreground) return
        foreground = false
        sensors.stop()
        mic.stop()
        tickJob?.cancel()
        tickJob = null
        _state.update { it.copy(micLevel = 0f) }
        val s = _state.value
        if (s.loaded) {
            val stats = s.stats.copy(lastUpdated = System.currentTimeMillis())
            viewModelScope.launch { withContext(NonCancellable) { petRepo.save(stats) } }
        }
    }

    override fun onCleared() {
        sensors.stop()
        mic.stop()
        super.onCleared()
    }

    private fun startTicking() {
        if (tickJob?.isActive == true) return
        tickJob = viewModelScope.launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(500)
                val now = SystemClock.elapsedRealtime()
                tick(now - last)
                last = now
            }
        }
    }

    private fun tick(dt: Long) {
        val cur = _state.value
        if (!cur.loaded) return
        val wall = System.currentTimeMillis()
        val now = SystemClock.elapsedRealtime()
        var stats = PetRules.tick(cur.stats, dt, cur.sleeping, wall)
        var sleeping = cur.sleeping
        var line: String? = null
        var anim: Anim? = null
        val idle = now - lastInteraction

        if (cur.dark && darkSince > 0 && !darkReacted && now - darkSince > 3000) {
            darkReacted = true
            if (stats.energy < 70f || sleeping) {
                if (!sleeping) {
                    sleeping = true
                    line = Reactions.darkSleepy()
                    anim = Anim.NOD
                }
            } else {
                stats = stats.copy(fear = PetRules.clamp(stats.fear + 50f))
                line = Reactions.darkScared()
                anim = Anim.SHIVER
            }
        }
        if (!sleeping && stats.energy < 12f && idle > 45_000) {
            sleeping = true
            line = Reactions.fallAsleep()
            anim = Anim.NOD
        }
        if (sleeping && !cur.dark && stats.energy >= 99f) {
            sleeping = false
            line = Reactions.wakeRested()
            anim = Anim.BOUNCE
        }

        val override = moodOverride?.takeIf { now < overrideUntil && !sleeping }
        if (override == null) moodOverride = null
        val mood = override ?: PetRules.moodOf(stats, sleeping)

        if (line == null && !sleeping && cur.bubble == null && now - lastBubbleAt > nextIdleGap && idle > 20_000) {
            line = Reactions.idle(mood)
        }

        _state.update { it.copy(stats = stats, sleeping = sleeping, mood = mood) }
        line?.let { say(it) }
        anim?.let { _anims.tryEmit(it) }

        if (now - lastSave > 15_000) {
            lastSave = now
            viewModelScope.launch { petRepo.save(stats) }
        }
    }

    // ---- speech ----------------------------------------------------------------------------

    private fun say(text: String, saw: String? = null, local: Boolean = false) {
        val id = ++bubbleSeq
        _state.update { it.copy(bubble = Bubble(id, text, saw, local)) }
        lastBubbleAt = SystemClock.elapsedRealtime()
        nextIdleGap = Random.nextLong(45_000, 100_000)
        hideJob?.cancel()
        hideJob = viewModelScope.launch {
            delay(2600L + text.length * 55L + (if (saw != null) 2500L else 0L))
            _state.update { if (it.bubble?.id == id) it.copy(bubble = null) else it }
        }
    }

    private fun message(text: String, action: MsgAction? = null, throttleMs: Long = 0L) {
        val now = SystemClock.elapsedRealtime()
        if (throttleMs > 0) {
            val last = lastMessageAt[text]
            if (last != null && now - last < throttleMs) return
        }
        lastMessageAt[text] = now
        _messages.tryEmit(UiMessage(text, action))
    }

    fun dismissBubble() {
        _state.update { it.copy(bubble = null) }
    }

    // ---- interactions ----------------------------------------------------------------------

    private inline fun mutate(block: (PetUiState) -> PetUiState) {
        _state.update(block)
    }

    private fun touched(s: PetStats) = s.copy(interactions = s.interactions + 1)

    fun onTap() {
        val cur = _state.value
        if (!cur.loaded) return
        val now = SystemClock.elapsedRealtime()
        lastInteraction = now
        taps.addLast(now)
        while (taps.isNotEmpty() && now - taps.first() > 4000) taps.removeFirst()
        var s = touched(cur.stats)
        when {
            cur.sleeping -> {
                s = s.copy(grump = PetRules.clamp(s.grump + 20f))
                mutate { it.copy(stats = s, sleeping = false, mood = PetRules.moodOf(s, false)) }
                say(Reactions.wokeUp())
                _anims.tryEmit(Anim.SQUISH)
            }
            taps.size >= 7 -> {
                taps.clear()
                s = s.copy(grump = PetRules.clamp(s.grump + 45f), happiness = PetRules.clamp(s.happiness - 3f))
                moodOverride = null
                mutate { it.copy(stats = s, mood = PetRules.moodOf(s, false)) }
                say(Reactions.poked())
                _anims.tryEmit(Anim.SQUISH)
            }
            else -> {
                s = s.copy(
                    social = PetRules.clamp(s.social + 3f),
                    happiness = PetRules.clamp(s.happiness + 2f),
                    curiosity = PetRules.clamp(s.curiosity + 5f),
                )
                val mood = moodOverride?.takeIf { now < overrideUntil } ?: PetRules.moodOf(s, false)
                mutate { it.copy(stats = s, mood = mood) }
                if (cur.bubble == null || Random.nextFloat() < 0.45f) say(Reactions.tap(mood))
                _anims.tryEmit(Anim.BOUNCE)
            }
        }
    }

    fun onPet() {
        val cur = _state.value
        if (!cur.loaded) return
        lastInteraction = SystemClock.elapsedRealtime()
        val before = cur.mood
        var s = touched(cur.stats)
        if (cur.sleeping) {
            s = s.copy(social = PetRules.clamp(s.social + 6f), happiness = PetRules.clamp(s.happiness + 3f))
            mutate { it.copy(stats = s) }
            if (cur.bubble == null) say("*sleepy purr*")
            return
        }
        s = s.copy(
            happiness = PetRules.clamp(s.happiness + 6f),
            social = PetRules.clamp(s.social + 8f),
            fear = PetRules.clamp(s.fear - 30f),
            grump = PetRules.clamp(s.grump - 25f),
        )
        moodOverride = null
        mutate { it.copy(stats = s, mood = PetRules.moodOf(s, false)) }
        say(Reactions.pet(before))
        _anims.tryEmit(Anim.WIGGLE)
    }

    private fun onShake() {
        val cur = _state.value
        if (!cur.loaded || !foreground) return
        lastInteraction = SystemClock.elapsedRealtime()
        val s = touched(cur.stats).copy(
            fear = PetRules.clamp(cur.stats.fear + 55f),
            grump = PetRules.clamp(cur.stats.grump + 10f),
            happiness = PetRules.clamp(cur.stats.happiness - 4f),
        )
        moodOverride = null
        mutate { it.copy(stats = s, sleeping = false, mood = PetRules.moodOf(s, false)) }
        say(Reactions.shake())
        _anims.tryEmit(Anim.SHIVER)
    }

    private fun onLoud() {
        val cur = _state.value
        if (!cur.loaded || !foreground) return
        var s = cur.stats.copy(fear = PetRules.clamp(cur.stats.fear + 50f))
        if (cur.sleeping) s = s.copy(grump = PetRules.clamp(s.grump + 15f))
        moodOverride = null
        mutate { it.copy(stats = s, sleeping = false, mood = PetRules.moodOf(s, false)) }
        say(Reactions.loud())
        _anims.tryEmit(Anim.SHIVER)
        _anims.tryEmit(Anim.BOUNCE)
    }

    private fun onLux(lux: Float) {
        val cur = _state.value
        val dark = when {
            cur.dark -> lux < 15f
            else -> lux < 5f
        }
        if (dark == cur.dark) {
            mutate { it.copy(lux = lux) }
            return
        }
        if (dark) {
            darkSince = SystemClock.elapsedRealtime()
            darkReacted = false
            mutate { it.copy(lux = lux, dark = true) }
        } else {
            val reacted = darkReacted
            darkSince = 0L
            darkReacted = false
            mutate { it.copy(lux = lux, dark = false) }
            if (!cur.loaded || !foreground) return
            if (cur.sleeping) {
                val s = cur.stats.copy(grump = PetRules.clamp(cur.stats.grump + if (cur.stats.energy < 60f) 15f else 0f))
                mutate { it.copy(stats = s, sleeping = false, mood = PetRules.moodOf(s, false)) }
                say(Reactions.lightBack())
                _anims.tryEmit(Anim.BOUNCE)
            } else if (reacted) {
                val s = cur.stats.copy(fear = PetRules.clamp(cur.stats.fear - 40f))
                mutate { it.copy(stats = s, mood = PetRules.moodOf(s, false)) }
                say(Reactions.lightBack())
            }
        }
    }

    // ---- vision ----------------------------------------------------------------------------

    /** grabs a frame with [capture] and lets gemini (or the local eyes) react to it. */
    fun look(auto: Boolean, capture: suspend () -> Bitmap) {
        val cur = _state.value
        if (!cur.loaded || cur.looking) return
        if (auto && cur.sleeping) return
        mutate { it.copy(looking = true) }
        viewModelScope.launch {
            try {
                val frame = try {
                    capture()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    message("couldn't grab a camera frame: ${e.message ?: "camera error"}", throttleMs = 20_000)
                    return@launch
                }
                if (!auto) {
                    lastInteraction = SystemClock.elapsedRealtime()
                    if (_state.value.sleeping) mutate { it.copy(sleeping = false) }
                }
                val s = settings.value
                val result: VisionResult = when {
                    s.apiKey.isBlank() -> {
                        if (!noKeyHintShown) {
                            noKeyHintShown = true
                            message("no gemini api key yet, using offline eyes", MsgAction.OPEN_SETTINGS)
                        }
                        localLook(frame)
                    }
                    !isOnline() -> {
                        message("no internet, using offline eyes", throttleMs = 60_000)
                        localLook(frame)
                    }
                    else -> try {
                        val jpeg = withContext(Dispatchers.Default) { Frames.toJpeg(frame) }
                        gemini.look(jpeg, s, _state.value.mood)
                    } catch (e: VisionException) {
                        handleVisionError(e, auto)
                        localLook(frame)
                    }
                }
                frame.recycle()
                applyVision(result)
            } finally {
                mutate { it.copy(looking = false) }
            }
        }
    }

    private suspend fun localLook(frame: Bitmap): VisionResult =
        withContext(Dispatchers.Default) { localVision.analyze(frame) }

    private fun handleVisionError(e: VisionException, auto: Boolean) {
        val text = e.message ?: "vision failed"
        when (e) {
            is VisionException.BadKey, is VisionException.ModelNotFound, is VisionException.BadUrl -> {
                if (auto) setAutoLook(false)
                message("$text. using offline eyes for now", MsgAction.OPEN_SETTINGS)
            }
            is VisionException.Quota -> {
                if (auto) setAutoLook(false)
                message("$text. auto look paused", throttleMs = 30_000)
            }
            is VisionException.NoInternet -> message("no internet, using offline eyes", throttleMs = 60_000)
            else -> message("$text. using offline eyes", throttleMs = 20_000)
        }
    }

    private fun applyVision(r: VisionResult) {
        val now = SystemClock.elapsedRealtime()
        val s = PetRules.applyVisionMood(_state.value.stats, r.mood)
        moodOverride = r.mood
        overrideUntil = now + 20_000
        mutate { it.copy(stats = s, mood = r.mood, sleeping = false, lastSaw = r.saw) }
        say(r.reaction, saw = r.saw, local = r.local)
        _anims.tryEmit(PetRules.animFor(r.mood))
    }

    private fun isOnline(): Boolean {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun reportCameraError(text: String) = message(text, throttleMs = 10_000)

    // ---- settings --------------------------------------------------------------------------

    private fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun setAutoLook(on: Boolean) = updateSettings { it.copy(autoLook = on) }
    fun setEyes(on: Boolean) = updateSettings { it.copy(eyesOn = on, autoLook = if (on) it.autoLook else false) }
    fun setEars(on: Boolean) = updateSettings { it.copy(earsOn = on) }
    fun setFrontCamera(front: Boolean) = updateSettings { it.copy(useFrontCamera = front) }

    fun saveSettings(apiKey: String, model: String, baseUrl: String, timerSeconds: Int, loudDb: Float, fur: Int) {
        noKeyHintShown = false
        updateSettings {
            it.copy(
                apiKey = apiKey.trim(),
                model = model.trim().removePrefix("models/"),
                baseUrl = baseUrl.trim().trimEnd('/'),
                timerSeconds = timerSeconds,
                loudThresholdDb = loudDb,
                furColor = fur,
            )
        }
    }

    fun testConnection(apiKey: String, model: String, baseUrl: String) {
        testJob?.cancel()
        if (apiKey.isBlank()) {
            _test.value = TestState.Failed("enter an api key first")
            return
        }
        if (!isOnline()) {
            _test.value = TestState.Failed("no internet connection")
            return
        }
        _test.value = TestState.Running
        testJob = viewModelScope.launch {
            _test.value = try {
                val reply = gemini.test(settings.value.copy(apiKey = apiKey.trim(), model = model.trim(), baseUrl = baseUrl.trim()))
                TestState.Ok(reply)
            } catch (e: VisionException) {
                TestState.Failed(e.message ?: "failed")
            }
        }
    }

    fun clearTest() {
        testJob?.cancel()
        _test.value = TestState.Idle
    }

    fun resetPet() {
        val now = System.currentTimeMillis()
        val stats = PetStats(bornAt = now, lastUpdated = now)
        moodOverride = null
        mutate { it.copy(stats = stats, sleeping = false, mood = PetRules.moodOf(stats, false), lastSaw = null) }
        viewModelScope.launch { petRepo.save(stats) }
        say(Reactions.hello())
        _anims.tryEmit(Anim.BOUNCE)
    }

    private fun syncEars(s: AppSettings) {
        val want = s.earsOn && foreground
        if (want && !mic.hasPermission()) {
            setEars(false)
            return
        }
        if (want && !mic.running) {
            mic.start(
                scope = viewModelScope,
                thresholdDb = { settings.value.loudThresholdDb },
                onLevel = { lvl -> _state.update { it.copy(micLevel = lvl) } },
                onLoud = { onLoud() },
                onError = { err ->
                    message(err)
                    setEars(false)
                },
            )
        } else if (!want && mic.running) {
            mic.stop()
            _state.update { it.copy(micLevel = 0f) }
        }
    }
}
