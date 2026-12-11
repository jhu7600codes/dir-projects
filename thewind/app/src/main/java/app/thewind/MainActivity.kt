package app.thewind

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import app.thewind.audio.Haptics
import app.thewind.audio.SoundEngine
import app.thewind.data.Save
import app.thewind.game.ModeOptions
import app.thewind.modes.ModeInfo
import app.thewind.modes.Modes
import app.thewind.sky.WeatherRepo
import app.thewind.ui.AchievementsScreen
import app.thewind.ui.ChangelogScreen
import app.thewind.ui.ChapterSelect
import app.thewind.ui.GameScreen
import app.thewind.ui.Hub
import app.thewind.ui.PlayerPicker
import app.thewind.ui.ScoresScreen
import app.thewind.ui.SettingsScreen
import app.thewind.ui.SkinsScreen
import app.thewind.ui.WindTheme
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Hub : Screen
    data class Pick(val mode: ModeInfo) : Screen
    data object Chapters : Screen
    data class Game(val mode: ModeInfo, val options: ModeOptions) : Screen
    data object Skins : Screen
    data object Achievements : Screen
    data object Scores : Screen
    data object Settings : Screen
    data object Changelog : Screen
}

class MainActivity : ComponentActivity() {

    private val locationAsk = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        lifecycleScope.launch { WeatherRepo.refresh(this@MainActivity, force = true) }
    }

    /** ask for coarse location. if android won't show the prompt anymore, open the app's settings page */
    private fun askLocation() {
        if (WeatherRepo.hasPermission(this)) { refreshWeather(); return }
        if (Save.askedLocation && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            runCatching {
                startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.fromParts("package", packageName, null)))
            }
            return
        }
        Save.askedLocation = true
        locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun refreshWeather() { lifecycleScope.launch { WeatherRepo.refresh(this@MainActivity, force = true) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Save.init(this)
        Haptics.init(this)
        app.thewind.audio.Music.init(this)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        lifecycleScope.launch { WeatherRepo.refresh(this@MainActivity) }
        // ask once, politely. if they say no the sky just uses the cache or a default
        if (!Save.askedLocation && !WeatherRepo.hasPermission(this)) {
            Save.askedLocation = true
            locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
        val changelog = runCatching { assets.open("changelog.md").bufferedReader().use { it.readText() } }.getOrDefault("")

        setContent {
            WindTheme { App(changelog, ::askLocation, ::refreshWeather) }
        }
    }

    override fun onResume() {
        super.onResume()
        SoundEngine.musicVolume = Save.musicVolume
        SoundEngine.sfxVolume = Save.sfxVolume
        SoundEngine.musicOn = true
        SoundEngine.start()
        // cheap: uses the 30 min cache unless it's stale
        lifecycleScope.launch { WeatherRepo.refresh(this@MainActivity) }
    }

    override fun onPause() {
        super.onPause()
        SoundEngine.stop()
    }
}

@Composable
private fun App(changelog: String, askLocation: () -> Unit, refreshWeather: () -> Unit) {
    var screen by remember { mutableStateOf<Screen>(Screen.Hub) }
    val hub = { screen = Screen.Hub }
    LaunchedEffect(screen) { if (screen !is Screen.Game) { SoundEngine.city = 0.08f; SoundEngine.rain = 0f } }
    if (screen != Screen.Hub && screen !is Screen.Game) BackHandler { screen = if (screen == Screen.Changelog) Screen.Settings else Screen.Hub }

    AnimatedContent(screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screens") { s ->
        when (s) {
            Screen.Hub -> Hub(
                onPlay = { m -> screen = if (m.playerPicker != null) Screen.Pick(m) else Screen.Game(m, ModeOptions()) },
                onStory = { screen = if (Save.chaptersUnlocked) Screen.Chapters else Screen.Game(Modes.byId("story")!!, ModeOptions()) },
                onDaily = { screen = Screen.Game(Modes.daily, ModeOptions()) },
                onSkins = { screen = Screen.Skins },
                onAchievements = { screen = Screen.Achievements },
                onScores = { screen = Screen.Scores },
                onSettings = { screen = Screen.Settings },
            )
            is Screen.Pick -> PlayerPicker(s.mode, onBack = hub) { n -> screen = Screen.Game(s.mode, ModeOptions(players = n)) }
            Screen.Chapters -> ChapterSelect(onBack = hub) { c -> screen = Screen.Game(Modes.byId("story")!!, ModeOptions(chapter = c)) }
            is Screen.Game -> GameScreen(s.mode, s.options, onExit = hub)
            Screen.Skins -> SkinsScreen(hub)
            Screen.Achievements -> AchievementsScreen(hub)
            Screen.Scores -> ScoresScreen(hub)
            Screen.Settings -> SettingsScreen(hub, askLocation, refreshWeather) { screen = Screen.Changelog }
            Screen.Changelog -> ChangelogScreen(changelog) { screen = Screen.Settings }
        }
    }
}
