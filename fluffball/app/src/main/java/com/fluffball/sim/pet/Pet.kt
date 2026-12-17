package com.fluffball.sim.pet

import kotlin.math.max
import kotlin.math.min

enum class Mood(val key: String) {
    HAPPY("happy"),
    CURIOUS("curious"),
    SLEEPY("sleepy"),
    SCARED("scared"),
    GRUMPY("grumpy"),
    LONELY("lonely");

    companion object {
        fun parse(value: String?): Mood? {
            val v = value?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.key == v }
        }
    }
}

/** one-shot body animations the pet view plays on top of its mood animation. */
enum class Anim { BOUNCE, SQUISH, SHIVER, WIGGLE, NOD }

data class PetStats(
    val happiness: Float = 70f,
    val energy: Float = 80f,
    val social: Float = 70f,
    val fear: Float = 0f,
    val grump: Float = 0f,
    val curiosity: Float = 25f,
    val bornAt: Long = System.currentTimeMillis(),
    val lastUpdated: Long = System.currentTimeMillis(),
    val interactions: Long = 0,
)

object PetRules {
    const val MAX = 100f
    private const val MAX_OFFLINE_MS = 72L * 60 * 60 * 1000

    fun clamp(v: Float) = min(MAX, max(0f, v))

    /** live decay while the app is open. */
    fun tick(s: PetStats, dtMs: Long, sleeping: Boolean, now: Long): PetStats {
        val minutes = dtMs / 60_000f
        val seconds = dtMs / 1000f
        return s.copy(
            happiness = clamp(s.happiness - 0.25f * minutes),
            energy = clamp(s.energy + (if (sleeping) 3f else -0.2f) * minutes),
            social = clamp(s.social - (if (sleeping) 0.1f else 0.4f) * minutes),
            fear = clamp(s.fear - (if (sleeping) 4f else 2f) * seconds),
            grump = clamp(s.grump - 0.5f * seconds),
            curiosity = clamp(s.curiosity - 0.6f * seconds),
            lastUpdated = now,
        )
    }

    /** catch-up decay for the time the app was closed. the pet naps a bit, but misses you. */
    fun offline(s: PetStats, now: Long): PetStats {
        val elapsed = (now - s.lastUpdated).coerceIn(0L, MAX_OFFLINE_MS)
        val minutes = elapsed / 60_000f
        return s.copy(
            happiness = clamp(s.happiness - 0.12f * minutes),
            energy = clamp(s.energy + 0.6f * minutes),
            social = clamp(s.social - 0.3f * minutes),
            fear = 0f,
            grump = if (minutes > 5f) 0f else s.grump,
            curiosity = if (minutes > 5f) clamp(20f + min(40f, minutes / 6f)) else s.curiosity,
            lastUpdated = now,
        )
    }

    fun moodOf(s: PetStats, sleeping: Boolean): Mood = when {
        sleeping -> Mood.SLEEPY
        s.fear >= 45f -> Mood.SCARED
        s.grump >= 45f -> Mood.GRUMPY
        s.energy < 20f -> Mood.SLEEPY
        s.social < 25f -> Mood.LONELY
        s.happiness < 25f -> Mood.GRUMPY
        s.curiosity >= 40f -> Mood.CURIOUS
        else -> Mood.HAPPY
    }

    /** how a seen mood nudges the stats, so vision reactions have lasting effects. */
    fun applyVisionMood(s: PetStats, mood: Mood): PetStats = when (mood) {
        Mood.HAPPY -> s.copy(happiness = clamp(s.happiness + 8f), social = clamp(s.social + 4f))
        Mood.CURIOUS -> s.copy(curiosity = clamp(s.curiosity + 45f), happiness = clamp(s.happiness + 2f))
        Mood.SLEEPY -> s.copy(energy = clamp(s.energy - 6f))
        Mood.SCARED -> s.copy(fear = clamp(s.fear + 55f))
        Mood.GRUMPY -> s.copy(grump = clamp(s.grump + 50f), happiness = clamp(s.happiness - 3f))
        Mood.LONELY -> s.copy(social = clamp(s.social - 8f))
    }

    fun animFor(mood: Mood): Anim = when (mood) {
        Mood.HAPPY -> Anim.BOUNCE
        Mood.CURIOUS -> Anim.WIGGLE
        Mood.SLEEPY -> Anim.NOD
        Mood.SCARED -> Anim.SHIVER
        Mood.GRUMPY -> Anim.SQUISH
        Mood.LONELY -> Anim.NOD
    }
}
