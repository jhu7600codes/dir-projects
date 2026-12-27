package app.deanara.core

import kotlin.math.*

enum class Tile { grass, road, plaza, water, crop, path, pier, sand }
enum class Kind(val w: Int, val h: Int, val label: String) { palace(9, 5, "palace"), hall(6, 4, "town hall"), market(6, 3, "market"), barracks(6, 4, "barracks"), post(4, 3, "post office"), farm(5, 3, "farm"), house(4, 3, "house") }
class Bld(val k: Kind, val x: Int, val y: Int, val col: Int, val wall: Int, val no: String, val n: Int = -1) { val w get() = k.w; val h get() = k.h; val dx get() = x + w / 2f; val dy get() = y + h + 0.35f }
/** t: tree pine cactus rock snowpine flower lamp pole booth fire tent */
class Obj(val t: String, val x: Float, val y: Float, val s: Float = 1f, val c: Int = 0)
class Exit(val to: Int, val side: Char, val pos: Int) { var border = false; var gx = 0f; var gy = 0f; var ix = 0f; var iy = 0f; var booth = false; var bx = 0f; var by = 0f; val vert get() = side == 'N' || side == 'S' }
class Npc(var x: Float, var y: Float, val p: Person?, val pet: Pet?, val still: Boolean = false, val hx: Float = -1f, val hy: Float = -1f) { var dir = 0; var ph = -1f; var wait = 0f; var gx = 0f; var gy = 0f; var left = 0f; var flip = false }
class Crop(val x: Float, val y: Float, val id: Int)

/** the walkable town of one province. same world + province = same town every time */
class Town(val sim: Sim, val id: Int) {
    val n = 44; val mid = n / 2; val land = sim.geo.lands[id]; val owner = sim.w.provs[id].o; val biome = land.biome
    val t = Array(n * n) { Tile.grass }; val solid = BooleanArray(n * n); val blds = mutableListOf<Bld>(); val objs = mutableListOf<Obj>(); val exits = mutableListOf<Exit>(); val npcs = mutableListOf<Npc>(); val crops = mutableListOf<Crop>()
    var water: Char? = null; var pierX = -1f; var pierY = -1f; val hasPier get() = pierX >= 0
    fun at(x: Int, y: Int) = y * n + x
    fun inside(x: Int, y: Int) = x in 0 until n && y in 0 until n
    fun bld(k: Kind) = blds.firstOrNull { it.k == k }

