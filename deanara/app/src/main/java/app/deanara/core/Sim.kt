package app.deanara.core

import kotlin.math.*

sealed interface Ev {
    data class Fallen(val name: String, val by: Int) : Ev
    data class WarStart(val a: Int, val b: Int) : Ev
    data class Peace(val a: Int, val b: Int) : Ev
    data class Raid(val by: String, val prov: Int, val lost: Boolean) : Ev
    data class Revolt(val c: Int) : Ev
    data class Vote(val win: Boolean, val share: Int, val c: Int) : Ev
    data class Reelect(val win: Boolean) : Ev
}
class Budget(val pop: Double, val army: Int, val taxes: Double, val industry: Double, val upkeep: Double, val admin: Double) { val net get() = taxes + industry - upkeep - admin }
class Fight(val win: Boolean, val lossA: Int, val lossD: Int)
enum class Build(val label: String, val cost: Int) { farm("farm", 35), factory("factory", 70), fort("fort", 45) }

/**
 * the world itself: countries, land, money, wars. nothing android in here, so it runs in plain tests
 * and could run on a server later. one army unit = 1000 soldiers, pop is in thousands, a tick is one day.
 * government actions return an error text or null. players and bots go through the same ones.
 */
class Sim(val w: World) {
    val geo = Geo.of(w); val r = Rng(w.r); val ev = ArrayDeque<Ev>()
    val me get() = w.me
    val alive get() = w.countries.values.toList()
    fun c(id: Int) = w.countries[id]
    fun ownerOf(i: Int) = w.countries[w.provs[i].o]
    fun provsOf(c: Int) = w.provs.indices.filter { w.provs[it].o == c }
    fun near(i: Int) = geo.lands[i].near
    fun date(d: Int = w.day) = "%02d %s %d".format(java.util.Locale.US, d % 30 + 1, MONTHS[d / 30 % 12], w.year + d / 360)
    fun news(t: String, bad: Boolean = false) { w.news.add(0, News(w.day, t, bad)); while (w.news.size > 80) w.news.removeAt(w.news.size - 1) }
    private fun key(a: Int, b: Int) = "${min(a, b)}-${max(a, b)}"
    fun war(a: Int, b: Int) = w.wars.firstOrNull { it.has(a) && it.has(b) && a != b }
    fun atWar(a: Int, b: Int) = war(a, b) != null
    fun enemies(c: Int) = w.wars.filter { it.has(c) }.map { it.other(c) }
    fun allied(a: Int, b: Int) = key(a, b) in w.pacts
    fun rel(a: Int, b: Int) = w.rel[key(a, b)] ?: 0
    fun addRel(a: Int, b: Int, v: Int) { w.rel[key(a, b)] = (rel(a, b) + v).coerceIn(-100, 100) }
    fun isPlayer(c: Int) = me?.let { it.role == Role.president && it.cit == c } == true
    private fun mine(c: Int) = me?.cit == c

