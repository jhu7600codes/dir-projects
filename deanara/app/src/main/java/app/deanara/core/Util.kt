package app.deanara.core

import kotlin.math.floor

/** any mix of values -> 32 bit seed */
fun seedOf(vararg parts: Any?): Int {
    var x = -2128831035
    for (p in parts) { for (ch in p.toString()) { x = x xor ch.code; x *= 16777619 }; x = x xor 124; x *= 16777619 }
    x = x xor (x ushr 15); x *= -2048144777; x = x xor (x ushr 13)
    return x
}

/** mulberry32. the state is one int, so it fits in a save */
class Rng(var s: Int) {
    fun next(): Double {
        s += 0x6D2B79F5
        var t = s
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }
    fun float(a: Double, b: Double) = a + (b - a) * next()
    fun f(a: Float, b: Float) = (a + (b - a) * next()).toFloat()
    fun int(a: Int, b: Int) = a + (next() * (b - a + 1)).toInt()
    fun chance(p: Double) = next() < p
    fun <T> pick(l: List<T>): T = l[(next() * l.size).toInt()]
    fun <T> pick(vararg l: T): T = l[(next() * l.size).toInt()]
    fun <T> shuffled(l: Collection<T>): List<T> { val a = l.toMutableList(); for (i in a.size - 1 downTo 1) { val j = (next() * (i + 1)).toInt(); val q = a[i]; a[i] = a[j]; a[j] = q }; return a }
}

private fun lattice(seed: Int, a: Int, b: Int): Double {
    var n = (a * 374761393) xor (b * 668265263) xor seed
    n = (n xor (n ushr 13)) * 1274126177
    return ((n xor (n ushr 16)).toLong() and 0xffffffffL) / 4294967296.0
}
fun noise(seed: Int, x: Double, y: Double): Double {
    val xi = floor(x).toInt(); val yi = floor(y).toInt(); val fx = x - xi; val fy = y - yi
    val u = fx * fx * (3 - 2 * fx); val v = fy * fy * (3 - 2 * fy)
    fun l(a: Double, b: Double, t: Double) = a + (b - a) * t
    return l(l(lattice(seed, xi, yi), lattice(seed, xi + 1, yi), u), l(lattice(seed, xi, yi + 1), lattice(seed, xi + 1, yi + 1), u), v)
}
fun fbm(seed: Int, x0: Double, y0: Double, oct: Int = 4): Double {
    var s = 0.0; var a = 0.5; var n = 0.0; var x = x0; var y = y0
    repeat(oct) { s += a * noise(seed + it * 101, x, y); n += a; a *= 0.5; x *= 2; y *= 2 }
    return s / n
}
