package app.deanara.core

import kotlin.math.abs

fun lum(c: Int) = ((c shr 16 and 255) * 0.299 + (c shr 8 and 255) * 0.587 + (c and 255) * 0.114) / 255
fun hex(s: String) = (0xff000000 or s.toLong(16)).toInt()

/** what exists to choose from, and random picks that look decent */
object Design {
    val DYES = "c8372d 8f1f2b e2703a e9b949 f4e3a1 3f7d4e 1f4d3a 7fb7a3 3c7fb8 1e3f78 1e2b4a 6b4a8a c86b95 7a5236 fffaf0 c9ccd1 6d7480 15161a".split(" ").map(::hex)
    val CREAM = hex("fffaf0"); val INK = hex("1e2b4a"); val GOLD = hex("e9b949"); val RED = hex("c8372d")
    val SYMBOLS = "star star4 star6 star8 sun circle ring crescent heart cross diamond tree pine leaf flower wheat mountain wave anchor sword axe gear hammer key crown tower eagle cat paw fish bolt book snow".split(" ")
    /** layout -> how many colours it uses */
    val LAYOUTS = linkedMapOf("solid" to 1, "h2" to 2, "h3" to 3, "band" to 2, "v2" to 2, "v3" to 3, "pale" to 2, "nordic" to 3, "cross" to 2, "saltire" to 2, "diag" to 2, "slash" to 3, "hoist" to 3, "chevron" to 3, "canton" to 2, "stripes" to 3, "quarters" to 2, "rays" to 2, "border" to 2, "side" to 3, "disc" to 2)
    val SHIELDS = listOf("heater", "french", "swiss", "round", "oval", "disc", "lozenge")
    val FIELDS = linkedMapOf("plain" to 1, "pale" to 2, "fess" to 2, "bend" to 2, "quarter" to 2, "chief" to 2, "chevron" to 2, "crossf" to 2, "saltire" to 2, "bars" to 2, "pales" to 2, "waves" to 2)
    val TOPS = listOf("none", "crown", "star", "tower", "sun", "eagle"); val SIDES = listOf("none", "laurel", "wheat", "swords", "wings", "flags")
    val SKIN = "f6d7bd eec39f d9a37a b87f56 8d5a3a 5f3b28".split(" ").map(::hex)
    val HAIR = "1f1a1a 4a2f22 7d4f2c b9793a e0b96a a8412d 9aa0a6 5a6fae c56a93".split(" ").map(::hex)
    val SHIRT = "c8372d e2703a e9b949 3f7d4e 5fa39a 3c7fb8 1e3f78 6b4a8a c86b95 7a5236 6d7480 fffaf0".split(" ").map(::hex)
    val STYLES = listOf("bald", "short", "side", "curly", "long", "bun", "spiky", "bob", "tails"); val HATS = listOf("none", "cap", "beanie", "brim", "headscarf")
    val TINTS = "d98f7f 7fa6cf dcb765 8dbb8a b295c7 7dbdb8 dc9fb6 bda07c 9aa7e0 c7c36a c97fa0 86b1a0 e0a56c a3a9b5 a9c97b cf8a8f".split(" ").map(::hex)