    companion object {
        fun create(id: String, name: String, seed: String, size: Size, land: Int, empty: Boolean): World {
            val w = World(id, name, seed, size, land, empty, 1900 + (seedOf(seed) and 0x7fffffff) % 60, r = seedOf(seed, "sim")); val s = Sim(w)
            for (l in s.geo.lands) w.provs += Prov(pop = ((14 + s.r.next() * 26) * l.biome.food))
            if (!empty) s.populate(size.countries); s.news(if (empty) "$name is empty. nobody owns anything yet" else "the world of $name opens its borders"); w.r = s.r.s; return w
        }
    }
    private fun populate(n0: Int) {
        val g = geo.lands; val ids = r.shuffled(g.indices.toList()); val n = min(n0, ids.size / 4); val caps = mutableListOf<Int>(); var d = 40f
        while (caps.size < n && d > 3) { for (i in ids) if (caps.size < n && i !in caps && caps.all { hypot(g[i].x - g[it].x, g[i].y - g[it].y) > d }) caps += i; d *= 0.85f }
        val power = caps.map { spawn(it).id to r.float(0.5, 1.6) }
        repeat(20) { for ((c, p) in power) if (r.chance(p / 1.6)) { val o = provsOf(c).flatMap { i -> g[i].nbs.filter { w.provs[it].o == 0 } }; if (o.isNotEmpty()) w.provs[r.pick(o)].o = c } }
        for (c in alive) for (i in provsOf(c.id)) w.provs[i].army = r.int(2, 5) + if (i == c.cap) 4 else 0
        for (a in alive) for (b in alive) if (a.id < b.id) addRel(a.id, b.id, r.int(-45, 45))
    }
    private fun spawn(i: Int): Country { var n: String; do n = Names.country(r) while (alive.any { it.name == n }); val f = Design.flag(r); return found(CountryPlan(n, r.pick(Gov.entries), f, Design.coat(r, f), Names.person(r)), i) }
    fun found(o: CountryPlan, i: Int): Country {
        val free = Design.TINTS - alive.map { it.tint }.toSet()
        val c = Country(w.nextC++, o.name, o.gov, o.flag, o.coat, o.leader, o.look ?: Design.look(r), o.tint ?: r.pick(free.ifEmpty { Design.TINTS }), i, border = r.pick(Policy.open, Policy.open, Policy.visa), born = w.day, aggr = r.float(0.3, 1.3), vote = w.day + 30)
        w.countries[c.id] = c; w.provs[i].apply { this.o = c.id; pop = max(pop, 40.0); army = max(army, 6) }; return c
    }

    fun budget(id: Int): Budget {
        val k = w.countries[id]!!; var pop = 0.0; var army = 0; var fact = 0; var farm = 0; var n = 0
        for (p in w.provs) if (p.o == id) { pop += p.pop; army += p.army; fact += p.fact; farm += p.farm; n++ }
        val taxes = pop * doubleArrayOf(0.0, 0.028, 0.05, 0.075)[k.tax] * when (k.gov) { Gov.republic -> 1.12; Gov.council -> 0.88; else -> 1.0 }
        // running a big country costs more per town, and a fat treasury leaks
        return Budget(pop, army, taxes, fact * 1.6 + farm * 0.5, army * 0.28 * if (k.gov == Gov.military) 0.75 else 1.0, n * 0.3 + n * n * 0.022 + max(0.0, k.gold - 400) * 0.03)
    }
    private fun army(c: Int) = w.provs.sumOf { if (it.o == c) it.army else 0 }
    fun claimCost(c: Int) = 14 + provsOf(c).size * 3
    fun level(p: Prov, b: Build) = when (b) { Build.farm -> p.farm; Build.factory -> p.fact; Build.fort -> p.fort }
    fun buildCost(p: Prov, b: Build) = b.cost * (level(p, b) + 1)

