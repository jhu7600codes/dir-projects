package app.romorse

const val DOT = '.'
const val DASH = '-'
const val SLASH = '/'

/** how long each symbol sounds, counted in dots */
fun units(symbol: Char) = when (symbol) {
    DOT -> 1
    DASH -> 3
    else -> 6
}

const val LETTER_GAP = 3
const val WORD_GAP = 7

/** roman numerals with . for I, - for V and / for X. good for 1 to 39. */
fun numeral(n: Int): String {
    require(n in 1..39)
    return "/".repeat(n / 10) +
        listOf("", ".", "..", "...", ".-", "-", "-.", "-..", "-...", "./")[n % 10]
}

fun romanName(code: String) =
    code.replace(DOT, 'I').replace(DASH, 'V').replace(SLASH, 'X')

data class Encoded(val words: List<String>, val skipped: Set<Char>)

enum class CodeBook(
    val label: String,
    /** what separates words when a message is written down */
    val wordMark: Char,
    val codes: Map<Char, String>,
    val lessons: List<String>,
) {
    ROMORSE(
        "romorse", '|',
        ("abcdefghijklmnopqrstuvwxyz" + "1234567890").withIndex()
            .associate { (i, c) -> c to numeral(i + 1) },
        listOf("abcde", "fghij", "klmno", "pqrst", "uvwxyz", "12345", "67890"),
    ),
    MORSE(
        "normal morse", '/',
        mapOf(
            'a' to ".-", 'b' to "-...", 'c' to "-.-.", 'd' to "-..", 'e' to ".", 'f' to "..-.",
            'g' to "--.", 'h' to "....", 'i' to "..", 'j' to ".---", 'k' to "-.-", 'l' to ".-..",
            'm' to "--", 'n' to "-.", 'o' to "---", 'p' to ".--.", 'q' to "--.-", 'r' to ".-.",
            's' to "...", 't' to "-", 'u' to "..-", 'v' to "...-", 'w' to ".--", 'x' to "-..-",
            'y' to "-.--", 'z' to "--..",
            '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-", '5' to ".....",
            '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.", '0' to "-----",
        ),
        listOf("etianm", "surwdk", "gohvfl", "pjbxcyzq", "12345", "67890"),
    );

    private val chars = codes.entries.associate { (c, code) -> code to c }

    val hasSlash get() = this == ROMORSE

    fun decode(code: String): Char? = chars[code]

    /** keeps the letters and numbers we have codes for, and reports the rest */
    fun encode(text: String): Encoded {
        val skipped = linkedSetOf<Char>()
        val words = text.lowercase().split(Regex("\\s+")).map { word ->
            word.filter { c -> (c in codes).also { if (!it) skipped += c } }
        }.filter { it.isNotEmpty() }
        return Encoded(words, skipped)
    }

    fun write(words: List<String>): String =
        words.joinToString(" $wordMark ") { w -> w.map { codes.getValue(it) }.joinToString(" ") }

    /** reads written code. a word break is the word mark, a new line, or 3+ spaces. */
    fun read(input: String): String {
        val clean = input
            .replace("…", "...")
            .replace(Regex("[–—−_]"), "-")
            .replace(Regex("[·•∙]"), ".")
        // in normal morse a slash is a word break, in romorse it's a symbol
        val breaks = if (hasSlash) Regex("\\||\\n| {3,}") else Regex("[|/\\n]| {3,}")
        return clean.split(breaks).map { word ->
            word.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                .map { decode(it) ?: '?' }.joinToString("")
        }.filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** which symbol a press of this length is */
    fun symbolFor(heldMs: Long, unitMs: Int): Char = when {
        heldMs < dashFrom(unitMs) -> DOT
        !hasSlash || heldMs < slashFrom(unitMs) -> DASH
        else -> SLASH
    }
}

/** halfway between the ideal lengths: 1 and 3 dots, then 3 and 6 dots */
fun dashFrom(unitMs: Int) = unitMs * 2L
fun slashFrom(unitMs: Int) = unitMs * 9L / 2
