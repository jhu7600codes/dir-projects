package com.deragade.game.logic

/** one chunk of a level: a mode for a fixed number of bars. */
class Segment(val bars: Int, val make: () -> Mode)

/** hand-built run: fixed modes in a fixed order, fixed seed, a real ending. */
class LevelDef(
    val id: Int,
    val name: String,
    val blurb: String,
    val bpm: Double,
    val bpmStep: Double,
    val seed: Long,
    val segments: List<Segment>,
)

object Levels {
    private fun chaos(a: () -> Mode, b: () -> Mode): () -> Mode = { ChaosMode(a(), b()) }

    val all: List<LevelDef> = listOf(
        LevelDef(0, "first steps", "something big is coming", 128.0, 4.0, 101, listOf(
            Segment(8, ::JuggernautMode), Segment(8, ::CrownMode))),
        LevelDef(1, "cold open", "ice, rot and lasers", 136.0, 4.0, 202, listOf(
            Segment(8, ::FreezeMode), Segment(8, ::InfectionMode), Segment(8, ::SniperMode))),
        LevelDef(2, "the stalk", "it found you", 140.0, 4.0, 303, listOf(
            Segment(8, ::SlasherMode), Segment(8, ::BlackoutMode), Segment(8, ::SlasherMode))),
        LevelDef(3, "hot hands", "pass it on", 146.0, 4.0, 404, listOf(
            Segment(12, ::HotPotatoMode), Segment(8, ::MirrorMode), Segment(8, ::CrownMode))),
        LevelDef(4, "lights out", "they can see you. you can't", 152.0, 5.0, 505, listOf(
            Segment(8, ::BlackoutMode), Segment(8, ::SniperMode), Segment(8, chaos(::BlackoutMode, ::SniperMode)))),
        LevelDef(5, "backwards", "nothing is where it was", 158.0, 5.0, 606, listOf(
            Segment(12, ::MirrorMode), Segment(8, chaos(::MirrorMode, ::FreezeMode)), Segment(8, ::JuggernautMode))),
        LevelDef(6, "rot", "everything spreads", 164.0, 6.0, 707, listOf(
            Segment(12, ::InfectionMode), Segment(12, chaos(::InfectionMode, ::HotPotatoMode)))),
        LevelDef(7, "deragade", "all of it. at once.", 172.0, 6.0, 808, listOf(
            Segment(8, ::SlasherMode), Segment(8, ::CrownMode), Segment(8, chaos(::SlasherMode, ::JuggernautMode)),
            Segment(8, chaos(::BlackoutMode, ::MirrorMode)), Segment(8, chaos(::SniperMode, ::CrownMode)))),
    )
}
