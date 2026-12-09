package app.thirdoption.data.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** an openai compatible endpoint the things can talk through */
data class LineProvider(
    val name: String,
    val baseUrl: String,
    val model: String,
    val apiKey: String,
    val headers: Map<String, String> = emptyMap(),
)

/** krala's own no key default, always last in line */
val kralaFree = LineProvider("krala free", "https://api.apisfreellm.com/v1", "free-ai", "free")

private val Context.lineStore by preferencesDataStore("sicnorp_lines")
private val LINES = stringPreferencesKey("lines")

// the providers from your krala key, encrypted with a key that never leaves this phone's keystore
class LineStore(private val context: Context) {

    val providers: Flow<List<LineProvider>> = context.lineStore.data.map { prefs ->
        prefs[LINES]?.let { runCatching { decode(String(decrypt(it))) }.getOrNull() } ?: emptyList()
    }

    suspend fun save(list: List<LineProvider>) {
        context.lineStore.edit { it[LINES] = encrypt(encode(list).toByteArray()) }
    }

    suspend fun clear() {
        context.lineStore.edit { it.remove(LINES) }
    }

    private fun encode(list: List<LineProvider>) = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().put("name", p.name).put("baseUrl", p.baseUrl).put("model", p.model).put("apiKey", p.apiKey)
                .put("headers", JSONObject(p.headers)))
        }
    }.toString()

    private fun decode(raw: String): List<LineProvider> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val h = o.optJSONObject("headers")
            LineProvider(
                o.getString("name"), o.getString("baseUrl"), o.getString("model"), o.optString("apiKey"),
                h?.keys()?.asSequence()?.associateWith { h.optString(it) } ?: emptyMap(),
            )
        }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.getEncoder().encodeToString(c.iv + c.doFinal(plain))
    }

    private fun decrypt(sealed: String): ByteArray {
        val raw = Base64.getDecoder().decode(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        return c.doFinal(raw.copyOfRange(12, raw.size))
    }

    private companion object { const val ALIAS = "sicnorp_lines" }
}
