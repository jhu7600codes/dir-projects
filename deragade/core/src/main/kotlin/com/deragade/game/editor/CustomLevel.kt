package com.deragade.game.editor

import com.deragade.game.logic.Beam
import com.deragade.game.logic.Band
import com.deragade.game.logic.Box
import com.deragade.game.logic.Game
import com.deragade.game.logic.Hazard
import com.deragade.game.logic.Kind
import com.deragade.game.logic.LANES
import com.deragade.game.logic.LANE_W
import com.deragade.game.logic.Laser
import com.deragade.game.logic.Mode
import com.deragade.game.logic.Modes
import com.deragade.game.logic.Orb
import com.deragade.game.logic.Power
import com.deragade.game.logic.Ring
import com.deragade.game.logic.Spokes
import com.deragade.game.logic.laneOf
import com.deragade.game.logic.laneX
import kotlin.math.cos
import kotlin.math.sin

/** everything you can put on the timeline. */
enum class EvType(val label: String, val color: Int, val row: Int) {
    BEAM("beam", 0xFFFF2E6E.toInt(), 0),
    BAND("band", 0xFFFF2E6E.toInt(), 0),
    LASER("laser", 0xFFFF4AD8.toInt(), 0),
    SLASH("slash", 0xFFFF2E4A.toInt(), 0),
    BLOCK("block", 0xFFFF6E8E.toInt(), 1),
    BAR("bar", 0xFFFF6E8E.toInt(), 1),
    RING("ring", 0xFFFFA0C0.toInt(), 1),
    SPOKES("spokes", 0xFFFFA0C0.toInt(), 1),
    ORB("orb", 0xFFFFA0C0.toInt(), 1),
    RAM("charge", 0xFFFF7A2E.toInt(), 1),
    SHIELD("shield", 0xFF22E5FF.toInt(), 2),
    SLOWMO("slow-mo", 0xFFB48CFF.toInt(), 2),
    MAGNET("magnet", 0xFFFFF27A.toInt(), 2),
    CHUNK("mode", 0xFFE040FF.toInt(), 3),
    SHAKE("shake", 0xFFFFFFFF.toInt(), 3),
    FLASH("flash", 0xFFFFFFFF.toInt(), 3);

    /** telegraphed types: the event's beat is when it *hits*, the warning runs before it */
    val telegraphed get() = this == BEAM || this == BAND || this == LASER || this == SLASH || this == SPOKES || this == RAM
    val hasWarn get() = telegraphed
    val hasLen get() = this == BEAM || this == BAND || this == LASER || this == SLASH || this == SPOKES || this == BLOCK || this == BAR || this == ORB || this == RAM
    val hasAngle get() = this == LASER || this == RING || this == SPOKES
    val hasDir get() = this == BLOCK || this == RAM || this == SPOKES
    val hasCount get() = this == SPOKES || this == CHUNK
    val positional get() = this != SHAKE && this != FLASH && this != CHUNK
}

/**
 * one thing on the timeline. x is 0..1 across, y is 0..1 down the arena (scaled to the
 * real screen shape when played). meaning of the knobs depends on [type]:
 * size scales it, angle aims lasers / ring gaps / spokes, dir picks where blocks and charges
 * come from, warn is the telegraph length in beats, len how long it stays (or crosses).
 */
class Ev(
    var type: EvType,
    var beat: Double,
    var x: Double = 0.5,
    var y: Double = 0.5,
    var size: Double = 1.0,
    var angle: Double = 0.0,
    var dir: Int = 0,
    var warn: Double = 2.0,
    var len: Double = defaultLen(type),
    var count: Int = defaultCount(type),
) {
    fun copy() = Ev(type, beat, x, y, size, angle, dir, warn, len, count)

    /** when the event starts existing on the field (warning included) */
    val appears get() = if (type.telegraphed) beat - warn else beat

    fun toMap(): Map<String, Any?> = linkedMapOf("t" to type.name, "b" to beat, "x" to x, "y" to y, "s" to size,
        "a" to angle, "d" to dir, "w" to warn, "l" to len, "c" to count)

    companion object {
        fun defaultLen(t: EvType) = when (t) {
            EvType.BEAM, EvType.BAND -> 0.5
            EvType.LASER, EvType.SLASH -> 0.25
            EvType.SPOKES -> 6.0
            EvType.BLOCK, EvType.BAR -> 2.4
            EvType.ORB -> 8.0
            EvType.RAM -> 1.6
            EvType.CHUNK -> 4.0   // bars
            else -> 1.0
        }
        fun defaultCount(t: EvType) = when (t) { EvType.SPOKES -> 2; EvType.CHUNK -> 0; else -> 1 }

        fun fromMap(m: Map<String, Any?>): Ev? {
            val t = runCatching { EvType.valueOf(m.s("t", "")) }.getOrNull() ?: return null
            return Ev(t, m.d("b", 0.0), m.d("x", 0.5), m.d("y", 0.5), m.d("s", 1.0), m.d("a", 0.0),
                m.i("d", 0), m.d("w", 2.0), m.d("l", defaultLen(t)), m.i("c", defaultCount(t)))
        }
    }
}

