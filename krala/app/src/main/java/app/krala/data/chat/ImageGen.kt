package app.krala.data.chat

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** pictures for /draw and <draw>: pollinations, free and keyless */
@Singleton
class ImageGen @Inject constructor(private val http: HttpClient, private val attachments: AttachmentStore) {
    /** returns the attachment file name of the picture */
    suspend fun draw(prompt: String): String {
        val url = "https://image.pollinations.ai/prompt/" + URLEncoder.encode(prompt.take(900), "UTF-8").replace("+", "%20") +
            "?width=1024&height=1024&nologo=true&seed=" + Random.nextInt(1, 1_000_000)
        val resp = http.get(url) { timeout { requestTimeoutMillis = 120_000; socketTimeoutMillis = 120_000 } }
        if (!resp.status.isSuccess()) error("the drawing service answered ${resp.status.value}")
        val bytes = resp.readRawBytes()
        val isJpeg = bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val isPng = bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()
        if (!isJpeg && !isPng) error("the drawing service didn't send a picture")
        return attachments.saveBytes(bytes, if (isPng) "png" else "jpg")
    }
}
