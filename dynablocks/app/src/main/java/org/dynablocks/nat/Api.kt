package org.dynablocks.nat

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * tiny client for dynablocks.org's own (internal, undocumented) json api, the same
 * endpoints the website calls. everything runs on a small background pool and
 * answers on the main thread. if they change the api, screens show the error text.
 */
class Api(@Volatile var token: String) {
    companion object {
        const val BASE = "https://dynablocks.org"
        private val pool = Executors.newFixedThreadPool(4)
        private val main = Handler(Looper.getMainLooper())
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        fun gameImage(id: String, kind: String, version: Long): String? =
            if (version <= 0) null else "$BASE/api/games/${enc(id)}/image/$kind?v=$version"
    }

    class ApiError(val code: Int, message: String) : IOException(message)

    fun <T> call(work: () -> T, done: (Result<T>) -> Unit) {
        pool.execute {
            val r = runCatching(work)
            main.post { done(r) }
        }
    }

    /** raw request; returns the body text, throws ApiError with the site's error text */
    fun request(method: String, path: String, body: JSONObject? = null): String {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("Accept", "application/json")
            if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotEmpty() } ?: "request failed ($code)"
                throw ApiError(code, msg)
            }
            return text
        } finally {
            c.disconnect()
        }
    }

    fun obj(path: String) = JSONObject(request("GET", path))
    fun arr(path: String) = JSONArray(request("GET", path))

    // ------------------------------------------------------------------ calls

    /** POST /api/login {username,password} -> {token} */
    fun login(user: String, pass: String): String {
        val r = JSONObject(request("POST", "/api/login", JSONObject().put("username", user).put("password", pass)))
        return r.optString("token").ifEmpty { throw ApiError(0, "no token in the answer") }
    }

    fun me() = Me(obj("/api/me"))

    /** {recent, favorites, explore, popular, added} */
    fun home(): Map<String, List<Game>> {
        val o = obj("/api/games/home")
        return listOf("recent", "favorites", "popular", "added", "explore").associateWith { k -> Game.list(o.optJSONArray(k)) }
    }

    fun games(sort: String, page: Int, limit: Int = 30): Pair<List<Game>, Boolean> {
        val o = obj("/api/games?sort=${enc(sort)}&page=$page&limit=$limit")
        return Game.list(o.optJSONArray("items")) to (o.optJSONObject("pagination")?.optBoolean("hasNextPage") ?: false)
    }

    @Volatile private var allGames: List<Game>? = null
    /** the site searches by loading every game once and filtering; so do we (cached) */
    fun searchGames(q: String): List<Game> {
        val all = allGames ?: Game.list(obj("/api/games?all=true&sort=popular").optJSONArray("items")).also { allGames = it }
        val n = q.trim().lowercase()
        return all.filter { it.title.lowercase().contains(n) || it.owner.lowercase().contains(n) }.take(60)
    }

    fun gameTitles(ids: Collection<String>): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val t = obj("/api/games/titles?ids=${enc(ids.sorted().joinToString(","))}").optJSONObject("titles") ?: return emptyMap()
        return t.keys().asSequence().associateWith { t.optString(it) }
    }

    fun game(id: String): GameDetails = GameDetails(obj("/api/games/${enc(id)}"))

    fun sessions(gameId: String): List<Session> =
        obj("/api/user-hosted/sessions?gameId=${enc(gameId)}").optJSONArray("sessions").map { Session(it) }

    /** join a live hosted lobby; returns true if we are the host */
    fun joinSession(sessionId: String, gameId: String, code: String, myId: Long): Boolean {
        val r = JSONObject(request("POST", "/api/user-hosted/sessions/${enc(sessionId)}/join?gameId=${enc(gameId)}",
            JSONObject().put("code", code)))
        return r.optJSONObject("session")?.optLong("hostUserId") == myId
    }

    fun shop(): List<ShopItem> = arr("/api/shop/items").map { ShopItem(it) }
}

fun JSONArray?.map(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> = map().map(f)

class Game(o: JSONObject) {
    val id = o.optString("id")
    val title = o.optString("title").ifEmpty { id }
    val route = o.optString("route").ifEmpty { "/builder-games/$id" }
    val description = o.optString("description")
    val visits = o.optLong("visits")
    val players = o.optLong("players")
    val favorites = o.optLong("favorites")
    val owner = o.optString("ownerDisplayName").ifEmpty { o.optString("ownerUsername") }
    val ownerAvatar: JSONObject? = o.optJSONObject("ownerAvatar")
    val icon = Api.gameImage(id, "icon", o.optLong("iconVersion"))
    val thumb = Api.gameImage(id, "thumbnail", o.optLong("thumbnailVersion"))
    companion object { fun list(a: JSONArray?) = a.map { Game(it) } }
}

class GameDetails(o: JSONObject) {
    val game = Game(o.optJSONObject("item") ?: JSONObject())
    val servers = o.optJSONArray("servers").map { PlatformServer(it) }
    val recommendations = Game.list(o.optJSONArray("recommendations"))
}

class PlatformServer(o: JSONObject) {
    val id = o.optString("id")
    val name = o.optString("name")
    val players = o.optJSONArray("players").map { it.optString("username") }
}

class Session(o: JSONObject) {
    val id = o.optString("id")
    val name = o.optString("name").ifEmpty { "server" }
    val playerCount = o.optInt("playerCount")
    val maxPlayers = o.optInt("maxPlayers", 8)
    val offline = o.optBoolean("offline")
    val hostName = o.optString("hostName")
    val privacy = o.optString("privacy", "public")
    val players = o.optJSONArray("players").map { it.optString("username") }
}

class Friend(o: JSONObject) {
    val id = o.optLong("id")
    val username = o.optString("username")
    val status = o.optString("status")   // in-game, online, offline
    val gameId = o.optString("gameId")
    val avatar: JSONObject? = o.optJSONObject("avatar")
    val rank get() = when (status) { "in-game" -> 0; "online" -> 1; else -> 2 }
}

class Me(o: JSONObject) {
    val id = o.optLong("id")
    val username = o.optString("username")
    val displayName = o.optString("displayName").ifEmpty { username }
    val bucks: Long = listOf("dynabucks", "dynaBucks", "bucks", "balance", "coins").firstNotNullOfOrNull { k ->
        if (o.has(k) && !o.isNull(k)) o.optLong(k) else null } ?: -1
    val avatar: JSONObject? = o.optJSONObject("avatar")
    val friends = o.optJSONArray("friends").map { Friend(it) }.sortedBy { it.rank }
}

class ShopItem(o: JSONObject) {
    val id = o.optString("id")
    val name = o.optString("name")
    val category = o.optString("category")
    val color = o.optString("color")
    val price = o.optLong("currentPrice", o.optLong("price"))
    val offsale = o.optBoolean("isOffsale")
    val limited = o.optBoolean("isLimited")
}
