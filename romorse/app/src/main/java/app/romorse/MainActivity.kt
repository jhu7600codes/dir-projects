package app.romorse

import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.romorse.ui.App

class MainActivity : ComponentActivity() {
    private val beeper = Beeper()
    private lateinit var signal: Signal

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        volumeControlStream = AudioManager.STREAM_MUSIC
        val store = Store(this)
        signal = Signal(beeper, store)
        setContent { App(store, signal) }
    }

    override fun onStop() {
        signal.stop()
        super.onStop()
    }

    override fun onDestroy() {
        beeper.release()
        super.onDestroy()
    }
}
