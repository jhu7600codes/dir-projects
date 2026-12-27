package app.inthisapp.press

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** android text to speech, written to wav files instead of the speaker */
class Narrator(private val context: Context, private val done: (String, Boolean, Int) -> Unit) {
    @Volatile var state = "waiting"
        private set
    private var tts: TextToSpeech? = null
    private val files = ConcurrentHashMap<String, File>()

    fun start() {
        if (tts != null && state != "none") return
        tts?.shutdown()
        state = "waiting"
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setOnUtteranceProgressListener(listener)
                state = "ready"
            } else {
                state = "none"
            }
        }
    }

    fun speak(id: String, text: String, file: File, rate: Float, pitch: Float) {
        val engine = tts
        if (engine == null || state != "ready") return done(id, false, 0)
        val cyrillic = text.count { it in '\u0400'..'\u04FF' }
        val locale = if (cyrillic * 2 > text.count { it.isLetter() }) Locale("ru", "RU") else Locale.US
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            Log.w(StoryPress.TAG, "no voice for $locale")
            return done(id, false, 0)
        }
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        file.parentFile?.mkdirs()
        files[id] = file
        if (engine.synthesizeToFile(text, Bundle(), file, id) != TextToSpeech.SUCCESS) finish(id, false)
    }

    private fun finish(id: String, ok: Boolean) {
        val file = files.remove(id) ?: return
        val ms = if (!ok) 0 else runCatching {
            Wav.load(file).trimmed().also { it.save(file) }.ms
        }.onFailure { Log.e(StoryPress.TAG, "voice file", it) }.getOrDefault(0)
        done(id, ms > 0, ms)
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String) {}
        override fun onDone(id: String) = finish(id, true)
        @Deprecated("old api") override fun onError(id: String) = finish(id, false)
        override fun onError(id: String, code: Int) = finish(id, false)
        override fun onStop(id: String, interrupted: Boolean) = finish(id, false)
    }

    fun stop() {
        files.clear()
        tts?.stop()
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
    }
}
