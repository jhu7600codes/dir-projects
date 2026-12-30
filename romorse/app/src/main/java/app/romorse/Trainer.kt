package app.romorse

import kotlin.random.Random

enum class Drill(val label: String, val hint: String) {
    READ("read", "see the code, pick the letter"),
    LISTEN("listen", "hear the code, pick the letter"),
    TAP("tap", "see the letter, tap the code"),
}

const val ROUND = 10
const val PASS = 8

data class Question(val answer: Char, val choices: List<Char>)

/**
 * one round: everything from the lesson at least once, then a mix of the lesson and
 * the lessons before it. never the same letter twice in a row.
 */
fun makeRound(book: CodeBook, lesson: Int, random: Random = Random): List<Question> {
    val fresh = book.lessons[lesson].toList()
    val known = book.lessons.take(lesson + 1).joinToString("").toList()
    val answers = fresh.shuffled(random).toMutableList()
    while (answers.size < ROUND) {
        val pool = if (random.nextInt(2) == 0) known else fresh
        answers += pool.filter { it != answers.last() }.random(random)
    }
    return answers.map { answer ->
        // wrong choices come from the answer's own lesson, those are the easy ones to mix up
        val home = book.lessons.first { answer in it }
        val wrong = home.filter { it != answer }.toList().shuffled(random).take(3)
        Question(answer, (wrong + answer).sorted())
    }
}
