package com.deragade.game.ui

import com.deragade.game.Art
import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Font
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Paint
import com.deragade.game.gfx.RectF

/**
 * immediate-mode widgets: every frame each screen draws its widgets and registers hit areas.
 * touches are matched against last frame's hit areas.
 */
class Kit {
    var w = 1f; var h = 1f; var s = 1f
    /** how far the menu column sits from the screen's left edge (landscape), for full-width strips */
    var ox = 0f

    val fill = Paint()
    val stroke = Paint(Paint.Style.STROKE)
    val text = Paint().apply { font = Font.DISPLAY; textAlign = Align.CENTER }

    val bg = Color.rgb(9, 8, 18)
    val cyan = Art.cyan
    val pink = Art.pink
    val yellow = Art.yellow
    val green = Color.rgb(124, 255, 90)
    val gold = Color.rgb(255, 194, 58)
    val violet = Color.rgb(224, 64, 255)
    val mint = Color.rgb(74, 242, 200)
    val dim = Color.argb(120, 255, 255, 255)

    /** a touchable area. [drag] gets absolute positions while the finger is down */
    class Hit(val r: RectF, val tap: (() -> Unit)?, val drag: ((Float, Float, Boolean) -> Unit)? = null, val deferTap: Boolean = false)
    val hits = ArrayList<Hit>()

    fun begin(w: Float, h: Float, s: Float = w, ox: Float = 0f) { this.w = w; this.h = h; this.s = s; this.ox = ox; hits.clear() }

    fun alpha(c: Int, a: Float) = Art.alpha(c, a)

    fun label(c: Gfx, str: String, x: Float, y: Float, size: Float, color: Int, align: Align = Align.CENTER) {
        text.textAlign = align; text.textSize = size; text.color = color
        c.drawText(str, x, y, text)
    }

    fun fit(c: Gfx, str: String, size: Float, maxW: Float): Float {
        text.textSize = size
        val mw = c.measureText(str, text)
        return if (mw > maxW) size * maxW / mw else size
    }

    fun tap(r: RectF, defer: Boolean = false, f: () -> Unit) { hits += Hit(RectF(r), f, deferTap = defer) }
    fun dragArea(r: RectF, tap: (() -> Unit)? = null, f: (Float, Float, Boolean) -> Unit) { hits += Hit(RectF(r), tap, f) }

    /** big slanted shard button with an icon on the left */
    fun shard(c: Gfx, r: RectF, title: String, color: Int, icon: Art.Icon? = null, sub: String = "", enabled: Boolean = true,
              pulse: Float = 0f, defer: Boolean = false, onTap: () -> Unit) {
        Art.shardButton(c, r, color, pulse, enabled)
        val ih = r.height() * 0.42f
        var tx = r.left + r.height() * 0.45f
        if (icon != null) {
            Art.icon(c, icon, tx + ih * 0.4f, r.centerY(), ih, if (enabled) color else alpha(color, 0.3f))
            tx += ih * 1.25f
        }
        val ts = fit(c, title, r.height() * (if (sub.isEmpty()) 0.36f else 0.32f), r.right - tx - r.height() * 0.4f)
        val ty = if (sub.isEmpty()) r.centerY() + ts * 0.35f else r.centerY() - r.height() * 0.02f
        label(c, title, tx, ty, ts, if (enabled) Color.WHITE else alpha(Color.WHITE, 0.3f), Align.LEFT)
        if (sub.isNotEmpty()) label(c, sub, tx, r.centerY() + r.height() * 0.27f, r.height() * 0.18f, alpha(Color.WHITE, if (enabled) 0.55f else 0.25f), Align.LEFT)
        if (enabled) tap(r, defer, onTap)
    }

