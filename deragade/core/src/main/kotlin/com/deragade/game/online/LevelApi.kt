package com.deragade.game.online

import com.deragade.game.editor.CustomLevel
import com.deragade.game.editor.Json
import com.deragade.game.editor.d
import com.deragade.game.editor.i
import com.deragade.game.editor.s
import com.deragade.game.logic.Store
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors

/** one row in the online browser */
class OnlineLevel(val id: String, val name: String, val creator: String, val bpm: Double, val bars: Int,
                  val style: String, val color: Int, val plays: Int, var likes: Int)

/**
 * talks to the deragade functions on supabase (krala project, own schema). plain https,
 * runs on a background thread, results come back through callbacks on that thread.
 * the publishable key is meant to be in apps; the database only lets it call these functions.
 */
class LevelApi(private val store: Store, private val base: String = BASE, private val key: String = KEY) {
    companion object {
        const val BASE = "https://xapllhxqppdaeprsyfix.supabase.co/rest/v1/rpc/"
        const val KEY = "sb_publishable_x4gytLbwd9aXbagPRrJT7Q_-D3B8YUI"
    }

    private val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "deragade-net").apply { isDaemon = true } }
    private val rnd = SecureRandom()

    private fun randomHex(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** random per-install id, so likes and upload limits work without accounts */
    val device: String get() = store.getString("device_id", "").ifEmpty { randomHex(16).also { store.putString("device_id", it) } }
    var creatorName: String
        get() = store.getString("creator_name", "")
        set(v) = store.putString("creator_name", v.trim().take(20))

    private fun tokenFor(onlineId: String) = store.getString("tok_$onlineId", "")

    /** build the http body for a call. pulled out so tests can check it without network */
    fun body(args: Map<String, Any?>) = Json.write(args)

    private fun call(fn: String, args: Map<String, Any?>): Any? {
        val c = URL(base + fn).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 8000
        c.readTimeout = 12000
        c.doOutput = true
        c.setRequestProperty("apikey", key)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body(args).toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() } ?: ""
        if (code !in 200..299) {
            val msg = runCatching { (Json.parse(text) as Map<*, *>)["message"] as? String }.getOrNull()
            throw RuntimeException(msg ?: "server said $code")
        }
        return if (text.isBlank()) null else Json.parse(text)
    }

    private fun <T> async(work: () -> T, done: (Result<T>) -> Unit) {
        pool.execute { done(runCatching(work)) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun rows(v: Any?) = (v as? List<Any?> ?: emptyList()).mapNotNull { r ->
        (r as? Map<String, Any?>)?.let {
            OnlineLevel(it.s("id", ""), it.s("name", "?"), it.s("creator", "?"), it.d("bpm", 130.0), it.i("bars", 16),
                it.s("style", ""), it.i("color", 0), it.i("plays", 0), it.i("likes", 0))
        }
    }

    fun list(sort: String, search: String, page: Int, done: (Result<List<OnlineLevel>>) -> Unit) =
        async({ rows(call("deragade_list", mapOf("p_sort" to sort, "p_search" to search, "p_page" to page))) }, done)

    fun mine(done: (Result<List<OnlineLevel>>) -> Unit) = async({ rows(call("deragade_mine", mapOf("p_device" to device))) }, done)

    @Suppress("UNCHECKED_CAST")
    fun get(id: String, done: (Result<CustomLevel>) -> Unit) = async({
        val r = (call("deragade_get", mapOf("p_id" to id)) as List<Any?>).firstOrNull() as? Map<String, Any?>
            ?: throw RuntimeException("level not found")
        val l = CustomLevel.fromJson(r.s("data", "")) ?: throw RuntimeException("level data is broken")
        l.onlineId = id
        l.verified = true
        l
    }, done)

    fun play(id: String) = async({ call("deragade_play", mapOf("p_id" to id)) }, {})

    fun like(id: String, done: (Result<Int>) -> Unit) =
        async({ (call("deragade_like", mapOf("p_id" to id, "p_device" to device)) as Number).toInt() }, done)

    /** upload a verified level. returns its online id and keeps the delete token on this device */
    fun upload(l: CustomLevel, done: (Result<String>) -> Unit) = async({
        require(l.verified) { "beat your level once before uploading" }
        val creator = creatorName.ifBlank { throw IllegalStateException("pick a creator name first") }
        val token = randomHex(24)
        val clean = l.copy().also { it.creator = creator; it.onlineId = ""; it.verified = false }
        val id = call("deragade_upload", mapOf(
            "p_name" to l.name.ifBlank { "untitled" }.take(32), "p_creator" to creator, "p_data" to clean.toJson(),
            "p_bpm" to l.bpm, "p_bars" to l.bars, "p_style" to l.style, "p_color" to l.color,
            "p_token" to token, "p_device" to device,
        )) as String
        store.putString("tok_$id", token)
        id
    }, done)

    fun canDelete(onlineId: String) = tokenFor(onlineId).isNotEmpty()

    fun delete(onlineId: String, done: (Result<Boolean>) -> Unit) = async({
        val ok = call("deragade_delete", mapOf("p_id" to onlineId, "p_token" to tokenFor(onlineId))) as? Boolean ?: false
        if (ok) store.putString("tok_$onlineId", "")
        ok
    }, done)
}
