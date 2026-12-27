package app.deanara.draw

import android.graphics.Path
import app.deanara.core.*
import kotlin.math.*

/** passport faces and the little walking people, both from the same look */
object PeopleArt {
    private val DARK = hex("23242b"); private val SHADOW = 0x331e2b4a
    private fun back(g: Gx, k: Look) { when (k.hair) {
        "long" -> g.rr2(-25f, -26f, 50f, 62f, 24f, 10f, k.hairC); "bob" -> g.rr2(-26f, -24f, 52f, 42f, 24f, 12f, k.hairC); "bun" -> g.ell(0f, -32f, 10f, 9f, k.hairC)
        "tails" -> { g.ell(-28f, 2f, 8f, 15f, k.hairC, 14f); g.ell(28f, 2f, 8f, 15f, k.hairC, -14f) }; "curly" -> for (i in 0..8) { val a = (PI + i * PI / 8).toFloat(); g.ell(cos(a) * 21, sin(a) * 23 - 3, 9f, 9f, k.hairC) }
    } }
    private fun front(g: Gx, k: Look) { if (k.hair == "bald") return; g.path(k.hairC) { when (k.hair) {
        "side" -> { moveTo(-23f, 0f); cubicTo(-27f, -36f, 27f, -38f, 23f, 0f); quadTo(18f, -14f, -4f, -16f); quadTo(-18f, -14f, -23f, 0f) }
        "spiky" -> { moveTo(-23f, -2f); for ((x, y) in listOf(-27f to -22f, -17f to -20f, -14f to -35f, -4f to -26f, 4f to -38f, 10f to -26f, 21f to -32f, 20f to -18f, 27f to -18f, 23f to -2f)) lineTo(x, y); quadTo(16f, -16f, 0f, -14f); quadTo(-16f, -16f, -23f, -2f) }
        "long", "bob", "tails" -> { moveTo(-23f, 4f); cubicTo(-27f, -36f, 27f, -36f, 23f, 4f); quadTo(20f, -10f, 12f, -14f); quadTo(0f, -7f, -13f, -13f); quadTo(-20f, -8f, -23f, 4f) }
        else -> { moveTo(-23f, -1f); cubicTo(-26f, -34f, 26f, -34f, 23f, -1f); quadTo(19f, -14f, 0f, -15f); quadTo(-19f, -14f, -23f, -1f) }
    } } }
    private fun dome(g: Gx, y: Float, r: Float, c: Int) = g.c.drawArc(-r, y - r, r, y + r, 180f, 180f, true, g.fill(c))
    private fun hat(g: Gx, k: Look, over: String?) { val c = if (over != null) hex("5a6b46") else shade(if (k.shirt == Design.CREAM) hex("6d7480") else k.shirt, -.25f); when (over ?: k.hat) {
        "cap" -> { dome(g, -10f, 24f, c); g.rr(-20f, -13f, 46f, 6f, 3f, shade(c, -.25f)) }; "beanie" -> { dome(g, -11f, 24f, c); g.rr(-25f, -16f, 50f, 9f, 4f, shade(c, .25f)); g.ell(0f, -36f, 5f, 5f, shade(c, .25f)) }; "brim" -> { g.ell(0f, -13f, 35f, 6f, shade(c, -.2f)); g.rr2(-18f, -37f, 36f, 24f, 10f, 0f, c) }
        "headscarf" -> g.path(c) { moveTo(-26f, -8f); cubicTo(-26f, -42f, 26f, -42f, 26f, -8f); lineTo(24f, 14f); quadTo(20f, -10f, 0f, -12f); quadTo(-20f, -10f, -24f, 14f); close() }; "helmet" -> { dome(g, -8f, 26f, c); g.rr(-28f, -10f, 56f, 5f, 2f, shade(c, -.25f)) }
        "guard" -> { g.rr2(-23f, -32f, 46f, 20f, 9f, 2f, hex("24477a")); g.rr(-22f, -15f, 44f, 6f, 3f, hex("15161a")); g.ell(0f, -23f, 4f, 4f, Design.GOLD) }
    } }
    /** passport photo, w wide and 1.25w tall. bg 0 = see through */
    fun photo(g: Gx, w: Float, k: Look, bg: Int = 0xffd5dfe2.toInt(), over: String? = null) { val h = w * 1.25f; val sv = g.c.save(); g.c.clipRect(0f, 0f, w, h); if (bg != 0) g.rect(0f, 0f, w, h, bg)
        g.at(w / 2, h * .47f, 0f, w / 82) { back(g, k); g.rr(-8f, 14f, 16f, 22f, 5f, shade(k.skin, -.14f)); g.path(k.shirt) { moveTo(-40f, 62f); quadTo(-38f, 34f, -10f, 30f); quadTo(0f, 40f, 10f, 30f); quadTo(38f, 34f, 40f, 62f) }
            g.ell(-23f, 2f, 5f, 7f, k.skin); g.ell(23f, 2f, 5f, 7f, k.skin); g.rr(-22f, -24f, 44f, 50f, 21f, k.skin)
            if (k.beard == 1) g.path(k.hairC) { moveTo(-22f, 4f); quadTo(-22f, 27f, 0f, 28f); quadTo(22f, 27f, 22f, 4f); quadTo(16f, 11f, 0f, 10f); quadTo(-16f, 11f, -22f, 4f) }; if (k.beard == 2) g.ell(0f, 11f, 11f, 3.4f, k.hairC)
            for (s in listOf(-9f, 9f)) { when (k.eyes) { 0 -> g.ell(s, 0f, 2.6f, 3.2f, DARK); 1 -> g.line(s - 4, 0f, s + 4, 0f, 2.4f, DARK); else -> { g.ell(s, 0f, 4.6f, 4f, -1); g.ell(s, 0f, 2.3f, 2.6f, DARK) } }; g.rr(s - 5, -9f, 10f, 2.4f, 1f, k.hairC) }
            g.curve(shade(k.skin, -.3f), 2f) { moveTo(0f, 3f); quadTo(3.5f, 8f, -1f, 8.5f) }; g.curve(hex("7d3a34"), 2f) { moveTo(-6f, 17f); quadTo(0f, 19.5f, 6f, 17f) }; front(g, k)
            if (k.glasses) { g.ring(-9f, 0f, 7.4f, 1.8f, DARK); g.ring(9f, 0f, 7.4f, 1.8f, DARK); g.line(-2f, -1f, 2f, -1f, 1.8f, DARK) }; hat(g, k, over) }; g.c.restoreToCount(sv) }

