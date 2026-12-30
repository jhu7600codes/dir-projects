package app.foreverbeats.core

/** the eight ways to move. names are our own. */
enum class Mode(val label: String) {
    HOP("hop"),       // tap / hold to jump
    STOMP("stomp"),   // hold longer for a bigger jump
    GLIDE("glide"),   // hold to rise, let go to sink
    ROLL("roll"),     // tap on a surface to flip gravity
    BOUNCE("bounce"), // tap for a hop in mid air
    ZIG("zig"),       // hold to go up diagonally, let go to go down
    SNAP("snap"),     // tap on a surface to teleport to the opposite one
    SWING("swing"),   // tap anywhere to flip gravity, floaty
}

enum class Kind {
    BLOCK,      // solid 1x1
    SPIKE_UP,   // hazard pointing up
    SPIKE_DOWN, // hazard pointing down
    ORB,        // tap inside it to jump
    FLIP_ORB,   // tap inside it to flip gravity
    PAD,        // launches you on touch
    PORTAL,     // changes mode (see [Obj.mode])
    GRAV_UP,    // gravity flipped (fall up)
    GRAV_DOWN,  // normal gravity
    SPEED,      // speed change (see [Obj.speed])
    END,
}

data class Obj(
    val kind: Kind,
    val x: Int,
    val y: Int,
    val mode: Mode? = null,
    val speed: Int = 1,
) {
    var id: Int = 0
}

class LevelData(
    val objs: List<Obj>,
    val endX: Int,
    val startMode: Mode,
    val startSpeed: Int,
) {
    /** objects bucketed by column for quick lookups */
    val byCol: Array<IntArray>

    init {
        objs.forEachIndexed { i, o -> o.id = i }
        val lists = Array(endX + 8) { ArrayList<Int>(4) }
        for (o in objs) if (o.x in lists.indices) lists[o.x].add(o.id)
        byCol = Array(lists.size) { lists[it].toIntArray() }
    }

    val lengthTiles: Int get() = endX
}

object World {
    const val FLOOR = 0.0
    const val CEIL = 12.0
    val SPEEDS = doubleArrayOf(8.6, 10.4, 12.6, 15.2)
}
