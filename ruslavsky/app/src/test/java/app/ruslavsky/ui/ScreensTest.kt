package app.ruslavsky.ui

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h786dp-xhdpi")
class ScreensTest : AppTest() {
    @Test
    fun `a story, with one wrong answer`() {
        finish("m1-l1", "m1-l2", "m1-l3", "m1-l4", "m1-l5", "m1-l6")
        start()
        waitFor("новый друг")
        compose.onNodeWithContentDescription("история").performClick()
        waitFor("показать перевод")
        repeat(4) { tap("дальше") }
        waitFor("кто такая Анна?")
        tap("мама")
        tap("друг")
        shot("5-story")
        repeat(4) { tap("дальше") }
        tap("другом")
        tap("закончить историю")
        waitFor("не совсем")
        tap("дальше")
        waitFor("1 ошибка")
    }

    @Test
    fun `dictionary, search and the table of forms`() {
        start()
        compose.onNodeWithContentDescription("словарь").performClick()
        waitFor("искать по-русски")
        shot("6-dictionary")
        compose.onNode(hasSetTextAction()).performTextInput("книгу")
        waitFor("кни\u0301га")
        tap("кни\u0301га")
        waitFor("формы")
        assertTrue(has("книгам"))
        shot("7-word")
    }

    @Test
    fun `flashcards, quiz and progress`() {
        finish("m1-l1", "m1-l2", "m1-l3", "m1-l4", "m1-l5", "m1-l6", "m2-l1", "m2-l2", "m2-l3", "m2-l4")
        start()
        tap("карточки")
        waitFor("показать ответ")
        tap("показать ответ")
        waitFor("хорошо")
        shot("8-card")
        compose.onNode(hasText("хорошо") and androidx.compose.ui.test.hasClickAction()).performClick()
        waitFor("показать ответ")
        tap("викторина")
        waitFor("10 вопросов")
        repeat(40) { if (!has("вставь") && !has("по-руславски") && !has("что это значит")) settle() }
        assertTrue(has("вставь") || has("по-руславски") || has("что это значит"))
        shot("9-quiz")
        tap("успехи")
        waitFor("уровень")
        assertTrue(has("1 день"))
        shot("10-progress")
    }
}
