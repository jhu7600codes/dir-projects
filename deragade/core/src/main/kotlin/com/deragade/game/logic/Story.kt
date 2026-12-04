package com.deragade.game.logic

/** who can stand on stage in a story scene */
enum class Cast { SHARD, PRISM, BUTCHER, QUEEN, SWARM, DERAGADE }

/** a short cutscene: a few characters and lines you tap through */
class Scene(val id: String, val cast: List<Cast>, val lines: List<String>)

/** a chapter is a run of the normal levels ending in its boss */
class Chapter(val title: String, val sub: String, val first: Int, val last: Int, val color: Int) {
    val levels get() = (first..last).toList()
}

/**
 * story mode: the 12 levels in 3 chapters, with cutscenes before the big moments and an ending.
 * progress is just "how many story levels are cleared", so it always goes in order.
 */
object Story {
    val chapters = listOf(
        Chapter("1. the cut", "the butcher", 0, 3, 0xFFFF2E4A.toInt()),
        Chapter("2. the hive", "swarm queen", 4, 7, 0xFFFFC23A.toInt()),
        Chapter("3. the glitch", "deragade", 8, 11, 0xFFE040FF.toInt()),
    )
    val size get() = chapters.last().last + 1

    private val before = mapOf(
        0 to Scene("prologue", listOf(Cast.PRISM, Cast.SHARD), listOf(
            "there was a light, and it was whole.",
            "then something glitched.",
            "the light broke into a thousand pieces.",
            "you're one of them. a shard.",
            "the others went quiet. you didn't.",
            "move. dodge. find the pieces.",
        )),
        3 to Scene("butcher", listOf(Cast.SHARD, Cast.BUTCHER), listOf(
            "something big is coming.",
            "the butcher took the first piece of the light.",
            "it cuts on the beat. two cuts close together and you're done.",
            "don't run from the blade. dash through it.",
        )),
        4 to Scene("hive", listOf(Cast.SHARD, Cast.PRISM), listOf(
            "the butcher falls apart. a piece of light is left behind.",
            "you feel a little brighter.",
            "but the hive heard it break.",
        )),
        7 to Scene("queen", listOf(Cast.SHARD, Cast.SWARM, Cast.QUEEN), listOf(
            "the swarm queen keeps the second piece.",
            "her swarm follows you everywhere you go.",
            "lead them into the red.",
        )),
        8 to Scene("glitch", listOf(Cast.SHARD, Cast.PRISM), listOf(
            "two pieces. the light flickers back on.",
            "and everything starts breaking faster.",
            "the glitch knows you're coming.",
        )),
        11 to Scene("deragade", listOf(Cast.SHARD, Cast.DERAGADE), listOf(
            "this is it. the thing that broke the light.",
            "it calls itself deragade.",
            "it doesn't hate you. it just doesn't stop.",
            "neither do you.",
        )),
    )

    val ending = Scene("ending", listOf(Cast.PRISM, Cast.SHARD), listOf(
        "the glitch goes still.",
        "the pieces find their way home.",
        "the light is whole again.",
        "almost. one shard is still out here, dancing.",
        "thanks for playing.",
    ))

    /** the cutscene to show before story level [level], if any */
    fun before(level: Int): Scene? = before[level]

    fun chapterOf(level: Int) = chapters.first { level in it.first..it.last }
}