    init {
        val w = sim.w; val g = sim.geo.lands; val p = w.provs[id]; val r = Rng(seedOf(w.seed, "town", id)); val c = sim.ownerOf(id); val cap = c?.cap == id
        val sides = mapOf('N' to mutableListOf<Int>(), 'E' to mutableListOf(), 'S' to mutableListOf(), 'W' to mutableListOf())
        for (q in land.nbs) { val a = atan2(g[q].y - land.y, g[q].x - land.x) * 180 / PI; sides[if (a > -45 && a <= 45) 'E' else if (a > 45 && a <= 135) 'S' else if (a > -135 && a <= -45) 'N' else 'W']!! += q }
        if (land.coast) { val s = listOf('W', 'E', 'S', 'N').minBy { sides[it]!!.size }; water = s; val (a, b) = if (s == 'N' || s == 'S') 'W' to 'E' else 'N' to 'S'; for (q in sides[s]!!.toList()) (if (sides[a]!!.size <= sides[b]!!.size) sides[a]!! else sides[b]!!) += q; sides[s]!!.clear() }
        fun paint(x: Int, y: Int, a: Int, b: Int, k: Tile) { for (j in y until y + b) for (i in x until x + a) if (inside(i, j)) t[at(i, j)] = k }
        water?.let { s -> for (k in 0 until n) { val d = 5 + (noise(seedOf(id, w.seed), k / 5.0, 3.0) * 3).toInt(); for (j in 0..d) { val (x, y) = when (s) { 'N' -> k to j; 'S' -> k to n - 1 - j; 'W' -> j to k; else -> n - 1 - j to k }; t[at(x, y)] = if (j == d) Tile.sand else Tile.water } } }
        val e = if (p.o != 0) Tile.road else Tile.path
        for (s in "NESW") { val vert = s == 'N' || s == 'S'; val l = sides[s]!!.sortedBy { if (vert) g[it].x else g[it].y }
            val lo = if (water == (if (vert) 'W' else 'N')) 11 else 7; val hi = if (water == (if (vert) 'E' else 'S')) n - 13 else n - 9
            l.forEachIndexed { k, to -> val pos = if (l.size == 1) mid - 1 else (lo + (hi - lo) * k / (l.size - 1f)).roundToInt(); exits += Exit(to, s, pos)
                if (vert) { paint(pos, if (s == 'N') 0 else mid, 2, mid + 1, e); paint(min(pos, mid), mid - 1, abs(pos - mid) + 2, 2, e) } else { paint(if (s == 'W') 0 else mid, pos, mid + 1, 2, e); paint(mid - 1, min(pos, mid), 2, abs(pos - mid) + 2, e) } } }
        when (water) { 'N' -> { paint(mid - 1, 7, 2, mid - 7, e); paint(mid - 1, 2, 2, 6, Tile.pier); pierX = mid.toFloat(); pierY = 2.8f }; 'S' -> { paint(mid - 1, mid, 2, mid - 7, e); paint(mid - 1, n - 8, 2, 6, Tile.pier); pierX = mid.toFloat(); pierY = n - 2.4f }; 'W' -> { paint(7, mid - 1, mid - 7, 2, e); paint(2, mid - 1, 6, 2, Tile.pier); pierX = 2.6f; pierY = mid + 0.1f }; 'E' -> { paint(mid, mid - 1, mid - 7, 2, e); paint(n - 8, mid - 1, 6, 2, Tile.pier); pierX = n - 2.6f; pierY = mid + 0.1f }; else -> {} }

        // border posts go first so nothing gets built on them. the middle stays open too, people arrive there
        val keep = BooleanArray(n * n); for (y in mid - 1..mid + 3) for (x in mid - 2..mid + 3) keep[at(x, y)] = true
        for (x in exits) { val o = w.provs[x.to].o; x.border = o != 0 && o != p.o; val q = if (x.side == 'N' || x.side == 'W') 4 else n - 5; x.gx = if (x.vert) x.pos + 1f else q + 0.5f; x.gy = if (x.vert) q + 0.5f else x.pos + 1f
            val (dx, dy) = when (x.side) { 'N' -> 0f to 1f; 'S' -> 0f to -1f; 'W' -> 1f to 0f; else -> -1f to 0f }; x.ix = x.gx + dx * 3; x.iy = x.gy + dy * 3
            if (p.o != 0 && o != p.o) { val sx = if (x.vert) x.pos + 3 else q - if (x.side == 'E') 1 else 0; val sy = if (x.vert) q - (if (x.side == 'S') 1 else 0) else x.pos - 3
                for (j in -1..3) for (i in -1..3) if (inside(sx + i, sy + j)) keep[at(sx + i, sy + j)] = true
                if ((0..1).all { j -> (0..1).all { i -> inside(sx + i, sy + j) && t[at(sx + i, sy + j)] == Tile.grass } }) { x.booth = true; x.bx = sx + 1f; x.by = sy + 2.6f; objs += Obj("booth", sx + 1f, sy + 2f); for (j in 0..1) for (i in 0..1) solid[at(sx + i, sy + j)] = true } }
            if (x.border) for (k in 0..1) solid[if (x.vert) at(x.pos + k, q) else at(q, x.pos + k)] = true }

        fun free(x: Int, y: Int, a: Int, b: Int, m: Int = 1): Boolean { if (x < 2 || y < 3 || x + a >= n - 2 || y + b >= n - 3) return false; for (j in y - m until y + b + m) for (i in x - m until x + a + m) if (!inside(i, j) || t[at(i, j)] != Tile.grass || solid[at(i, j)] || keep[at(i, j)]) return false; return true }
        fun put(k: Kind, near: Double = 1.0, no: Int = -1) {
            var best: Pair<Int, Int>? = null; var bs = 1e9
            for (y in 3 until n - k.h - 3) for (x in 2 until n - k.w - 2) if (free(x, y, k.w, k.h)) { val s = hypot(x + k.w / 2.0 - mid, (y + k.h / 2.0 - mid) * 1.1) * near + r.next() * if (near < 1) 16 else 5; if (s < bs) { bs = s; best = x to y } }
            val (x, y) = best ?: return; for (j in y until y + k.h) for (i in x until x + k.w) solid[at(i, j)] = true
            blds += Bld(k, x, y, r.pick(COLS), r.pick(WALLS), Papers.number(w.seed, id, k, x, y), no)
        }
        if (p.o != 0) {
            paint(mid - 4, mid - 4, 8, 8, Tile.plaza); objs += Obj("pole", mid.toFloat(), mid - 0.2f); solid[at(mid, mid - 1)] = true; solid[at(mid - 1, mid - 1)] = true
            for ((x, y) in listOf(mid - 4 to mid - 4, mid + 3 to mid - 4, mid - 4 to mid + 3, mid + 3 to mid + 3)) { objs += Obj("lamp", x + 0.5f, y + 0.6f); solid[at(x, y)] = true }
            if (cap) put(Kind.palace); put(Kind.hall); put(Kind.market); put(Kind.barracks); put(Kind.post); put(Kind.farm, 0.7); repeat((p.pop / 7).roundToInt().coerceIn(4, 11)) { put(Kind.house, 0.45, it) }
        } else { objs += Obj("fire", mid + 0.5f, mid.toFloat()); solid[at(mid, mid - 1)] = true; for ((x, y) in listOf(mid - 5 to mid - 4, mid + 3 to mid - 4)) { objs += Obj("tent", x + 1f, y + 1.8f, c = r.pick(COLS)); for (j in 0..1) for (i in 0..1) solid[at(x + i, y + j)] = true } }
        // a path from every door to the nearest street
        for (b in blds) { val s = at(b.dx.toInt(), b.y + b.h); val from = hashMapOf(s to -1); val q = ArrayDeque(listOf(s)); var hit = -1
            while (q.isNotEmpty()) { val k = q.removeFirst(); if (t[k] == Tile.road || t[k] == Tile.plaza || t[k] == Tile.path) { hit = k; break }; for ((a, d) in DIRS) { val x = k % n + a; val y = k / n + d; if (inside(x, y) && !solid[at(x, y)] && t[at(x, y)] != Tile.water && at(x, y) !in from) { from[at(x, y)] = k; q += at(x, y) } } }
            while (hit >= 0) { if (t[hit] == Tile.grass || t[hit] == Tile.sand) t[hit] = Tile.path; hit = from[hit]!! } }
        bld(Kind.farm)?.let { f -> for ((x, y) in listOf(f.x - 7 to f.y, f.x + 6 to f.y, f.x - 1 to f.y + 5, f.x to f.y - 5, f.x - 7 to f.y - 4, f.x + 6 to f.y - 4)) if (crops.isEmpty() && free(x, y, 6, 4, 0)) for (j in y until y + 4) for (i in x until x + 6) { t[at(i, j)] = Tile.crop; crops += Crop(i + 0.5f, j + 0.8f, crops.size) } }
        val (tree, dens0) = when (biome) { Biome.plains -> "tree" to 0.05; Biome.forest -> "pine" to 0.14; Biome.desert -> "cactus" to 0.035; Biome.mountain -> "rock" to 0.08; Biome.snow -> "snowpine" to 0.08 }; val dens = dens0 * if (p.o != 0) 1.0 else 1.5
        for (y in 0 until n) for (x in 0 until n) if (t[at(x, y)] == Tile.grass && !solid[at(x, y)] && !keep[at(x, y)] && blds.none { x in it.x - 1..it.x + it.w && y in it.y - 1..it.y + it.h + 1 }) { val rim = x < 2 || y < 2 || x > n - 3 || y > n - 3; val v = r.next()
            if (v < (if (rim) 0.55 else dens)) { solid[at(x, y)] = true; objs += Obj(if (v < dens * 0.25 && !rim) "rock" else tree, x + 0.5f, y + 0.85f, r.f(0.85f, 1.2f)) } else if (v > 0.965) objs += Obj("flower", x + r.f(0f, 1f), y + r.f(0f, 1f), c = r.pick(Design.CREAM, Design.GOLD, hex("dc9fb6"))) }
        for (i in t.indices) if (t[i] == Tile.water) solid[i] = true

        // everyone who lives here
        fun spot(): Pair<Float, Float> { repeat(200) { val x = r.int(3, n - 4); val y = r.int(3, n - 4); if (!solid[at(x, y)] && t[at(x, y)] != Tile.crop && hypot(x - mid.toDouble(), y - mid.toDouble()) < 17) return x + 0.5f to y + 0.5f }; return mid + 2.5f to mid + 2.5f }
        repeat(if (p.o != 0) ((p.pop / 6).roundToInt() + if (cap) 3 else 0).coerceIn(5, 14) else r.int(1, 3)) { val (x, y) = spot(); npcs += Npc(x, y, person(sim, id, it.toString()), null) }
        val br = bld(Kind.barracks); if (c != null && br != null) repeat(min(3, ceil(p.army / 4.0).toInt())) { npcs += Npc(br.dx + it - 1, br.y + br.h + 1.2f, person(sim, id, "s$it", "soldier", c.id, "helmet", hex("6b7a4e")), null, hx = br.dx, hy = br.y + br.h + 1.5f) }
        val pl = bld(Kind.palace); if (cap && pl != null && !sim.isPlayer(c!!.id)) npcs += Npc(pl.dx + 2, pl.y + pl.h + 1f, person(sim, id, "lead", "leader of ${c.name}", c.id).copy(name = c.leader, look = c.look, lead = true), null, true)
        if (p.o != 0) for (x in exits) if (x.booth) npcs += Npc(x.bx, x.by + 0.2f, person(sim, id, "g${x.to}", "border controller", p.o, "guard", hex("35588c")), null, true)
        repeat(if (p.o != 0) r.int(2, 4) else 1) { val (x, y) = spot(); val k = r.pick("cat", "dog", "cat", "dog", "chicken", "chicken"); npcs += Npc(x, y, null, Pet(k, if (k == "chicken") r.pick(Design.CREAM, hex("b9793a")) else r.pick(FUR), Names.pet(r), Papers.number(w.seed, id, "pet", it))) }
        npcs.forEach { it.wait = r.f(0f, 3f) }
    }

