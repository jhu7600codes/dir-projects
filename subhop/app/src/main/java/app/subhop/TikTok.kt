package app.subhop

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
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
        App("com.zhiliaoapp.musically.gt", "tiktok lite"),
        App("com.tiktok.lite.go", "tiktok lite"),
    )

    const val AUTO = "auto"
    private const val PREFS = "subhop"
    private const val KEY = "open_with"

    /**
     * every tiktok on the phone. package names differ by region and version (lite especially),
     * so besides the known ones this looks for any app called tiktok, and any app that isn't a
     * browser but still takes tiktok.com links.
     */
    fun installed(ctx: Context): List<App> {
        val pm = ctx.packageManager
        val found = LinkedHashMap<String, App>()
        for (k in known) {
            try { pm.getPackageInfo(k.pkg, 0); found[k.pkg] = k } catch (e: PackageManager.NameNotFoundException) {}
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        for (ri in pm.queryIntentActivities(launcher, 0)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == ctx.packageName) continue
            val label = ri.loadLabel(pm).toString()
            if (label.contains("tiktok", true) || pkg.contains("musically") || pkg.contains("tiktok") || pkg.contains("ugc.trill")) {
                found.putIfAbsent(pkg, App(pkg, label.lowercase()))
            }
        }
        @Suppress("DEPRECATION")
        val browsers = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")), 0).map { it.activityInfo.packageName }.toSet()
        @Suppress("DEPRECATION")
        for (ri in pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tiktok.com/@tiktok")), 0)) {
            val pkg = ri.activityInfo.packageName
            if (pkg !in browsers && pkg != ctx.packageName) found.putIfAbsent(pkg, App(pkg, ri.loadLabel(pm).toString().lowercase()))
        }
        return found.values.toList()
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
        // a tiktok that doesn't take links (some lite versions): open it anyway, with the handle
        // copied so it's one paste into search
        val app = order(ctx).firstOrNull()
        val launch = app?.let { ctx.packageManager.getLaunchIntentForPackage(it.pkg) }
        if (launch != null) {
            val handle = Regex("@([A-Za-z0-9._]+)").find(url)?.groupValues?.get(1)
            val q = handle ?: Uri.parse(url).getQueryParameter("q")
            if (q != null) {
                val cm = ctx.getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("tiktok", q))
                Toast.makeText(ctx, "copied \"$q\", paste it in ${app.name} search", Toast.LENGTH_LONG).show()
            }
            ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        Toast.makeText(ctx, "tiktok isn't installed, opening the website", Toast.LENGTH_SHORT).show()
        ctx.open(url)
    }
}

fun Context.openTiktok(url: String) = TikTok.open(this, url)
