package app.romorse

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** settings and trainer scores, kept in shared preferences */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("romorse", Context.MODE_PRIVATE)

    private var bookState by mutableStateOf(
        CodeBook.entries.find { it.name == prefs.getString("book", null) } ?: CodeBook.ROMORSE,
    )
    private var unitState by mutableIntStateOf(prefs.getInt("unit", 120))
    private var pitchState by mutableIntStateOf(prefs.getInt("pitch", 600))
    private var soundState by mutableStateOf(prefs.getBoolean("sound", true))
    private val scores = mutableStateMapOf<String, Int>().apply {
        prefs.all.forEach { (k, v) -> if (k.startsWith("score.") && v is Int) put(k, v) }
    }

    var book: CodeBook
        get() = bookState
        set(v) { bookState = v; prefs.edit().putString("book", v.name).apply() }

    /** length of one dot in ms */
    var unit: Int
        get() = unitState
        set(v) { unitState = v; prefs.edit().putInt("unit", v).apply() }

    var pitch: Int
        get() = pitchState
        set(v) { pitchState = v; prefs.edit().putInt("pitch", v).apply() }

    var sound: Boolean
        get() = soundState
        set(v) { soundState = v; prefs.edit().putBoolean("sound", v).apply() }

    private fun key(book: CodeBook, lesson: Int, drill: Drill) = "score.${book.name}.$lesson.${drill.name}"

    fun best(book: CodeBook, lesson: Int, drill: Drill): Int? = scores[key(book, lesson, drill)]

    fun saveScore(book: CodeBook, lesson: Int, drill: Drill, score: Int) {
        val k = key(book, lesson, drill)
        if (score > (scores[k] ?: -1)) {
            scores[k] = score
            prefs.edit().putInt(k, score).apply()
        }
    }
}
