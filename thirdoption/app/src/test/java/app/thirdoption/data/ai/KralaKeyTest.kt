package app.thirdoption.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class KralaKeyTest {

    // the same sealing krala uses when it makes a key
    private fun seal(plain: ByteArray, secret: ByteArray): String {
        val zipped = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, iv))
        return Base64.getEncoder().encodeToString(iv + c.doFinal(zipped))
    }

    @Test
    fun parsesAndOpens() {
        val secret = ByteArray(16) { it.toByte() }
        val key = "krala_sk_abcdefghij_" + Base64.getUrlEncoder().withoutPadding().encodeToString(secret)
        val (id, s) = KralaKey.parse(key)!!
        assertEquals("abcdefghij", id)
        val opened = KralaKey.open(seal("hello".toByteArray(), s), s)
        assertEquals("hello", String(opened!!))
        assertNull(KralaKey.parse("nope"))
    }

    @Test
    fun readsProviders() {
        val json = """
        {"providers":[
          {"id":"b","name":"groq","baseUrl":"https://api.groq.com/openai/v1","models":"[\"llama\"]","defaultModel":null,
           "priority":1,"enabled":true,"deleted":false,"secrets":"{\"apiKey\":\"gsk_x\",\"headers\":{}}"},
          {"id":"a","name":"krala free","baseUrl":"https://api.apisfreellm.com/v1","models":"[\"free-ai\"]","defaultModel":"free-ai",
           "priority":0,"enabled":true,"deleted":false,"presetId":"krala-free","secrets":"{\"apiKey\":\"\",\"headers\":{}}"},
          {"id":"c","name":"gone","baseUrl":"https://x","models":"[\"m\"]","priority":2,"enabled":true,"deleted":true}
        ]}
        """.trimIndent()
        val p = KralaKey.providers(json)
        assertEquals(listOf("krala free", "groq"), p.map { it.name })
        assertEquals("free", p[0].apiKey)
        assertEquals("llama", p[1].model)
        assertNotNull(p[1].apiKey)
    }

    @Test
    fun cleansReplies() {
        assertEquals("hi there", LineClient.clean("<think>hmm</think>Hi There 😀"))
    }
}