    fun recruit(c: Int, i: Int, n: Int = 1): String? { val p = w.provs[i]; val k = c(c)!!; if (p.o != c) return "not your land"; if (k.gold < 5 * n) return "not enough gold"; if (p.pop < 10 + n) return "not enough people here"; k.gold -= 5 * n; p.pop -= n; p.army += n; return null }
    fun build(c: Int, i: Int, b: Build): String? { val p = w.provs[i]; val k = c(c)!!; if (p.o != c) return "not your land"; if (level(p, b) >= 3) return "already at max level"; val cost = buildCost(p, b); if (k.gold < cost) return "not enough gold"; k.gold -= cost; when (b) { Build.farm -> p.farm++; Build.factory -> p.fact++; Build.fort -> p.fort++ }; return null }
    fun claim(c: Int, i: Int): String? { val p = w.provs[i]; val k = c(c)!!; if (p.o != 0) return "someone already lives here"; if (near(i).none { w.provs[it].o == c }) return "too far from your land"; val cost = claimCost(c); if (k.gold < cost) return "not enough gold"; k.gold -= cost; p.o = c; p.army = 1; return null }
    fun idle(i: Int) = w.provs[i].let { it.army - if (it.mv == w.day) it.mvn else 0 }
    fun move(c: Int, a: Int, b: Int, n0: Int): String? { val p = w.provs[a]; val q = w.provs[b]; if (p.o != c || q.o != c) return "not your land"; if (b !in near(a)) return "too far"; val n = min(n0, idle(a)); if (n < 1) return "these soldiers already marched today"; p.army -= n; q.army += n; q.mvn = (if (q.mv == w.day) q.mvn else 0) + n; q.mv = w.day; return null }
    fun canAttack(c: Int, a: Int, b: Int): String? { val p = w.provs[a]; val q = w.provs[b]; return when { p.o != c -> "not your land"; b !in near(a) -> "too far"; q.o == 0 -> "nobody to fight there, just claim it"; !atWar(c, q.o) -> "you are not at war with them"; p.army < 2 -> "you need at least 2k soldiers there"; p.hit == w.day -> "this army already fought today"; else -> null } }
    fun odds(a: Int, b: Int): Double { val x = w.provs[a].army - 1.0; val y = max(w.provs[b].army * (1 + w.provs[b].fort * 0.25) * geo.lands[b].biome.def, 0.5); return (x * x / (x * x + y * y)).coerceIn(0.02, 0.98) }
    /** fight for a province. pass win when a player fought it out in person */
    fun attack(c: Int, a: Int, b: Int, forced: Boolean? = null): Fight? {
        if (canAttack(c, a, b) != null) return null
        val p = w.provs[a]; val q = w.provs[b]; val d = q.o; val n = p.army - 1; val o = odds(a, b); val win = forced ?: r.chance(o); val before = q.army; val war = war(c, d)!!; p.hit = w.day
        val loss = if (win) (n * (1 - o) * 0.6).roundToInt() else max(1, (n * 0.55).roundToInt())
        if (win) {
            val live = max(1, n - loss); p.army -= n; q.army = live; q.mv = w.day; q.mvn = live; q.hit = w.day; q.fort = max(0, q.fort - 1); q.pop = max(6.0, q.pop * 0.9); q.o = c; if (war.a == c) war.sa++ else war.sb++
            news("${c(c)!!.name} took ${geo.lands[b].name} from ${c(d)!!.name}", true); c(d)!!.ex += 6; c(c)!!.ex += 2
            val left = provsOf(d); val k = c(d)!!; if (left.isEmpty()) fall(d, c) else if (k.cap == b) { k.cap = left.maxBy { w.provs[it].pop }; k.appr -= 12; news("${k.name} moves its capital to ${geo.lands[k.cap].name}") }
        } else { p.army -= loss; q.army = max(1, q.army - (q.army * o * 0.7).roundToInt()); c(c)!!.ex += 5; c(d)!!.ex += 1 }
        return Fight(win, min(n, loss), if (win) before else before - q.army)
    }
    private fun fall(d: Int, by: Int) {
        val k = c(d)!!; news("${k.name} is gone, ${c(by)!!.name} took the last of it", true); c(by)!!.gold += k.gold * 0.5; w.countries.remove(d)
        w.wars.removeAll { it.has(d) }; w.inbox.removeAll { it.from == d || it.vs == d }; for (m in listOf(w.pacts, w.rel, w.truce)) m.keys.removeAll { d.toString() in it.split("-") }
        me?.let { if (it.cit == d) { it.cit = by; if (it.role != Role.trader) it.role = Role.resident; it.camp = null; ev += Ev.Fallen(k.name, by) } }
    }
    fun declare(a: Int, b: Int): String? {
        if (a == b || atWar(a, b)) return "already fighting"; if (allied(a, b)) return "you are allies, end that first"
        val x = c(a)!!; val y = c(b)!!; w.wars += War(a, b, w.day); addRel(a, b, -60); x.appr -= 4; news("${x.name} declares war on ${y.name}", true); if (mine(a) || mine(b)) ev += Ev.WarStart(a, b)
        for (o in alive) if (o.id != a && o.id != b && allied(o.id, b) && !atWar(o.id, a) && !allied(o.id, a)) { if (isPlayer(o.id)) w.inbox += Letter(Ask.help, b, w.day, a) else if (r.chance(0.7)) { w.wars += War(o.id, a, w.day); addRel(o.id, a, -40); news("${o.name} joins the war to help ${y.name}", true) } }
        return null
    }
    fun peace(a: Int, b: Int) { w.wars.removeAll { it.has(a) && it.has(b) }; w.truce[key(a, b)] = w.day + 25; w.rel[key(a, b)] = max(rel(a, b), -20); w.inbox.removeAll { it.t == Ask.peace && (it.from == a || it.from == b) }; news("${c(a)!!.name} and ${c(b)!!.name} sign peace"); if (mine(a) || mine(b)) ev += Ev.Peace(a, b) }
    fun pact(a: Int, b: Int, on: Boolean) { if (on) { w.pacts[key(a, b)] = w.day; addRel(a, b, 25); news("${c(a)!!.name} and ${c(b)!!.name} are allies now") } else { w.pacts.remove(key(a, b)); addRel(a, b, -30); news("${c(a)!!.name} breaks its pact with ${c(b)!!.name}") } }
    private fun strength(c: Int) = army(c) + provsOf(c).size * 1.5
    /** would bot b say yes to a? */
    fun wantsPeace(b: Int, a: Int): Boolean { val x = war(a, b) ?: return true; val lead = if (x.a == b) x.sa - x.sb else x.sb - x.sa; return w.day - x.d > 4 && (lead <= 0 || c(b)!!.ex > 25 || strength(a) > strength(b)) }
    fun wantsPact(b: Int, a: Int) = rel(a, b) >= 30 && enemies(b).none { allied(a, it) }

