package com.fluffball.sim.vision

import android.util.Base64
import com.fluffball.sim.data.AppSettings
import com.fluffball.sim.pet.Mood
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class GeminiClient {

    suspend fun look(jpeg: ByteArray, settings: AppSettings, currentMood: Mood): VisionResult {
        val prompt = """
            you are fluffball, a small round fluffy pompom robot pet with big eyes. you just looked through your camera.
            you currently feel ${currentMood.key}.
            react to what you see like a cute, expressive little pet. be playful, short and in character.
            reply only with json:
            - "mood": exactly one of happy, curious, sleepy, scared, grumpy, lonely (how the image makes you feel)
            - "reaction": what you say out loud, first person, lowercase, at most 18 words
            - "saw": a plain description of what is in the image, at most 14 words
        """.trimIndent()

        val body = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray()
                    .put(JSONObject().put("text", prompt))
                    .put(JSONObject().put("inline_data", JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP)))))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.9)
                put("responseMimeType", "application/json")
                put("responseSchema", JSONObject().apply {
                    put("type", "OBJECT")
                    put("properties", JSONObject().apply {
                        put("mood", JSONObject().put("type", "STRING").put("enum", JSONArray(Mood.entries.map { it.key })))
                        put("reaction", JSONObject().put("type", "STRING"))
                        put("saw", JSONObject().put("type", "STRING"))
                    })
                    put("required", JSONArray(listOf("mood", "reaction", "saw")))
                })
            })
        }

        val response = post(settings, body)
        val text = extractText(response)
        return parseResult(text)
    }

    /** sends a tiny text-only request to check key, model and url. returns the model's answer. */
    suspend fun test(settings: AppSettings): String {
        val body = JSONObject().put(
            "contents", JSONArray().put(
                JSONObject().put("role", "user").put(
                    "parts", JSONArray().put(JSONObject().put("text", "say hi to your owner in five words or less, lowercase"))
                )
            )
        )
        return extractText(post(settings, body)).trim().take(80)
    }

    private suspend fun post(settings: AppSettings, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val model = settings.model.trim().removePrefix("models/")
        val base = settings.baseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://") && !base.startsWith("http://")) {
            throw VisionException.BadUrl("it must start with https://")
        }
        val url = try {
            URL("$base/models/$model:generateContent")
        } catch (e: MalformedURLException) {
            throw VisionException.BadUrl(e.message ?: "malformed")
        }
        val conn = try {
            url.openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw VisionException.BadUrl(e.message ?: "cannot open")
        }
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", settings.apiKey.trim())
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) throw mapHttpError(code, raw, model)
            try {
                JSONObject(raw)
            } catch (e: JSONException) {
                throw VisionException.BadResponse("not json (is the base url right?)")
            }
        } catch (e: VisionException) {
            throw e
        } catch (e: UnknownHostException) {
            throw VisionException.NoInternet()
        } catch (e: SocketTimeoutException) {
            throw VisionException.Timeout()
        } catch (e: SSLException) {
            throw VisionException.Http(0, "secure connection failed: ${e.message ?: "ssl error"}")
        } catch (e: IOException) {
            throw VisionException.NoInternet()
        } finally {
            conn.disconnect()
        }
    }

    private fun mapHttpError(code: Int, raw: String, model: String): VisionException {
        var message = raw.take(200)
        var status = ""
        var reasons = ""
        try {
            val err = JSONObject(raw).optJSONObject("error")
            if (err != null) {
                message = err.optString("message", message)
                status = err.optString("status")
                val details = err.optJSONArray("details")
                if (details != null) for (i in 0 until details.length()) {
                    reasons += details.optJSONObject(i)?.optString("reason").orEmpty() + " "
                }
            }
        } catch (_: JSONException) {
        }
        val short = message.lineSequence().firstOrNull().orEmpty().take(160).ifBlank { "http $code" }
        return when {
            reasons.contains("API_KEY") || message.contains("API key", ignoreCase = true) -> VisionException.BadKey(short)
            code == 401 || status == "UNAUTHENTICATED" -> VisionException.BadKey(short)
            code == 403 -> VisionException.BadKey(short)
            code == 404 -> VisionException.ModelNotFound(model)
            code == 429 || status == "RESOURCE_EXHAUSTED" -> VisionException.Quota()
            code >= 500 -> VisionException.Server(code, short)
            else -> VisionException.Http(code, short)
        }
    }

    private fun extractText(response: JSONObject): String {
        val candidates = response.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val block = response.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (block.isNotBlank()) throw VisionException.Blocked(block.lowercase())
            throw VisionException.BadResponse("no answer in the response")
        }
        val first = candidates.getJSONObject(0)
        val parts = first.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) for (i in 0 until parts.length()) {
            val p = parts.optJSONObject(i) ?: continue
            if (p.optBoolean("thought", false)) continue
            sb.append(p.optString("text"))
        }
        if (sb.isBlank()) {
            val finish = first.optString("finishReason")
            if (finish == "SAFETY" || finish == "PROHIBITED_CONTENT" || finish == "BLOCKLIST") {
                throw VisionException.Blocked(finish.lowercase())
            }
            throw VisionException.BadResponse("empty answer (${finish.lowercase().ifBlank { "unknown" }})")
        }
        return sb.toString()
    }

    companion object {
        /** parses the model's json, tolerating code fences or extra text around it. */
        fun parseResult(text: String): VisionResult {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start < 0 || end <= start) throw VisionException.BadResponse("no json object")
            val obj = try {
                JSONObject(text.substring(start, end + 1))
            } catch (e: JSONException) {
                throw VisionException.BadResponse("broken json")
            }
            val mood = Mood.parse(obj.optString("mood")) ?: Mood.CURIOUS
            val reaction = obj.optString("reaction").trim().replace('\n', ' ')
            val saw = obj.optString("saw").trim().replace('\n', ' ')
            if (reaction.isBlank() && saw.isBlank()) throw VisionException.BadResponse("empty reaction")
            return VisionResult(
                mood = mood,
                reaction = reaction.ifBlank { "ooh, look at that!" }.take(160),
                saw = saw.ifBlank { "something" }.take(140),
                local = false,
            )
        }
    }
}
