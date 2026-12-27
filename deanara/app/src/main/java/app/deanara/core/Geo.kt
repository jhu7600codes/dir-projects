package app.deanara.core

import kotlin.math.*

class Arc(val l: Int, val r: Int, val a: Int, val b: Int, val x: FloatArray, val y: FloatArray)
class Land(val id: Int) { var name = ""; var x = 0f; var y = 0f; var area = 0; var mass = 0; var biome = Biome.plains; var coast = false; var nbs = listOf<Int>(); val sea = sortedSetOf<Int>(); val near get() = nbs + sea }
class Continent(val name: String, val x: Float, val y: Float)

/** the shape of a world. a pure function of (seed, size, land), so saves only keep those three */
class Geo private constructor(seed: String, size: Size, landPct: Int) {
    val w = size.w; val h = size.h; val prov = IntArray(w * h) { -1 }
    lateinit var lands: List<Land>; lateinit var arcs: List<Arc>; var continents = listOf<Continent>()
    /** the map view parks its prepared outlines here */
    var art: Any? = null

    private fun nb(i: Int, f: (Int) -> Unit) { val x = i % w; if (x > 0) f(i - 1); if (x < w - 1) f(i + 1); if (i >= w) f(i - w); if (i < w * h - w) f(i + w) }

    init {
        val n = w * h; val r = Rng(seedOf(seed, "geo")); val s1 = r.int(1, 1000000000); val s2 = r.int(1, 1000000000); val s3 = r.int(1, 1000000000)
        // continents: blobs pushed apart, warped by noise
        val blobs = mutableListOf<DoubleArray>(); var t = 0
        while (blobs.size < size.continents + 1 && t < 400) { val b = doubleArrayOf(r.float(0.14, 0.86) * w, r.float(0.12, 0.88) * h, r.float(0.2, 0.34) * w); if (blobs.all { hypot(it[0] - b[0], it[1] - b[1]) > (it[2] + b[2]) * (if (t < 200) 0.95 else 0.7) }) blobs += b; t++ }
        val elev = DoubleArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            val wx = x + (fbm(s2, x / 17.0, y / 17.0) - 0.5) * 26; val wy = y + (fbm(s3, x / 17.0, y / 17.0) - 0.5) * 26
            var v = 0.0; for (b in blobs) v = max(v, 1 - sqrt((wx - b[0]).pow(2) + (wy - b[1]).pow(2)) / b[2])
            val edge = minOf(x, y, w - 1 - x, h - 1 - y)
            elev[y * w + x] = v * 0.75 + (fbm(s1, x / 15.0, y / 15.0, 5) - 0.5) * 0.9 - if (edge < 7) (7 - edge) * 0.16 else 0.0
        }
        val sea = elev.sortedArray()[(n * (1 - landPct / 100.0)).toInt()]; val land = BooleanArray(n) { elev[it] > sea }
        fun flood(v: Boolean): Pair<IntArray, List<IntArray>> {
            val lab = IntArray(n) { -1 }; val out = mutableListOf<IntArray>(); val q = IntArray(n)
            for (i in 0 until n) if (land[i] == v && lab[i] < 0) { var e = 1; q[0] = i; lab[i] = out.size; var k = 0; while (k < e) { nb(q[k]) { j -> if (land[j] == v && lab[j] < 0) { lab[j] = out.size; q[e++] = j } }; k++ }; out += q.copyOf(e) }
            return lab to out
        }
        for (g in flood(false).second) if (g.size < 22) for (i in g) land[i] = true
        for (g in flood(true).second) if (g.size < 16) for (i in g) land[i] = false
        val (mass, masses) = flood(true)
        // province seeds, then a noisy dijkstra so borders wiggle
        val area = 52; val minD = sqrt(area.toDouble()) * 0.82; val seeds = mutableListOf<Int>()
        for (cells in masses) { val want = max(1, (cells.size / area.toDouble()).roundToInt()); val mine = mutableListOf<Int>(); var k = 0
            while (k < want * 40 && mine.size < want) { val i = cells[r.int(0, cells.size - 1)]; if (mine.all { ((it % w) - i % w).let { d -> d * d } + ((it / w) - i / w).let { d -> d * d } > minD * minD }) mine += i; k++ }; seeds += mine }
        val dist = DoubleArray(n) { 1e9 }; val pq = java.util.PriorityQueue<Pair<Double, Int>>(compareBy<Pair<Double, Int>> { it.first }.thenBy { it.second })
        seeds.forEachIndexed { k, i -> dist[i] = 0.0; prov[i] = k; pq += 0.0 to i }
        while (pq.isNotEmpty()) { val (d, i) = pq.poll()!!; if (d > dist[i]) continue; nb(i) { j -> if (land[j]) { val nd = d + 0.5 + 2.2 * noise(s2 xor 77, (j % w) / 2.6, (j / w) / 2.6); if (nd < dist[j]) { dist[j] = nd; prov[j] = prov[i]; pq += nd to j } } } }

