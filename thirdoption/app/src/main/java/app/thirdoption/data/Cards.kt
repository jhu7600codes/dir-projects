package app.thirdoption.data

// one card on the home grid: the normal options, plus the third one nobody asked for
data class ThirdCard(
    val id: String,
    val normals: List<String>,
    val third: String,
    val section: String,
)

const val TIME = "time and calendar"
const val CALLS = "calls and phone"
const val PHYSICAL = "physical stuff"
const val TECH = "tech and misc"
const val GENERIC = "pick one"
const val YOURS = "yours"

val builtInCards = listOf(
    ThirdCard("trian", listOf("day", "night"), "trian", TIME),
    ThirdCard("week", listOf("weekdays", "weekend"), "centeday", TIME),
    ThirdCard("months", listOf("12 months", "a year"), "wertember", TIME),

    ThirdCard("sicnorp", listOf("accept", "decline"), "sicnorp", CALLS),
    ThirdCard("sicnorping", listOf("calling", "texting"), "sicnorping", CALLS),
    ThirdCard("kwenk", listOf("wifi", "mobile data"), "kwenk", CALLS),
    ThirdCard("grien", listOf("phone", "computer"), "grien", CALLS),

    ThirdCard("pord", listOf("hot", "cold"), "pord", PHYSICAL),
    ThirdCard("spordge", listOf("spoon", "fork", "knife"), "spordge", PHYSICAL),
    ThirdCard("morke", listOf("eating", "drinking"), "morke", PHYSICAL),
    ThirdCard("kralked", listOf("open", "closed"), "kralked", PHYSICAL),
    ThirdCard("gor", listOf("on", "under", "next to", "behind", "in", "out", "over"), "gor", PHYSICAL),
    ThirdCard("gran", listOf("on", "off"), "gran", PHYSICAL),
    ThirdCard("crade", listOf("chair", "table"), "crade", PHYSICAL),
    ThirdCard("cksed", listOf("solved", "unsolved"), "cksed", PHYSICAL),
    ThirdCard("pleccative", listOf("negative", "positive"), "pleccative", PHYSICAL),

    ThirdCard("cerio", listOf("photo", "video"), "cerio", TECH),
    ThirdCard("diord", listOf("keyboard", "mouse"), "diord", TECH),
    ThirdCard("tirak", listOf("pillow", "blanket"), "tirak", TECH),
    ThirdCard("ferix", listOf("intel", "amd"), "ferix", TECH),
    ThirdCard("trinadr", listOf("geometry dash", "impossible game"), "trinadr", TECH),
    ThirdCard("dirf", listOf("fox", "wolf"), "dirf", TECH),
)

val genericCards = listOf(
    Triple("yes", "no", "bleph"),
    Triple("cat", "dog", "munkle"),
    Triple("in", "out", "hurr"),
    Triple("win", "lose", "fradge"),
    Triple("start", "stop", "gleen"),
    Triple("sweet", "salty", "vompt"),
    Triple("real", "fake", "ulbo"),
    Triple("fast", "slow", "zint"),
    Triple("loud", "quiet", "sworl"),
    Triple("before", "after", "drem"),
    Triple("black", "white", "prel"),
    Triple("ctrl", "alt", "shorl"),
).map { (a, b, c) -> ThirdCard("g_$c", listOf(a, b), c, GENERIC) }

// 12:00-20:00 day, 20:00-04:00 night, 04:00-12:00 trian
enum class Phase { DAY, NIGHT, TRIAN }

fun phaseOf(hour: Int): Phase = when (hour) {
    in 12..19 -> Phase.DAY
    in 4..11 -> Phase.TRIAN
    else -> Phase.NIGHT
}