object Palette {
    val colors = intArrayOf(
        0xFF22E5FF.toInt(), 0xFFFF2E6E.toInt(), 0xFFFFC23A.toInt(), 0xFF7CFF5A.toInt(),
        0xFFB48CFF.toInt(), 0xFFFF7A2E.toInt(), 0xFF4AF2C8.toInt(), 0xFFE040FF.toInt(),
    )
    val backgrounds = listOf("grid", "streaks", "rings", "stars", "dots")
    val styles = listOf("crown", "slasher", "infection", "freeze", "juggernaut", "hot potato", "blackout", "mirror", "sniper", "chaos", "boss", "tutorial", "menu")
    /** the premade modes a chunk can run, by index */
    fun chunkMode(i: Int): Mode = Modes.basic()[i.coerceIn(0, Modes.basic().size - 1)]
    fun chunkName(i: Int) = Modes.basic()[i.coerceIn(0, Modes.basic().size - 1)].name
    val chunkCount get() = Modes.basic().size
}

class CustomLevel(
    var id: String = newId(),
    var name: String = "untitled",
    var creator: String = "",
    var bpm: Double = 130.0,
    var style: String = "crown",
    var color: Int = 0,
    var background: Int = 0,
    var bars: Int = 16,
    var verified: Boolean = false,
    /** set once uploaded, so you can see/delete it online */
    var onlineId: String = "",
    val events: MutableList<Ev> = ArrayList(),
) {
    val accent get() = Palette.colors[color.coerceIn(0, Palette.colors.size - 1)]
    val beats get() = bars * 4

    fun sorted() = events.sortedBy { it.appears }

    fun toJson(): String = Json.write(linkedMapOf(
        "v" to 1, "id" to id, "name" to name, "creator" to creator, "bpm" to bpm, "style" to style,
        "color" to color, "bg" to background, "bars" to bars, "verified" to verified, "online" to onlineId,
        "events" to events.map { it.toMap() },
    ))

    fun copy(): CustomLevel = fromJson(toJson())!!

    companion object {
        fun newId() = java.lang.Long.toHexString(System.currentTimeMillis()) + "-" + (1000..9999).random()

        @Suppress("UNCHECKED_CAST")
        fun fromJson(text: String): CustomLevel? = runCatching {
            val m = Json.parse(text) as Map<String, Any?>
            CustomLevel(
                id = m.s("id", newId()), name = m.s("name", "untitled").take(32), creator = m.s("creator", "").take(20),
                bpm = m.d("bpm", 130.0).coerceIn(60.0, 240.0), style = m.s("style", "crown"),
                color = m.i("color", 0), background = m.i("bg", 0), bars = m.i("bars", 16).coerceIn(1, 256),
                verified = m.b("verified", false), onlineId = m.s("online", ""),
                events = (m["events"] as? List<Any?> ?: emptyList()).mapNotNull { (it as? Map<String, Any?>)?.let(Ev::fromMap) }
                    .take(MAX_EVENTS).toMutableList(),
            )
        }.getOrNull()

        const val MAX_EVENTS = 3000
    }
}

/**
 * turns events into real hazards. [abs] maps a level beat to the game's beat clock.
 * pure: the editor preview uses it too.
 */
