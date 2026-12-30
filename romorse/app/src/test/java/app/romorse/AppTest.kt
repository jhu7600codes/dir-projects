package app.romorse

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.romorse.ui.spoken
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

    @Test fun `a read round can be finished and is remembered`() {
        ui.onNodeWithText("trainer").performClick()
        shot("lessons")
        ui.onNodeWithText("a b c d e").performClick()
        shot("lesson")
        ui.onNodeWithText("read").performScrollTo().performClick()
        repeat(ROUND) { i ->
            val said = ui.onNodeWithTag("question").fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.ContentDescription)!!.first()
            val answer = CodeBook.ROMORSE.codes.entries.first { spoken(it.value) == said }.key
            if (i == 0) {
                val wrong = "abcde".first { c ->
                    c != answer && ui.onAllNodes(hasTestTag("choice $c"))
                        .fetchSemanticsNodes().isNotEmpty()
                }
                ui.onNodeWithTag("choice $wrong").performClick()
                shot("read-wrong")
                ui.onNodeWithText("next").performClick()
            } else {
                ui.onNodeWithTag("choice $answer").performClick()
                ui.mainClock.advanceTimeBy(1000)
            }
        }
        ui.onNodeWithText("9 out of 10").assertIsDisplayed()
        shot("result")
        ui.onNodeWithText("lesson 1").performClick()
        ui.onNodeWithText("best 9").performScrollTo().assertIsDisplayed()
    }

    @Test fun `tap drill checks the code`() {
        ui.onNodeWithText("trainer").performClick()
        ui.onNodeWithText("u v w x y z").performClick()
        ui.onNodeWithText("tap").performScrollTo().performClick()
        send(".")
        ui.mainClock.advanceTimeBy(700)
        ui.onNodeWithText("you tapped").assertIsDisplayed()
        shot("tap-drill")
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
        ui.onNodeWithText("trainer").performClick()
        ui.onNodeWithText("e t i a n m").assertIsDisplayed()
        ui.onNodeWithText("back").performClick()
        ui.onNodeWithText("code table").performScrollTo().performClick()
        shot("table")
        ui.onNodeWithText("tap one to hear it.").assertIsDisplayed()
    }
}
