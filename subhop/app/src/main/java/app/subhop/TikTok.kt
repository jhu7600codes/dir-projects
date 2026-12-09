package app.subhop

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast

/** opens tiktok links straight in the tiktok app (or tiktok lite) instead of the browser */
object TikTok {
    data class App(val pkg: String, val name: String)

    /** every tiktok build we know. regional ones share the name */
    val known = listOf(
        App("com.zhiliaoapp.musically", "tiktok"),
        App("com.ss.android.ugc.trill", "tiktok"),
        App("com.zhiliaoapp.musically.go", "tiktok lite"),
        App("com.tiktok.lite.go", "tiktok lite"),
    )

    const val AUTO = "auto"
    private const val PREFS = "subhop"
    private const val KEY = "open_with"

    fun installed(ctx: Context): List<App> = known.filter {
        try {
            ctx.packageManager.getPackageInfo(it.pkg, 0); true
        } catch (e: PackageManager.NameNotFoundException) { false }
    }

    fun choice(ctx: Context): String = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, AUTO) ?: AUTO
    fun setChoice(ctx: Context, pkg: String) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, pkg).apply()

    /** the apps to try, the one you picked first */
    private fun order(ctx: Context): List<App> {
        val apps = installed(ctx)
        val pick = choice(ctx)
        return apps.sortedBy { if (it.pkg == pick) 0 else 1 }
    }

    fun open(ctx: Context, url: String) {
        val uri = Uri.parse(url)
        for (app in order(ctx)) {
            // the tiktok apps handle tiktok.com links themselves, pointing the link at them skips the browser
            val intent = Intent(Intent.ACTION_VIEW, uri).setPackage(app.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                ctx.startActivity(intent)
                return
            } catch (e: ActivityNotFoundException) { /* this build doesn't take links, try the next one */ }
            catch (e: SecurityException) {}
        }
        Toast.makeText(ctx, "tiktok isn't installed, opening the website", Toast.LENGTH_SHORT).show()
        ctx.open(url)
    }
}

fun Context.openTiktok(url: String) = TikTok.open(this, url)