    /** round icon button with a caption under it */
    fun iconButton(c: Gfx, cx: Float, cy: Float, rad: Float, icon: Art.Icon, color: Int, caption: String = "", active: Boolean = false,
                   enabled: Boolean = true, onTap: () -> Unit) {
        fill.color = alpha(color, if (active) 0.3f else if (enabled) 0.1f else 0.03f); c.drawCircle(cx, cy, rad, fill)
        stroke.color = alpha(color, if (enabled) 0.85f else 0.2f); stroke.strokeWidth = 3f; c.drawCircle(cx, cy, rad, stroke)
        Art.icon(c, icon, cx, cy, rad * 0.95f, if (enabled) color else alpha(color, 0.3f))
        if (caption.isNotEmpty()) label(c, caption, cx, cy + rad + s * 0.035f, s * 0.028f, alpha(Color.WHITE, if (enabled) 0.7f else 0.3f))
        if (enabled) tap(RectF(cx - rad * 1.2f, cy - rad * 1.2f, cx + rad * 1.2f, cy + rad * 1.2f), false, onTap)
    }

    /** small rounded pill, for toggles, tabs, tools */
    fun chip(c: Gfx, r: RectF, title: String, color: Int, selected: Boolean = false, enabled: Boolean = true, defer: Boolean = false, onTap: () -> Unit) {
        val rad = r.height() * 0.35f
        fill.color = alpha(color, if (selected) 0.35f else if (enabled) 0.08f else 0.02f); c.drawRoundRect(r, rad, rad, fill)
        stroke.color = alpha(color, if (selected) 1f else if (enabled) 0.5f else 0.15f); stroke.strokeWidth = if (selected) 3.5f else 2f
        c.drawRoundRect(r, rad, rad, stroke)
        val ts = fit(c, title, r.height() * 0.42f, r.width() * 0.86f)
        label(c, title, r.centerX(), r.centerY() + ts * 0.36f, ts, if (enabled) Color.WHITE else alpha(Color.WHITE, 0.3f))
        if (enabled) tap(r, defer, onTap)
    }

    /** name above, - value + below */
    fun stepper(c: Gfx, r: RectF, name: String, value: String, color: Int = cyan, dec: () -> Unit, inc: () -> Unit) {
        label(c, name, r.centerX(), r.top - s * 0.012f, s * 0.03f, alpha(Color.WHITE, 0.55f))
        val bw = r.height()
        chip(c, RectF(r.left, r.top, r.left + bw, r.bottom), "-", color, onTap = dec)
        chip(c, RectF(r.right - bw, r.top, r.right, r.bottom), "+", color, onTap = inc)
        val ts = fit(c, value, r.height() * 0.5f, r.width() - bw * 2.2f)
        label(c, value, r.centerX(), r.centerY() + ts * 0.36f, ts, Color.WHITE)
    }

    fun header(c: Gfx, title: String, sub: String = "", back: (() -> Unit)?) {
        fill.color = bg; c.drawRect(-ox, 0f, w + ox, s * 0.27f, fill)
        label(c, title, w / 2, s * 0.17f, s * 0.085f, Color.WHITE)
        stroke.color = alpha(cyan, 0.35f); stroke.strokeWidth = 2f
        c.drawLine(w * 0.3f, s * 0.2f, w * 0.7f, s * 0.2f, stroke)
        if (sub.isNotEmpty()) label(c, sub, w / 2, s * 0.245f, s * 0.032f, alpha(Color.WHITE, 0.5f))
        if (back != null) iconButton(c, s * 0.09f, s * 0.14f, s * 0.05f, Art.Icon.BACK, Color.WHITE, onTap = back)
    }

    fun panel(c: Gfx, r: RectF, color: Int, a: Float = 0.06f) {
        fill.color = alpha(color, a); c.drawRoundRect(r, s * 0.025f, s * 0.025f, fill)
        stroke.color = alpha(color, a * 4); stroke.strokeWidth = 2f; c.drawRoundRect(r, s * 0.025f, s * 0.025f, stroke)
    }

    /** wrapped centered text, returns the y after the last line */
    fun wrap(c: Gfx, str: String, cx: Float, y0: Float, maxW: Float, size: Float, color: Int): Float {
        text.textSize = size; text.color = color; text.textAlign = Align.CENTER
        var y = y0
        var line = ""
        for (word in str.split(" ")) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (c.measureText(next, text) > maxW && line.isNotEmpty()) { c.drawText(line, cx, y, text); y += size * 1.3f; line = word }
            else line = next
        }
        if (line.isNotEmpty()) { c.drawText(line, cx, y, text); y += size * 1.3f }
        return y
    }
}