object Spawner {
    fun hazards(e: Ev, aspect: Double, abs: (Double) -> Double, px: Double = 0.5, py: Double = 1.0): List<Hazard> {
        val x = e.x.coerceIn(0.0, 1.0)
        val y = e.y.coerceIn(0.0, 1.0) * aspect
        val hit = abs(e.beat)
        val sz = e.size.coerceIn(0.3, 4.0)
        return when (e.type) {
            EvType.BEAM -> listOf(Beam(laneOf(x), hit, hit + e.len, e.warn))
            EvType.SLASH -> listOf(Beam(laneOf(x), hit, hit + e.len, e.warn, Kind.SLASH))
            EvType.BAND -> { val h = 0.16 * sz; listOf(Band((y - h / 2).coerceIn(0.0, aspect - h), h, hit, hit + e.len, e.warn)) }
            EvType.LASER -> {
                val a = Math.toRadians(e.angle)
                val dx = cos(a); val dy = sin(a)
                listOf(Laser(x - dx * 3, y - dy * 3, dx, dy, hit, hit + e.len, e.warn))
            }
            EvType.RING -> listOf(Ring(x, y, hit, 0.32 * sz, 0.03, Math.toRadians(e.angle), 1.25))
            EvType.SPOKES -> listOf(Spokes(x, y, e.count.coerceIn(1, 6), 0.5 * sz, Math.toRadians(e.angle),
                if (e.dir % 2 == 0) 0.5 else -0.5, hit, hit + e.len, e.warn))
            EvType.ORB -> listOf(Orb(x, y, hit, e.len, 0.2))
            EvType.BLOCK -> {
                val s = 0.1 * sz
                val cross = e.len.coerceIn(0.5, 8.0)
                listOf(when (e.dir % 4) {
                    0 -> Box(x - s / 2, -s, s, s, 0.0, (aspect + s) / cross, hit)
                    1 -> Box(1.0, y - s / 2, s, s, -(1 + s) / cross, 0.0, hit)
                    2 -> Box(x - s / 2, aspect, s, s, 0.0, -(aspect + s) / cross, hit)
                    else -> Box(-s, y - s / 2, s, s, (1 + s) / cross, 0.0, hit)
                })
            }
            EvType.BAR -> {
                val h = 0.035
                val speed = (aspect + h) / e.len.coerceIn(0.5, 8.0)
                val g0 = laneOf(x).coerceIn(0, LANES - 2) * LANE_W
                val g1 = g0 + 2 * LANE_W
                listOfNotNull(
                    if (g0 > 0) Box(0.0, -h, g0, h, 0.0, speed, hit) else null,
                    if (g1 < 1.0) Box(g1, -h, 1.0 - g1, h, 0.0, speed, hit) else null,
                )
            }
            EvType.RAM -> {
                val cross = e.len.coerceIn(0.6, 6.0)
                // charge starts moving at the hit beat; it exists (off-screen) from the warning on
                if (e.dir % 2 == 0) {
                    val lane = laneOf(x).coerceIn(0, LANES - 2)
                    val h = 0.42
                    listOf(Box(lane * LANE_W, -h, 2 * LANE_W, h, 0.0, (aspect + h) / cross, hit, Kind.RAM))
                } else {
                    val w = 0.45
                    val left = e.dir % 4 == 3
                    val band = (y - 0.15).coerceIn(0.0, aspect - 0.3)
                    listOf(Box(if (left) -w else 1.0, band, w, 0.3, if (left) (1 + w) / cross else -(1 + w) / cross, 0.0, hit, Kind.RAM))
                }
            }
            else -> emptyList()
        }
    }

    fun power(e: Ev) = when (e.type) {
        EvType.SHIELD -> Power.SHIELD
        EvType.SLOWMO -> Power.SLOWMO
        EvType.MAGNET -> Power.MAGNET
        else -> null
    }
}

/**
 * plays a [CustomLevel] inside the normal game loop. level beat 0 is right after the 1-bar
 * title card. [from] skips ahead (practice from the editor cursor).
 */
class CustomMode(val level: CustomLevel, private val from: Double = 0.0) :
    Mode(level.name, if (level.creator.isBlank()) "custom level" else "by ${level.creator}", level.accent) {
    private val queue = level.sorted().filter { it.beat >= from - 0.001 || (it.type == EvType.CHUNK && it.beat + chunkBars(it) * 4 > from) }
    private var next = 0
    private class Running(val mode: Mode, val startBeat: Int, val endBeat: Int)
    private val chunks = ArrayList<Running>()

    override val musicStyle get() = level.style

    private fun chunkBars(e: Ev) = e.len.toInt().coerceIn(1, 64)

    /** level beat right now */
    private fun now(g: Game) = g.modeBeat - Game.CARD_BEATS + from
    private fun abs(g: Game, levelBeat: Double) = g.modeStart + Game.CARD_BEATS + levelBeat - from

    override fun update(g: Game, dt: Double) {
        val t = now(g)
        while (next < queue.size && queue[next].appears <= t + 1e-6) {
            fire(g, queue[next])
            next++
        }
        for (c in chunks) c.mode.update(g, dt)
    }

    private fun fire(g: Game, e: Ev) {
        when (e.type) {
            EvType.CHUNK -> {
                val m = Palette.chunkMode(e.count)
                val start = e.beat.toInt()
                chunks += Running(m, start, start + chunkBars(e) * 4)
                m.start(g)
            }
            EvType.SHAKE -> g.shake += 10.0 * e.size
            EvType.FLASH -> { g.flashT = 0.35 * e.size; g.flashColor = level.accent }
            EvType.SHIELD, EvType.SLOWMO, EvType.MAGNET ->
                g.spawnPickup(Spawner.power(e)!!, e.x, e.y * g.aspect, 8.0)
            else -> g.hazards += Spawner.hazards(e, g.aspect, { abs(g, it) }, g.player.x, g.player.y)
        }
    }

    override fun onBeat(g: Game, mb: Int) {
        val lb = (mb - Game.CARD_BEATS + from).toInt()
        val it = chunks.iterator()
        while (it.hasNext()) {
            val c = it.next()
            if (lb >= c.endBeat) { c.mode.end(g); it.remove(); continue }
            // the chunk thinks it's a normal mode that just finished its title card
            c.mode.onBeat(g, Game.CARD_BEATS + (lb - c.startBeat))
        }
    }

    override fun end(g: Game) { chunks.forEach { it.mode.end(g) }; chunks.clear() }
}