    fun against(r: Rng, base: Int, pool: List<Int> = DYES): Int { val o = pool.filter { abs(lum(it) - lum(base)) > 0.28 }; return if (o.isNotEmpty()) r.pick(o) else if (lum(base) > 0.5) hex("15161a") else CREAM }
    fun look(r: Rng) = Look(r.pick(SKIN), if (r.chance(0.05)) "bald" else r.pick(STYLES.drop(1)), r.pick(if (r.chance(0.12)) HAIR else HAIR.take(7)), r.pick(SHIRT), r.int(0, 2), r.chance(0.2), if (r.chance(0.18)) r.int(1, 2) else 0, if (r.chance(0.16)) r.pick(HATS.drop(1)) else "none")
    fun flag(r: Rng): FlagSpec {
        val l = r.pick(LAYOUTS.keys.toList()); val a = r.pick(DYES); val b = against(r, a); val c = if (r.chance(0.4)) a else against(r, b); var s = emptyList<Sym>()
        if (r.chance(if (l in setOf("solid", "border", "disc", "rays", "canton", "band", "pale")) 0.95 else 0.4)) {
            val at = when (l) { "canton" -> Triple(33f, 25f, 17f); "stripes" -> Triple(31f, 27f, 18f); "hoist" -> Triple(22f, 50f, 14f); "chevron" -> Triple(22f, 50f, 16f); "side" -> Triple(23f, 50f, 17f); "nordic" -> Triple(20f, 18f, 12f); "cross" -> Triple(32f, 19f, 13f); "disc" -> Triple(75f, 50f, 20f); "v3" -> Triple(75f, 50f, 18f); "h3" -> Triple(75f, 50f, 14f); "quarters" -> Triple(37f, 25f, 16f); "diag" -> Triple(38f, 32f, 18f); else -> Triple(75f, 50f, 24f) }
            val under = when (l) { "canton", "disc", "band", "pale", "border", "v3", "h3" -> b; "stripes", "hoist", "chevron", "side" -> c; else -> a }; val n = if (r.chance(0.18)) r.pick(5, 6, 8, 12) else 1
            s = listOf(Sym(if (n > 1) "star" else r.pick(SYMBOLS), at.first, at.second, at.third, 0f, against(r, under), n))
        }
        return FlagSpec(l, listOf(a, b, c, CREAM), s)
    }
    fun coat(r: Rng, f: FlagSpec?, motto: String? = null): CoatSpec {
        val pool = f?.let { it.c.take(LAYOUTS[it.layout]!!) + it.s.map { q -> q.c } } ?: DYES; val a = r.pick(pool); val b = against(r, a, if (r.chance(0.6)) pool else DYES); val fld = r.pick(FIELDS.keys.toList())
        return CoatSpec(r.pick(SHIELDS), fld, listOf(a, b), if (f != null && f.s.isNotEmpty() && r.chance(0.6)) f.s[0].k else r.pick(SYMBOLS), if (fld in setOf("plain", "waves", "chief")) against(r, a) else r.pick(listOf(CREAM, GOLD, hex("15161a")).filter { it != a && it != b }), r.pick(1, 1, 1, 3), r.pick(TOPS), r.pick(SIDES), motto ?: Names.motto(r), r.pick(RED, CREAM, hex("1e3f78"), GOLD))
    }
}

/** document numbers and the code line at the bottom */
object Papers {
    private val CYR = mapOf('а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "iu", 'я' to "ia", 'і' to "i", 'ї' to "i", 'є' to "ie", 'ґ' to "g")
    fun latin(s: String) = java.text.Normalizer.normalize(s.lowercase().map { CYR[it] ?: it.toString() }.joinToString(""), java.text.Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "").uppercase().replace(Regex("[^A-Z0-9]+"), "<")
    private fun pad(s: String) = s.padEnd(36, '<').take(36)
    private fun code(n: String) = (latin(n).replace("<", "") + "XXX").take(3)
    fun number(vararg p: Any?): String { val r = Rng(seedOf(*p)); val a = "ABCDEFGHKLMNPRSTUVXZ"; return "${a[r.int(0, 19)]}${a[r.int(0, 19)]}${r.int(1000000, 9999999)}" }
    fun mrz(kind: Char, country: String, name: String, no: String, born: String): String { val p = name.trim().split(" ", limit = 2); return pad("$kind<${code(country)}${latin(p.getOrElse(1) { p[0] })}<<${if (p.size > 1) latin(p[0]) else ""}") + "\n" + pad("$no<${code(country)}${born.filter { it.isDigit() }}") }
    fun day(s: String): Int { val (d, m, y) = s.split(" "); return y.toInt() * 360 + MONTHS.indexOf(m) * 30 + d.toInt() }
}
