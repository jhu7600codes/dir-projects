package app.romorse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** the lamp and the tone together, plus playing whole messages */
class Signal(private val beeper: Beeper, private val store: Store) {
    var lit by mutableStateOf(false)
        private set

    /** which letter of the message is playing, spaces not counted. -1 when nothing is. */
    var at by mutableIntStateOf(-1)
        private set

    /** the part of that letter that has sounded so far */
    var sent by mutableStateOf("")
        private set
    private var job: Job? = null

    fun key(down: Boolean) {
        lit = down
        beeper.key(down && store.sound, store.pitch)
    }

    fun play(scope: CoroutineScope, words: List<String>, book: CodeBook = store.book) {
        stop()
        job = scope.launch {
            val me = coroutineContext[Job]
            try {
                val unit = store.unit.toLong()
                var index = 0
                words.forEachIndexed { w, word ->
                    if (w > 0) delay(unit * (WORD_GAP - LETTER_GAP))
                    word.forEach { c ->
                        at = index++
                        sent = ""
                        book.codes.getValue(c).forEachIndexed { i, symbol ->
                            if (i > 0) delay(unit)
                            sent += symbol
                            key(true)
                            delay(unit * units(symbol))
                            key(false)
                        }
                        delay(unit * LETTER_GAP)
                    }
                }
            } finally {
                // a newer play() may already own the lamp
                if (job === me) quiet()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        quiet()
    }

    private fun quiet() {
        key(false)
        at = -1
        sent = ""
    }
}

/**
 * turns presses into symbols, symbols into letters, and pauses into the gaps between them.
 */
class TapKey(
    private val scope: CoroutineScope,
    private val signal: Signal,
    private val book: CodeBook,
    private val unit: () -> Int,
    private val tick: () -> Unit,
    private val onLetter: (String) -> Unit,
    private val onWord: () -> Unit = {},
) {
    /** what the press would be if you let go now, null when not pressed */
    var held by mutableStateOf<Char?>(null)
        private set
    var code by mutableStateOf("")
        private set
    private var timer: Job? = null

    fun down() {
        if (held != null) return
        timer?.cancel()
        signal.stop()
        signal.key(true)
        held = DOT
        timer = scope.launch {
            delay(dashFrom(unit()))
            held = DASH
            tick()
            if (book.hasSlash) {
                delay(slashFrom(unit()) - dashFrom(unit()))
                held = SLASH
                tick()
            }
        }
    }

    fun up(heldMs: Long) {
        if (held == null) return
        timer?.cancel()
        signal.key(false)
        held = null
        if (code.length < MAX) code += book.symbolFor(heldMs, unit())
        timer = scope.launch {
            // roomier than the played gaps, thumbs need a moment
            delay(unit() * 5L)
            val done = code
            code = ""
            onLetter(done)
            delay(unit() * 7L)
            onWord()
        }
    }

    /** drops whatever is half typed */
    fun reset() {
        timer?.cancel()
        if (held != null) signal.key(false)
        held = null
        code = ""
    }

    private companion object { const val MAX = 8 }
}
