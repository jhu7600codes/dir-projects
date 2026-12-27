package app.deanara.core

object Names {
    private val A = "Vel Kar Mor Ost Lun Bra Tal Zer Nor Eld Sar Per Dal Hav Ryn Quel Ith Gal Orv Fen Cas Mar Tir Ulm Yav Bel Kor Sil Aur Drav Lost Var Gren Zan Emb".split(" ")
    private val B = listOf("a", "o", "e", "i", "an", "or", "en", "ar", "is", "un", "al", "ev", "")
    private val C = "toria mark land via nia stan dor ria gard vell sk mere lia heim thia donia ra zan quay burg".split(" ")
    private val T = "ton ville burg sk ford port grad holm wick by mouth haven polis stead ino ovo field brook gate mir".split(" ")
    private val F = "Ana Mika Lev Tomas Ilsa Oren Vera Dima Noor Petra Sami Lina Marko Yuna Eli Rosa Kai Nadia Bo Irma Felix Zoya Hugo Tessa Amir Greta Juno Pavel Mina Otto Sofi Ravi Edda Nils Kira Leon".split(" ")
    private val L = "Var Kowal Mer Dun Hal Petr Sol Brand Oster Lind Rad Tov Marsh Grim Zel Fal Dor Win Kest Bor".split(" ")
    private val LE = "ov en ski sen ez ard off ini berg ley a uk er ic man es".split(" ")
    private val PETS = "Biscuit Pickle Mochi Button Soup Pepper Noodle Waffle Turnip Moss Comet Dumpling".split(" ")
    private val MOTTO = listOf("together, always", "land and bread", "we do not kneel", "the sea provides", "stone by stone", "peace, mostly", "first light", "loud and free", "hold the line", "one more harvest", "by our own hands", "never lost, just exploring")
    private fun join(vararg p: String) = p.joinToString("").replace(Regex("([aeiou])\\1"), "$1").lowercase().replaceFirstChar { it.uppercase() }
    fun country(r: Rng) = join(r.pick(A), r.pick(B), r.pick(C))
    fun town(r: Rng) = join(r.pick(A), if (r.chance(0.5)) r.pick(B) else "", r.pick(T))
    fun continent(r: Rng) = join(r.pick(A), r.pick("a", "e", "o"), r.pick("ra", "ria", "na", "sia", "lis", "theas", "ndor"))
    fun person(r: Rng) = r.pick(F) + " " + join(r.pick(L), r.pick(LE))
    fun pet(r: Rng) = r.pick(PETS)
    fun motto(r: Rng) = r.pick(MOTTO)
}
