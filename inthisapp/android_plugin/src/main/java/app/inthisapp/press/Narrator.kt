package app.inthisapp.press

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * krala's Speaker, taught to write wav files: google's engine when the phone has it, krala's way of
 * choosing a language, and a plain reason from [why] when there is no voice.
 */
class Narrator(private val context: Context, private val done: (String, Boolean, Int) -> Unit) {
    @Volatile var state = "waiting"
        private set
    /** why it can't speak, "" when all is well */
    @Volatile private var problem = ""
    private var tts: TextToSpeech? = null
    private var asked: String? = null
    private var engine: String? = null
    private var voiceEn = ""
    private var voiceRu = ""
    private var round = 0
    private val tried = mutableSetOf<String>()
    private val files = ConcurrentHashMap<String, File>()

    /** empty strings mean: choose for me */
    fun start(wantedEngine: String, en: String, ru: String) {
        voiceEn = en
        voiceRu = ru
        if (tts != null && state != "none" && asked == wantedEngine) return
        asked = wantedEngine
        tried.clear()
        // no choice made: google's engine if it's on the phone, else the system default
        open(wantedEngine.ifEmpty { if (hasGoogle()) GOOGLE else null })
    }

    /** this engine says nothing: wake up another one. false when there is none left */
    fun nextEngine(): Boolean {
        val t = tts ?: return false
        tried += engine ?: t.defaultEngine ?: ""
        val other = runCatching { t.engines }.getOrNull().orEmpty().map { it.name }.firstOrNull { it !in tried }
            ?: return false
        Log.w(StoryPress.TAG, "voice engine $tried failed, trying $other")
        open(other)
        return true
    }

    private fun open(name: String?) {
        shutdown()
        files.clear()
        engine = name
        state = "waiting"
        problem = ""
        val mine = ++round
        val ready = TextToSpeech.OnInitListener { status ->
            if (mine == round) {
                if (status != TextToSpeech.SUCCESS) problem = "no text to speech engine works on this phone"
                state = if (status == TextToSpeech.SUCCESS) "ready" else "none"
            }
        }
        try {
            val app = context.applicationContext
            tts = (if (engine != null) TextToSpeech(app, ready, engine) else TextToSpeech(app, ready))
                .apply { setOnUtteranceProgressListener(listener) }
        } catch (e: Throwable) {
            Log.e(StoryPress.TAG, "voice start", e)
            problem = "text to speech did not start: ${e.message}"
            state = "none"
        }
    }

    /** the reason, also when the engine keeps it to itself */
    fun why(): String = problem.ifEmpty {
        val t = tts
        if (t == null || state != "ready" || voices(t).isEmpty() || voices(t).any { installed(it) }) ""
        else "the voice engine has no voice downloaded yet"
    }

    private fun hasGoogle() = runCatching { context.packageManager.getPackageInfo(GOOGLE, 0) }.isSuccess

    /** [again]: the normal voice failed, take any other one that is really on the phone */
    fun speak(id: String, text: String, file: File, rate: Float, pitch: Float, again: Boolean) {
        val t = tts
        if (t == null || state != "ready") return done(id, false, 0)
        files[id] = file
        try {
            problem = ""
            file.parentFile?.mkdirs()
            if (again && !otherVoice(t)) return finish(id, false)
            prepare(t, text, rate, pitch, again)
            if (t.synthesizeToFile(text, Bundle(), file, id) != TextToSpeech.SUCCESS) {
                if (problem.isEmpty()) problem = "the voice engine does not answer"
                finish(id, false)
            }
        } catch (e: Throwable) {
            Log.e(StoryPress.TAG, "speak", e)
            problem = "the voice failed: ${e.message}"
            finish(id, false)
        }
    }

