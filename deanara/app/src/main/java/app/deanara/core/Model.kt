package app.deanara.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

enum class Size(val w: Int, val h: Int, val continents: Int, val countries: Int) { small(104, 128, 3, 6), medium(136, 168, 5, 10), large(176, 216, 7, 15) }
enum class Biome(val label: String, val color: Int, val def: Double, val food: Double, val symbol: String) {
    plains("plains", 0xffc6d29a.toInt(), 1.0, 1.15, "wheat"), forest("forest", 0xff9dbd8b.toInt(), 1.15, 1.0, "pine"), desert("desert", 0xffe5d09a.toInt(), 1.0, 0.75, "sun"),
    mountain("mountains", 0xffbcb4a4.toInt(), 1.4, 0.8, "mountain"), snow("snowland", 0xffe4ebeb.toInt(), 1.2, 0.7, "snow"),
}
enum class Gov(val label: String, val title: String, val about: String) {
    republic("republic", "Republic of ", "votes every 30 days, taxes pay a bit more"), monarchy("kingdom", "Kingdom of ", "no votes, people are calmer"),
    military("military state", "State of ", "cheap army, people complain more"), council("free council", "Free Council of ", "happy people, smaller tax income"),
}
enum class Policy(val label: String) { `open`("open"), visa("visa"), closed("closed") }
enum class Role(val label: String) { resident("resident"), president("president"), soldier("soldier"), border("border controller"), trader("trader"), nomad("nomad") }
enum class Good(val base: Int) { grain(6), fish(8), wood(10), honey(14), iron(20), silk(34) }
val RANKS = listOf("private", "corporal", "sergeant", "lieutenant", "captain", "major", "colonel", "general")
val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

/** flag on a 150x100 sheet */
@Serializable data class Sym(val k: String, val x: Float, val y: Float, val r: Float, val rot: Float = 0f, val c: Int, val n: Int = 1)
@Serializable data class Stroke(val c: Int, val w: Float, val p: List<Float>)
@Serializable data class FlagSpec(val layout: String, val c: List<Int>, val s: List<Sym> = emptyList(), val d: List<Stroke> = emptyList()) { @Transient var pic: Any? = null }
@Serializable data class CoatSpec(val shield: String, val field: String, val c: List<Int>, val k: String, val kc: Int, val n: Int = 1, val top: String = "none", val side: String = "none", val motto: String = "", val rc: Int) { @Transient var pic: Any? = null }
@Serializable data class Look(val skin: Int, val hair: String, val hairC: Int, val shirt: Int, val eyes: Int = 0, val glasses: Boolean = false, val beard: Int = 0, val hat: String = "none")
@Serializable data class Person(val name: String, val look: Look, val cit: Int, val job: String, val born: String, val no: String, val exp: String, val hat: String? = null, val uniform: Int? = null, val mood: Double = 0.0, val wants: Int = 0, val lead: Boolean = false)
@Serializable data class Pet(val kind: String, val c: Int, val name: String, val no: String, val since: Int = 0)
@Serializable data class Stamp(val c: String, val d: String, val ok: Boolean = true)
@Serializable data class Quest(val prov: Int, val b: Int, val to: String, val gold: Int)
@Serializable class Camp(var v: Double, var posters: Int = 0, val met: MutableList<String> = mutableListOf())

@Serializable class Prov(var o: Int = 0, var pop: Double = 20.0, var army: Int = 0, var fort: Int = 0, var farm: Int = 0, var fact: Int = 0, var mv: Int = -1, var mvn: Int = 0, var hit: Int = -1)
@Serializable class Country(
    val id: Int, var name: String, var gov: Gov, var flag: FlagSpec, var coat: CoatSpec, var leader: String, var look: Look, var tint: Int, var cap: Int,
    var gold: Double = 90.0, var tax: Int = 2, var border: Policy = Policy.open, var appr: Double = 60.0, val born: Int = 0, var aggr: Double = 0.8, var vote: Int = 30, var ex: Double = 0.0,
) { val full get() = gov.title + name }
/** everything you pick when a country is made */
data class CountryPlan(val name: String, val gov: Gov, val flag: FlagSpec, val coat: CoatSpec, val leader: String, val look: Look? = null, val tint: Int? = null)
@Serializable class War(val a: Int, val b: Int, val d: Int, var sa: Int = 0, var sb: Int = 0) { fun has(x: Int) = a == x || b == x; fun other(x: Int) = if (a == x) b else a }
@Serializable data class News(val d: Int, val t: String, val bad: Boolean = false)
enum class Ask { peace, ally, help }
@Serializable data class Letter(val t: Ask, val from: Int, val d: Int, val vs: Int = 0)

@Serializable class Player(
    var name: String, var look: Look, val born: String, val no: String, val exp: String, var role: Role = Role.resident, var job: String = "", var cit: Int = 0,
    var prov: Int = 0, var x: Float = -1f, var y: Float = -1f, var t: Float = 0.25f, var gold: Int = 45, var xp: Int = 0, var shifts: Int = 0, var sent: Int = 0,
    val stamps: MutableList<Stamp> = mutableListOf(), val homes: MutableList<String> = mutableListOf(), val cargo: MutableMap<Good, Int> = mutableMapOf(),
    var pet: Pet? = null, var quest: Quest? = null, var camp: Camp? = null, var fought: Int = -1, var drilled: Int = -1, var shift: Int = -1, var pickDay: Int = -1, val picked: MutableList<Int> = mutableListOf(),
) {
    val rank get() = kotlin.math.sqrt(xp / 22.0).toInt().coerceIn(0, 7)
    val jobName get() = when { role == Role.soldier -> RANKS[rank]; role == Role.resident && job.isNotEmpty() -> job; else -> role.label }
}
@Serializable class World(
    val id: String, val name: String, val seed: String, val size: Size, val land: Int, val empty: Boolean, val year: Int, var day: Int = 60, var r: Int = 0,
    val provs: MutableList<Prov> = mutableListOf(), val countries: MutableMap<Int, Country> = linkedMapOf(), var nextC: Int = 1, val wars: MutableList<War> = mutableListOf(),
    val pacts: MutableMap<String, Int> = mutableMapOf(), val rel: MutableMap<String, Int> = mutableMapOf(), val truce: MutableMap<String, Int> = mutableMapOf(),
    val news: MutableList<News> = mutableListOf(), val inbox: MutableList<Letter> = mutableListOf(), var me: Player? = null,
)
