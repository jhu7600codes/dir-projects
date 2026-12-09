package app.subhop

import java.net.URLDecoder

/** pure text helpers for pulling handles out of youtube and tiktok pages. no network here. */
object Links {
    private val TT_HANDLE = Regex("""(?i)tiktok\.com/@([a-z0-9._]{2,24})""")
    private val TT_SHORT = Regex("""(?i)https?://(?:vm|vt)\.tiktok\.com/[A-Za-z0-9]+""")
    private val REDIRECT_Q = Regex("""[?&]q=([^"&\\\s]+)""")
    private val YT_HANDLE = Regex(""""vanityChannelUrl":"https?://www\.youtube\.com/@([^"]+)"""")
    private val YT_AVATAR = Regex(""""channelMetadataRenderer":\{.*?"avatar":\{"thumbnails":\[\{"url":"([^"]+)"""")
    private val TT_USER = Regex(""""uniqueId":"([^"]+)","nickname":"((?:[^"\\]|\\.)*)"""")
    private val TT_AVATAR = Regex(""""avatarThumb":"([^"]+)"""")
    private val TT_FOLLOWERS = Regex(""""followerCount":(\d+)""")
    private val TT_STATUS = Regex(""""webapp\.user-detail":\{"statusCode":(\d+)""")

    /** unescapes the json bits youtube puts in its html and adds the targets of its redirect links */
    fun decodePage(html: String): String {
        val s = unescape(html)
        val extra = REDIRECT_Q.findAll(s).mapNotNull { runCatching { URLDecoder.decode(it.groupValues[1], "UTF-8") }.getOrNull() }
        return s + "\n" + extra.joinToString("\n")
    }

    fun unescape(s: String) = s.replace("\\u0026", "&").replace("\\u002F", "/").replace("\\/", "/").replace("\\u003d", "=")

    /** tiktok handles linked anywhere in the text, most mentioned first */
    fun tiktokHandles(text: String): List<String> =
        TT_HANDLE.findAll(text).map { it.groupValues[1].trimEnd('.').lowercase() }
            .filter { it.length >= 2 }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    fun tiktokShortLinks(text: String): List<String> = TT_SHORT.findAll(text).map { it.value }.distinct().toList()

    fun ytHandle(html: String): String? =
        YT_HANDLE.find(html)?.groupValues?.get(1)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }

    private val YT_TITLE = Regex(""""channelMetadataRenderer":\{"title":"((?:[^"\\]|\\.)*)"""")
    fun ytTitle(html: String): String? = YT_TITLE.find(html)?.groupValues?.get(1)?.let(::unescape)?.ifBlank { null }

    /** a youtube link or @handle typed by hand, as a creator. null if it doesn't look like one */
    fun manualCreator(input: String): Creator? {
        val s = input.trim()
        Regex("""(?i)youtube\.com/channel/(UC[A-Za-z0-9_-]{22})""").find(s)?.let {
            val id = it.groupValues[1]
            return Creator(id, id, "https://www.youtube.com/channel/$id")
        }
        val h = Regex("""(?i)(?:youtube\.com/)?@([A-Za-z0-9._-]{3,30})""").find(s)?.groupValues?.get(1)
            ?: s.takeIf { Regex("[A-Za-z0-9._-]{3,30}").matches(it) }
            ?: return null
        return Creator("manual:@${h.lowercase()}", h, "https://www.youtube.com/@$h", ytHandle = h)
    }

    fun ytAvatar(html: String): String? = YT_AVATAR.find(html)?.groupValues?.get(1)?.let(::unescape)

    /** tiktok handles we can try when a creator doesn't link one: their youtube handle and their name */
    fun guesses(ytHandle: String?, title: String): List<String> {
        val out = mutableListOf<String>()
        ytHandle?.lowercase()?.let { h ->
            out += h.replace("-", "_")
            out += h.replace("-", "")
            out += h.replace("-", ".")
        }
        out += title.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }
        return out.map { it.trim('.') }.filter { it.length in 2..24 }.distinct().take(3)
    }

    sealed interface TtResult {
        data class Exists(val profile: TtProfile) : TtResult
        data object Missing : TtResult
        data object Unknown : TtResult
    }

    fun parseTiktok(html: String, handle: String): TtResult {
        val user = TT_USER.findAll(html).firstOrNull { it.groupValues[1].equals(handle, true) }
        if (user != null) {
            val after = html.substring(user.range.first)
            return TtResult.Exists(
                TtProfile(
                    handle = user.groupValues[1],
                    name = unescape(user.groupValues[2]).ifBlank { null },
                    avatar = TT_AVATAR.find(after)?.groupValues?.get(1)?.let(::unescape),
                    followers = TT_FOLLOWERS.find(after)?.groupValues?.get(1)?.toLongOrNull(),
                )
            )
        }
        val status = TT_STATUS.find(html)?.groupValues?.get(1)?.toIntOrNull()
        // 10222 = private account (still followable), 10221 = no such user, 10202 = banned
        return when {
            status == 10222 -> TtResult.Exists(TtProfile(handle.lowercase(), null, null, null))
            status != null && status != 0 -> TtResult.Missing
            else -> TtResult.Unknown
        }
    }

    /** letters and digits only, for "is this the same name" checks */
    fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
}
