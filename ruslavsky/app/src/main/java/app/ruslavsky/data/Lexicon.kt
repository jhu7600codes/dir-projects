package app.ruslavsky.data

import app.ruslavsky.course.ExerciseMaker
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** one form of a word: "книгу", "кого, что" */
@Serializable
data class WordForm(val label: String, val form: String)

/** a dictionary word. the forms and the stress come from tools/make_course.py, straight from the grammar tables */
@Serializable
data class Entry(
    val word: String,
    val stress: String,
    val meaning: String,
    val pos: String,
    val forms: List<WordForm> = emptyList(),
    /** a form the grammar doesn't define yet, in words */
    val gap: String = "",
)

/** names are taught, but not quizzed as words */
val Entry.quizzable get() = pos != "имя"

/** assets/dictionary.json, with lookup by any form of a word */
class Lexicon(val entries: List<Entry>) {
    /** what a word in a sentence is: its dictionary word, and which forms of it these are */
    data class Hit(val entry: Entry, val labels: List<String>)

    private val byForm: Map<String, Hit> = buildMap {
        for (e in this@Lexicon.entries) {
            putIfAbsent(e.word, Hit(e, emptyList()))
            // "здрав буди" is one word in the dictionary but two in a sentence
            if (' ' in e.word) e.word.split(' ').forEach { putIfAbsent(it, Hit(e, emptyList())) }
            for ((form, same) in e.forms.groupBy { it.form }) {
                if (form != e.word) putIfAbsent(form, Hit(e, same.map { it.label }))
            }
        }
    }

    fun analyze(token: String): Hit? = ExerciseMaker.tokens(token).singleOrNull()?.let(byForm::get)

    /** finds words by russian meaning, by the word, or by any of its forms. plain letters work for ѣ, ѫ and є */
    fun search(query: String): List<Entry> {
        val q = ExerciseMaker.plain(query.trim().lowercase())
        if (q.isEmpty()) return entries.sortedBy { ExerciseMaker.plain(it.word) }
        fun rank(e: Entry): Int {
            val word = ExerciseMaker.plain(e.word)
            val meaning = ExerciseMaker.plain(e.meaning.lowercase())
            return when {
                word == q || meaning == q -> 0
                word.startsWith(q) || meaning.startsWith(q) -> 1
                e.forms.any { ExerciseMaker.plain(it.form) == q } -> 2
                q in word || q in meaning -> 3
                else -> 4
            }
        }
        return entries.map { it to rank(it) }.filter { it.second < 4 }.sortedBy { it.second }.map { it.first }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = Lexicon(json.decodeFromString(text))
    }
}
