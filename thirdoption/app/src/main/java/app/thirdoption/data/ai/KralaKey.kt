package app.thirdoption.data.ai

import app.thirdoption.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * opens a krala key (krala_sk_<id>_<secret>) the same way krala does: fetch the sealed bundle
 * from krala's server, decrypt it on the phone with the secret half, and keep only the providers.
 * chats, memory and everything else in the bundle are ignored.
 */
object KralaKey {
    private const val PREFIX = "krala_sk_"

    fun parse(key: String): Pair<String, ByteArray>? {
        val k = key.trim()
        if (!k.startsWith(PREFIX)) return null
        val parts = k.removePrefix(PREFIX).split('_', limit = 2)
        if (parts.size != 2 || parts[0].length < 6) return null
        val secret = runCatching { Base64.getUrlDecoder().decode(parts[1]) }.getOrNull() ?: return null
        return if (secret.size == 16) parts[0] to secret else null
    }

    fun open(sealed: String, secret: ByteArray): ByteArray? = runCatching {
        val raw = Base64.getDecoder().decode(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        GZIPInputStream(ByteArrayInputStream(c.doFinal(raw.copyOfRange(12, raw.size)))).use { it.readBytes() }
    }.getOrNull()

    /** the providers in a krala backup json, best first, the ones that can be used right away */
    fun providers(backupJson: String): List<LineProvider> {
        val arr = JSONObject(backupJson).optJSONArray("providers") ?: return emptyList()
        val out = mutableListOf<Pair<Int, LineProvider>>()
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i)
            if (p.optBoolean("deleted") || !p.optBoolean("enabled", true)) continue
            val baseUrl = p.optString("baseUrl").trim()
            if (baseUrl.isEmpty()) continue
            val models = runCatching { JSONArray(p.optString("models", "[]")) }.getOrNull()
            val model = p.optString("defaultModel").takeIf { it.isNotBlank() && it != "null" }
                ?: models?.optString(0)?.takeIf { it.isNotBlank() } ?: continue
            val secrets = p.optString("secrets").takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { JSONObject(it) }.getOrNull() }
            var apiKey = secrets?.optString("apiKey").orEmpty()
            if (apiKey.isBlank() && p.optString("presetId") == "krala-free") apiKey = "free"
            val headers = mutableMapOf<String, String>()
            secrets?.optJSONObject("headers")?.let { h -> h.keys().forEach { k -> headers[k] = h.optString(k) } }
            out += p.optInt("priority", i) to LineProvider(p.optString("name", "provider"), baseUrl, model, apiKey, headers)
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    suspend fun import(key: String): List<LineProvider> = withContext(Dispatchers.IO) {
        val (id, secret) = parse(key) ?: error("that does not look like a krala key")
        val base = BuildConfig.KRALA_SUPABASE_URL.trimEnd('/')
        if (base.isEmpty()) error("krala keys are off in this build")
        val conn = (URL("$base/rest/v1/rpc/get_transfer").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000; readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", BuildConfig.KRALA_SUPABASE_KEY)
            setRequestProperty("Authorization", "Bearer ${BuildConfig.KRALA_SUPABASE_KEY}")
        }
        try {
            conn.outputStream.use { it.write(JSONObject().put("transfer_id", id).toString().toByteArray()) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) error("krala's server said $code. try with a vpn")
            // the rpc answers with a json string, or null when the key expired
            val sealed = runCatching { JSONTokener(body).nextValue() as? String }.getOrNull()
            if (sealed.isNullOrBlank()) error("this krala key expired or does not exist. make a new one in krala")
            val json = open(sealed, secret) ?: error("this krala key does not match its data")
            providers(String(json)).ifEmpty { error("there are no usable providers in this krala key") }
        } finally {
            conn.disconnect()
        }
    }
}
