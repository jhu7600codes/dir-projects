package com.pravdatv.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import com.pravdatv.core.Channel
import com.pravdatv.core.ItemType
import com.pravdatv.core.PlanItem
import kotlin.math.max
import kotlin.math.min

/**
 * the tv guide: a timeline of every channel with a red "now" line. up / down picks a row,
 * left / right moves through the day, ok (or a tap on a row) switches to it.
 */
class GuideView(context: Context) : CanvasScreen(context) {
    /** one block in a row: a slot, with what's on in it now if it's the current one */
    data class Cell(val startMs: Long, val endMs: Long, val title: String, val now: String?)
    data class Row(val channel: Channel, val cells: List<Cell>)

    var rows: List<Row> = emptyList()
        set(v) { field = v; focus = focus.coerceIn(0, max(0, v.size - 1)); invalidate() }
    var focus = 0
    /** left edge of the visible window */
    var fromMs = 0L
    val spanMs = 3 * 3600_000L

    var onPick: (Channel) -> Unit = {}
    var onClose: () -> Unit = {}
    /** asks for more of the day when scrolled past what's loaded */
    var onWindow: (Long, Long) -> Unit = { _, _ -> }

    override val frameMs = 1000L

    init { isFocusable = true; isFocusableInTouchMode = true }

    fun show(channelId: String) {
        focus = rows.indexOfFirst { it.channel.id == channelId }.coerceAtLeast(0)
        fromMs = floorHalfHour(clock()) - 1800_000L
        visibility = VISIBLE
        requestFocus()
        invalidate()
    }

    override fun draw2(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xF2080A10.toInt())
        val now = clock()
        val headerH = h * 0.12f
        val leftW = w * 0.24f
        val rowH = min((h - headerH - h * 0.06f) / max(1, rows.size), h * 0.12f)
        val x0 = leftW
        val pxPerMs = (w - leftW - w * 0.02f) / spanMs.toFloat()
        fun xOf(ms: Long) = x0 + (ms - fromMs) * pxPerMs

        c.line("телепрограмма", h * 0.04f, headerH * 0.55f, h * 0.05f, Color.WHITE, bold = true)
        c.line(hm(now), w - h * 0.04f, headerH * 0.55f, h * 0.05f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
        // half hours along the top
        var t = floorHalfHour(fromMs)
        while (t <= fromMs + spanMs) {
            if (t >= fromMs) {
                val x = xOf(t)
                c.line(hm(t), x + h * 0.008f, headerH * 0.92f, h * 0.03f, 0x99FFFFFF.toInt())
                p.color = 0x22FFFFFF; c.drawRect(x, headerH, x + 1.5f, headerH + rowH * rows.size, p)
            }
            t += 1800_000L
        }

        rows.forEachIndexed { i, row ->
            val top = headerH + i * rowH
            val focused = i == focus
            // channel column
            p.color = if (focused) BLUE else 0xFF161A24.toInt()
            c.drawRect(0f, top + 2, leftW - 4, top + rowH - 2, p)
            c.line(row.channel.number.toString(), h * 0.03f, top + rowH * 0.62f, rowH * 0.42f, Color.WHITE, bold = true)
            c.block(row.channel.name, h * 0.03f + rowH * 0.55f, top + rowH * 0.18f, (leftW - h * 0.06f - rowH * 0.55f).toInt(), rowH * 0.27f, Color.WHITE, bold = true, maxLines = 2)

            c.save(); c.clipRect(x0, top, w, top + rowH)
            for (cell in row.cells) {
                if (cell.endMs <= fromMs || cell.startMs >= fromMs + spanMs) continue
                val l = max(xOf(cell.startMs), x0)
                val r = xOf(cell.endMs)
                val live = now in cell.startMs until cell.endMs
                p.color = when {
                    focused && live -> 0xFF2C6BFF.toInt()
                    focused -> 0xFF22304F.toInt()
                    live -> 0xFF262C3A.toInt()
                    else -> 0xFF181C26.toInt()
                }
                c.drawRoundRect(RectF(l + 2, top + 3, r - 2, top + rowH - 3), 6f, 6f, p)
                val tw = (r - l - h * 0.03f).toInt()
                if (tw > 20) {
                    c.block(cell.title, l + h * 0.015f, top + rowH * 0.12f, tw, rowH * 0.27f, Color.WHITE, bold = true, maxLines = 1)
                    val sub = cell.now ?: (hm(cell.startMs) + "–" + hm(cell.endMs))
                    c.block(sub, l + h * 0.015f, top + rowH * 0.52f, tw, rowH * 0.24f, 0xB3FFFFFF.toInt(), maxLines = 1)
                }
            }
            c.restore()
        }
        // the red now line
        if (now in fromMs..fromMs + spanMs) {
            val x = xOf(now)
            p.color = 0xFFFF2A2A.toInt()
            c.drawRect(x - 2, headerH - h * 0.01f, x + 2, headerH + rowH * rows.size, p)
            c.drawCircle(x, headerH - h * 0.01f, h * 0.008f, p)
        }
        c.line("▲▼ канал   ◀▶ время   ок: смотреть   назад: закрыть", w / 2, h - h * 0.025f, h * 0.028f, 0x80FFFFFF.toInt(), align = Paint.Align.CENTER)
        lastRowH = rowH; lastHeaderH = headerH
    }