    /** walking sprite, x,y = feet, s = one tile in px. dir 0 down 1 up 2 left 3 right. ph < 0 = standing */
    fun sprite(g: Gx, x: Float, y: Float, s: Float, k: Look, dir: Int, ph: Float, over: String? = null, uniform: Int? = null, gun: Boolean = false) { val u = s / 46; val sw = if (ph >= 0) sin(ph) else 0f; val bob = if (ph >= 0) abs(cos(ph)) * 1.6f else 0f
        g.at(x, y, 0f, if (dir == 2) -u else u, u) { g.ell(0f, 0f, 13f, 4.5f, SHADOW); val side = dir > 1; val leg = hex("2d3347")
            if (side) for (q in listOf(-1, 1)) g.at(0f, -13f, -q * sw * 31) { g.rr(-3.2f, 0f, 6.4f, 13f, 2.5f, leg) } else for (q in listOf(-1, 1)) g.rr(q * 4.5f - 3.2f, -13f, 6.4f, 13 - max(0f, q * sw) * 4, 2.5f, leg)
            g.at(0f, -bob) { val body = uniform ?: k.shirt; val arm = shade(body, -.16f); if (!side) for (q in listOf(-1, 1)) g.rr(q * 10.5f - 2.8f, -28 + q * sw * 1.6f, 5.6f, 14f, 2.8f, arm); g.rr2(if (side) -7f else -9.5f, -30f, if (side) 14f else 19f, 19f, 7f, 4f, body)
                if (side) g.at(0f, -27f, -sw * 34 - if (gun) 69 else 0) { g.rr(-2.8f, 0f, 5.6f, 14f, 2.8f, arm) }
                g.at(0f, -41f, 0f, .56f) { if (dir == 1) { g.rr(-22f, -24f, 44f, 48f, 20f, k.skin); back(g, k); if (k.hair != "bald") g.rr2(-23f, -26f, 46f, if (k.hair == "long") 58f else 42f, 22f, 14f, k.hairC) } else { back(g, k); g.rr(-22f, -24f, 44f, 48f, 20f, k.skin); val o = if (side) 9f else 0f; if (k.beard == 1) g.rr2(-20 + o / 2, 8f, 40 - o / 2, 16f, 4f, 16f, k.hairC); if (side) { g.ell(6f, 1f, 3f, 4f, DARK); g.ell(17f, 1f, 2.4f, 4f, DARK) } else { g.ell(-8f, 1f, 3f, 4f, DARK); g.ell(8f, 1f, 3f, 4f, DARK) }; if (k.glasses) { g.ring(-9 + o, 1f, 7f, 2f, DARK); g.ring(9 + o, 1f, 7f, 2f, DARK) }; front(g, k) }; hat(g, k, over) } } } }

    fun animal(g: Gx, x: Float, y: Float, s: Float, a: Pet, flip: Boolean, ph: Float) { val u = s / 46; val sw = if (ph >= 0) sin(ph) else 0f
        g.at(x, y, 0f, if (flip) -u else u, u) { g.ell(0f, 0f, 11f, 3.5f, SHADOW)
            if (a.kind == "chicken") { val o = hex("e2703a"); g.line(-2f, -5f, -2 + sw * 2, 0f, 1.8f, o); g.line(2f, -5f, 2 - sw * 2, 0f, 1.8f, o); g.ell(0f, -10f, 8f, 6.5f, a.c); g.ell(6f, -17f, 4f, 4.4f, a.c); g.poly(a.c, -6f, -12f, -13f, -18f, -7f, -7f); g.ell(6f, -21.5f, 2.6f, 2f, Design.RED); g.poly(Design.GOLD, 9.5f, -18f, 14f, -16.5f, 9.5f, -15f); g.ell(7.4f, -18f, .9f, 1f, DARK) }
            else { val d = shade(a.c, -.15f); for ((i, q) in listOf(-7f, -3f, 4f, 8f).withIndex()) g.rr(q - 1.6f + (if (i % 2 == 0) sw else -sw) * 1.6f, -7f, 3.2f, 7f, 1.4f, d); g.rr(-11f, -15f, 21f, 10f, 5f, a.c); g.ell(11f, -18f, 7f, 6.3f, a.c)
                if (a.kind == "cat") { g.poly(a.c, 5f, -21f, 6f, -29f, 10.5f, -23.5f); g.poly(a.c, 11.5f, -23.5f, 16f, -29f, 17f, -21f); g.curve(a.c, 3f) { moveTo(-10f, -12f); quadTo(-19f, -15f, -16 + sw * 2, -25f) } } else { g.ell(6f, -18f, 2.8f, 5.4f, shade(a.c, -.3f), 11f); g.rr(13f, -19f, 8f, 5.5f, 2.5f, a.c); g.ell(20.5f, -17.6f, 1.5f, 1.4f, DARK); g.line(-10f, -13f, -15f, -19 + sw * 2, 3f, a.c) }
                g.ell(13f, -19f, 1.1f, 1.4f, DARK) } } }
}
