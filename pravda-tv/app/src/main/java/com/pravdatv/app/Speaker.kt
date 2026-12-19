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
import java.io.File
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
        VoiceLog.init(app)
        Voice.load(app) { ok -> if (!ok) main.post { startSystemVoice() } }
    }

    /** says [text], replacing whatever was being said; [onDone] on the main thread when finished (or at once when there's no voice) */
    fun say(text: String, pitch: Float = 1f, rate: Float = 1f, onDone: () -> Unit = {}) {
        // the caps name gets spelled out letter by letter otherwise
        @Suppress("NAME_SHADOWING") val text = text.replace("ПРАВДА ТВ", "Правда ТВ")
        stop()
        val my = turn.get()
        // while denis is still loading the job just waits behind the loading on his thread
        VoiceLog.add("сказать «${text.take(30)}» через " + when { Voice.ready -> "denis"; Voice.loading -> "denis (ещё грузится)"; systemReady -> "голос устройства"; else -> "никак (тишина)" })
        if (Voice.ready || Voice.loading) Voice.worker.execute {
                if (!Voice.ready) { main.post { if (turn.get() == my) other(text, pitch, rate, onDone) }; return@execute }
                try {
                    if (turn.get() != my) return@execute
                    val audio = Voice.speak(text, rate)
                    if (turn.get() != my) return@execute
                    if (audio == null) VoiceLog.add("denis ничего не сгенерировал")
                    else play(audio.first, audio.second, my)
                } catch (e: Throwable) {
                    VoiceLog.err("denis сломался", e)
                    // never let the voice take the app down: drop to the device's voice from now on
                    Log.w(TAG, "built-in voice broke", e)
                    Voice.ready = false
                    main.post { startSystemVoice() }
                }
                main.post { if (turn.get() == my) onDone() }
            }
        else other(text, pitch, rate, onDone)
    }

    /** the device's voice, or silence */
    private fun other(text: String, pitch: Float, rate: Float, onDone: () -> Unit) {
        when {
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
        // the buffer is in bytes and must hold whole frames (4 bytes each for mono float)
        val bytes = maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), rate / 4 * 4) / 4 * 4
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: Throwable) {
            VoiceLog.err("звук не открылся", e)
            return
        }
        track = t
        try {
            t.play()
            VoiceLog.add("играю ${"%.1f".format(samples.size / rate.toFloat())} с")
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
        } catch (e: Throwable) {
            VoiceLog.err("звук не играет", e)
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
        VoiceLog.add("пробую голос устройства")
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val r = tts.setLanguage(Locale("ru", "RU"))
                systemReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
                VoiceLog.add("голос устройства: ${tts.defaultEngine}, русский " + if (systemReady) "есть" else "нет ($r)")
            } else VoiceLog.add("голоса на устройстве нет ($status)")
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
        @Volatile var loading = false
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
                val ok = try {
                    // a crash inside the native voice can't be caught, so a marker file is left while
                    // it works: still there at the next start means it took the app down, never again
                    val marker = File(context.filesDir, "voice-busy")
                    VoiceLog.add("denis грузится")
                    val t0 = System.currentTimeMillis()
                    if (marker.exists()) {
                        VoiceLog.add("denis упал в прошлый раз, пропускаю (в настройках можно попробовать снова)")
                        false
                    } else {
                        busy = marker
                        guarded {
                            val data = espeakData(context)
                            val init = piperPhonemizeInitialize(data)
                            VoiceLog.add("espeak: $init (${File(data).list()?.size} файлов)")
                            check(init > 0) { "espeak-ng didn't start" }
                            tts = OfflineTts(
                                context.assets,
                                OfflineTtsConfig(
                                    model = OfflineTtsModelConfig(
                                        vits = OfflineTtsVitsModelConfig(model = "tts/denis.onnx", tokens = "tts/tokens.txt"),
                                        numThreads = 2,
                                    ),
                                ),
                            )
                            // one short word through the whole chain, so a bad voice shows up now and not mid-news
                            val test = checkNotNull(speak("да", 1f)) { "the voice said nothing" }
                            VoiceLog.add("denis готов за ${System.currentTimeMillis() - t0} мс, тест: ${test.first.size} сэмплов")
                        }
                        true
                    }
                } catch (e: Throwable) {
                    VoiceLog.err("denis не загрузился", e)
                    false
                }
                val cbs = synchronized(this) { ready = ok; failed = !ok; loading = false; waiting.toList().also { waiting.clear() } }
                cbs.forEach { it(ok) }
            }
        }

        private var busy: File? = null

        /** runs [block] with the crash marker down */
        fun <T> guarded(block: () -> T): T {
            val m = busy
            m?.writeText("1")
            try { return block() } finally { m?.delete() }
        }

        /**
         * espeak-ng's data (only what russian needs) copied out of the apk once, into a fresh folder that's
         * renamed into place when complete, so a half-copied one is never used
         */
        private fun espeakData(context: Context): String {
            val dir = File(context.filesDir, "espeak-ru-1")
            if (File(dir, "ok").exists()) return dir.absolutePath
            val tmp = File(context.filesDir, "espeak-ru-tmp")
            tmp.deleteRecursively()
            fun copy(path: String) {
                val kids = context.assets.list(path).orEmpty()
                if (kids.isEmpty()) {
                    val name = path.substringAfterLast('/')
                    if (name.endsWith("_dict") && name != "ru_dict") return
                    val out = File(tmp, path.removePrefix("espeak-ng-data").trimStart('/'))
                    out.parentFile?.mkdirs()
                    context.assets.open(path).use { i -> out.outputStream().use { i.copyTo(it) } }
                } else kids.forEach { copy("$path/$it") }
            }
            copy("espeak-ng-data")
            File(tmp, "ok").writeText("1")
            dir.deleteRecursively()
            check(tmp.renameTo(dir)) { "couldn't move espeak data" }
            return dir.absolutePath
        }

        private var failed = false

        /** the samples and their rate, or null when there's nothing to say */
        fun speak(text: String, rate: Float): Pair<FloatArray, Int>? {
            val t = tts ?: return null
            val clean = text.trim()
            if (clean.isEmpty()) return null
            return guarded {
                val ph = piperPhonemizeText(clean, "ru") ?: return@guarded null
                val sentences = try { Array(ph.numSentences) { ph.getPhonemes(it) } } finally { ph.close() }
                    .filter { it.isNotEmpty() }.toTypedArray()
                if (sentences.isEmpty()) return@guarded null
                val audio = t.generateWithConfig("", GenerationConfig(speed = rate, phonemeCodepoints = sentences))
                if (audio.samples.isEmpty()) null else audio.samples to audio.sampleRate
            }
        }
    }

    companion object { private const val TAG = "Speaker" }
}

/** what the voice did, newest last, kept in a file so it survives crashes; shown in the settings */
object VoiceLog {
    private var file: File? = null
    private val lines = ArrayDeque<String>()

    fun init(context: Context): Unit = synchronized(this) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "voice-log.txt")
        file = f
        runCatching { lines.addAll(f.readLines().takeLast(MAX)) }
        add("--- запуск ---")
    }

    fun add(msg: String) {
        Log.i("VoiceLog", msg)
        synchronized(this) {
            lines += java.time.LocalTime.now().withNano(0).toString() + " " + msg
            while (lines.size > MAX) lines.removeFirst()
            runCatching { file?.writeText(lines.joinToString("\n")) }
        }
    }

    fun err(msg: String, e: Throwable) = add("$msg: ${e.javaClass.simpleName}: ${e.message}")

    fun text() = synchronized(this) { lines.joinToString("\n") }

    private const val MAX = 60
}