    private var lastRowH = 1f
    private var lastHeaderH = 0f

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> focus = (focus - 1 + rows.size) % max(1, rows.size)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> focus = (focus + 1) % max(1, rows.size)
            KeyEvent.KEYCODE_DPAD_LEFT -> scroll(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> scroll(+1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> rows.getOrNull(focus)?.let { onPick(it.channel) }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_ESCAPE -> onClose()
            else -> return super.onKeyDown(keyCode, event)
        }
        invalidate()
        return true
    }

    private fun scroll(dir: Int) {
        val now = clock()
        fromMs = (fromMs + dir * 1800_000L).coerceIn(floorHalfHour(now) - 3600_000L, floorHalfHour(now) + 20 * 3600_000L)
        onWindow(fromMs, fromMs + spanMs)
    }

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val i = ((e.y - lastHeaderH) / lastRowH).toInt()
            if (e.y < lastHeaderH || i !in rows.indices) { onClose(); return true }
            focus = i
            onPick(rows[i].channel)
            return true
        }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            val pxPerMs = (width * 0.74f) / spanMs.toFloat()
            fromMs += (dx / pxPerMs).toLong()
            invalidate()
            return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            onWindow(fromMs, fromMs + spanMs)
            return false
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val r = gestures.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP) onWindow(fromMs, fromMs + spanMs)
        return r || super.onTouchEvent(event)
    }

    companion object {
        fun floorHalfHour(ms: Long) = ms - Math.floorMod(ms, 1800_000L)

        /** a channel's plan items as guide cells: one per slot, ads folded in */
        fun cells(items: List<PlanItem>, now: Long): List<Cell> {
            val out = ArrayList<Cell>()
            var i = 0
            while (i < items.size) {
                val first = items[i]
                var j = i
                while (j + 1 < items.size && items[j + 1].slotTitle == first.slotTitle && first.type != ItemType.NEWS) j++
                val group = items.subList(i, j + 1)
                val live = group.firstOrNull { now in it }
                val title = when (first.type) {
                    ItemType.OFFAIR -> first.label
                    else -> first.slotTitle
                }
                val nowText = live?.let { if (it.type == ItemType.AD) "реклама" else if (it.type == ItemType.VIDEO || it.type == ItemType.INTRO) it.label else null }
                out += Cell(group.first().startMs, group.last().endMs, title, nowText)
                i = j + 1
            }
            return out
        }

    }
}
