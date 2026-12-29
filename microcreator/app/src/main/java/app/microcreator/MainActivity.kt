package app.microcreator

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader
import java.io.File

/** a thin shell: the editor lives in assets/www, this gives it files, sharing and the back button. */
class MainActivity : ComponentActivity() {
    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private var pickCallback: ValueCallback<Array<Uri>>? = null
    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pickCallback?.onReceiveValue(if (uri == null) null else arrayOf(uri))
        pickCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        super.onCreate(savedInstanceState)
        root = FrameLayout(this)
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val i = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsetsCompat.CONSUMED
        }
        openEditor()
        onBackPressedDispatcher.addCallback(this) {
            web.evaluateJavascript("!!(window.mcBack && window.mcBack())") { handled ->
                if (handled != "true") moveTaskToBack(true)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun openEditor() {
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web = WebView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            overScrollMode = WebView.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            // the layout is built for normal text size, huge system fonts would break the toolbars
            settings.textZoom = settings.textZoom.coerceIn(85, 115)
            addJavascriptInterface(Bridge(), "Mc")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                    assets.shouldInterceptRequest(request.url)

                // nothing in the app links out, so never leave the editor (the bridge must not reach other pages)
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    root.removeView(view)
                    view.destroy()
                    openEditor()
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    pickCallback?.onReceiveValue(null)
                    pickCallback = callback
                    // file managers label .json files all kinds of ways, so only pictures get a filter
                    val image = params.acceptTypes.any { it.startsWith("image/") }
                    return runCatching { pick.launch(if (image) "image/*" else "*/*") }
                        .onFailure { pickCallback = null }.isSuccess
                }
            }
        }
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        web.loadUrl("https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/www/index.html")
    }

    override fun onDestroy() {
        root.removeAllViews()
        web.destroy()
        super.onDestroy()
    }

    /** called from js on a background thread. */
    private inner class Bridge {
        @JavascriptInterface
        fun save(name: String, mime: String, base64: String): Boolean {
            val image = mime == "image/png"
            val table = if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val folder = if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
            val row = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/MicroCreator")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            var uri: Uri? = null
            return runCatching {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val made = contentResolver.insert(table, row)!!.also { uri = it }
                contentResolver.openOutputStream(made)!!.use { it.write(bytes) }
                contentResolver.update(made, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }.onFailure { uri?.let { u -> runCatching { contentResolver.delete(u, null, null) } } }.isSuccess
        }

        @JavascriptInterface
        fun share(name: String, mime: String, base64: String) {
            runCatching {
                val dir = File(cacheDir, "shared").apply { mkdirs() }
                val old = System.currentTimeMillis() - 24 * 3600_000L
                dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
                val file = File(dir, File(name).name).apply { writeBytes(Base64.decode(base64, Base64.DEFAULT)) }
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
                val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri(name, uri)
                runOnUiThread { startActivity(Intent.createChooser(send, null)) }
            }
        }

        @JavascriptInterface
        fun copy(text: String) = runOnUiThread {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("MicroCreator", text))
        }
    }
}
