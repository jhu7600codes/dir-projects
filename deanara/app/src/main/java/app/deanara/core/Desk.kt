package app.deanara.core

/** one traveller at the border desk. why = what is wrong with the papers, null when they are fine */
class Traveller(val p: Person, val country: String, val full: String, val flag: FlagSpec, val coat: CoatSpec, val photo: Look, val visa: String?, val mrz: String, val exp: String, val purpose: String, val why: String?)

object Desk {
    fun rules(sim: Sim, own: Country) = buildList {
        val foes = sim.enemies(own.id).mapNotNull { sim.c(it)?.name }; if (foes.isNotEmpty()) add("nobody from ${foes.joinToString(", ")}. we are at war")
        add(when (own.border) { Policy.closed -> "only citizens of ${own.name}. everyone else stays out"; Policy.visa -> "foreigners need a visa with their name on it"; Policy.open -> "foreigners are welcome with a valid passport" })
        add("no expired passports"); add("the photo has to look like the person"); add("the country has to be real, with the right flag"); add("the name and the code at the bottom have to match")
    }
    fun next(sim: Sim, r: Rng, own: Country, level: Int): Traveller {
        val foes = sim.enemies(own.id); val good = sim.alive.filter { it.id != own.id && it.id !in foes }; val foreign = good.isNotEmpty(); val base = Town.person(sim, own.cap, "t${r.int(0, 1000000000)}", cit = own.id)
        var c = if (r.chance(0.3) || !foreign || own.border == Policy.closed) own else r.pick(good); var flag = c.flag; var name = c.name; var full = c.full; var coat = c.coat; var exp = base.exp; var photo = base.look; var code = base.name; var vname: String? = base.name; var why: String? = null; var fake = false
        fun set(x: Country) { c = x; flag = x.flag; name = x.name; full = x.full; coat = x.coat }
        val f = buildList { add("expired"); if (foes.isNotEmpty()) { add("enemy"); add("enemy") }; if (own.border == Policy.closed && foreign) { add("closed"); add("closed") }; if (own.border == Policy.visa && foreign) { add("novisa"); if (level >= 2) add("visaname") }; if (level >= 1) { add("photo"); add("fake") }; if (level >= 2) add("flag"); if (level >= 3) add("mrz") }
        if (r.chance(0.5)) when (r.pick(f)) {
            "expired" -> { exp = "${r.int(10, 28)} ${r.pick(MONTHS)} ${sim.w.year + sim.w.day / 360 - r.int(1, 3)}"; why = "the passport was expired" }
            "enemy" -> { set(sim.c(r.pick(foes))!!); why = "$name is at war with us, nobody from there gets in" }
            "closed" -> { set(r.pick(good)); why = "the border is closed for foreigners" }
            "novisa" -> { set(r.pick(good)); vname = null; why = "no visa" }
            "visaname" -> { set(r.pick(good)); do vname = Names.person(r) while (vname == base.name); why = "the visa was for another person" }
            "photo" -> { do photo = Design.look(r) while (photo.skin == base.look.skin || photo.hair == base.look.hair || photo.hairC == base.look.hairC); why = "the photo was somebody else" }
            "fake" -> { do name = Names.country(r) while (sim.alive.any { it.name == name }); full = "Republic of $name"; flag = Design.flag(r); coat = Design.coat(r, flag); fake = true; why = "there is no country called $name" }
            "flag" -> { do flag = Design.flag(r) while (flag.layout == c.flag.layout); why = "the flag in the passport was not theirs" }
            "mrz" -> { do code = Names.person(r) while (code.substringAfter(' ') == base.name.substringAfter(' ')); why = "the name in the code at the bottom did not match" }
        }
        val visa = if (own.border == Policy.visa && (c.id != own.id || fake)) vname else null
        return Traveller(base, name, full, flag, coat, photo, visa, Papers.mrz('P', name, code, base.no, base.born), exp, r.pick("visiting family", "work", "football match", "holiday", "just passing through", "buying honey", "a wedding", "school trip", "selling clocks"), why)
    }
}
