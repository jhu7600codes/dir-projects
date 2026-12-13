package com.dirprojects.dynablocks

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.GameManager
import android.app.GameState
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    companion object {
        const val HOME = "https://dynablocks.org/"
        private val ORIGINS = setOf("https://dynablocks.org", "https://*.dynablocks.org")

        fun isOurs(uri: Uri?): Boolean {
            val host = uri?.host?.lowercase() ?: return false
            val scheme = uri.scheme?.lowercase()
            return (scheme == "https" || scheme == "http") &&
                (host == "dynablocks.org" || host.endsWith(".dynablocks.org"))
        }
    }

    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var fpsView: TextView
    private var settings = Settings()
    private var scriptHandler: ScriptHandler? = null
    private var docStartSupported = false
    private var thermalCap = 1f
    private var gameModeCap = 1f
    private var gameManager: GameManager? = null
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { onThermal(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        fpsView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0x88000000.toInt())
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            isClickable = false
            isFocusable = false
        }
        val gear = TextView(this).apply {
            text = "⚙"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            alpha = 0.35f
            setOnClickListener { showSettings() }
        }

        web = createWebView()
        root.addView(web, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(fpsView, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(dp(4), dp(4), 0, 0)
        })
        root.addView(gear, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.END))
        setContentView(root)
        updateFpsVisibility()
        goImmersive()

        gameManager = getSystemService(GameManager::class.java)
        gameModeCap = if (gameManager?.gameMode == GameManager.GAME_MODE_BATTERY) 0.7f else 1f
        getSystemService(PowerManager::class.java)?.let {
            it.addThermalStatusListener(mainExecutor, thermalListener)
            onThermal(it.currentThermalStatus)
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else showSettings()
            }
        })

        val restored = savedInstanceState?.let { web.restoreState(it) } != null
        if (!restored) web.loadUrl(intent?.data?.takeIf { isOurs(it) }?.toString() ?: HOME)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.takeIf { isOurs(it) }?.let { web.loadUrl(it.toString()) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val w = WebView(this)
        w.setBackgroundColor(Color.BLACK)
        w.isVerticalScrollBarEnabled = false
        w.isHorizontalScrollBarEnabled = false
        w.overScrollMode = android.view.View.OVER_SCROLL_NEVER

        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            // LOAD_DEFAULT = obey cache-control/etag exactly like chrome does
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = false
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            // target=_blank / window.open go through shouldOverrideUrlLoading in this webview
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
            offscreenPreRaster = false
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(w, true)
        }

        // keep the renderer from being killed under memory pressure while we're visible
        w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)

        w.webViewClient = Client()

        docStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        installScript(w)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(w, "dbxNative", ORIGINS) { _, msg, _, isMainFrame, _ ->
                if (isMainFrame) onStats(msg.data)
            }
        }
        return w
    }

    private fun jsConfig(): String = JSONObject()
        .put("dynamic", settings.dynamic)
        .put("manual", settings.manualScale.toDouble())
        .put("thermalCap", minOf(thermalCap, gameModeCap).toDouble())
        .put("report", true)
        .toString()

    private val scriptSource: String by lazy {
        assets.open("dbx.js").bufferedReader().use { it.readText() }
    }

    private fun scriptWithConfig(): String =
        scriptSource.replace(Regex("/\\*DBX_CFG\\*/.*?/\\*END\\*/"), Regex.escapeReplacement(jsConfig()))

    private fun installScript(w: WebView) {
        if (!docStartSupported) return
        scriptHandler?.remove()
        scriptHandler = WebViewCompat.addDocumentStartJavaScript(w, scriptWithConfig(), ORIGINS)
    }

    /** settings changed: live-update the running page and the script future loads will get */
    private fun pushConfig() {
        installScript(web)
        web.evaluateJavascript("window.__dbx&&window.__dbx.configure(${jsConfig()})", null)
    }

    private fun onStats(data: String?) {
        if (!settings.fpsCounter || data == null) return
        try {
            val o = JSONObject(data)
            val pct = (o.getDouble("scale") * 100).toInt()
            fpsView.text = String.format(java.util.Locale.US, "%.0f fps  %d%%", o.getDouble("fps"), pct)
            fpsView.setTextColor(if (o.getDouble("fps") >= 57) Color.WHITE else 0xFFFF6E6E.toInt())
        } catch (_: Exception) {
        }
    }

    private fun onThermal(status: Int) {
        thermalCap = when {
            status >= PowerManager.THERMAL_STATUS_SEVERE -> 0.6f
            status >= PowerManager.THERMAL_STATUS_MODERATE -> 0.8f
            else -> 1f
        }
        if (::web.isInitialized) pushConfig()
    }

    private fun setGameLoading(loading: Boolean) {
        try {
            gameManager?.setGameState(GameState(loading, GameState.MODE_GAMEPLAY_INTERRUPTIBLE))
        } catch (_: Exception) {
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val uri = request.url
            if (isOurs(uri)) return false
            openExternally(uri)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            setGameLoading(true)
            // very old webview without document-start support: best effort, may run late
            if (!docStartSupported && isOurs(url?.let(Uri::parse))) view.evaluateJavascript(scriptWithConfig(), null)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            setGameLoading(false)
            CookieManager.getInstance().flush()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // the renderer crashed or was killed: rebuild instead of taking the app down
            val url = view.url?.takeIf { isOurs(Uri.parse(it)) } ?: HOME
            root.removeView(view)
            view.destroy()
            scriptHandler = null
            web = createWebView()
            root.addView(web, 0, FrameLayout.LayoutParams(MATCH, MATCH))
            web.loadUrl(url)
            return true
        }
    }

    private fun openExternally(uri: Uri) {
        val intent = if (uri.scheme.equals("intent", true)) {
            try { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) } catch (_: Exception) { return }
        } else {
            Intent(Intent.ACTION_VIEW, uri)
        }
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.selector = null
        intent.component = null
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    // ------------------------------------------------------------------ settings ui

    private fun showSettings() {
        var s = settings
        val pad = dp(20)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(8), pad, 0)
        }
        val dyn = Switch(this).apply { text = "dynamic resolution (keep 60 fps)"; isChecked = s.dynamic }
        val fps = Switch(this).apply { text = "fps counter"; isChecked = s.fpsCounter }
        val label = TextView(this)
        fun labelText() {
            val pct = (s.manualScale * 100).toInt()
            label.text = if (s.dynamic) "max render scale: $pct%" else "render scale: $pct%"
        }
        // 50..100 in steps of 5
        val bar = SeekBar(this).apply {
            max = 10
            progress = ((s.manualScale - 0.5f) / 0.05f).toInt()
        }
        labelText()
        dyn.setOnCheckedChangeListener { _, v -> s = s.copy(dynamic = v); labelText() }
        fps.setOnCheckedChangeListener { _, v -> s = s.copy(fpsCounter = v) }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                s = s.copy(manualScale = 0.5f + p * 0.05f); labelText()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        box.addView(dyn)
        box.addView(fps)
        box.addView(label, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(12) })
        box.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("settings")
            .setView(box)
            .setPositiveButton("done") { _, _ ->
                settings = s
                s.save(this)
                updateFpsVisibility()
                pushConfig()
            }
            .setNeutralButton("reload") { _, _ -> web.reload() }
            .setNegativeButton("exit") { _, _ -> finish() }
            .setOnDismissListener { goImmersive() }
            .show()
    }

    private fun updateFpsVisibility() {
        fpsView.visibility = if (settings.fpsCounter) android.view.View.VISIBLE else android.view.View.GONE
        if (settings.fpsCounter) fpsView.text = "-- fps"
    }

    // ------------------------------------------------------------------ lifecycle

    private fun goImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        web.resumeTimers()
        setGameLoading(false)
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        web.onPause()
        web.pauseTimers()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // swap the seasonal launcher icon while we're not on screen
        if (!isChangingConfigurations) {
            try { SeasonalIcon.apply(this) } catch (_: Exception) {}
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        getSystemService(PowerManager::class.java)?.removeThermalStatusListener(thermalListener)
        root.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
