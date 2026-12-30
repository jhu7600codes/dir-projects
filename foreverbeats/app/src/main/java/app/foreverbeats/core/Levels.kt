package app.foreverbeats.core

import kotlin.math.roundToInt

/** a main level: its song, colours and how its sections are laid out */
data class LevelDef(
    val id: String,
    val name: String,
    val song: String,
    val rating: String,
    val stars: Int,
    val bg: Int,
    val accent: Int,
    val speed: Int,
    val diffFrom: Double,
    val diffTo: Double,
    val modes: List<Mode>,
    val seed: Long,
)

object Levels {
    val MAIN = listOf(
        LevelDef("romashki", "romashki", "music/romashki.mp3", "easy", 2,
            0xFF14261F.toInt(), 0xFFFFE27A.toInt(), 0, 1.0, 3.0,
            listOf(Mode.HOP, Mode.GLIDE, Mode.HOP, Mode.BOUNCE, Mode.HOP, Mode.GLIDE, Mode.HOP), 1001),
        LevelDef("polkovniku", "polkovniku nikto ne pishet", "music/polkovniku.mp3", "normal", 4,
            0xFF1A1F2E.toInt(), 0xFF7AC8FF.toInt(), 1, 2.5, 5.0,
            listOf(Mode.HOP, Mode.STOMP, Mode.GLIDE, Mode.HOP, Mode.ROLL, Mode.BOUNCE,
                Mode.HOP, Mode.GLIDE, Mode.STOMP, Mode.HOP), 2002),
        LevelDef("apoplexy", "apoplexy", "music/apoplexy.mp3", "hard", 6,
            0xFF261626.toInt(), 0xFFFF7AD9.toInt(), 1, 4.5, 7.0,
            listOf(Mode.HOP, Mode.GLIDE, Mode.ZIG, Mode.ROLL, Mode.SWING, Mode.HOP,
                Mode.SNAP, Mode.BOUNCE, Mode.ZIG, Mode.HOP), 3003),
        LevelDef("society", "society", "music/society.m4a", "insane", 9,
            0xFF1C0E10.toInt(), 0xFFFF4D5E.toInt(), 2, 6.5, 9.5,
            listOf(Mode.HOP, Mode.ZIG, Mode.STOMP, Mode.SWING, Mode.SNAP, Mode.GLIDE, Mode.ROLL,
                Mode.BOUNCE, Mode.ZIG, Mode.HOP, Mode.SNAP, Mode.SWING, Mode.STOMP, Mode.ZIG), 4004),
    )

    val SONGS = MAIN.map { it.song }

    /** sections for a main level so the level lasts as long as its song */
    fun plan(def: LevelDef, durationSec: Double): List<Section> {
        val speed = World.SPEEDS[def.speed]
        val total = ((durationSec - 2.5) * speed).roundToInt() - 16
        val n = def.modes.size
        return def.modes.mapIndexed { i, m ->
            val t = if (n == 1) 1.0 else i.toDouble() / (n - 1)
            Section(m, total / n, def.diffFrom + (def.diffTo - def.diffFrom) * t, def.speed)
        }
    }

    fun build(def: LevelDef, durationSec: Double) = Generator.build(plan(def, durationSec), def.seed)
}

/** the daily (5) and hourly (3) endless levels */
object Endless {
    const val DAILY = 5
    const val HOURLY = 3

    fun dailyKey(y: Int, m: Int, d: Int) = y * 10000L + m * 100L + d
    fun hourlyKey(y: Int, m: Int, d: Int, h: Int) = dailyKey(y, m, d) * 100L + h

    fun dailyDiff(i: Int) = 1.5 + i * 1.8
    fun hourlyDiff(i: Int) = 2.5 + i * 2.5

    data class Spec(val name: String, val seed: Long, val diff: Double, val song: String, val bg: Int, val accent: Int)

    private val PALETTE = listOf(
        0xFF151B26.toInt() to 0xFF8CF0C8.toInt(),
        0xFF20171C.toInt() to 0xFFFFA57A.toInt(),
        0xFF141A1A.toInt() to 0xFF7AE0FF.toInt(),
        0xFF1D1726.toInt() to 0xFFC6A0FF.toInt(),
        0xFF1B1B14.toInt() to 0xFFEAF07A.toInt(),
    )

    fun daily(key: Long, i: Int): Spec {
        val seed = key * 31 + i * 7919L + 17
        val r = Rng(seed)
        val (bg, ac) = PALETTE[(i + r.int(PALETTE.size)) % PALETTE.size]
        return Spec("daily ${i + 1}", seed, dailyDiff(i), Levels.SONGS[r.int(Levels.SONGS.size)], bg, ac)
    }

    fun hourly(key: Long, i: Int): Spec {
        val seed = key * 131 + i * 104729L + 3
        val r = Rng(seed)
        val (bg, ac) = PALETTE[(i * 2 + r.int(PALETTE.size)) % PALETTE.size]
        return Spec("hourly ${i + 1}", seed, hourlyDiff(i), Levels.SONGS[r.int(Levels.SONGS.size)], bg, ac)
    }

    fun plan(spec: Spec): List<Section> {
        val r = Rng(spec.seed xor 0x7777)
        val d = spec.diff
        val pool = ArrayList<Mode>()
        pool += listOf(Mode.HOP, Mode.HOP, Mode.GLIDE, Mode.BOUNCE)
        if (d >= 3) pool += listOf(Mode.STOMP, Mode.ROLL)
        if (d >= 5) pool += listOf(Mode.ZIG, Mode.SWING, Mode.SNAP)
        val speed = if (d >= 7) 2 else 1
        val sections = r.range(4, 6)
        val out = ArrayList<Section>()
        var last: Mode? = null
        repeat(sections) { i ->
            var m = if (i == 0) Mode.HOP else r.pick(pool)
            if (m == last) m = r.pick(pool)
            last = m
            val secs = r.range(8, 13)
            out += Section(m, (secs * World.SPEEDS[speed]).roundToInt(), d + (i - sections / 2) * 0.25, speed)
        }
        return out
    }

    fun build(spec: Spec) = Generator.build(plan(spec), spec.seed)
}
