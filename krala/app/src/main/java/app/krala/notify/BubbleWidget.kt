package app.krala.notify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.krala.MainActivity
import app.krala.R

/** home screen bubble: the star and krala's latest message; tap to open that chat */
class BubbleWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val p = context.getSharedPreferences("bubble", Context.MODE_PRIVATE)
        render(context, manager, ids, p.getString("chat", null), p.getString("text", null))
    }

    companion object {
        fun update(context: Context, chatId: String, text: String) {
            context.getSharedPreferences("bubble", Context.MODE_PRIVATE).edit().putString("chat", chatId).putString("text", text.take(400)).apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BubbleWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids, chatId, text)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, chatId: String?, text: String?) {
            val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (chatId != null) intent.putExtra(MainActivity.EXTRA_OPEN_CHAT, chatId)
            val open = PendingIntent.getActivity(context, 77, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            ids.forEach { id ->
                val v = RemoteViews(context.packageName, R.layout.widget_bubble)
                v.setTextViewText(R.id.bubble_text, text?.replace(Regex("""\[[\p{L} ]{2,20}]"""), "")?.trim()?.ifBlank { null } ?: context.getString(R.string.bubble_empty))
                v.setOnClickPendingIntent(R.id.bubble_root, open)
                manager.updateAppWidget(id, v)
            }
        }
    }
}
