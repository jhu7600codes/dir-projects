package com.deragade.desktop

import com.deragade.game.AudioOut
import com.deragade.game.logic.Files
import com.deragade.game.logic.Store
import java.io.File
import java.util.Properties
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/** ~/.local/share/deragade, or $XDG_DATA_HOME/deragade */
val dataDir: File = (System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }?.let { File(it) }
    ?: File(System.getProperty("user.home"), ".local/share")).resolve("deragade").apply { mkdirs() }

/** settings + progress in a properties file, written on every change (it's tiny) */
class PropsStore(private val file: File) : Store {
    private val p = Properties().apply { if (file.exists()) file.inputStream().use { load(it) } }
    private fun save() = file.outputStream().use { p.store(it, "deragade") }
    override fun getLong(k: String, def: Long) = p.getProperty(k)?.toLongOrNull() ?: def
    override fun putLong(k: String, v: Long) { p.setProperty(k, v.toString()); save() }
    override fun getBool(k: String, def: Boolean) = p.getProperty(k)?.toBooleanStrictOrNull() ?: def
    override fun putBool(k: String, v: Boolean) { p.setProperty(k, v.toString()); save() }
    override fun getString(k: String, def: String): String = p.getProperty(k) ?: def
    override fun putString(k: String, v: String) { p.setProperty(k, v); save() }
}

class DirFiles(private val root: File) : Files {
    private fun dir(d: String) = File(root, d).apply { mkdirs() }
    private fun safe(n: String) = n.replace(Regex("[^a-zA-Z0-9_.-]"), "_")
    override fun list(dir: String) = dir(dir).list()?.sorted() ?: emptyList()
    override fun read(dir: String, name: String) = File(dir(dir), safe(name)).takeIf { it.exists() }?.readText()
    override fun write(dir: String, name: String, text: String) { File(dir(dir), safe(name)).writeText(text) }
    override fun delete(dir: String, name: String) { File(dir(dir), safe(name)).delete() }
}

/** javax.sound output. falls back to a silent clock if there's no sound device. */
class JavaSoundOut : AudioOut {
    override val sampleRate = 44100
    private val line: SourceDataLine? = try {
        val fmt = AudioFormat(sampleRate.toFloat(), 16, 1, true, false)
        AudioSystem.getSourceDataLine(fmt).apply { open(fmt, 256 * 2 * 8) }
    } catch (e: Exception) {
        System.err.println("deragade: no audio device (${e.message}), running silent")
        null
    }
    private var bytes = ByteArray(0)
    @Volatile private var run = false

    // silent fallback: frames advance with wall time
    private var silentFrames = 0L
    private var silentWritten = 0L
    private var silentLast = 0L

    override fun write(buf: ShortArray, n: Int): Int {
        val l = line
        if (l == null) {
            while (!run) Thread.sleep(5)
            silentWritten += n
            // keep at most ~50ms queued, like a real sound card would
            while (silentWritten - playedFrames() > sampleRate / 20) Thread.sleep(2)
            return n
        }
        if (bytes.size < n * 2) bytes = ByteArray(n * 2)
        for (i in 0 until n) { val v = buf[i].toInt(); bytes[i * 2] = v.toByte(); bytes[i * 2 + 1] = (v shr 8).toByte() }
        return l.write(bytes, 0, n * 2) / 2
    }

    @Synchronized override fun playedFrames(): Long {
        val l = line ?: run {
            val now = System.nanoTime()
            if (run && silentLast != 0L) silentFrames += (now - silentLast) * sampleRate / 1_000_000_000
            silentLast = now
            return silentFrames
        }
        return l.longFramePosition
    }

    override val playing get() = run
    override fun start() { run = true; silentLast = System.nanoTime(); line?.start() }
    override fun pause() { run = false; line?.stop() }
    override fun resume() { run = true; silentLast = System.nanoTime(); line?.start() }
    override fun release() { run = false; line?.close() }
}
