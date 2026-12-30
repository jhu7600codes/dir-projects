package app.romorse

/** where a code sits on the chart, in grid cells. the start is at 0, 0. */
data class Spot(val x: Int, val y: Int, /** the line goes down first, then across */ val elbow: Boolean = false)

/**
 * the decoder chart: start in the middle, every symbol takes you one step along a branch,
 * and where you stop is the letter.
 */
class Tree(val spots: Map<String, Spot>) {
    val left = spots.values.minOf { it.x }
    val columns = spots.values.maxOf { it.x } - left + 1
    val rows = spots.values.maxOf { it.y } + 1

    /** as far as this code gets before it falls off the tree */
    fun reach(code: String): String = (code.length downTo 0).map { code.take(it) }.first { it in spots }
}

fun treeOf(book: CodeBook) = if (book == CodeBook.ROMORSE) romorseTree else morseTree

/** slashes go down the trunk. at every stop dots branch off left and dashes branch off right. */
private val romorseTree = Tree(buildMap {
    for (tens in 0..3) {
        val trunk = "/".repeat(tens)
        val y = tens * 2
        put(trunk, Spot(0, y))
        put("$trunk.", Spot(-1, y))
        put("$trunk..", Spot(-2, y))
        put("$trunk...", Spot(-3, y))
        put("$trunk.-", Spot(-1, y + 1))
        put("$trunk./", Spot(-2, y + 1))
        put("$trunk-", Spot(1, y))
        put("$trunk-.", Spot(2, y))
        put("$trunk-..", Spot(3, y))
        put("$trunk-...", Spot(4, y))
    }
}.filterKeys { it.isEmpty() || CodeBook.ROMORSE.decode(it) != null })

/** laid out like the classic a to z chart, with the numbers added at the ends */
private val morseTree = Tree(mapOf(
    "" to Spot(0, 0),
    "." to Spot(-1, 0), ".." to Spot(-2, 0), "..." to Spot(-3, 0), "...." to Spot(-4, 0), "....." to Spot(-5, 0),
    "....-" to Spot(-4, 1), "...-" to Spot(-3, 1), "...--" to Spot(-4, 2),
    "..-" to Spot(-2, 1), "..-." to Spot(-3, 2), "..--" to Spot(-2, 2), "..---" to Spot(-2, 3),
    ".-" to Spot(-1, 1), ".-." to Spot(-2, 4, elbow = true), ".-.." to Spot(-3, 4),
    ".--" to Spot(-1, 5), ".--." to Spot(-2, 5), ".---" to Spot(-1, 6), ".----" to Spot(-1, 7),
    "-" to Spot(1, 0), "--" to Spot(2, 0), "---" to Spot(3, 0), "----" to Spot(4, 0), "-----" to Spot(5, 0),
    "----." to Spot(4, 1), "---." to Spot(3, 1), "---.." to Spot(3, 2),
    "--." to Spot(2, 3), "--.-" to Spot(3, 3), "--.." to Spot(2, 4), "--..." to Spot(2, 5),
    "-." to Spot(1, 6), "-.-" to Spot(2, 6), "-.--" to Spot(3, 6), "-.-." to Spot(3, 7),
    "-.." to Spot(1, 7), "-..-" to Spot(2, 7), "-..." to Spot(1, 8), "-...." to Spot(1, 9),
))