        val cells = List(seeds.size) { mutableListOf<Int>() }; val nbs = List(seeds.size) { sortedSetOf<Int>() }; lands = List(seeds.size) { Land(it) }
        for (i in 0 until n) if (prov[i] >= 0) { cells[prov[i]] += i; nb(i) { j -> if (prov[j] < 0) lands[prov[i]].coast = true else if (prov[j] != prov[i]) nbs[prov[i]] += prov[j] } }
        val used = hashSetOf<String>(); fun uniq(f: () -> String): String { var s: String; do s = f() while (!used.add(s)); return s }
        for (p in lands) { val cs = cells[p.id]
            // center = the cell deepest inside the province
            val depth = HashMap<Int, Int>(); val q = ArrayDeque<Int>()
            for (i in cs) { var rim = false; nb(i) { if (prov[it] != p.id) rim = true }; if (rim) { depth[i] = 0; q += i } }
            while (q.isNotEmpty()) { val i = q.removeFirst(); nb(i) { j -> if (prov[j] == p.id && j !in depth) { depth[j] = depth[i]!! + 1; q += j } } }
            val mx = cs.sumOf { it % w } / cs.size.toDouble(); val my = cs.sumOf { it / w } / cs.size.toDouble(); val top = depth.values.maxOrNull() ?: 0
            val c = cs.filter { (depth[it] ?: 0) == top }.minBy { (it % w - mx).pow(2) + (it / w - my).pow(2) }
            p.x = c % w + 0.5f; p.y = c / w + 0.5f; p.mass = mass[c]; p.area = cs.size; p.nbs = nbs[p.id].toList()
            val hi = cs.sumOf { elev[it] } / cs.size - sea; val x = p.x.toDouble(); val y = p.y.toDouble()
            val heat = 1 - abs(y / h - 0.5) * 2.2 + (noise(s3, x / 20, y / 20) - 0.5) * 0.5; val wet = noise(s1 xor 5, x / 16, y / 16)
            p.biome = when { hi > 0.42 || (hi > 0.24 && noise(s2 xor 9, x / 9, y / 9) > 0.66) -> Biome.mountain; heat < 0.12 -> Biome.snow; heat > 0.6 && wet < 0.46 -> Biome.desert; wet > 0.5 -> Biome.forest; else -> Biome.plains }
            p.name = uniq { Names.town(r) }
        }
        // boats: nearest other landmasses first, then make sure everything is reachable
        val co = lands.filter { it.coast }; val pairs = mutableListOf<Triple<Float, Land, Land>>()
        for (i in co.indices) for (j in i + 1 until co.size) if (co[i].mass != co[j].mass) pairs += Triple(hypot(co[i].x - co[j].x, co[i].y - co[j].y), co[i], co[j])
        pairs.sortBy { it.first }; fun link(a: Land, b: Land) { a.sea += b.id; b.sea += a.id }
        for ((d, a, b) in pairs) if (d < 26 && a.sea.size < 2 && b.sea.size < 2) link(a, b)
        val par = IntArray(masses.size) { it }; fun find(x: Int): Int { var i = x; while (par[i] != i) i = par[i]; return i }
        for (p in lands) for (q in p.sea) par[find(p.mass)] = find(lands[q].mass)
        for ((_, a, b) in pairs) if (find(a.mass) != find(b.mass)) { link(a, b); par[find(a.mass)] = find(b.mass) }
        continents = masses.mapIndexedNotNull { m, g -> if (lands.count { it.mass == m } < 4) null else Continent(uniq { Names.continent(r) }, g.sumOf { it % w } / g.size.toFloat(), g.sumOf { it / w } / g.size.toFloat()) }
        arcs = outline()
    }

    private class Edge(val a: Int, val b: Int, val l: Int, val r: Int) { var used = false }
    /** shared border lines, smoothed once so neighbours always line up */
    private fun outline(): List<Arc> {
        fun at(x: Int, y: Int) = if (x < 0 || y < 0 || x >= w || y >= h) -1 else prov[y * w + x]
        val v = w + 1; val adj = LinkedHashMap<Int, MutableList<Edge>>(); fun add(a: Int, b: Int, l: Int, r: Int) { val e = Edge(a, b, l, r); adj.getOrPut(a) { mutableListOf() } += e; adj.getOrPut(b) { mutableListOf() } += e }
        for (y in 0..h) for (x in 0..w) { if (x < w && at(x, y - 1) != at(x, y)) add(y * v + x, y * v + x + 1, at(x, y - 1), at(x, y)); if (y < h && at(x - 1, y) != at(x, y)) add(y * v + x, (y + 1) * v + x, at(x - 1, y), at(x, y)) }
        val out = mutableListOf<Arc>()
        fun walk(v0: Int, e0: Edge) {
            val vs = mutableListOf(v0); var c = v0; var e: Edge? = e0
            while (e != null && !e.used) { e.used = true; c = if (e.a == c) e.b else e.a; vs += c; val ns = adj[c]!!; e = if (c == v0 || ns.size != 2) null else ns.firstOrNull { !it.used } }
            val closed = c == v0; val n = if (closed) vs.size - 1 else vs.size; var xs = FloatArray(n) { (vs[it] % v).toFloat() }; var ys = FloatArray(n) { (vs[it] / v).toFloat() }
            repeat(3) { fun sm(p: FloatArray) = FloatArray(n) { i -> if (!closed && (i == 0 || i == n - 1)) p[i] else (p[(i - 1 + n) % n] + 2 * p[i] + p[(i + 1) % n]) / 4 }
                xs = sm(xs); ys = sm(ys) }
            if (closed) { xs += xs[0]; ys += ys[0] }
            out += Arc(e0.l, e0.r, vs.first(), vs.last(), xs, ys)
        }
        for ((k, es) in adj) if (es.size != 2) for (e in es) if (!e.used) walk(k, e)
        for ((k, es) in adj) for (e in es) if (!e.used) walk(k, e)
        return out
    }
    /** closed outlines of every province: id -> rings of x,y pairs */
    fun rings(): List<List<FloatArray>> {
        val by = List(lands.size) { mutableListOf<Arc>() }; for (a in arcs) { if (a.l >= 0) by[a.l] += a; if (a.r >= 0) by[a.r] += a }
        return by.map { mine -> val left = mine.toMutableList(); val out = mutableListOf<FloatArray>()
            while (left.isNotEmpty()) { val f = left.removeAt(0); val ring = ArrayList<Float>(); for (i in f.x.indices) { ring += f.x[i]; ring += f.y[i] }; var end = f.b
                while (end != f.a) { val k = left.indexOfFirst { it.a == end || it.b == end }; if (k < 0) break; val a = left.removeAt(k); val fwd = a.a == end; val idx = if (fwd) 1 until a.x.size else a.x.size - 2 downTo 0; for (i in idx) { ring += a.x[i]; ring += a.y[i] }; end = if (fwd) a.b else a.a }
                out += ring.toFloatArray() }
            out }
    }
    companion object {
        private val cache = LinkedHashMap<String, Geo>()
        @Synchronized fun of(seed: String, size: Size, land: Int): Geo { val k = "$seed|$size|$land"; return cache[k] ?: Geo(seed, size, land).also { if (cache.size > 3) cache.remove(cache.keys.first()); cache[k] = it } }
        fun of(w: World) = of(w.seed, w.size, w.land)
    }
}
