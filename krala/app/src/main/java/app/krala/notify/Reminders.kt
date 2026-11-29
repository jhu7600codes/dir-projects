package app.krala.notify

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.krala.core.Ids
import app.krala.core.KralaTags
import app.krala.core.Think
import app.krala.data.db.ConversationDao
import app.krala.data.db.MessageDao
import app.krala.data.db.MessageEntity
import app.krala.data.db.ReminderDao
import app.krala.data.db.ReminderEntity
import app.krala.data.db.Role
import app.krala.data.provider.ApiMessage
import app.krala.data.provider.ProviderRouter
import app.krala.data.settings.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Reminders @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ReminderDao,
) {
    val upcoming = dao.observeUpcoming()

    /** saves a reminder and plans it with workmanager (it survives reboots) */
    suspend fun add(chatId: String, what: String, at: LocalDateTime): ReminderEntity {
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val r = ReminderEntity(Ids.new(), chatId, what, ms, false, System.currentTimeMillis())
        dao.upsert(r)
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay((ms - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("id" to r.id))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("reminder-" + r.id, ExistingWorkPolicy.REPLACE, req)
        return r
    }

    suspend fun cancel(id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("reminder-$id")
        dao.remove(id)
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val dao: ReminderDao,
    private val conversations: ConversationDao,
    private val messages: MessageDao,
    private val router: ProviderRouter,
    private val settings: SettingsRepository,
    private val notifier: Notifier,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val r = dao.get(inputData.getString("id") ?: return Result.success()) ?: return Result.success()
        if (r.done) return Result.success()
        val s = settings.current()
        // krala says it in her own words; offline or failing, the plain reminder still goes out
        val text = runCatching {
            val ask = s.effectiveSystemPrompt + "\n\n(app note: it's time for a reminder the user asked for: \"" + r.text +
                "\". text them about it now in your style, one or two short sentences. reply with only the message.)"
            KralaTags.strip(Think.answer(router.complete(s.defaultProviderId, s.defaultModel, listOf(ApiMessage("user", ask))).first)).trim()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: ("⏰ " + r.text)
        val chatId = conversations.get(r.chatId)?.takeIf { !it.deleted }?.id
        val t = System.currentTimeMillis()
        if (chatId != null) {
            messages.upsert(MessageEntity(id = Ids.new(), conversationId = chatId, role = Role.ASSISTANT, content = text, createdAt = t, updatedAt = t))
            conversations.touch(chatId, t)
        }
        notifier.show(Notifier.CH_TEXTS, chatId ?: r.chatId, "krala", text)
        dao.markDone(r.id)
        return Result.success()
    }
}
