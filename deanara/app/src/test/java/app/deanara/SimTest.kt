package app.deanara

import app.deanara.core.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SimTest {
    private fun run(size: Size) {
        for (empty in listOf(false, true)) for (seed in listOf("a", "river", "77")) {
            val t0 = System.currentTimeMillis(); val w = Sim.create("x", "Test", seed, size, 38, empty); val gen = System.currentTimeMillis() - t0; val s = Sim(w)
            val seen = hashSetOf(0); val q = ArrayDeque(listOf(0)); while (q.isNotEmpty()) for (n in s.near(q.removeFirst())) if (seen.add(n)) q += n
            assertEquals("unreachable land", w.provs.size, seen.size)
            for (rs in s.geo.rings()) for (r in rs) { assertEquals(r[0], r[r.size - 2], 0f); assertEquals(r[1], r[r.size - 1], 0f) }
            val hist = mutableListOf<String>()
            for (d in 1..720) { s.tick(); s.ev.clear()
                for (p in w.provs) { assertTrue(p.army >= 0); assertTrue(p.pop > 0 && p.pop.isFinite()); assertTrue(p.o == 0 || p.o in w.countries) }
                for (c in s.alive) { assertTrue(c.gold >= 0 && c.gold.isFinite()); assertEquals(c.id, w.provs[c.cap].o) }
                for (x in w.wars) assertTrue(x.a in w.countries && x.b in w.countries)
                if (d in listOf(10, 60, 180, 720)) hist += "${s.alive.size}/${w.provs.count { it.o == 0 }}" }
            println("$size empty=$empty $seed provs ${w.provs.size} countries/wild $hist gold ${s.alive.map { it.gold }.average().toInt()} biggest ${s.alive.maxOf { s.provsOf(it.id).size }} gen ${gen}ms total ${System.currentTimeMillis() - t0}ms")
            assertTrue(s.alive.size >= 2)
        }
    }
    @Test fun small() = run(Size.small)
    @Test fun medium() = run(Size.medium)
    @Test fun large() = run(Size.large)

    @Test fun savesSurvive() {
        val w = Sim.create("x", "T", "save", Size.small, 38, false); val s = Sim(w); repeat(50) { s.tick() }
        val j = Json.encodeToString(w); val b = Sim(Json.decodeFromString<World>(j)); repeat(50) { s.tick(); b.tick() }
        assertEquals("a loaded world must continue exactly the same", Json.encodeToString(w), Json.encodeToString(b.w))
    }

    /** every door, border post, pier and field in every town can be reached on foot */
    @Test fun towns() {
        for (empty in listOf(false, true)) { val w = Sim.create("x", "T", "towns", Size.small, 38, empty); val s = Sim(w); repeat(20) { s.tick() }
            for (i in w.provs.indices) { val t = Town(s, i); val st = t.at(t.mid + 1, t.mid + 2); assertFalse(t.solid[st]); val seen = hashSetOf(st); val q = ArrayDeque(listOf(st))
                while (q.isNotEmpty()) { val k = q.removeFirst(); for ((a, b) in Town.DIRS) { val x = k % t.n + a; val y = k / t.n + b; if (t.inside(x, y) && !t.solid[t.at(x, y)] && seen.add(t.at(x, y))) q += t.at(x, y) } }
                fun ok(x: Float, y: Float, what: String) = assertTrue("$what in ${t.land.name}", t.at(x.toInt(), y.toInt()) in seen)
                t.blds.forEach { ok(it.dx, it.dy, it.k.label) }; t.exits.forEach { ok(it.ix, it.iy, "exit"); if (!it.border) ok(when (it.side) { 'W' -> 0f; 'E' -> 43f; else -> it.gx }, when (it.side) { 'N' -> 0f; 'S' -> 43f; else -> it.gy }, "way out") }
                if (t.hasPier) ok(t.pierX, t.pierY, "pier"); assertEquals(t.land.nbs.size, t.exits.size)
                if (t.owner != 0) for (k in Kind.entries) if (k != Kind.palace && k != Kind.farm || k == Kind.palace && s.ownerOf(i)!!.cap == i) assertNotNull("$k missing in ${t.land.name}", t.bld(k)) } }
    }

    @Test fun desk() {
        val w = Sim.create("x", "T", "desk", Size.small, 38, false); val s = Sim(w); val r = Rng(4); val seen = hashSetOf<String>(); var bad = 0
        for (c in s.alive) for (pol in Policy.entries) { c.border = pol; repeat(300) { val t = Desk.next(s, r, c, 4); val now = w.year * 360 + w.day
            // every rule checked from the outside must agree with the hidden answer
            val real = s.alive.firstOrNull { it.name == t.country }; val foreign = real?.id != c.id
            val fine = Papers.day(t.exp) > now && real != null && real.flag == t.flag && t.photo == t.p.look && t.mrz.contains(Papers.latin(t.p.name.split(" ")[1]) + "<<") && !(foreign && pol == Policy.closed) && !(foreign && s.atWar(real!!.id, c.id)) && !(foreign && pol == Policy.visa && t.visa != t.p.name)
            assertEquals("${t.why} / ${t.country}", t.why == null, fine); if (t.why != null) { bad++; seen += t.why!!.take(12) } } }
        println("faults $bad kinds ${seen.size}")
    }
}
