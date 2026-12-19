package com.pravdatv.app

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import java.util.Locale
import java.util.UUID

/**
 * the synth voice: reads the news, the breaking cut-ins and the ads. uses whatever russian
 * voice the device has (google tts on most); without one, everything still shows, just silent.
 */
class Speaker(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val done = HashMap<String, () -> Unit>()
    @Volatile var ready = false
        private set

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            val r = tts.setLanguage(Locale("ru", "RU"))
            ready = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            tts.setSpeechRate(1.0f)
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = finish(id)
            @Deprecated("old api") override fun onError(id: String?) = finish(id)
            override fun onError(id: String?, code: Int) = finish(id)
        })
    }

    private fun finish(id: String?) {
        val cb = synchronized(done) { done.remove(id ?: return) } ?: return
        main.post(cb)
    }

    /** says [text], replacing whatever was being said; [onDone] on the main thread when finished (or at once when there's no voice) */
    fun say(text: String, pitch: Float = 1f, rate: Float = 1f, onDone: () -> Unit = {}) {
        // the caps name gets spelled out letter by letter by some voices
        @Suppress("NAME_SHADOWING") val text = text.replace("ПРАВДА ТВ", "Правда ТВ")
        silent?.let { main.removeCallbacks(it) }
        if (!ready) {
            // no voice: pretend to talk for about as long as it would take
            val r = Runnable { silent = null; onDone() }
            silent = r
            main.postDelayed(r, (text.length * 60L / rate).toLong().coerceIn(1500, 9000))
            return
        }
        val id = UUID.randomUUID().toString()
        synchronized(done) { done.clear(); done[id] = onDone }
        tts.setPitch(pitch)
        tts.setSpeechRate(rate)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
    }

    private var silent: Runnable? = null

    fun stop() {
        silent?.let { main.removeCallbacks(it) }
        silent = null
        synchronized(done) { done.clear() }
        if (ready) tts.stop()
    }

    fun release() {
        stop()
        tts.shutdown()
    }
}
