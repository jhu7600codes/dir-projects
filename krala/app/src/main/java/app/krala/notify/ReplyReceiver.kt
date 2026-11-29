package app.krala.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import app.krala.data.chat.ChatEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** "reply" on a notification (also works from a watch): sends it, krala answers in the background */
@AndroidEntryPoint
class ReplyReceiver : BroadcastReceiver() {
    @Inject lateinit var engine: ChatEngine

    override fun onReceive(context: Context, intent: Intent) {
        val chatId = intent.getStringExtra(EXTRA_CHAT) ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        engine.send(chatId, text, emptyList(), emptyList())
        NotificationManagerCompat.from(context).cancel(chatId.hashCode())
    }

    companion object {
        const val EXTRA_CHAT = "chat"
        const val KEY_TEXT = "reply"
    }
}
