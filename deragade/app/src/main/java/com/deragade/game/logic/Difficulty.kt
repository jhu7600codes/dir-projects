package com.deragade.game.logic

/** how hard a run is. density scales how much optional debris the modes throw at you. */
enum class Difficulty(val label: String, val blurb: String, val health: Int, val density: Double, val bpmMul: Double, val invuln: Double) {
    CHILL("chill", "slower, fewer hazards, 7 health", 7, 0.5, 0.86, 1.8),
    NORMAL("normal", "the way it's meant to be", 5, 0.75, 1.0, 1.4),
    HARD("hard", "everything, all the time, 4 health", 4, 1.0, 1.06, 1.0),
}

/** daily challenge twist, picked from the date. */
enum class Modifier(val label: String, val blurb: String) {
    NONE("", ""),
    FAST("overclocked", "+20 bpm from the start"),
    GLASS("glass", "2 health. good luck"),
    NO_REGEN("no regen", "health never comes back"),
    DENSE("crowded", "way more debris"),
    SHIELDED("guarded", "free shield every mode");

    companion object {
        /** the daily's twist for a yyyymmdd seed, same for everyone that day */
        fun forDay(seed: Long): Modifier = entries[1 + kotlin.random.Random(seed * 31 + 7).nextInt(entries.size - 1)]
    }
}

/** chaos pairs that were impossible or unreadable in playtesting. */
object ChaosRules {
    private val banned = setOf(
        setOf("blackout", "sniper"),
        setOf("blackout", "mirror"),
        setOf("sniper", "slasher"),
        setOf("blackout", "freeze"),
    )
    fun allowed(a: Mode, b: Mode) = a.name != b.name && setOf(a.name, b.name) !in banned

    /** a random allowed pair. */
    fun pick(rng: kotlin.random.Random): ChaosMode {
        while (true) {
            val pool = Modes.basic().shuffled(rng)
            if (allowed(pool[0], pool[1])) return ChaosMode(pool[0], pool[1])
        }
    }
}
