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
        state = "waiting"
        try {
            tts?.shutdown()
            tts = TextToSpeech(context.applicationContext) { status ->
                val engine = tts
                val works = status == TextToSpeech.SUCCESS && engine != null &&
                    runCatching { engine.setOnUtteranceProgressListener(listener) }.isSuccess
                state = if (works) "ready" else "none"
            }
        } catch (e: Throwable) {
            Log.e(StoryPress.TAG, "voice start", e)
            state = "none"
        }
    }

    fun speak(id: String, text: String, file: File, rate: Float, pitch: Float) {
        val engine = tts
        if (engine == null || state != "ready") return done(id, false, 0)
        files[id] = file
        try {
            if (!ask(engine, id, text, file, rate, pitch)) finish(id, false)
        } catch (e: Throwable) {
            Log.e(StoryPress.TAG, "speak", e)
            finish(id, false)
        }
    }

    private fun ask(engine: TextToSpeech, id: String, text: String, file: File, rate: Float, pitch: Float): Boolean {
        val cyrillic = text.count { it in '\u0400'..'\u04FF' }
        val locale = if (cyrillic * 2 > text.count { it.isLetter() }) Locale("ru", "RU") else Locale.US
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            Log.w(StoryPress.TAG, "no voice for $locale")
            return false
        }
        engine.setSpeechRate(rate)
        engine.setPitch(pitch)
        file.parentFile?.mkdirs()
        return engine.synthesizeToFile(text, Bundle(), file, id) == TextToSpeech.SUCCESS
    }

    // some engines call back without an id
    private fun finish(id: String?, ok: Boolean) {
        val file = files.remove(id ?: return) ?: return
        val ms = if (!ok) 0 else runCatching {
            Wav.load(file).trimmed().also { it.save(file) }.ms
        }.onFailure { Log.e(StoryPress.TAG, "voice file", it) }.getOrDefault(0)
        done(id, ms > 0, ms)
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String?) {}
        override fun onDone(id: String?) = finish(id, true)
        @Deprecated("old api") override fun onError(id: String?) = finish(id, false)
        override fun onError(id: String?, code: Int) = finish(id, false)
        override fun onStop(id: String?, interrupted: Boolean) = finish(id, false)
    }

    fun stop() {
        files.clear()
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
    }
}
