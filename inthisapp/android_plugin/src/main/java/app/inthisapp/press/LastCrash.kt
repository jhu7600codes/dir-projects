package app.inthisapp.press

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Process

/** collects what the phone still knows about the last crash: how it ended, and the app's own log */
object LastCrash {
    private val why = mapOf(
        ApplicationExitInfo.REASON_CRASH to "java crash",
        ApplicationExitInfo.REASON_CRASH_NATIVE to "native crash",
        ApplicationExitInfo.REASON_ANR to "did not answer",
        ApplicationExitInfo.REASON_LOW_MEMORY to "out of memory",
        ApplicationExitInfo.REASON_SIGNALED to "killed by a signal",
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE to "could not start",
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE to "used too much",
        ApplicationExitInfo.REASON_USER_REQUESTED to "closed by the user",
        ApplicationExitInfo.REASON_EXIT_SELF to "closed itself",
    )

    fun read(context: Context): String {
        val out = StringBuilder("${Build.MODEL}, android ${Build.VERSION.RELEASE}\n")
        var pid = 0
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val manager = context.getSystemService(ActivityManager::class.java)
            manager.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()?.let {
                pid = it.pid
                out.append("${why[it.reason] ?: "reason ${it.reason}"}, status ${it.status}, ")
                out.append("${it.rss / 1024} mb, ${it.description ?: ""}\n")
            }
        }.onFailure { out.append("no exit info: $it\n") }
        out.append(log(pid))
        return out.toString()
    }

    /** an app may read its own log lines without asking, also those from before it was restarted */
    private fun log(pid: Int): String = runCatching {
        val tool = ProcessBuilder("logcat", "-d", "-b", "main,crash", "-v", "threadtime", "-t", "3000")
            .redirectErrorStream(true).start()
        val lines = tool.inputStream.bufferedReader().readLines()
        val now = " ${Process.myPid()} "
        val old = lines.filter { !it.contains(now) }
        // the crash itself is written by a helper process with another number
        val crash = old.filter { Regex(" (DEBUG|AndroidRuntime|libc) *:").containsMatchIn(it) }
        val before = old.filter { (pid == 0 || it.contains(" $pid ")) && it !in crash }
        (listOf("--- crash") + crash.takeLast(90) + listOf("--- before it") + before.takeLast(60))
            .joinToString("\n") { it.take(240) }
    }.getOrElse { "no log: $it" }
}