    /** one bot government's day */
    private fun ai(c: Int) {
        val k = c(c) ?: return; var mine = provsOf(c); if (mine.isEmpty()) return
        val foes = enemies(c); val b = budget(c); val front = linkedSetOf<Int>(); val wild = linkedSetOf<Int>(); val rivals = linkedSetOf<Int>()
        for (i in mine) for (n in near(i)) { val o = w.provs[n].o; if (o == 0) wild += n else if (o != c) { rivals += o; if (o in foes) front += i } }
        if (wild.isNotEmpty() && k.gold > claimCost(c) + 12 && r.chance(0.55)) { claim(c, wild.maxBy { x -> near(x).count { w.provs[it].o == c } }); mine = provsOf(c) }
        val goal = mine.size * (if (foes.isNotEmpty()) 6.0 else 2.6 + k.aggr * 1.6) + max(0.0, k.gold - 300) / 20
        val edge = front.toList().ifEmpty { mine.filter { i -> near(i).any { w.provs[it].o != 0 && w.provs[it].o != c } } }
        var t = 0; while (t < 4 && b.army + t < goal && k.gold > 20 && b.net > -4) { recruit(c, r.pick(edge.ifEmpty { mine })); t++ }
        if (k.gold > 110 && r.chance(0.35)) build(c, r.pick(mine), if (foes.isNotEmpty()) r.pick(Build.fort, Build.factory) else r.pick(Build.farm, Build.factory, Build.factory, Build.fort))
        k.tax = if (k.appr < 38) 1 else if (k.gold < 20 && k.appr > 50) 3 else 2
        if (edge.isNotEmpty()) { // march idle soldiers towards the edge
            val dist = HashMap<Int, Int>(); val q = ArrayDeque(edge); edge.forEach { dist[it] = 0 }
            while (q.isNotEmpty()) { val i = q.removeFirst(); for (n in near(i)) if (w.provs[n].o == c && n !in dist) { dist[n] = dist[i]!! + 1; q += n } }
            for (i in mine) { val d = dist[i] ?: 0; if (d > 0 && w.provs[i].army > 1) move(c, i, near(i).first { dist[it] == d - 1 }, w.provs[i].army - 1) }
        }
        var hits = 0
        for (i in front) {
            if (hits >= 2 || w.provs[i].o != c) continue
            val to = near(i).filter { w.provs[it].o in foes && canAttack(c, i, it) == null }.maxByOrNull { odds(i, it) } ?: continue
            if (odds(i, to) > 0.62 - k.aggr * 0.12 && r.chance(0.6)) { val def = w.provs[to].o; val f = attack(c, i, to); if (isPlayer(def) && f != null) ev += Ev.Raid(k.name, to, f.win); hits++ }
        }
        for (f in enemies(c)) { val x = war(c, f)!!; val age = w.day - x.d; if (age > 12 && (k.ex > 30 || age > 45) && r.chance(0.2)) { if (isPlayer(f)) { if (w.inbox.none { it.t == Ask.peace && it.from == c }) w.inbox += Letter(Ask.peace, c, w.day) } else if (wantsPeace(f, c)) peace(c, f) } }
        if (foes.isEmpty() && w.day - k.born > 12 && r.chance(0.035 * k.aggr)) rivals.filter { it in w.countries && !allied(c, it) && rel(c, it) < 10 && (w.truce[key(c, it)] ?: 0) < w.day && strength(c) > strength(it) * (1.25 - k.aggr * 0.3) }.minByOrNull { rel(c, it) }?.let { declare(c, it) }
        if (r.chance(0.03)) { val o = r.pick(alive).id; if (o != c && !allied(c, o) && !atWar(c, o) && rel(c, o) >= 30) { if (isPlayer(o)) { if (w.inbox.none { it.t == Ask.ally && it.from == c }) w.inbox += Letter(Ask.ally, c, w.day) } else pact(c, o, true) } }
        if (r.chance(0.02)) k.border = if (foes.isNotEmpty()) r.pick(Policy.visa, Policy.closed) else r.pick(Policy.open, Policy.visa)
    }

