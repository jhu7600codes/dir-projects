package app.subhop

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(0), navigationBarStyle = SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        setContent {
            SubhopTheme {
                // a surface sets the text color for everything inside, so nothing falls back to black
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) { App() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // back in subhop, so the floating bar over tiktok isn't needed
        Overlay.hide(this)
    }
}

fun Context.open(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "nothing can open that link", Toast.LENGTH_SHORT).show()
    }
}

/** tiktok's app claims these links, so this opens the profile right in tiktok when it's installed */
fun tiktokProfile(handle: String) = "https://www.tiktok.com/@$handle"
fun tiktokSearch(q: String) = "https://www.tiktok.com/search/user?q=" + Uri.encode(q)
const val TAKEOUT_URL = "https://takeout.google.com/settings/takeout/custom/youtube"
