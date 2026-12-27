package app.inthisapp.press

import android.content.ContentValues
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.Log
import org.godotengine.godot.Godot
import org.godotengine.godot.plugin.GodotPlugin
import org.godotengine.godot.plugin.SignalInfo
import org.godotengine.godot.plugin.UsedByGodot
import java.io.File

/** everything the storybook needs from android: voices, mp4 files, a safe for keys. */
class StoryPress(godot: Godot) : GodotPlugin(godot) {
    private val narrator by lazy { Narrator(context!!) { id, ok, ms -> emitSignal("voice_done", id, ok, ms) } }
    private val safe by lazy { Safe(context!!) }
    private var video: VideoPress? = null

    override fun getPluginName() = "StoryPress"

    override fun getPluginSignals() = setOf(
        SignalInfo("voice_done", String::class.java, Boolean::class.javaObjectType, Int::class.javaObjectType),
        SignalInfo("export_done", Boolean::class.javaObjectType, String::class.java, String::class.java),
    )

    // --- when the app fell over ---

    /** what android wrote down about the last time this app stopped. slow, ask only after a crash */
    @UsedByGodot
    fun lastCrash(): String = LastCrash.read(context!!)

    // --- narration ---

    /** engine and voice names, "" lets the app choose */
    @UsedByGodot
    fun voiceStart(engine: String, en: String, ru: String) = narrator.start(engine, en, ru)

    /** the reason when there is no voice, else "" */
    @UsedByGodot
    fun voiceProblem(): String = narrator.why()

    /** the engine in use failed, wake up another. false: there is none */
    @UsedByGodot
    fun voiceNextEngine(): Boolean = narrator.nextEngine()

    /** the engines and voices of this phone as json */
    @UsedByGodot
    fun voiceList(): String = narrator.list()

    /** speaks out loud right away. "" or why not */
    @UsedByGodot
    fun voiceSay(text: String, rate: Float, pitch: Float): String = narrator.say(text, rate, pitch)

    /** opens the place where android downloads voices */
    @UsedByGodot
    fun voiceInstall() = launch(
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(narrator.engineInUse()),
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_SETTINGS),
    )

    /** "waiting", "ready" or "none" */
    @UsedByGodot
    fun voiceState(): String = narrator.state

    /** writes [text] as a wav to [path], then emits voice_done(id, ok, milliseconds) */
    @UsedByGodot
    fun speak(id: String, text: String, path: String, rate: Float, pitch: Float, again: Boolean) =
        narrator.speak(id, text, File(path), rate, pitch, again)

    @UsedByGodot
    fun voiceStop() = narrator.stop()

    // --- video. begin and frame must be called from godot's main (= gl) thread ---

    /** clips: json list of {path, start_ms, gain, loop, fade_ms}. returns "" or what went wrong */
    @UsedByGodot
    fun exportBegin(width: Int, height: Int, fps: Int, totalMs: Int, clips: String): String {
        video?.cancel()
        val file = File(context!!.cacheDir, "export.mp4")
        return try {
            video = VideoPress(file, width, height, fps, totalMs, clips)
            ""
        } catch (e: Throwable) {
            Log.e(TAG, "export begin", e)
            video = null
            "could not start the video encoder: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    /** true: send texture ids with exportTexture. false: send pixels with exportPixels */
    @UsedByGodot
    fun exportTakesTextures() = video?.sharesTextures ?: false

    @UsedByGodot
    fun exportTexture(texture: Int, frame: Int): String = guarded { it.drawTexture(texture, frame) }

    @UsedByGodot
    fun exportPixels(rgba: ByteArray, frame: Int): String = guarded { it.drawPixels(rgba, frame) }

    private fun guarded(block: (VideoPress) -> Unit): String {
        val v = video ?: return "no export is running"
        return try {
            v.throwIfFailed()
            block(v)
            ""
        } catch (e: Throwable) {
            Log.e(TAG, "export frame", e)
            v.cancel()
            video = null
            e.message ?: e.javaClass.simpleName
        }
    }

    /** closes the file and moves it to the gallery, then emits export_done(ok, uri, message) */
    @UsedByGodot
    fun exportFinish(title: String) {
        val v = video ?: return
        video = null
        v.endOfFrames()
        Thread {
            try {
                val file = v.finish()
                val uri = toGallery(file, title)
                file.delete()
                emitSignal("export_done", true, uri.toString(), "")
            } catch (e: Throwable) {
                Log.e(TAG, "export finish", e)
                v.cancel()
                emitSignal("export_done", false, "", e.message ?: e.javaClass.simpleName)
            }
        }.start()
    }

    @UsedByGodot
    fun exportCancel() {
        video?.cancel()
        video = null
    }

    private fun toGallery(file: File, title: String): Uri {
        val clean = title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(60).ifEmpty { "story" }
        val name = "$clean ${System.currentTimeMillis() / 1000}.mp4"
        val resolver = context!!.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/inthisapp")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("the gallery did not accept the video")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    @UsedByGodot
    fun openVideo(uri: String) = launch(
        Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "video/mp4")
    )

    @UsedByGodot
    fun shareVideo(uri: String) = launch(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null
        )
    )

    /** opens the first one that the phone knows */
    private fun launch(vararg intents: Intent) {
        runOnUiThread {
            intents.any { intent ->
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { activity!!.startActivity(intent) }.onFailure { Log.w(TAG, "open", it) }.isSuccess
            }
        }
    }

    // --- keys and network ---

    @UsedByGodot
    fun secretSet(name: String, value: String): Boolean = safe.set(name, value)

    @UsedByGodot
    fun secretGet(name: String): String = safe.get(name)

    /** changes whenever the phone switches between wifi, mobile and vpn */
    @UsedByGodot
    fun networkKey(): String {
        val cm = context?.getSystemService(ConnectivityManager::class.java) ?: return "none"
        val vpn = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ?: false
        return "${cm.activeNetwork}/$vpn"
    }

    override fun onMainDestroy() {
        video?.cancel()
        narrator.shutdown()
    }

    companion object { const val TAG = "StoryPress" }
}
