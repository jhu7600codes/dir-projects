package app.thirdoption.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// sends the conversation to the first provider that answers. krala free is always the last try.
object LineClient {

    suspend fun reply(providers: List<LineProvider>, system: String, history: List<Pair<String, String>>): String =
        withContext(Dispatchers.IO) {
            var last: Throwable? = null
            for (p in providers + kralaFree) {
                val r = runCatching { ask(p, system, history) }
                r.getOrNull()?.let { return@withContext clean(it) }
                last = r.exceptionOrNull()
            }
            throw last ?: IllegalStateException("no line")
        }

    private fun ask(p: LineProvider, system: String, history: List<Pair<String, String>>): String {
        val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system))
        history.takeLast(16).forEach { (role, text) -> messages.put(JSONObject().put("role", role).put("content", text)) }
        val body = JSONObject().put("model", p.model).put("messages", messages).put("temperature", 0.95).put("max_tokens", 400)

        val conn = (URL(p.baseUrl.trim().trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000; readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (p.apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer ${p.apiKey.trim()}")
            p.headers.forEach { (k, v) -> if (k.isNotBlank()) setRequestProperty(k.trim(), v) }
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) error("${p.name}: $code")
            val content = JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
            if (content.isBlank()) error("${p.name}: empty answer")
            return content
        } finally {
            conn.disconnect()
        }
    }

    // lowercase, no emojis, no visible thinking. the things talk like the rest of the app.
    fun clean(s: String): String {
        val noThink = s.replace(Regex("(?s)<think>.*?</think>"), "")
        val sb = StringBuilder()
        var i = 0
        while (i < noThink.length) {
            val cp = noThink.codePointAt(i)
            val emoji = cp >= 0x1F000 || cp in 0x2600..0x27BF || cp == 0xFE0F || cp == 0x200D
            if (!emoji) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString().trim().lowercase()
    }
}
