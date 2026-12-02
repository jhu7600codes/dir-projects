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
    val boss: Boolean = false,
)

object Levels {
    private fun chaos(a: () -> Mode, b: () -> Mode): () -> Mode = { ChaosMode(a(), b()) }
    private fun bossSeg(make: () -> BossMode): Segment {
        val m = make()
        // card + every phase, so the level ends right as the boss dies
        return Segment(1 + m.phases * m.barsPerPhase, make)
    }

    val all: List<LevelDef> = listOf(
        LevelDef(0, "first steps", "something big is coming", 118.0, 4.0, 101, listOf(
            Segment(8, ::JuggernautMode), Segment(8, ::CrownMode))),
        LevelDef(1, "cold open", "ice and rot", 124.0, 4.0, 202, listOf(
            Segment(8, ::FreezeMode), Segment(8, ::InfectionMode))),
        LevelDef(2, "the stalk", "something's watching", 128.0, 4.0, 303, listOf(
            Segment(8, ::SniperMode), Segment(8, ::SlasherMode))),
        LevelDef(3, "the butcher", "boss", 130.0, 0.0, 404, listOf(bossSeg(::ButcherBoss)), boss = true),
        LevelDef(4, "hot hands", "pass it on", 134.0, 4.0, 505, listOf(
            Segment(12, ::HotPotatoMode), Segment(8, ::CrownMode))),
        LevelDef(5, "lights out", "trust the beat", 138.0, 4.0, 606, listOf(
            Segment(8, ::BlackoutMode), Segment(8, ::JuggernautMode), Segment(8, chaos(::BlackoutMode, ::CrownMode)))),
        LevelDef(6, "backwards", "nothing is where it was", 142.0, 4.0, 707, listOf(
            Segment(12, ::MirrorMode), Segment(8, chaos(::MirrorMode, ::InfectionMode)))),
        LevelDef(7, "swarm queen", "boss", 144.0, 0.0, 808, listOf(bossSeg(::QueenBoss)), boss = true),
        LevelDef(8, "rot", "everything spreads", 148.0, 4.0, 909, listOf(
            Segment(12, ::InfectionMode), Segment(12, chaos(::InfectionMode, ::HotPotatoMode)))),
        LevelDef(9, "crossfire", "from every side", 152.0, 4.0, 1010, listOf(
            Segment(8, ::SniperMode), Segment(8, chaos(::SniperMode, ::CrownMode)), Segment(8, ::FreezeMode))),
        LevelDef(10, "overload", "no breaks", 156.0, 4.0, 1111, listOf(
            Segment(8, ::SlasherMode), Segment(8, chaos(::SlasherMode, ::JuggernautMode)), Segment(8, chaos(::FreezeMode, ::HotPotatoMode)))),
        LevelDef(11, "deragade", "final boss", 160.0, 0.0, 1212, listOf(bossSeg(::FinalBoss)), boss = true),
    )
}
