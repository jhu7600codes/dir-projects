package app.rmc.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceControl
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import app.rmc.root.Su
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * a small panel only the player sees: start button, countdown to the first click, a dot that
 * flashes on every click, and +/- to nudge the offset live while listening (that nudge is how you
 * dial in the delay gd adds). it's marked skip-screenshot so screen captures leave it out; on
 * android 14+ recording gd as a single app leaves it out for sure.
 */
class Overlay(private val ctx: Context) {
    private val wm = ctx.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private lateinit var dot: View
    private lateinit var status: TextView
    private lateinit var tune: TextView
    private lateinit var startBtn: TextView
    private var lp: WindowManager.LayoutParams? = null
    var hiddenFromCapture = false
        private set

    /** needs the overlay permission; with root it grants itself */
    fun show(): String? {
        if (!ensurePermission(ctx)) return "overlay: no \"display over other apps\" permission"
        main.post {
            try {
                build()
            } catch (t: Throwable) {
                root = null
                Engine.set { it.copy(message = "overlay failed: ${t.message}") }
            }
        }
        return null
    }

    companion object {
        /**
         * blocking (su). tries every way root has to grant "display over other apps"; android 15
         * blocks the normal toggle for sideloaded apps ("restricted setting"), appops doesn't care.
         */
        fun ensurePermission(ctx: Context): Boolean {
            if (Settings.canDrawOverlays(ctx)) return true
            val pkg = ctx.packageName
            Su.exec(
                "appops set $pkg SYSTEM_ALERT_WINDOW allow; appops set --uid $pkg SYSTEM_ALERT_WINDOW allow; " +
                    "pm grant $pkg android.permission.SYSTEM_ALERT_WINDOW 2>/dev/null; " +
                    "appops set $pkg ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null",
                15,
            )
            // the permission check can lag a moment behind appops
            repeat(10) {
                if (Settings.canDrawOverlays(ctx)) return true
                Thread.sleep(100)
            }
            return false
        }
    }

    fun hide() {
        main.removeCallbacksAndMessages(null)
        main.post {
            root?.let { runCatching { wm.removeView(it) } }
            root = null
            Engine.overlayRect = null
        }
    }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun pill(text: String, onClick: () -> Unit) = TextView(ctx).apply {
        this.text = text
        setTextColor(Color.WHITE)
        textSize = 13f
        setPadding(dp(9), dp(5), dp(9), dp(5))
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0xFF3B2A7A.toInt()) }
        setOnClickListener { onClick() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun build() {
        if (root != null) return
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(0xD912092E.toInt()) }
        }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dot = View(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF22D3EE.toInt()) }
            alpha = 0.15f
        }
        top.addView(dot, LinearLayout.LayoutParams(dp(12), dp(12)).apply { rightMargin = dp(8) })
        status = TextView(ctx).apply { setTextColor(Color.WHITE); textSize = 13f; text = "rmc" }
        top.addView(status)
        col.addView(top)

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun gap() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(4) }
        row.addView(pill("-10") { Engine.session?.nudge(-10) }, gap())
        row.addView(pill("-1") { Engine.session?.nudge(-1) }, gap())
        tune = TextView(ctx).apply { setTextColor(0xFF22D3EE.toInt()); textSize = 13f; setPadding(dp(6), 0, dp(6), 0) }
        row.addView(tune, gap())
        row.addView(pill("+1") { Engine.session?.nudge(1) }, gap())
        row.addView(pill("+10") { Engine.session?.nudge(10) }, gap())
        col.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        startBtn = pill("start") { Engine.session?.trigger(System.nanoTime()) }.apply {
            textSize = 16f
            gravity = Gravity.CENTER
            (background as GradientDrawable).setColor(0xFF3B82F6.toInt())
        }
        col.addView(startBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)).apply { topMargin = dp(6) })

        val row2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row2.addView(pill("realign") { Engine.session?.realign() }, gap())
        row2.addView(pill("stop") {
            ctx.startService(android.content.Intent(ctx, RmcService::class.java).setAction(RmcService.ACTION_STOP))
        }.apply { (background as GradientDrawable).setColor(0xFF7F1D1D.toInt()) }, gap())
        col.addView(row2, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(70); y = dp(8)
        }
        lp = params

        // drag by the status line
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        top.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - downX).toInt()
                    params.y = startY + (e.rawY - downY).toInt()
                    runCatching { wm.updateViewLayout(col, params) }
                }
            }
            true
        }

        wm.addView(col, params)
        root = col
        // the window's layer can be recreated on relayout, so keep re-marking it
        col.viewTreeObserver.addOnGlobalLayoutListener { markSkipScreenshot(col) }
        main.postDelayed({ markSkipScreenshot(col) }, 200)
        tick()
    }

    /** hidden api: SurfaceControl.Transaction#setSkipScreenshot on the window's own layer */
    private fun markSkipScreenshot(v: View) {
        if (Build.VERSION.SDK_INT < 31) return
        hiddenFromCapture = runCatching {
            HiddenApiBypass.addHiddenApiExemptions("Landroid/view/")
            val vri = View::class.java.getDeclaredMethod("getViewRootImpl").invoke(v) ?: return
            val sc = vri.javaClass.getDeclaredMethod("getSurfaceControl").invoke(vri) as SurfaceControl
            if (!sc.isValid) return
            val t = SurfaceControl.Transaction()
            SurfaceControl.Transaction::class.java
                .getDeclaredMethod("setSkipScreenshot", SurfaceControl::class.java, Boolean::class.javaPrimitiveType)
                .invoke(t, sc, true)
            t.apply()
            true
        }.getOrDefault(false)
    }

    private fun tick() {
        val st = Engine.state.value
        val s = Engine.session
        val now = System.nanoTime()
        val until = s?.untilFirstClickNs()
        status.text = when {
            s == null -> st.message.ifEmpty { "rmc" }
            st.phase == Phase.PLAYING && until != null && until > 0 -> "clicks in %.2fs".format(until / 1e9)
            st.phase == Phase.PLAYING -> "%.0f%%  try %d".format(s.percent() ?: 0f, st.attempt)
            else -> st.message
        }
        val ft = s?.fineTune() ?: 0
        tune.text = "${if (ft >= 0) "+" else ""}$ft ms"
        startBtn.visibility = if (st.phase == Phase.WAITING_TRIGGER) View.VISIBLE else View.GONE
        root?.let { v ->
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            Engine.overlayRect = intArrayOf(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
        }
        val since = now - (s?.lastClickNs ?: 0L)
        dot.alpha = if (since < 70_000_000L) 1f else 0.15f
        main.postDelayed({ if (root != null) tick() }, 16)
    }
}
