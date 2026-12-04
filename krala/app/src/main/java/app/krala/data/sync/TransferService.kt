package app.krala.data.sync

import android.util.Base64
import app.krala.data.backup.BackupService
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The "krala api": everything (chats, memory, settings, providers with their keys, plugins)
 * packed into one krala key, krala_sk_<id>_<secret>. The bundle is gzipped and encrypted on
 * the phone with the secret half of the key, so the server only ever holds data it can't read.
 * Keys expire after 24 hours. Importing needs no account.
 */
@Singleton
class TransferService @Inject constructor(
    private val holder: SupabaseHolder,
    private val auth: AuthRepository,
    private val backup: BackupService,
) {
    @Serializable
    private data class Row(
        val id: String,
        @SerialName("user_id") val userId: String,
        val data: String,
        @SerialName("created_at") val createdAt: Long,
        @SerialName("expires_at") val expiresAt: Long,
    )

    data class Created(val key: String, val expiresAt: Long, val summary: BackupService.Summary)

    private val rnd = SecureRandom()
    private val idChars = "abcdefghijkmnopqrstuvwxyz23456789"

    suspend fun create(): Created {
        val client = holder.client ?: error("cloud accounts are off in this build")
        auth.ensureGuest()
        val uid = client.auth.currentUserOrNull()?.id ?: error("couldn't reach the krala server (supabase). try with a vpn")
        val (json, summary) = backup.exportJson(includeSecrets = true)
        val secret = ByteArray(16).also(rnd::nextBytes)
        val sealed = KeyFormat.seal(json.toByteArray(), secret, rnd)
        val id = (1..10).map { idChars[rnd.nextInt(idChars.length)] }.joinToString("")
        val now = System.currentTimeMillis()
        val expires = now + 24 * 3_600_000L
        client.from("transfers").insert(Row(id, uid, sealed, now, expires))
        return Created(KeyFormat.format(id, secret), expires, summary)
    }

    suspend fun import(key: String): BackupService.Summary {
        val (id, secret) = KeyFormat.parse(key) ?: error("that doesn't look like a krala key")
        val client = holder.client ?: error("cloud accounts are off in this build")
        val res = client.postgrest.rpc("get_transfer", buildJsonObject { put("transfer_id", id) })
        // the rpc returns a json string (or null when expired)
        val sealed = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(res.data).jsonPrimitive.content }.getOrNull()
        if (sealed.isNullOrBlank() || sealed == "null") error("this krala key expired or doesn't exist")
        val json = KeyFormat.open(sealed, secret) ?: error("this krala key doesn't match its data")
        return backup.restoreJson(String(json))
    }
}

/** krala key format + the sealing, kept pure for tests */
object KeyFormat {
    private const val PREFIX = "krala_sk_"

    fun format(id: String, secret: ByteArray) =
        PREFIX + id + "_" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(secret)

    fun parse(key: String): Pair<String, ByteArray>? {
        val k = key.trim()
        if (!k.startsWith(PREFIX)) return null
        val parts = k.removePrefix(PREFIX).split('_', limit = 2)
        if (parts.size != 2 || parts[0].length < 6) return null
        val secret = runCatching { java.util.Base64.getUrlDecoder().decode(parts[1]) }.getOrNull() ?: return null
        if (secret.size != 16) return null
        return parts[0] to secret
    }

    fun seal(plain: ByteArray, secret: ByteArray, rnd: SecureRandom = SecureRandom()): String {
        val zipped = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        return java.util.Base64.getEncoder().encodeToString(iv + c.doFinal(zipped))
    }

    fun open(sealed: String, secret: ByteArray): ByteArray? = runCatching {
        val raw = java.util.Base64.getDecoder().decode(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        GZIPInputStream(ByteArrayInputStream(c.doFinal(raw.copyOfRange(12, raw.size)))).use { it.readBytes() }
    }.getOrNull()
}
