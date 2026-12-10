package app.thewind.game

/**
 * touch -> strokes. there are no buttons or touch zones for steering: every finger is a gust of
 * wind. the touch layer feeds raw pointer moves in, a session drains them once per frame.
 * positions in here are already in world units (screen height = Physics.VIEW_H).
 */
class Input {
    class Stroke(val id: Long, val startX: Float, val startY: Float, val startFracX: Float, val startFracY: Float) {
        var x = startX
        var y = startY
        var totalX = 0f
        var totalY = 0f
        var frameX = 0f          // movement since the session last looked
        var frameY = 0f
        var age = 0f
        var down = true
        var consumed = false     // a session can mark a stroke as "used up" (hook release etc.)
    }

    private val lock = Any()
    private val live = LinkedHashMap<Long, Stroke>()
    private val ended = ArrayList<Stroke>()

    fun down(id: Long, x: Float, y: Float, fx: Float, fy: Float) = synchronized(lock) {
        live[id] = Stroke(id, x, y, fx, fy)
    }

    fun move(id: Long, x: Float, y: Float) = synchronized(lock) {
        val s = live[id] ?: return@synchronized
        val dx = x - s.x; val dy = y - s.y
        s.frameX += dx; s.frameY += dy
        s.totalX += dx; s.totalY += dy
        s.x = x; s.y = y
    }

    fun up(id: Long) = synchronized(lock) {
        live.remove(id)?.let { it.down = false; ended += it }
    }

    fun clear() = synchronized(lock) { live.clear(); ended.clear() }

    /** everything that happened since the last frame. frame deltas are reset afterwards. */
    fun drain(dt: Float, out: ArrayList<Stroke>) = synchronized(lock) {
        out.clear()
        for (s in live.values) { s.age += dt; out += snapshot(s) ; s.frameX = 0f; s.frameY = 0f }
        for (s in ended) out += s
        ended.clear()
    }

    // the session gets a copy so the touch thread can keep writing
    private fun snapshot(s: Stroke) = Stroke(s.id, s.startX, s.startY, s.startFracX, s.startFracY).also {
        it.x = s.x; it.y = s.y; it.totalX = s.totalX; it.totalY = s.totalY
        it.frameX = s.frameX; it.frameY = s.frameY; it.age = s.age; it.down = true; it.consumed = s.consumed
    }

    fun markConsumed(id: Long) = synchronized(lock) { live[id]?.consumed = true }
}