    fun tick() {
        w.day++
        for (c in alive) {
            c.gold += budget(c.id).net; if (c.gold < 0) { c.gold = 0.0; c.appr -= 2; val p = w.provs[r.pick(provsOf(c.id))]; if (p.army > 1) p.army-- }
            val target = 62 + intArrayOf(0, 14, 0, -20)[c.tax] + when (c.gov) { Gov.republic -> 0; Gov.monarchy -> 6; Gov.military -> -8; Gov.council -> 10 } - min(30.0, c.ex * 0.7)
            c.appr = (c.appr + (target - c.appr) * 0.07 + r.float(-1.0, 1.0)).coerceIn(0.0, 100.0); c.ex = max(0.0, c.ex - if (enemies(c.id).isNotEmpty()) 0.15 else 1.2)
        }
        w.provs.forEachIndexed { i, p -> if (p.o != 0 && p.pop < (45 + p.farm * 18) * geo.lands[i].biome.food) p.pop += (0.12 + p.farm * 0.08) * if (r.chance(0.5)) 1.0 else 0.4 }
        for (c in r.shuffled(w.countries.keys)) if (c in w.countries && !isPlayer(c)) ai(c)
        for (c in alive) { // angry land breaks away
            val mine = provsOf(c.id); if (mine.size < 6 || !r.chance(if (c.appr < 30) 0.05 else if (mine.size > w.provs.size * 0.3) 0.012 else 0.0006)) continue
            val i = r.pick(mine.filter { it != c.cap }); val n = spawn(i); for (j in near(i)) if (w.provs[j].o == c.id && j != c.cap && r.chance(0.6)) w.provs[j].o = n.id
            n.gold = 120.0; for (j in provsOf(n.id)) w.provs[j].army = max(4, w.provs[j].army); news("${n.name} breaks away from ${c.name}", true); if (isPlayer(c.id)) ev += Ev.Revolt(n.id); declare(c.id, n.id)
        }
        val wild = w.provs.indices.filter { w.provs[it].o == 0 }
        if (wild.size > 3 && w.countries.size < ceil(w.provs.size / 9.0) && r.chance(if (w.empty) 0.4 else 0.05)) { val free = wild.filter { i -> near(i).all { w.provs[it].o == 0 } }; if (free.isNotEmpty()) news("a new country: ${spawn(r.pick(free)).full}") }
        for (c in alive) if (c.gov == Gov.republic && w.day >= c.vote) { c.vote = w.day + 30; vote(c) }
        w.inbox.removeAll { it.from !in w.countries || w.day - it.d >= 12 || (it.t == Ask.help && it.vs !in w.countries) || (it.t == Ask.peace && !atWar(it.from, me?.cit ?: 0)) }
        w.r = r.s
    }
    private fun vote(c: Country) {
        val p = me; val camp = p?.camp
        if (p != null && camp != null && p.cit == c.id) {
            val mine = (camp.v + r.float(-6.0, 6.0)).coerceIn(1.0, 100.0); val other = c.appr * 0.75; p.camp = null
            if (mine > other) { news("${p.name} beats ${c.leader} and leads ${c.name}"); p.role = Role.president; p.job = ""; c.leader = p.name; c.look = p.look }
            ev += Ev.Vote(mine > other, (mine / (mine + other) * 100).roundToInt(), c.id); return
        }
        if (isPlayer(c.id)) { val win = c.appr + r.float(-10.0, 10.0) > 44; ev += Ev.Reelect(win); if (win) { news("${p!!.name} stays in charge of ${c.name}"); return }; p!!.role = Role.resident } else if (c.appr + r.float(-20.0, 20.0) > 50) return
        c.leader = Names.person(r); c.look = Design.look(r); c.appr = 58.0; c.aggr = r.float(0.3, 1.3); news("${c.name} votes for ${c.leader}")
    }

