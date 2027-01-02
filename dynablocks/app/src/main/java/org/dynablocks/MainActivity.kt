package org.dynablocks

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.GameManager
import android.app.GameState
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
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
import android.webkit.WebResourceResponse
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import org.dynablocks.nat.NativeUi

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
    @Volatile private var blockAds = true
    /** last scale auto resolution reported; saved on pause so the next game starts there */
    private var learnedScale = 0f
    private var scriptHandler: ScriptHandler? = null
    private var docStartSupported = false
    private var thermalCap = 1f

    /** debug log: script lines plus app events, last 400, viewable in settings */
    private val logLines = ArrayDeque<String>()
    private fun log(line: String) {
        logLines.addLast(line)
        while (logLines.size > 400) logLines.removeFirst()
    }
    private fun appLog(msg: String) = log("[app] $msg")
    private var gameModeCap = 1f
    private var gameManager: GameManager? = null
    private val thermalListener = PowerManager.OnThermalStatusChangedListener { onThermal(it) }

    // ---- experimental native front end (settings.nativeUi)
    private var nativeUi: NativeUi? = null
    private lateinit var gear: TextView
    /** the site's login token, shared between the native screens and the webview */
    private var token = ""
    /** one page load that removes the webview's token (after a native log out) */
    private var clearWebToken = false
    /** the webview is showing something we opened from the native ui */
    private var webShown = false
    /** ...and it is a game: leaving the game page returns to the native ui */
    private var launchedGame = false
    private var sawGame = false
    /** drop the webview history once the page we opened has loaded, so back returns to native */
    private var clearHistoryOnLoad = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings.load(this)
        blockAds = settings.blockAds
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
        gear = TextView(this).apply {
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
        try { android.net.http.HttpResponseCache.install(java.io.File(cacheDir, "http"), 50L * 1024 * 1024) } catch (_: Exception) {}
        token = getSharedPreferences("auth", MODE_PRIVATE).getString("token", "") ?: ""
        if (settings.nativeUi) {
            nativeUi = NativeUi(this, nativeHost).also { root.addView(it, 1, FrameLayout.LayoutParams(MATCH, MATCH)) }
            showNative()
        }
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
                val n = nativeUi
                when {
                    n != null && !webShown -> if (!n.back()) moveTaskToBack(true)
                    n != null && launchedGame -> showNative()
                    web.canGoBack() -> web.goBack()
                    n != null -> showNative()
                    else -> showSettings()
                }
            }
        })

        val link = intent?.data?.takeIf { isOurs(it) }?.toString()
        if (nativeUi != null) {
            when {
                link != null -> openWeb(link, game = false)
                // not logged in natively: load the site hidden once, it hands us its token if it has one
                token.isEmpty() -> web.loadUrl(HOME)
            }
        } else {
            val restored = savedInstanceState?.let { web.restoreState(it) } != null
            if (!restored) web.loadUrl(link ?: HOME)
        }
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
                if (isMainFrame) onPageMessage(msg.data)
            }
        }
        return w
    }

    private fun jsConfig(): String = JSONObject()
        .put("dynamic", settings.dynamic)
        .put("manual", settings.manualScale.toDouble())
        .put("start", settings.learnedScale.toDouble())
        .put("thermalCap", minOf(thermalCap, gameModeCap).toDouble())
        .put("report", true)
        .put("fpsLock", settings.fpsLock)
        .put("shadows", settings.shadows)
        .put("dprCap", settings.dprCap.toDouble())
        .put("msaa", settings.antialias)
        .apply {
            if (settings.nativeUi) {
                if (clearWebToken) put("clearToken", true) else if (token.isNotEmpty()) put("token", token)
            }
        }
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

    private fun onPageMessage(data: String?) {
        if (data == null) return
        try {
            val o = JSONObject(data)
            o.optString("log").takeIf { it.isNotEmpty() }?.let { log(it); return }
            if (o.has("token")) { onWebToken(o.optString("token"), o.optString("ev")); return }
            o.optString("mode").takeIf { it.isNotEmpty() }?.let { m ->
                appLog("mode $m")
                if (nativeUi != null && !webShown) return
                if (m == "game") sawGame = true
                // left the game through the site's own menu: back to the native screens
                if (m == "page" && launchedGame && sawGame) { showNative(); return }
                setGameMode(m == "game")
                return
            }
            val fps = o.getDouble("fps")
            val speed = o.optDouble("speed", 1.0)
            if (settings.dynamic) learnedScale = o.getDouble("scale").toFloat()
            if (!(settings.fpsCounter || settings.gameSpeed)) return
            val parts = ArrayList<String>(2)
            if (settings.fpsCounter) {
                parts += String.format(Locale.US, "%.0f fps  res %d%%", fps, (o.getDouble("scale") * 100).toInt())
            }
            if (settings.gameSpeed) parts += String.format(Locale.US, "speed %d%%", (speed * 100).toInt())
            fpsView.text = parts.joinToString("  ")
            val target = if (settings.fpsLock > 0) settings.fpsLock else 60
            val bad = (settings.fpsCounter && fps < target * 0.94) || (settings.gameSpeed && speed < 0.97)
            fpsView.setTextColor(if (bad) 0xFFFF6E6E.toInt() else Color.WHITE)
        } catch (_: Exception) {
        }
    }

    /** game page: landscape. every other page: portrait */
    private fun setGameMode(game: Boolean) {
        requestedOrientation = if (game) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    private fun onThermal(status: Int) {
        thermalCap = when {
            status >= PowerManager.THERMAL_STATUS_SEVERE -> 0.6f
            status >= PowerManager.THERMAL_STATUS_MODERATE -> 0.8f
            else -> 1f
        }
        appLog("thermal status $status, cap $thermalCap")
        if (::web.isInitialized) pushConfig()
    }

    private fun setGameLoading(loading: Boolean) {
        try {
            gameManager?.setGameState(GameState(loading, GameState.MODE_GAMEPLAY_INTERRUPTIBLE))
        } catch (_: Exception) {
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            // runs on a webview background thread; ad iframes and their scripts eat
            // cpu and gpu time the game needs
            if (blockAds && AdBlock.isAd(request.url)) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            val uri = request.url
            if (isOurs(uri)) return false
            openExternally(uri)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            setGameLoading(true)
            appLog("page start $url")
            // very old webview without document-start support: best effort, may run late
            if (!docStartSupported && isOurs(url?.let(Uri::parse))) view.evaluateJavascript(scriptWithConfig(), null)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            setGameLoading(false)
            appLog("page done $url")
            if (clearHistoryOnLoad && url != null && url != "about:blank") { clearHistoryOnLoad = false; view.clearHistory() }
            if (clearWebToken && isOurs(url?.let(Uri::parse))) { clearWebToken = false; installScript(view) }
            CookieManager.getInstance().flush()
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // the renderer crashed or was killed: rebuild instead of taking the app down
            appLog("renderer gone, crashed=${detail.didCrash()}")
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
            setPadding(pad, dp(8), pad, dp(8))
        }
        fun switch(label: String, on: Boolean, set: (Boolean) -> Unit) =
            Switch(this).apply {
                text = label
                isChecked = on
                setOnCheckedChangeListener { _, v -> set(v) }
                box.addView(this, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
            }
        fun header(t: String) = TextView(this).apply {
            text = t
            alpha = 0.7f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            box.addView(this, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(14) })
        }

        header("performance")
        switch("lock to 30 fps", s.fpsLock == 30) { s = s.copy(fpsLock = if (it) 30 else 0) }
        switch("shadows (big fps cost)", s.shadows) { s = s.copy(shadows = it) }
        val label = TextView(this)
        val bar = SeekBar(this)
        fun labelText() {
            val pct = Math.round(s.manualScale * 100)
            label.text = if (s.dynamic) "resolution: auto" else "resolution: $pct%"
            bar.isEnabled = !s.dynamic
            bar.alpha = if (s.dynamic) 0.4f else 1f
        }
        // 35..100 in steps of 5
        bar.apply {
            max = 13
            progress = Math.round((s.manualScale - Settings.MIN_SCALE) / 0.05f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    s = s.copy(manualScale = Settings.MIN_SCALE + p * 0.05f); labelText()
                }
                override fun onStartTrackingTouch(sb: SeekBar) {}
                override fun onStopTrackingTouch(sb: SeekBar) {}
            })
        }
        switch("auto resolution (learns your phone)", s.dynamic) { s = s.copy(dynamic = it); labelText() }
        labelText()
        box.addView(label, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(8) })
        box.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))

        TextView(this).apply {
            text = "pixel ratio"
            box.addView(this, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(8) })
        }
        val labels = arrayOf("1x (fast)", "1.5x", "2x (game default)")
        RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            Settings.DPR_CHOICES.forEachIndexed { i, v ->
                addView(RadioButton(this@MainActivity).apply {
                    id = i + 1
                    text = labels[i]
                    isChecked = s.dprCap == v
                })
            }
            setOnCheckedChangeListener { _, id -> s = s.copy(dprCap = Settings.DPR_CHOICES[id - 1]) }
            box.addView(this)
        }
        switch("antialiasing (slower)", s.antialias) { s = s.copy(antialias = it) }
        switch("block ads", s.blockAds) { s = s.copy(blockAds = it) }

        header("experimental")
        switch("native ui (1.14.12-EXP)", s.nativeUi) { s = s.copy(nativeUi = it) }

        header("overlay")
        switch("fps counter", s.fpsCounter) { s = s.copy(fpsCounter = it) }
        switch("game speed", s.gameSpeed) { s = s.copy(gameSpeed = it) }

        TextView(this).apply {
            text = "show log"
            setTextColor(0xFF8AB4F8.toInt())
            setPadding(0, dp(12), 0, dp(4))
            setOnClickListener { showLog() }
            box.addView(this, LinearLayout.LayoutParams(WRAP, WRAP))
        }

        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("settings  ·  v${BuildConfig.VERSION_NAME}")
            .setView(scroll)
            .setPositiveButton("done") { _, _ ->
                val old = settings
                settings = s
                blockAds = s.blockAds
                s.save(this)
                updateFpsVisibility()
                pushConfig()
                // pixel ratio / antialiasing are read when the game creates its renderer
                if (s.nativeUi != old.nativeUi) { recreate(); return@setPositiveButton }
                if (s.needsReload(old)) web.reload()
            }
            .setNeutralButton("reload") { _, _ -> web.reload() }
            .setNegativeButton("exit") { _, _ -> finish() }
            .setOnDismissListener { goImmersive() }
            .show()
    }

    private fun showLog() {
        val header = "[app] ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, android ${android.os.Build.VERSION.RELEASE}, " +
            "webview ${WebViewCompat.getCurrentWebViewPackage(this)?.versionName}, settings $settings"
        val text = (listOf(header) + logLines).joinToString("\n")
        val tv = TextView(this).apply {
            this.text = text
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setTextIsSelectable(true)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val scroll = ScrollView(this).apply { addView(tv) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("log")
            .setView(scroll)
            .setPositiveButton("copy") { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    ?.setPrimaryClip(android.content.ClipData.newPlainText("dynablocks log", text))
            }
            .setNeutralButton("clear") { _, _ -> logLines.clear() }
            .setNegativeButton("close", null)
            .setOnDismissListener { goImmersive() }
            .show()
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    // ------------------------------------------------------------------ native ui

    private val nativeHost = object : NativeUi.Host {
        override val token get() = this@MainActivity.token
        override fun saveToken(token: String) = setToken(token)
        override fun playGame(pathAndQuery: String) = openWeb(HOME.trimEnd('/') + pathAndQuery, game = true)
        override fun openSite(path: String) = openWeb(HOME.trimEnd('/') + path, game = false)
        override fun openSettings() = showSettings()
        override fun logout() {
            setToken("")
            clearWebToken = true
            installScript(web)
            web.loadUrl(HOME)   // hidden: wipes the site's copy of the token too
            nativeUi?.refreshToken("")
        }
    }

    private fun setToken(t: String) {
        if (t == token) return
        token = t
        getSharedPreferences("auth", MODE_PRIVATE).edit().putString("token", t).apply()
        installScript(web)
    }

    /** the site logged in or out inside the webview */
    private fun onWebToken(t: String, ev: String) {
        val n = nativeUi ?: return
        when {
            t.isNotEmpty() && t != token -> { setToken(t); n.refreshToken(t) }
            t.isEmpty() && ev == "remove" && token.isNotEmpty() && !clearWebToken -> { setToken(""); n.refreshToken("") }
        }
    }

    private fun openWeb(url: String, game: Boolean) {
        webShown = true
        launchedGame = game
        sawGame = false
        clearHistoryOnLoad = true
        nativeUi?.visibility = android.view.View.GONE
        gear.visibility = android.view.View.VISIBLE
        updateFpsVisibility()
        web.loadUrl(url)
    }

    private fun showNative() {
        val n = nativeUi ?: return
        if (webShown) web.loadUrl("about:blank")   // stop the game / page
        webShown = false
        launchedGame = false
        sawGame = false
        n.visibility = android.view.View.VISIBLE
        gear.visibility = android.view.View.GONE
        fpsView.visibility = android.view.View.GONE
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    private fun updateFpsVisibility() {
        if (nativeUi != null && !webShown) { fpsView.visibility = android.view.View.GONE; return }
        val show = settings.fpsCounter || settings.gameSpeed
        fpsView.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
        if (show) fpsView.text = "--"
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
        if (settings.dynamic && learnedScale > 0f && learnedScale != settings.learnedScale) {
            settings = settings.copy(learnedScale = learnedScale)
            settings.save(this)
            installScript(web)
        }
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
