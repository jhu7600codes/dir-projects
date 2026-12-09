package app.subhop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * finds a creator's tiktok. first the links on their youtube channel (header link, description,
 * any tiktok link on the page), then their youtube handle or name as a tiktok handle.
 * only reads public pages, the same ones you'd open in a browser.
 */
class Matcher(private val http: OkHttpClient = defaultClient()) {

    suspend fun match(c: Creator): Creator = withContext(Dispatchers.IO) {
        val yt = try {
            get(channelUrl(c), desktop = true)
        } catch (e: IOException) {
            return@withContext c.copy(match = Match.ERROR)
        }
        val handle = yt?.let(Links::ytHandle) ?: c.ytHandle
        val avatar = yt?.let(Links::ytAvatar) ?: c.ytAvatar
        val title = if (c.id.startsWith("manual:")) yt?.let(Links::ytTitle) ?: c.title else c.title
        val base = c.copy(title = title, ytHandle = handle, ytAvatar = avatar)
        val text = yt?.let(Links::decodePage).orEmpty()

        // 1. links the creator put on their own channel
        val linked = Links.tiktokHandles(text).toMutableList()
        for (short in Links.tiktokShortLinks(text).take(2)) {
            resolve(short)?.let { Links.tiktokHandles(it).firstOrNull() }?.let { if (it !in linked) linked += it }
        }
        for (h in linked.take(3)) {
            return@withContext when (val r = tiktok(h)) {
                is Links.TtResult.Exists -> base.found(r.profile, Match.LINKED)
                // couldn't check, but they linked it themselves, so trust it
                Links.TtResult.Unknown -> base.copy(tiktok = h, match = Match.LINKED)
                Links.TtResult.Missing -> continue
            }
        }

        // 2. same handle or name on tiktok
        var unsure = false
        for (g in Links.guesses(handle, title)) {
            when (val r = tiktok(g)) {
                is Links.TtResult.Exists -> return@withContext base.found(r.profile, Match.GUESS)
                Links.TtResult.Unknown -> unsure = true
                Links.TtResult.Missing -> {}
            }
        }
        base.copy(match = if (unsure && yt == null) Match.ERROR else Match.NONE)
    }

    private fun Creator.found(p: TtProfile, m: Match) =
        copy(tiktok = p.handle, ttName = p.name, ttAvatar = p.avatar, ttFollowers = p.followers, match = m)

    /** looks up one tiktok profile, for handles typed by hand */
    suspend fun profile(handle: String): TtProfile? = withContext(Dispatchers.IO) {
        (tiktok(handle) as? Links.TtResult.Exists)?.profile
    }

    private suspend fun tiktok(handle: String): Links.TtResult {
        val html = try { get("https://www.tiktok.com/@$handle", desktop = false) } catch (e: IOException) { null }
        delay(250) // be gentle
        return html?.let { Links.parseTiktok(it, handle) } ?: Links.TtResult.Unknown
    }

    private fun channelUrl(c: Creator) =
        if (c.id.startsWith("UC")) "https://www.youtube.com/channel/${c.id}?hl=en" else c.ytUrl

    /** follows a vm.tiktok.com short link to where it really goes */
    private fun resolve(url: String): String? = try {
        http.newCall(Request.Builder().url(url).header("User-Agent", MOBILE_UA).build()).execute().use { it.request.url.toString() }
    } catch (e: Exception) { null }

    private fun get(url: String, desktop: Boolean): String? {
        val req = Request.Builder().url(url)
            .header("User-Agent", if (desktop) DESKTOP_UA else MOBILE_UA)
            .header("Accept-Language", "en-US,en;q=0.8")
            // skips youtube's cookie consent page in the eu
            .header("Cookie", "SOCS=CAI")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) return null
            if (!r.isSuccessful) throw IOException("http ${r.code}")
            return r.body?.string()
        }
    }

    companion object {
        const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
        const val MOBILE_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
