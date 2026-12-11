package com.deragade.game.ui

import com.deragade.game.Key
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.RectF

/** a modal text box with its own on-screen keyboard (works the same on phone and pc) */
class TextEntry(val title: String, initial: String, val max: Int, val onDone: (String) -> Unit) {
    var value = initial.take(max)
    var done = false
    private var shift = false
    private val rows = listOf("1234567890", "qwertyuiop", "asdfghjkl-", "zxcvbnm_.!")

    fun typed(ch: Char) {
        if (ch == '\b') { value = value.dropLast(1); return }
        if (ch == '\n' || ch == '\r') { finish(); return }
        if (ch.isISOControl() || value.length >= max) return
        value += ch
    }

    fun key(k: Key) {
        when (k) {
            Key.DELETE -> value = value.dropLast(1)
            Key.ENTER -> finish()
            else -> {}
        }
    }

    private fun finish() { done = true; onDone(value.trim()) }

    fun draw(c: Gfx, kit: Kit) {
        val w = kit.w; val h = kit.h; val s = kit.s
        kit.fill.color = kit.alpha(Color.BLACK, 0.85f); c.drawRect(-kit.ox, 0f, w + kit.ox, h, kit.fill)
        // swallow touches behind the modal
        kit.tap(RectF(0f, 0f, w, h)) {}
        kit.label(c, title, w / 2, h * 0.2f, s * 0.06f, Color.WHITE)
        val box = RectF(w * 0.08f, h * 0.24f, w * 0.92f, h * 0.24f + s * 0.12f)
        kit.panel(c, box, kit.cyan, 0.1f)
        val blink = (System.currentTimeMillis() / 500) % 2 == 0L
        val shown = value + if (blink) "_" else " "
        kit.label(c, shown, box.centerX(), box.centerY() + s * 0.02f, kit.fit(c, shown, s * 0.055f, box.width() * 0.9f), Color.WHITE)
        kit.label(c, "${value.length}/$max", box.right, box.bottom + s * 0.04f, s * 0.026f, kit.dim, com.deragade.game.gfx.Align.RIGHT)

        val kw = w * 0.92f / 10
        val kh = s * 0.11f
        var y = h * 0.42f
        for (row in rows) {
            val x0 = (w - row.length * kw) / 2
            for ((i, ch0) in row.withIndex()) {
                val ch = if (shift) ch0.uppercaseChar() else ch0
                kit.chip(c, RectF(x0 + i * kw + 3, y, x0 + (i + 1) * kw - 3, y + kh), ch.toString(), kit.cyan) { typed(ch) }
            }
            y += kh + s * 0.015f
        }
        val third = w * 0.92f / 4
        val x0 = w * 0.04f
        kit.chip(c, RectF(x0, y, x0 + third - 4, y + kh), if (shift) "ABC" else "abc", kit.violet, shift) { shift = !shift }
        kit.chip(c, RectF(x0 + third, y, x0 + third * 2 - 4, y + kh), "space", kit.cyan) { typed(' ') }
        kit.chip(c, RectF(x0 + third * 2, y, x0 + third * 3 - 4, y + kh), "del", kit.pink) { typed('\b') }
        kit.chip(c, RectF(x0 + third * 3, y, x0 + third * 4 - 4, y + kh), "done", kit.green, true) { finish() }
    }
}
