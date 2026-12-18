package app.rmc.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.rmc.data.Settings
import app.rmc.data.SettingsStore
import app.rmc.engine.Engine

class MainActivity : ComponentActivity() {
    private var settings by mutableStateOf(Settings())

    override fun onResume() {
        super.onResume()
        // the overlay may have nudged the fine tune meanwhile
        settings = SettingsStore.load(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = SettingsStore.load(this)
        Engine.restoreMacro(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent {
            RmcTheme(dynamic = settings.wallpaperColors) {
                HomeScreen(
                    settings = settings,
                    onSettings = { s ->
                        settings = s
                        SettingsStore.save(this, s)
                    },
                )
            }
        }
    }
}
