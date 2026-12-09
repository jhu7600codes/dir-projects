package app.subhop

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * the floating bar that sits on top of tiktok: back to subhop, who you're on, next creator.
 * uses "display over other apps", nothing more. you still tap follow in tiktok yourself.
 */
object Overlay {
    private const val KEY = "overlay"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("subhop", Context.MODE_PRIVATE)

    fun allowed(ctx: Context) = Settings.canDrawOverlays(ctx)
    fun wanted(ctx: Context) = prefs(ctx).getBoolean(KEY, false)
    fun on(ctx: Context) = wanted(ctx) && allowed(ctx)
    fun setWanted(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean(KEY, on).apply()

    fun permissionIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))

    /** call right after opening [c] in tiktok */
    fun show(ctx: Context, c: Creator) {
        if (!on(ctx)) return
        ContextCompat.startForegroundService(ctx, Intent(ctx, OverlayService::class.java).putExtra(OverlayService.EXTRA_ID, c.id))
    }

    fun hide(ctx: Context) = ctx.stopService(Intent(ctx, OverlayService::class.java))
}

class OverlayService : Service() {
    companion object {
        const val EXTRA_ID = "id"
        private const val CHANNEL = "overlay"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var wm: WindowManager
    private var bar: View? = null
    private lateinit var params: WindowManager.LayoutParams
    private lateinit var info: TextView
    private lateinit var next: TextView
    private var currentId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startInForeground()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        addBar()
        scope.launch { Repo.creators.collect { render() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(EXTRA_ID)?.let { currentId = it }
        render()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        bar?.let { runCatching { wm.removeView(it) } }
        bar = null
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "floating bar over tiktok", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, appIntent(), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("subhop is floating over tiktok")
            .setContentText("tap to go back to subhop")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, n, type)
    }

    private fun appIntent() = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun pill(fill: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(24).toFloat()
        setColor(fill)
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun label(text: String, color: Int, bold: Boolean = true, size: Float = 14f) = TextView(this).apply {
        this.text = text
        setTextColor(color)
        textSize = size
        if (bold) typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER_VERTICAL
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addBar() {
        val pink = 0xFFFF3D6E.toInt()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pill(0xF0141419.toInt(), 0x66FF3D6E)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            elevation = dp(8).toFloat()
        }
        val back = label("‹ subhop", pink).apply {
            setPadding(dp(12), dp(8), dp(10), dp(8))
            setOnClickListener { startActivity(appIntent()); stopSelf() }
        }
        // the middle doubles as the handle to drag the bar around
        info = label("", Color.WHITE, bold = false, size = 12f).apply {
            setPadding(dp(8), dp(2), dp(8), dp(2))
            maxLines = 2
        }
        next = label("next ›", Color.WHITE).apply {
            background = pill(pink)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { goNext() }
        }
        val close = label("×", 0xFFA9A9B8.toInt(), size = 20f).apply {
            setPadding(dp(12), dp(4), dp(8), dp(4))
            setOnClickListener { stopSelf() }
        }
        row.addView(back); row.addView(info); row.addView(next); row.addView(close)

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(96)
        }

        var startX = 0; var startY = 0; var downX = 0f; var downY = 0f
        info.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; downX = e.rawX; downY = e.rawY; true }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - downX).toInt()
                    params.y = startY + (e.rawY - downY).toInt()
                    if (abs(e.rawX - downX) + abs(e.rawY - downY) > 4) bar?.let { wm.updateViewLayout(it, params) }
                    true
                }
                else -> false
            }
        }
        wm.addView(row, params)
        bar = row
    }

    private fun render() {
        if (bar == null) return
        val list = Repo.creators.value
        val left = MainViewModel.queue(list).size
        val cur = list.firstOrNull { it.id == currentId }
        val who = cur?.tiktok?.let { "@$it" } ?: "subhop"
        info.text = if (left == 0) "$who\nthat's everyone" else "$who\n$left left"
        next.visibility = if (left == 0) View.GONE else View.VISIBLE
    }

    /** opens the next creator in tiktok, the same as swiping right in follow mode */
    private fun goNext() {
        val n = MainViewModel.queue(Repo.creators.value).firstOrNull() ?: return render()
        Repo.edit { list -> list.map { if (it.id == n.id) it.copy(followed = true) else it } }
        currentId = n.id
        render()
        TikTok.open(this, tiktokProfile(n.tiktok!!))
    }
}
