package com.pravdatv.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * the synth voice: reads the news, the breaking cut-ins and the ads. it's built in ("denis", a
 * piper voice run by sherpa-onnx, fully offline), so it talks the same on every tv, google tts or
 * not. if the built-in one can't start, the device's own russian voice; without that, silent.
 */
class Speaker(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    /** every say() or stop() bumps this; work for an older number is dropped */
    private val turn = AtomicInteger()
    private var silent: Runnable? = null
    @Volatile private var track: AudioTrack? = null

    // the device's voice, only made if the built-in one fails
    private var system: TextToSpeech? = null
    @Volatile private var systemReady = false
    private val systemDone = HashMap<String, () -> Unit>()

    init {
        Voice.load(app) { ok -> if (!ok) main.post { startSystemVoice() } }
    }

    /** says [text], replacing whatever was being said; [onDone] on the main thread when finished (or at once when there's no voice) */
    fun say(text: String, pitch: Float = 1f, rate: Float = 1f, onDone: () -> Unit = {}) {
        // the caps name gets spelled out letter by letter otherwise
        @Suppress("NAME_SHADOWING") val text = text.replace("ПРАВДА ТВ", "Правда ТВ")
        stop()
        val my = turn.get()
        when {
            Voice.ready -> Voice.worker.execute {
                if (turn.get() != my) return@execute
                val audio = Voice.speak(text, rate)
                if (turn.get() != my) return@execute
                if (audio == null) { main.post { if (turn.get() == my) onDone() }; return@execute }
                play(audio.first, audio.second, my)
                main.post { if (turn.get() == my) onDone() }
            }
            systemReady -> system?.let { tts ->
                val id = UUID.randomUUID().toString()
                synchronized(systemDone) { systemDone.clear(); systemDone[id] = onDone }
                tts.setPitch(pitch)
                tts.setSpeechRate(rate)
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            }
            else -> {
                // no voice (yet): pretend to talk for about as long as it would take
                val r = Runnable { silent = null; onDone() }
                silent = r
                main.postDelayed(r, (text.length * 60L / rate).toLong().coerceIn(1500, 9000))
            }
        }
    }

    /** plays on the voice's thread, returns when done or stopped */
    private fun play(samples: FloatArray, rate: Int, my: Int) {
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT).coerceAtLeast(rate))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        try {
            t.play()
            var at = 0
            val chunk = rate / 10
            while (at < samples.size && turn.get() == my) {
                val n = t.write(samples, at, minOf(chunk, samples.size - at), AudioTrack.WRITE_BLOCKING)
                if (n <= 0) break
                at += n
            }
            // let the end of it play out
            if (turn.get() == my) {
                val endFrames = samples.size
                while (turn.get() == my && t.playState == AudioTrack.PLAYSTATE_PLAYING && t.playbackHeadPosition < endFrames) Thread.sleep(20)
            }
        } catch (e: Exception) {
            Log.w(TAG, "playback", e)
        } finally {
            track = null
            runCatching { t.stop() }
            t.release()
        }
    }

    fun stop() {
        turn.incrementAndGet()
        silent?.let { main.removeCallbacks(it) }
        silent = null
        track?.let { runCatching { it.pause(); it.flush() } }
        synchronized(systemDone) { systemDone.clear() }
        if (systemReady) system?.stop()
    }

    fun release() {
        stop()
        system?.shutdown()
    }

    private fun startSystemVoice() {
        if (system != null) return
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val r = tts.setLanguage(Locale("ru", "RU"))
                systemReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = finish(id)
            @Deprecated("old api") override fun onError(id: String?) = finish(id)
            override fun onError(id: String?, code: Int) = finish(id)
        })
        system = tts
    }

    private fun finish(id: String?) {
        val cb = synchronized(systemDone) { systemDone.remove(id ?: return) } ?: return
        main.post(cb)
    }

    /** the built-in voice: loaded once per app run, shared by every screen */
    private object Voice {
        val worker = Executors.newSingleThreadExecutor { Thread(it, "voice").apply { priority = Thread.NORM_PRIORITY + 1 } }
        @Volatile var ready = false
        private var tts: OfflineTts? = null
        private var loading = false
        private val waiting = ArrayList<(Boolean) -> Unit>()

        fun load(context: Context, then: (Boolean) -> Unit) {
            synchronized(this) {
                if (ready) { then(true); return }
                if (tts == null && !loading && waiting.isEmpty() && failed) { then(false); return }
                waiting += then
                if (loading) return
                loading = true
            }
            worker.execute {
                val ok = runCatching {
                    // espeak-ng's data comes out of the apk into files once
                    piperPhonemizeInitialize(context)
                    tts = OfflineTts(
                        context.assets,
                        OfflineTtsConfig(
                            model = OfflineTtsModelConfig(
                                vits = OfflineTtsVitsModelConfig(model = "tts/denis.onnx", tokens = "tts/tokens.txt"),
                                numThreads = 2,
                            ),
                        ),
                    )
                    true
                }.onFailure { Log.w(TAG, "built-in voice failed", it) }.getOrDefault(false)
                val cbs = synchronized(this) { ready = ok; failed = !ok; loading = false; waiting.toList().also { waiting.clear() } }
                cbs.forEach { it(ok) }
            }
        }

        private var failed = false

        /** the samples and their rate, or null when there's nothing to say */
        fun speak(text: String, rate: Float): Pair<FloatArray, Int>? {
            val t = tts ?: return null
            val ph = runCatching { piperPhonemizeText(text, "ru") }.getOrNull() ?: return null
            val sentences = try { Array(ph.numSentences) { ph.getPhonemes(it) } } finally { ph.close() }
            if (sentences.isEmpty()) return null
            val audio = t.generateWithConfig("", GenerationConfig(speed = rate, phonemeCodepoints = sentences))
            if (audio.samples.isEmpty()) return null
            return audio.samples to audio.sampleRate
        }
    }

    companion object { private const val TAG = "Speaker" }
}
