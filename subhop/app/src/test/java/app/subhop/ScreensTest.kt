package app.subhop

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** renders each screen as a png in build/screens so the ui can be looked at without a phone */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val sample = listOf(
        Creator("1", "MrBeast", "u", tiktok = "mrbeast", ttName = "MrBeast", ttFollowers = 149_600_000, match = Match.LINKED),
        Creator("2", "Marques Brownlee", "u", tiktok = "mkbhd", ttName = "Marques Brownlee", ttFollowers = 4_200_000, match = Match.LINKED, followed = true),
        Creator("3", "Veritasium", "u", tiktok = "veritasium", ttName = "Veritasium", ttFollowers = 1_300_000, match = Match.GUESS),
        Creator("4", "Some Small Channel", "u", tiktok = "somesmallchannel", ttName = "ssc", match = Match.GUESS),
        Creator("5", "Tom Scott", "u", match = Match.NONE),
        Creator("6", "Kurzgesagt", "u", match = Match.UNCHECKED),
        Creator("7", "Linus Tech Tips", "u", tiktok = "linustech", match = Match.MANUAL, skipped = true),
        Creator("8", "Mark Rober", "u", tiktok = "markrober", ttFollowers = 12_000_000, match = Match.LINKED),
    )

    private fun shot(name: String, content: @Composable () -> Unit) {
        // the hop logo and spinners never stop animating, so drive the clock by hand
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SubhopTheme { androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
        }
        rule.mainClock.advanceTimeBy(900)
        // draw the window ourselves: captureToImage hangs under robolectric
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun welcome() = shot("1-welcome") { Welcome({}, {}, {}) }

    @Test fun list() = shot("2-list") {
        ListScreen(sample, Filter.ALL, Sort.ADDED, "", Progress(3, 8), {}, {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test fun follow() = shot("3-follow") { FollowMode(sample, {}, {}, {}, {}, null) }

    @Test fun followGuess() = shot("4-follow-guess") {
        FollowMode(sample.filter { it.match == Match.GUESS }, {}, {}, {}, {}, {})
    }

    @Test fun done() = shot("5-done") { FollowMode(sample.filter { it.followed }, {}, {}, {}, {}, null) }
}
