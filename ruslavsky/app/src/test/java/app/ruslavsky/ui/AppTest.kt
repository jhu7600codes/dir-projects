package app.ruslavsky.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.ruslavsky.MainActivity
import app.ruslavsky.RuslavskyApp
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.robolectric.RuntimeEnvironment

/** taps through the real app on a fake phone, and saves pictures to app/build/outputs/roborazzi/ */
abstract class AppTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    protected val app get() = RuntimeEnvironment.getApplication() as RuslavskyApp

    // the current lesson's node pulses forever, so the clock is driven by hand
    protected fun settle() = repeat(3) {
        Thread.sleep(40) // room works on its own threads
        compose.mainClock.advanceTimeBy(400)
    }

    protected fun start() {
        compose.mainClock.autoAdvance = false
        settle()
    }

    protected fun shot(name: String) {
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    protected fun has(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    protected fun waitFor(text: String) {
        repeat(60) { if (has(text)) return; settle() }
        shot("failed")
        error("never showed up: $text")
    }

    protected fun tap(text: String) {
        compose.onAllNodesWithText(text).onLast().performClick()
        settle()
    }

    protected fun finish(vararg ids: String) = runBlocking {
        ids.forEach { app.repository.completeCourseLesson(app.course.lesson(it), mistakes = 0) }
    }
}
