package app.krala.data.sync

import app.krala.data.db.ConversationDao
import app.krala.data.db.MessageDao
import app.krala.data.db.MessageStatus
import app.krala.data.settings.SettingsRepository
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SharedMessage(val role: String, val content: String)

@Serializable
data class SharedData(val messages: List<SharedMessage>)

@Serializable
data class SharedChatRow(
    val id: String,
    @SerialName("user_id") val userId: String,
    val title: String,
    val data: SharedData,
    @SerialName("created_at") val createdAt: Long,
)

/** a read-only copy of a chat on the krala site: <site>/s/<id> */
@Singleton
class ShareService @Inject constructor(
    private val holder: SupabaseHolder,
    private val conversations: ConversationDao,
    private val messages: MessageDao,
    private val settings: SettingsRepository,
) {
    private val rnd = SecureRandom()
    private val alphabet = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    suspend fun share(conversationId: String): String {
        val site = settings.current().kralaSite.trim().trimEnd('/')
        require(site.startsWith("http")) { "set up the krala site first: settings → krala site" }
        val client = holder.client ?: error("cloud accounts are off in this build")
        val uid = client.auth.currentUserOrNull()?.id ?: error("open account once while online (guest is fine)")
        val conv = conversations.get(conversationId) ?: error("chat not found")
        val list = messages.listFor(conversationId)
            .filter { it.status != MessageStatus.ERROR && (it.content.isNotBlank()) }
            .map { SharedMessage(it.role, it.content) }
        val id = (1..12).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        client.from("shared_chats").insert(SharedChatRow(id, uid, conv.title, SharedData(list), System.currentTimeMillis()))
        return "$site/s/$id"
    }
}
