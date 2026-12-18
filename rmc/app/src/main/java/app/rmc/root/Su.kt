package app.rmc.root

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class SuResult(val code: Int, val out: ByteArray, val err: String) {
    val ok get() = code == 0
    val text get() = String(out)
}

enum class RootStatus { UNKNOWN, NO_SU, DENIED, READY }

/** one-shot root commands through magisk's su. all blocking: call off the main thread. */
object Su {
    @Volatile var status = RootStatus.UNKNOWN
        private set

    fun check(): RootStatus {
        val r = exec("id -u", 30)
        status = when {
            r.code == -2 -> RootStatus.NO_SU
            r.ok && r.text.trim() == "0" -> RootStatus.READY
            else -> RootStatus.DENIED
        }
        return status
    }

    /** code -2 = no su binary, -1 = timeout */
    fun exec(cmd: String, timeoutSec: Long = 60): SuResult {
        val p = try {
            ProcessBuilder("su", "-c", cmd).start()
        } catch (t: Throwable) {
            return SuResult(-2, ByteArray(0), "no su: ${t.message}")
        }
        var out = ByteArray(0)
        var err = ""
        val t1 = thread { out = p.inputStream.drain() }
        val t2 = thread { err = String(p.errorStream.drain()) }
        try { p.outputStream.close() } catch (_: Throwable) {}
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            t1.join(1000); t2.join(1000)
            return SuResult(-1, out, "timed out")
        }
        t1.join(); t2.join()
        return SuResult(p.exitValue(), out, err)
    }

    fun text(cmd: String, timeoutSec: Long = 60): String = exec(cmd, timeoutSec).text

    /** single-quotes a path for sh */
    fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"
}

/** never throws: a killed process closes the pipe under the reader */
fun InputStream.drain(): ByteArray {
    val bo = ByteArrayOutputStream()
    try { copyTo(bo) } catch (_: Throwable) {}
    return bo.toByteArray()
}

/**
 * a su shell that stays open, so a command costs a pipe write instead of a fork + su handshake.
 * used for the death tap (latency matters) and for screen polling.
 */
class RootShell {
    private val proc: Process = ProcessBuilder("su").start()
    private val stdin: OutputStream = proc.outputStream
    val stdout: InputStream = proc.inputStream

    init {
        // stderr is never interesting here, just keep the pipe from filling up
        thread(isDaemon = true, name = "rmc-su-err") { proc.errorStream.drain() }
    }

    @Synchronized
    fun send(cmd: String) {
        stdin.write((cmd + "\n").toByteArray())
        stdin.flush()
    }

    /** reads exactly [len] bytes into buf[start..] */
    fun readFully(buf: ByteArray, len: Int = buf.size, start: Int = 0): Boolean {
        var off = start
        val end = start + len
        while (off < end) {
            val n = stdout.read(buf, off, end - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    /** runs [cmd] and returns its text output, using an end marker */
    @Synchronized
    fun call(cmd: String): String {
        val mark = "__rmc_end_${System.nanoTime()}__"
        send("$cmd; echo $mark")
        val sb = StringBuilder()
        val line = ByteArrayOutputStream()
        while (true) {
            val c = stdout.read()
            if (c < 0) break
            if (c == '\n'.code) {
                val s = line.toString()
                line.reset()
                if (s == mark) break
                sb.append(s).append('\n')
            } else line.write(c)
        }
        return sb.toString()
    }

    val alive get() = proc.isAlive

    fun close() {
        try { send("exit") } catch (_: Throwable) {}
        try { proc.destroy() } catch (_: Throwable) {}
    }
}
