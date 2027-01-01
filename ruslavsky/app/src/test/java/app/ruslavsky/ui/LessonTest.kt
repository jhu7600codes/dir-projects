package app.ruslavsky.ui

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import app.ruslavsky.course.ExerciseMaker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h786dp-xhdpi")
class LessonTest : AppTest() {
    @Test
    fun `the first lesson, every answer right`() {
        start()
        waitFor("первые шаги")
        shot("1-map")
        tap("1")
        waitFor("подсказка")
        shot("2-tip")
        tap("начать")
        playLesson("m1-l1")
        waitFor("урок пройден")
        assertTrue(has("без ошибок"))
        shot("4-done")
        tap("дальше")
        waitFor("модуль 1")
        runBlocking {
            assertEquals(setOf("m1-l1"), app.repository.courseDone.first())
            val p = app.repository.progress.first()
            assertEquals(1, p.streak)
            assertEquals(15, p.totalXp)
            assertEquals(5, p.wordsSeen)
        }
    }

    /** answers each exercise from the course data, by tapping like a person would */
    private fun playLesson(id: String) {
        val lesson = app.course.lesson(id)
        val entries = app.lexicon.entries
        val seen = mutableSetOf<String>()
        fun picture(kind: String) { if (seen.add(kind)) shot("3-$kind") }
        repeat(60) {
            settle()
            when {
                has("урок пройден") -> return
                has("новое слово") -> { picture("new-word"); tap("понятно") }
                has("что это значит?") -> {
                    picture("meaning")
                    tap(entries.first { e -> e.word in lesson.words && compose.onAllNodesWithText(e.word).fetchSemanticsNodes().isNotEmpty() }.meaning)
                    tap("проверить"); tap("дальше")
                }
                has("как будет «") -> {
                    picture("word")
                    tap(entries.first { has("как будет «${it.meaning}»?") }.word)
                    tap("проверить"); tap("дальше")
                }
                has("найди пары") -> {
                    picture("match")
                    entries.filter { it.word in lesson.words }.forEach { e ->
                        if (compose.onAllNodesWithText(e.word).fetchSemanticsNodes().isNotEmpty()) { tap(e.word); tap(e.meaning) }
                    }
                    tap("дальше")
                }
                has("переведи на русский") -> {
                    picture("build-russian")
                    val words = compose.onAllNodesWithText("нажми на слово", substring = true).fetchSemanticsNodes()
                    assertTrue(words.isNotEmpty())
                    val s = lesson.sentences.filter { s -> s.v.split(' ').all { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() } }.maxBy { it.v.length }
                    ExerciseMaker.tokens(s.e).forEach { tap(it) }
                    tap("проверить"); tap("дальше")
                }
                has("переведи на руславский") -> {
                    picture("build-slavic")
                    val s = lesson.sentences.first { compose.onAllNodesWithText(it.e).fetchSemanticsNodes().isNotEmpty() }
                    ExerciseMaker.tokens(s.v).forEach { tap(it) }
                    tap("проверить"); tap("дальше")
                }
                has("напиши по-руславски") -> {
                    val s = lesson.sentences.first { compose.onAllNodesWithText(it.e).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode(hasSetTextAction()).performTextInput(s.v)
                    picture("type")
                    tap("проверить"); tap("дальше")
                }
            }
        }
        error("the lesson never ended")
    }
}