    /** first step of the shortest way from i to a place where ok, or null */
    fun nextHop(i: Int, ok: (Int) -> Boolean): Int? { val from = hashMapOf(i to i); val q = ArrayDeque(listOf(i)); while (q.isNotEmpty()) { val c = q.removeFirst(); if (c != i && ok(c)) { var x = c; while (from[x] != i) x = from[x]!!; return x }; for (n in near(c)) if (n !in from) { from[n] = c; q += n } }; return null }
    fun isBorder(i: Int) = w.provs[i].o != 0 && geo.lands[i].nbs.any { w.provs[it].o != w.provs[i].o && w.provs[it].o != 0 }
    fun price(i: Int, g: Good): Int {
        val l = geo.lands[i]; val m = when (g) { Good.grain -> when (l.biome) { Biome.plains -> 0.6; Biome.desert -> 1.7; Biome.mountain -> 1.5; else -> 1.0 }; Good.fish -> (when (l.biome) { Biome.desert -> 1.6; Biome.mountain -> 1.5; else -> 1.0 }) * if (l.coast) 0.6 else 1.0; Good.wood -> when (l.biome) { Biome.forest -> 0.55; Biome.desert -> 1.8; Biome.snow -> 1.2; else -> 1.0 }; Good.honey -> when (l.biome) { Biome.forest -> 0.7; Biome.plains -> 0.8; Biome.snow -> 1.7; else -> 1.0 }; Good.iron -> when (l.biome) { Biome.mountain -> 0.55; Biome.plains -> 1.3; else -> 1.0 }; Good.silk -> when (l.biome) { Biome.desert -> 0.6; Biome.snow -> 1.6; Biome.forest -> 1.2; else -> 1.0 } }
        return max(1, (g.base * m * Rng(seedOf(w.seed, i, g, w.day / 3)).float(0.85, 1.2) * if (enemies(w.provs[i].o).isNotEmpty()) 1.25 else 1.0).roundToInt())
    }
    /** targets a country can attack today, best odds first: (from, to, odds) */
    fun front(c: Int) = provsOf(c).flatMap { a -> near(a).filter { canAttack(c, a, it) == null }.map { Triple(a, it, odds(a, it)) } }.groupBy { it.second }.map { (_, v) -> v.maxBy { it.third } }.sortedByDescending { it.third }

    /** may the player walk into country c? null = yes, otherwise why not */
    fun entry(c: Country): String? { val p = me!!; return when { p.cit == c.id -> null; p.cit != 0 && atWar(p.cit, c.id) -> "we are at war with your country. no entry."; c.border == Policy.closed && p.role != Role.president -> "the border is closed for foreigners."; else -> null } }
    fun fees(c: Country): Pair<Int, Int> { val p = me!!; if (p.cit == c.id || p.role == Role.president) return 0 to 0; return (if (c.border == Policy.visa) 12 else 0) to (p.cargo.entries.sumOf { it.key.base * it.value } * 0.08).toInt() }
}