    companion object {
        val DIRS = listOf(0 to 1, 1 to 0, -1 to 0, 0 to -1); val COLS = "c96f5a 6d8fb0 8a9f63 b98a52 8d7aa8 5e8f8a b9677f".split(" ").map(::hex); val WALLS = "fbf3e0 f0e2c8 e9e4da f3dcc6".split(" ").map(::hex); val FUR = "e2a45a 6d7480 fffaf0 4a3a34 caa98a".split(" ").map(::hex)
        private val JOBS = listOf("baker", "teacher", "carpenter", "nurse", "driver", "painter", "student", "fisher", "mechanic", "librarian", "cook", "musician", "tailor", "engineer", "gardener", "retired sailor", "football player", "clockmaker", "beekeeper", "professional napper")
        /** someone who always lives in that province with the same papers */
        fun person(sim: Sim, prov: Int, key: String, job: String? = null, cit: Int? = null, hat: String? = null, uniform: Int? = null): Person {
            val w = sim.w; val r = Rng(seedOf(w.seed, prov, "npc", key)); val own = w.provs[prov].o; val all = w.countries.keys.toList(); val home = r.chance(0.82); val other = r.next(); val yr = w.year + w.day / 360
            return Person(Names.person(r), Design.look(r).let { if (hat != null) it.copy(hat = "none") else it }, cit ?: if ((own != 0 && home) || all.isEmpty()) own else all[(other * all.size).toInt()], job ?: if (own != 0) r.pick(JOBS) else "nomad",
                "%02d %s %d".format(java.util.Locale.US, r.int(1, 28), r.pick(MONTHS), w.year - r.int(17, 70)), Papers.number(w.seed, prov, "p", key), "${r.int(10, 28)} ${r.pick(MONTHS)} ${yr + r.int(2, 9)}", hat, uniform, r.next(), r.int(0, 3))
        }
    }
}
