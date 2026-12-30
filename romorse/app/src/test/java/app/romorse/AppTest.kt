package app.romorse

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** clicks through the real app. set ROMORSE_SHOTS to a folder to keep a picture of each step. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h786dp-xhdpi")
class AppTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        val dir = System.getenv("ROMORSE_SHOTS") ?: return
        if (ui.mainClock.autoAdvance) ui.waitForIdle()
        val view = ui.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { view.draw(Canvas(bitmap)) }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun send(code: String) {
        code.forEach { s ->
            ui.onNodeWithTag("pad").performTouchInput {
                down(center)
                advanceEventTime(120L * units(s))
                up()
            }
            ui.mainClock.advanceTimeBy(120)
        }
    }

    @Test fun `translates both ways`() {
        shot("home")
        ui.onNodeWithText("translate").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("hi jhu 7!")
        ui.onNodeWithText("no code for !, so i left it out").assertIsDisplayed()
        shot("translate")
        ui.onNodeWithText("swap").performClick()
        ui.onNodeWithText("hi jhu 7").assertIsDisplayed()
        ui.onNodeWithText("next letter").performClick()
        ui.onNodeWithText("del").performClick()
        ui.onNodeWithText("next word").performClick()
        ui.onNode(hasSetTextAction()).performTextInput(".")
        ui.onNodeWithText("hi jhu 7 a").assertIsDisplayed()
        shot("translate-back")
    }

    @Test fun `tapping spells words`() {
        ui.onNodeWithText("tap").performClick()
        shot("tap-empty")
        ui.mainClock.autoAdvance = false
        listOf("/", "-...", "//.").forEach { send(it); ui.mainClock.advanceTimeBy(700) }
        ui.onNodeWithTag("message").assertTextEquals("jhu")
        ui.mainClock.advanceTimeBy(1000)
        send("-...")
        ui.mainClock.advanceTimeBy(700)
        send("./")
        ui.onNodeWithTag("pad").performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(300)
        ui.onNodeWithTag("message").assertTextEquals("jhu h")
        shot("tap")
        ui.onNodeWithTag("pad").performTouchInput { up() }
    }

    private fun assertOnTree(where: String) = ui.onNodeWithTag("tree")
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, where))

    @Test fun `tapping walks the tree`() {
        ui.onNodeWithText("trainer").performClick()
        assertOnTree("start")
        shot("tree")
        ui.mainClock.autoAdvance = false
        send("/"); assertOnTree("j")
        send("/"); assertOnTree("t")
        send("."); assertOnTree("u")
        ui.onNodeWithTag("pad").performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(60)
        shot("tree-walk")
        ui.onNodeWithTag("pad").performTouchInput { up() }
        ui.mainClock.advanceTimeBy(700)
        assertOnTree("v")
        ui.onNodeWithTag("message").assertTextEquals("v")
        // a new letter starts from the middle again
        send("-"); assertOnTree("e")
        send("/")
        ui.onNodeWithText("off the tree, start again").assertIsDisplayed()
    }

    @Test fun `touching the tree plays the way there`() {
        ui.onNodeWithText("normal morse").performClick()
        ui.onNodeWithText("trainer").performClick()
        shot("tree-morse")
        ui.mainClock.autoAdvance = false
        // e sits right next to the start: column 5 of 11, first row
        val rows = treeOf(CodeBook.MORSE).rows
        ui.onNodeWithTag("tree").performTouchInput {
            val cellW = width / 11f
            val cellH = minOf(height / rows.toFloat(), cellW * 1.5f)
            click(Offset(cellW * 4.5f, (height - cellH * rows) / 2 + cellH / 2))
        }
        ui.mainClock.advanceTimeBy(2000)
        assertOnTree("e")
    }

    @Test @Config(qualifiers = "w786dp-h360dp-land-xhdpi")
    fun `the tree fits sideways`() {
        ui.onNodeWithText("trainer").performScrollTo().performClick()
        shot("tree-land")
        ui.onNodeWithTag("pad").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w786dp-h360dp-land-xhdpi")
    fun `tapping fits sideways`() {
        ui.onNodeWithText("tap").performScrollTo().performClick()
        shot("tap-land")
        ui.onNodeWithTag("pad").assertIsDisplayed()
        ui.onNodeWithText("clear").assertIsDisplayed()
    }

    @Test fun `normal morse and the table`() {
        ui.onNodeWithText("normal morse").performClick()
        ui.onNodeWithText("code table").performScrollTo().performClick()
        shot("table")
        ui.onNodeWithText("tap one to hear it.").assertIsDisplayed()
    }
}
