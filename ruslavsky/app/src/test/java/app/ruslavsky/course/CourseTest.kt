package app.ruslavsky.course

import app.ruslavsky.data.Lexicon
import app.ruslavsky.data.quizzable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class CourseTest {
    private val course = Course.parse(File("src/main/assets/course.json").readText())
    private val lexicon = Lexicon.parse(File("src/main/assets/dictionary.json").readText())

    @Test
    fun `every module ends with a story and a challenge, every section with a gold lesson`() {
        assertEquals(4, course.sections.size)
        for (section in course.sections) {
            section.modules.forEachIndexed { i, module ->
                val kinds = module.lessons.map { it.kind }
                val end = listOf(Kind.STORY, Kind.CHALLENGE) + if (i == section.modules.lastIndex) listOf(Kind.GOLD) else emptyList()
                assertEquals(module.id, end, kinds.dropWhile { it == Kind.LESSON })
            }
        }
        assertEquals(course.lessons.size, course.lessons.map { it.id }.distinct().size)
    }

    @Test
    fun `every word is taught once, and before it is used`() {
        val known = mutableSetOf<String>()
        for (lesson in course.lessons) {
            lesson.words.forEach { assertTrue("$it taught twice", known.add(it)) }
            for (text in lesson.sentences.map { it.v } + lesson.parts.filter { !it.isQuestion }.map { it.v }) {
                for (token in ExerciseMaker.tokens(text)) {
                    val hit = lexicon.analyze(token)
                    assertNotNull("${lesson.id}: $token", hit)
                    assertTrue("${lesson.id}: $token wasn't taught yet", hit!!.entry.word in known)
                }
            }
        }
        assertEquals(lexicon.entries.map { it.word }.toSet(), known)
    }

    @Test
    fun `the requested words are there`() {
        for (w in listOf("нянько", "файный", "барз", "гварити", "дякую", "здрав буди")) assertTrue(w, lexicon.entries.any { it.word == w })
    }

    @Test
    fun `the forms are the ones from the grammar tables`() {
        fun forms(word: String) = lexicon.entries.first { it.word == word }.forms.map { it.form }
        assertEquals("друг друга другу други другам".split(' '), forms("друг"))
        assertEquals("дом дом дому доми домам".split(' '), forms("дом"))
        assertEquals("жена жену жене жени женам".split(' '), forms("жена"))
        assertEquals("окно окно окну окна окнам".split(' '), forms("окно"))
        assertEquals("гварити гварим гвариш гварит гваримо гварите гварят гварил гварила гварило гварили гвари гварите".split(' '), forms("гварити"))
        assertEquals("читати читам читаш читат читамо читате читают читал читала читало читали читай читайте".split(' '), forms("читати"))
        assertEquals("файный файная файное файные файного файный файную файное файному файной файным".split(' '), forms("файный"))
        // the grammar doesn't say how нянько changes, so nothing is made up
        assertEquals(emptyList<String>(), forms("нянько"))
    }

    @Test
    fun `stress is on the second to last syllable`() {
        fun stress(word: String) = lexicon.entries.first { it.word == word }.stress
        assertEquals("гвари\u0301ти", stress("гварити"))
        assertEquals("ня\u0301нько", stress("нянько"))
        assertEquals("хлѣб", stress("хлѣб"))
        assertEquals("рѫ\u0301ка", stress("рѫка"))
        assertEquals("здрав бу\u0301ди", stress("здрав буди"))
    }

    @Test
    fun `every lesson makes sensible exercises`() {
        for (seed in 1..5) {
            val maker = ExerciseMaker(course, lexicon.entries, Random(seed))
            for (lesson in course.lessons) {
                val exercises = maker.make(lesson)
                if (lesson.kind == Kind.STORY) {
                    assertTrue(exercises.single() is Exercise.Story)
                    continue
                }
                assertTrue("${lesson.id} has too few exercises", exercises.size >= 8)
                if (lesson.kind == Kind.GOLD) assertTrue(exercises.first() is Exercise.Story)
                for (e in exercises) when (e) {
                    is Exercise.PickMeaning -> { assertEquals(e.word.meaning, e.options[e.answer]); assertEquals(lesson.id, 4, e.options.distinct().size) }
                    is Exercise.PickWord -> { assertEquals(e.word.word, e.options[e.answer]); assertEquals(lesson.id, 4, e.options.distinct().size) }
                    is Exercise.BuildRussian -> assertTrue(e.tiles.containsAll(e.answer))
                    is Exercise.BuildSlavic -> assertTrue(e.tiles.containsAll(e.answer) && e.tiles.none { ' ' in it })
                    is Exercise.Match -> assertTrue("${lesson.id} match", e.pairs.size >= 3 && e.pairs.map { it.second }.distinct().size == e.pairs.size)
                    is Exercise.TypeSlavic -> assertTrue(ExerciseMaker.sameText(e.slavic, e.slavic))
                    is Exercise.NewWord, is Exercise.Story -> Unit
                }
                if (lesson.kind == Kind.LESSON) {
                    assertEquals(lesson.id, lesson.words, exercises.filterIsInstance<Exercise.NewWord>().map { it.word.word })
                    // all the kinds the app promises
                    for (kind in listOf(Exercise.PickMeaning::class, Exercise.Match::class, Exercise.BuildRussian::class, Exercise.BuildSlavic::class, Exercise.TypeSlavic::class)) {
                        assertTrue("${lesson.id} has no $kind", exercises.any { kind.isInstance(it) })
                    }
                }
            }
        }
    }

    @Test
    fun `typed answers forgive case, punctuation and today's letters, not endings`() {
        assertTrue(ExerciseMaker.sameText("Нянько читат книгу", "нянько читат книгу."))
        assertFalse(ExerciseMaker.sameText("хлеб", "хлѣб"))
        assertTrue(ExerciseMaker.soundsSame("хлеб", "хлѣб"))
        assertTrue(ExerciseMaker.soundsSame("рука", "рѫка"))
        assertTrue(ExerciseMaker.soundsSame("Аз ем джу!", "аз єм джу."))
        assertFalse(ExerciseMaker.soundsSame("аз гварит", "аз гварим"))
    }

    @Test
    fun `the dictionary finds words by meaning, by form and with plain letters`() {
        assertEquals("хлѣб", lexicon.search("хлеб").first().word)
        assertEquals("рѫка", lexicon.search("рука").first().word)
        assertEquals("книга", lexicon.search("книгу").first().word)
        assertEquals("нянько", lexicon.search("отец").first().word)
        assertEquals("гварити", lexicon.search("говорить").first().word)
        assertEquals(lexicon.entries.size, lexicon.search("").size)
        assertEquals(emptyList<Any>(), lexicon.search("qqq"))
        assertEquals("кого, что", lexicon.analyze("книгу,")!!.labels.single())
    }

    @Test
    fun `practice lessons mix lessons from all over the course`() {
        val exercises = ExerciseMaker(course, lexicon.entries, Random(7)).practice(listOf("m1-l2", "m4-l3", "m9-l1", "m12-l1").map(course::lesson))
        assertTrue(exercises.size >= 12)
        assertTrue(exercises.none { it is Exercise.NewWord })
        assertTrue(lexicon.entries.count { it.quizzable } > 150)
    }
}
