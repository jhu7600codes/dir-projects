package com.fluffball.sim.pet

import kotlin.random.Random

/** local, offline speech lines. everything the pet says without the internet comes from here. */
object Reactions {
    private var last: String? = null

    private fun pick(list: List<String>): String {
        if (list.size == 1) return list[0]
        var s: String
        do {
            s = list[Random.nextInt(list.size)]
        } while (s == last)
        last = s
        return s
    }

    fun tap(mood: Mood): String = pick(
        when (mood) {
            Mood.HAPPY -> listOf("hehe, boop!", "hi hi hi!", "that tickles!", "boop received!", "*happy fluff noises*")
            Mood.CURIOUS -> listOf("ooh? what was that?", "is that a game?", "boop? boop!", "hmm, again?")
            Mood.SLEEPY -> listOf("mmh... five more minutes", "*yaaawn*", "i was napping...")
            Mood.SCARED -> listOf("eep!", "is it safe now?", "please be gentle...")
            Mood.GRUMPY -> listOf("hmph.", "not now.", "i'm busy being grumpy", "poke poke poke, rude")
            Mood.LONELY -> listOf("you're here!", "finally, attention!", "don't go away again")
        }
    )

    fun poked(): String = pick(listOf("hey! stop poking me!", "too many boops!", "my fluff is not a button!", "okay that's enough poking"))

    fun wokeUp(): String = pick(listOf("huh?! i'm awake, i'm awake!", "*blinks* ...was i asleep?", "you woke me up..."))

    fun pet(mood: Mood): String = pick(
        when (mood) {
            Mood.GRUMPY -> listOf("...okay, that's actually nice", "fine. you can keep going.", "grump level decreasing...")
            Mood.SCARED -> listOf("thank you... i feel safer", "pets make the scary go away", "*calms down*")
            Mood.LONELY -> listOf("i missed this so much", "don't stop, please", "*melts into your hand*")
            Mood.SLEEPY -> listOf("mmm... cozy...", "pets and naps, the best combo", "*sleepy purr*")
            else -> listOf("purrrrr...", "yes, right there!", "so fluffy, so loved", "*happy wiggle*", "best human ever")
        }
    )

    fun shake(): String = pick(listOf("whoa whoa whoa!", "the world is spinning!", "aaah, earthquake!", "my fluff is everywhere now", "stop shaking meee!"))

    fun loud(): String = pick(listOf("eek! what was that?!", "too loud! too loud!", "my ears!", "who's yelling?!", "*hides in own fluff*"))

    fun darkScared(): String = pick(listOf("it's so dark... are you there?", "who turned off the lights?", "i don't like the dark..."))

    fun darkSleepy(): String = pick(listOf("lights out... night night", "zzz time, finally", "*curls up in the dark*"))

    fun fallAsleep(): String = pick(listOf("so... sleepy... zzz", "nap time. don't wake me", "*falls asleep mid-sentence*"))

    fun lightBack(): String = pick(listOf("light! i can see again!", "oh hi, it's bright again", "phew, the lights are back"))

    fun wakeRested(): String = pick(listOf("good morning! fully charged!", "that was a great nap!", "*stretches all the fluff*"))

    fun welcomeBack(hours: Float, mood: Mood): String {
        val away = when {
            hours >= 24f -> "a whole ${(hours / 24f).toInt().coerceAtLeast(1)} day${if (hours >= 48f) "s" else ""}"
            hours >= 1.5f -> "${hours.toInt()} hours"
            hours >= 1f -> "an hour"
            else -> "a while"
        }
        return when (mood) {
            Mood.LONELY -> "you were gone for $away... i missed you"
            Mood.GRUMPY -> "$away?! hmph. i'm not talking to you. (ok i am)"
            Mood.SLEEPY -> "*yawn* oh, you're back after $away"
            else -> "you're back! it's been $away"
        }
    }

    fun hello(): String = pick(listOf("hi! i'm fluffball!", "hello hello!", "it's me, your fluffball!"))

    fun idle(mood: Mood): String = pick(
        when (mood) {
            Mood.HAPPY -> listOf("la la la~", "life is fluffy", "i feel great today!", "wanna play?", "*bounces happily*")
            Mood.CURIOUS -> listOf("what's out there?", "show me something with the camera!", "i wonder...", "hmm hmm hmm")
            Mood.SLEEPY -> listOf("*yaaawn*", "my battery is low...", "a nap sounds nice", "cover my light sensor, i wanna sleep")
            Mood.SCARED -> listOf("is it over?", "*trembles*", "i'm hiding in my fluff")
            Mood.GRUMPY -> listOf("hmph.", "everything is annoying", "i need pets. not that i care.", "grrr (tiny)")
            Mood.LONELY -> listOf("hello? anyone?", "pet me please...", "i'm so lonely...", "will you play with me?")
        }
    )

    fun lookingNoKey(): String = "no api key, so i'm using my own little eyes"

    fun visionFailed(): String = pick(listOf("my eyes went fuzzy...", "i couldn't see properly", "hmm, my vision glitched"))
}