    /** out loud, right now. returns the reason when it can't */
    fun say(text: String, rate: Float, pitch: Float): String {
        val t = tts
        if (t == null || state != "ready") return problem.ifEmpty { "the voice is still waking up" }
        return try {
            problem = ""
            prepare(t, text, rate, pitch, false)
            val ok = t.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "live") == TextToSpeech.SUCCESS
            if (ok) problem else problem.ifEmpty { "the voice engine does not answer" }
        } catch (e: Throwable) {
            Log.e(StoryPress.TAG, "say", e)
            "the voice failed: ${e.message}"
        }
    }

    private fun prepare(t: TextToSpeech, text: String, rate: Float, pitch: Float, again: Boolean) {
        val russian = text.count { it in '\u0400'..'\u04FF' } * 2 > text.count { it.isLetter() }
        chooseVoice(t, if (russian) Locale("ru", "RU") else Locale.US, if (russian) voiceRu else voiceEn, again)
        t.setSpeechRate(rate)
        t.setPitch(pitch)
    }

    private fun chooseVoice(t: TextToSpeech, locale: Locale, wanted: String, again: Boolean) {
        if (again) return
        if (wanted.isNotEmpty()) {
            voices(t).firstOrNull { it.name == wanted && installed(it) }?.let { t.voice = it; return }
        } else if (t.voice?.locale?.language == locale.language && installed(t.voice)) return
        // no data for that language: the phone's default voice is better than silence
        if (language(t, locale) || language(t, Locale.getDefault()) || language(t, Locale.US)) return
        problem = "no voice is installed for ${locale.getDisplayLanguage(Locale.US)}"
    }

    /** krala never needed this: another voice of the same language that works without internet */
    private fun otherVoice(t: TextToSpeech): Boolean {
        val now = t.voice ?: return false
        val other = voices(t).filter { it.locale.language == now.locale.language && installed(it) && it.name != now.name }
            .filter { !it.isNetworkConnectionRequired }.maxByOrNull { it.quality } ?: return false
        t.voice = other
        return true
    }

    private fun language(t: TextToSpeech, l: Locale) = runCatching { t.setLanguage(l) >= 0 }.getOrDefault(false)

    private fun voices(t: TextToSpeech): Collection<Voice> = runCatching { t.voices }.getOrNull().orEmpty()

    private fun installed(v: Voice?) = v != null && v.features?.any { it.equals("notInstalled", true) } != true

    /** json for the settings page: {engine, engines: {id: name}, voices: [{name, language, installed, network}]} */
    fun list(): String {
        val out = JSONObject().put("engine", engine ?: tts?.defaultEngine ?: "")
        val engines = JSONObject()
        val voices = JSONArray()
        tts?.let { t ->
            runCatching { t.engines }.getOrNull().orEmpty().forEach { engines.put(it.name, it.label) }
            if (hasGoogle() && !engines.has(GOOGLE)) engines.put(GOOGLE, "google")
            if (state == "ready") voices(t).filter { it.locale.language in setOf("en", "ru") }
                .sortedWith(compareBy({ !installed(it) }, { it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))
                .forEach {
                    voices.put(JSONObject().put("name", it.name).put("language", it.locale.language)
                        .put("installed", installed(it)).put("network", it.isNetworkConnectionRequired))
                }
        }
        return out.put("engines", engines).put("voices", voices).toString()
    }

    fun engineInUse() = engine

    // some engines call back without an id
    private fun finish(id: String?, ok: Boolean) {
        val file = files.remove(id ?: return) ?: return
        val ms = if (!ok) 0 else runCatching {
            Wav.load(file).trimmed().also { it.save(file) }.ms
        }.onFailure {
            Log.e(StoryPress.TAG, "voice file", it)
            problem = "the voice engine made a file this app can't read (${it.message})"
        }.getOrDefault(0)
        done(id, ms > 0, ms)
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String?) {}
        override fun onDone(id: String?) = finish(id, true)
        @Deprecated("old api") override fun onError(id: String?) = finish(id, false)
        override fun onError(id: String?, code: Int) {
            Log.w(StoryPress.TAG, "voice error $code")
            problem = when (code) {
                TextToSpeech.ERROR_NOT_INSTALLED_YET -> "the voice is still downloading, try again in a minute"
                TextToSpeech.ERROR_NETWORK, TextToSpeech.ERROR_NETWORK_TIMEOUT -> "the voice needs internet"
                else -> "text to speech failed (error $code)"
            }
            finish(id, false)
        }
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

    private companion object { const val GOOGLE = "com.google.android.tts" }
}
