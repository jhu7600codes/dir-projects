package app.krala

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** keeps the last crash on disk so it can be shared on the next launch */
object CrashLog {
    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                file(context).writeText(
                    "krala ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                        "android ${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                        "thread ${thread.name} · ${java.time.Instant.now()}\n\n" + sw.toString().take(30_000)
                )
            }
            previous?.uncaughtException(thread, e)
        }
    }

    fun pending(context: Context): String? = file(context).takeIf { it.exists() }?.readText()
    fun clear(context: Context) { file(context).delete() }
}
