package com.deragade.game.ui

import com.deragade.game.Art
import com.deragade.game.Key
import com.deragade.game.Renderer
import com.deragade.game.Screen
import com.deragade.game.Ui
import com.deragade.game.editor.CustomLevel
import com.deragade.game.editor.Ev
import com.deragade.game.editor.EvType
import com.deragade.game.editor.Fairness
import com.deragade.game.editor.Palette
import com.deragade.game.editor.Spawner
import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.RectF
import com.deragade.game.logic.BeatClock
import com.deragade.game.logic.Game
import com.deragade.game.logic.Hazard
import com.deragade.game.logic.Pickup
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * the level creator: arena preview on top, timeline in the middle, tools / inspector at the bottom.
 * the cursor beat sits in the middle of the timeline; drag the timeline to scrub.
 */
class EditorScreen(private val ui: Ui) {
    private val kit get() = ui.kit
    private val session get() = ui.session

    var level: CustomLevel? = null
        private set
    private var cursor = 0.0
    private var zoom = 1f            // timeline px per beat = s * 0.06 * zoom
    private var snap = 0.5
    private var tool: EvType? = null
    private var sel: Ev? = null
    private val undo = ArrayList<String>()
    private val redo = ArrayList<String>()
    private var clipboard: List<Ev> = emptyList()
    private var playing = false
    private var unsafe: List<Double> = emptyList()
    private var checking = false
    private var status = ""
    private var statusT = 0.0
    private var page = 0             // tool palette page

    // preview gets its own game + renderer so it can be drawn at any size
    private class StillClock : BeatClock {
        override var beat = 0.0
        override var bpm = 120.0
        override fun setTempo(bpm: Double, atBeat: Double, slow: Boolean) {}
    }
    private val previewGame = Game(StillClock(), seed = 1)
    private val preview = Renderer(previewGame)
    private val pv = RectF()          // preview rect on screen
    private var timelineDrag: Pair<Float, Double>? = null
    private var moveStart: Pair<Double, Double>? = null

    // ------------------------------------------------------------ open / save

    fun open(l: CustomLevel) {
        level = l
        cursor = 0.0; sel = null; tool = null; undo.clear(); redo.clear(); unsafe = emptyList(); playing = false
        ui.go(Screen.EDITOR)
    }

    fun newLevel() {
        val l = CustomLevel(name = "level ${session.levels.all().size + 1}", creator = ui.api.creatorName)
        // a starter so the timeline isn't empty
        l.events += Ev(EvType.BEAM, 4.0, x = 0.125)
        l.events += Ev(EvType.BEAM, 6.0, x = 0.875)
        l.events += Ev(EvType.RING, 8.0, x = 0.5, y = 0.0, angle = 90.0)
        session.levels.save(l)
        open(l)
    }

    fun close() { save(); playing = false }

    private fun save() {
        val l = level ?: return
        val old = session.levels.load(l.id)
        // any real change un-verifies, so nobody uploads an unbeaten level
        if (old != null && old.verified && !session.levels.sameContent(old, l)) l.verified = false
        session.levels.save(l)
    }

    /** call before every edit */
    private fun snapshot() {
        val l = level ?: return
        undo += l.toJson()
        if (undo.size > 100) undo.removeAt(0)
        redo.clear()
        unsafe = emptyList()
    }

    private fun changed() { save() }

    private fun restore(json: String) {
        val l = CustomLevel.fromJson(json) ?: return
        level?.let { l.id = it.id; l.onlineId = it.onlineId }
        level = l
        sel = null
        save()
    }

    private fun doUndo() { val l = level ?: return; if (undo.isEmpty()) return; redo += l.toJson(); restore(undo.removeAt(undo.size - 1)) }
    private fun doRedo() { val l = level ?: return; if (redo.isEmpty()) return; undo += l.toJson(); restore(redo.removeAt(redo.size - 1)) }

    private fun say(msg: String) { status = msg; statusT = 2.5 }

    private fun snapBeat(b: Double) = (floor(b / snap + 0.5) * snap).coerceAtLeast(0.0)

    // ------------------------------------------------------------ playing it

    private fun playFromCursor() {
        val l = level ?: return
        save()
        ui.returnTo = Screen.EDITOR
        val from = floor(cursor / 4) * 4   // start of the bar
        ui.playNow { session.startCustom(l, from, practice = true) }
    }

    fun test() {
        val l = level ?: return
        save()
        ui.returnTo = Screen.EDITOR
        ui.playNow { session.startCustom(session.levels.load(l.id) ?: l) }
    }

    private fun checkFairness() {
        val l = level?.copy() ?: return
        checking = true
        say("checking...")
        Thread {
            val bad = runCatching { Fairness.check(l, (maxOf(ui.r.w, ui.r.h) / minOf(ui.r.w, ui.r.h)).toDouble().coerceAtLeast(1.2)) }.getOrDefault(emptyList())
            ui.post {
                checking = false
                unsafe = bad
                say(if (bad.isEmpty()) "no impossible spots" else "${bad.size} spot(s) with nowhere safe, marked red")
            }
        }.apply { isDaemon = true }.start()
    }

    // ------------------------------------------------------------ input from Ui

    fun wheel(amount: Float) { cursor = (cursor + amount * snap).coerceIn(0.0, (level?.beats ?: 0).toDouble()) }

    fun key(k: Key) {
        val l = level ?: return
        when (k) {
            Key.LEFT -> cursor = (cursor - snap).coerceAtLeast(0.0)
            Key.RIGHT -> cursor = (cursor + snap).coerceAtMost(l.beats.toDouble())
            Key.UP -> zoom = (zoom * 1.25f).coerceAtMost(6f)
            Key.DOWN -> zoom = (zoom / 1.25f).coerceAtLeast(0.25f)
            Key.SPACE -> playing = !playing
            Key.DELETE -> deleteSel()
            Key.UNDO -> doUndo()
            Key.REDO -> doRedo()
            Key.COPY -> copyBar()
            Key.PASTE -> pasteBar()
            Key.PLAY -> playFromCursor()
            Key.ENTER -> test()
        }
    }

    /** a touch that hit no widget: in the preview it places / selects */
    fun emptyDown(x: Float, y: Float) {}

    private fun deleteSel() {
        val l = level ?: return
        val e = sel ?: return
        snapshot(); l.events.remove(e); sel = null; changed()
    }

    private fun copyBar() {
        val l = level ?: return
        val bar = floor(cursor / 4) * 4
        clipboard = l.events.filter { it.beat >= bar && it.beat < bar + 4 }.map { it.copy().also { c -> c.beat -= bar } }
        say("copied bar ${(bar / 4).toInt() + 1} (${clipboard.size} events)")
    }

    private fun pasteBar() {
        val l = level ?: return
        if (clipboard.isEmpty()) { say("nothing copied"); return }
        val bar = floor(cursor / 4) * 4
        snapshot()
        l.events += clipboard.map { it.copy().also { c -> c.beat += bar } }
        changed()
        say("pasted into bar ${(bar / 4).toInt() + 1}")
    }

    // ------------------------------------------------------------ preview contents

    private fun previewAt(l: CustomLevel, beat: Double, aspect: Double): Pair<List<Hazard>, List<Pickup>> {
        val hz = ArrayList<Hazard>()
        val pk = ArrayList<Pickup>()
        for (e in l.events) {
            if (e.appears > beat + 1e-6 || e.beat + e.len + 12 < beat) continue
            val p = Spawner.power(e)
            if (p != null) { if (beat - e.beat < 8) pk += Pickup(p, e.x, e.y * aspect, e.beat); continue }
            for (h in Spawner.hazards(e, aspect, { it })) if (!h.gone(beat, aspect)) hz += h
        }
        return hz to pk
    }

    // ------------------------------------------------------------ draw

    fun draw(c: Gfx, dt: Double) {
        val l = level ?: run { ui.go(Screen.CREATE, true); return }
        val w = kit.w; val h = kit.h; val s = kit.s
        if (playing) {
            cursor += dt * l.bpm / 60
            if (cursor >= l.beats) { cursor = l.beats.toDouble(); playing = false }
        }
        statusT -= dt

        // --- top bar
        val tb = s * 0.13f
        kit.fill.color = kit.bg; c.drawRect(-kit.ox, 0f, w + kit.ox, tb, kit.fill)
        kit.iconButton(c, s * 0.07f, tb / 2, s * 0.045f, Art.Icon.BACK, Color.WHITE) { close(); ui.go(Screen.CREATE, back = true) }
        val nameR = RectF(s * 0.14f, tb * 0.18f, w * 0.5f, tb * 0.82f)
        kit.chip(c, nameR, l.name, l.accent) { ui.go(Screen.LEVEL_SETTINGS) }
        val bx = w * 0.56f
        val step = (w - bx) / 5
        kit.iconButton(c, bx + step * 0.5f, tb / 2, s * 0.04f, Art.Icon.UNDO, Color.WHITE, enabled = undo.isNotEmpty()) { doUndo() }
        kit.iconButton(c, bx + step * 1.5f, tb / 2, s * 0.04f, Art.Icon.REDO, Color.WHITE, enabled = redo.isNotEmpty()) { doRedo() }
        kit.iconButton(c, bx + step * 2.5f, tb / 2, s * 0.04f, if (playing) Art.Icon.LEVELS else Art.Icon.PLAY, kit.cyan, active = playing) { playing = !playing }
        kit.iconButton(c, bx + step * 3.5f, tb / 2, s * 0.04f, Art.Icon.PLAY, kit.green) { playFromCursor() }
        kit.iconButton(c, bx + step * 4.5f, tb / 2, s * 0.04f, Art.Icon.CHECK, if (l.verified) kit.yellow else kit.gold, active = l.verified) { test() }

        // --- preview (same shape as the real arena)
        val aspect = (maxOf(ui.r.w, ui.r.h) / minOf(ui.r.w, ui.r.h)).toDouble().coerceAtLeast(1.2)
        val ph = h * 0.42f
        var pw: Float
        var phh: Float
        if (ui.landscape) {
            // the arena lies on its side in landscape, so the preview does too
            pw = w * 0.96f; phh = (pw / aspect).toFloat()
            if (phh > ph) { phh = ph; pw = (ph * aspect).toFloat() }
        } else {
            pw = (ph / aspect).toFloat(); phh = ph
            if (pw > w * 0.9f) { pw = w * 0.9f; phh = (pw * aspect).toFloat() }
        }
        pv.set((w - pw) / 2, tb + s * 0.01f, (w + pw) / 2, tb + s * 0.01f + phh)
        drawPreview(c, l, aspect)

        // --- timeline
        val tlTop = pv.bottom + s * 0.02f
        val tlH = s * 0.3f
        drawTimeline(c, l, RectF(0f, tlTop, w, tlTop + tlH))

        // --- tools or inspector
        val bottomTop = tlTop + tlH + s * 0.015f
        val sel = sel
        if (sel != null && l.events.contains(sel)) drawInspector(c, l, sel, bottomTop) else { this.sel = null; drawPalette(c, bottomTop) }

        // --- bottom strip: snap, zoom, copy/paste, fairness
        val by = h - s * 0.1f
        val cw = (w - s * 0.04f) / 6
        fun cx(i: Int) = RectF(s * 0.02f + i * cw + 3, by, s * 0.02f + (i + 1) * cw - 3, by + s * 0.075f)
        kit.chip(c, cx(0), "snap ${snapLabel()}", kit.cyan) { snap = when (snap) { 1.0 -> 0.5; 0.5 -> 0.25; else -> 1.0 } }
        kit.chip(c, cx(1), "zoom -", kit.cyan) { zoom = (zoom / 1.3f).coerceAtLeast(0.25f) }
        kit.chip(c, cx(2), "zoom +", kit.cyan) { zoom = (zoom * 1.3f).coerceAtMost(6f) }
        kit.chip(c, cx(3), "copy bar", kit.violet) { copyBar() }
        kit.chip(c, cx(4), "paste", kit.violet, enabled = clipboard.isNotEmpty()) { pasteBar() }
        kit.chip(c, cx(5), if (checking) "..." else "check", if (unsafe.isEmpty()) kit.green else kit.pink, enabled = !checking) { checkFairness() }

        if (statusT > 0) {
            kit.fill.color = kit.alpha(Color.BLACK, 0.7f)
            c.drawRect(pv.left, pv.bottom - s * 0.07f, pv.right, pv.bottom, kit.fill)
            kit.label(c, status, pv.centerX(), pv.bottom - s * 0.025f, kit.fit(c, status, s * 0.03f, pv.width() * 0.95f), Color.WHITE)
        }
    }

    private fun snapLabel() = when (snap) { 1.0 -> "1"; 0.5 -> "1/2"; else -> "1/4" }

    private fun drawPreview(c: Gfx, l: CustomLevel, aspect: Double) {
        c.save()
        c.translate(pv.left, pv.top)
        c.clipRect(0f, 0f, pv.width(), pv.height())
        preview.layout(pv.width().toInt().coerceAtLeast(2), pv.height().toInt().coerceAtLeast(2))
        previewGame.aspect = aspect
        val (hz, pk) = previewAt(l, cursor, aspect)
        preview.drawPreview(c, cursor, hz, pk, l.accent, l.background)

        val ps = minOf(pv.width(), pv.height())
        val rot = preview.rotated
        // chunks running here
        val chunks = l.events.filter { it.type == EvType.CHUNK && cursor >= it.beat && cursor < it.beat + it.len * 4 }
        for ((i, ch) in chunks.withIndex()) {
            kit.fill.color = kit.alpha(EvType.CHUNK.color, 0.25f)
            c.drawRect(0f, i * ps * 0.08f, pv.width(), (i + 1) * ps * 0.08f, kit.fill)
            kit.label(c, "mode: ${Palette.chunkName(ch.count)} (${ch.len.toInt()} bars)", pv.width() / 2, i * ps * 0.08f + ps * 0.055f, ps * 0.045f, Color.WHITE)
        }
        // selected event handle
        sel?.let { e ->
            if (e.type.positional) {
                val wx = (e.x * ps).toFloat(); val wy = (e.y * aspect * ps).toFloat()
                val x = if (rot) pv.width() - wy else wx
                val y = if (rot) wx else wy
                kit.stroke.color = Color.WHITE; kit.stroke.strokeWidth = 3f
                c.drawCircle(x, y, ps * 0.05f, kit.stroke)
                c.drawLine(x - ps * 0.08f, y, x - ps * 0.03f, y, kit.stroke); c.drawLine(x + ps * 0.03f, y, x + ps * 0.08f, y, kit.stroke)
                c.drawLine(x, y - ps * 0.08f, x, y - ps * 0.03f, kit.stroke); c.drawLine(x, y + ps * 0.03f, x, y + ps * 0.08f, kit.stroke)
            }
        }
        c.restore()
        kit.stroke.color = kit.alpha(l.accent, 0.6f); kit.stroke.strokeWidth = 2f
        c.drawRect(pv, kit.stroke)
        kit.label(c, "beat ${"%.2f".format(cursor)}  ·  bar ${(cursor / 4).toInt() + 1}/${l.bars}", pv.left + 8, pv.top + kit.s * 0.04f,
            kit.s * 0.028f, kit.alpha(Color.WHITE, 0.7f), Align.LEFT)

        // touching the preview: place with a tool, pick, or drag the selected thing
        kit.dragArea(RectF(pv)) { x, y, end ->
            // screen -> arena fractions (the landscape preview is the arena turned on its side)
            val wx = (if (preview.rotated) (y - pv.top) / pv.height() else (x - pv.left) / pv.width()).toDouble().coerceIn(0.0, 1.0)
            val wy = (if (preview.rotated) (pv.right - x) / pv.width() else (y - pv.top) / pv.height()).toDouble().coerceIn(0.0, 1.0)
            val e = sel
            if (moveStart == null) {
                // finger just landed
                val t = tool
                if (t != null) {
                    snapshot()
                    val ev = Ev(t, snapBeat(cursor), wx, wy)
                    if (t == EvType.RING) ev.angle = 90.0
                    l.events += ev
                    sel = ev
                    changed()
                    moveStart = wx to wy
                } else {
                    val hit = pick(l, wx, wy, aspect)
                    sel = hit
                    if (hit != null) snapshot()
                    moveStart = wx to wy
                }
            } else if (e != null && e.type.positional) {
                e.x = wx; e.y = wy
            }
            if (end) { moveStart = null; changed() }
        }
    }

    /** nearest visible positional event under the finger */
    private fun pick(l: CustomLevel, x: Double, y: Double, aspect: Double): Ev? =
        l.events.filter { it.type.positional && cursor >= it.appears - 0.01 && cursor <= it.beat + it.len + 0.5 }
            .minByOrNull { hypot(it.x - x, (it.y - y) * aspect) }
            ?.takeIf { hypot(it.x - x, (it.y - y) * aspect) < 0.12 }

    private fun drawTimeline(c: Gfx, l: CustomLevel, r: RectF) {
        val s = kit.s
        val ppb = s * 0.06f * zoom          // px per beat
        val mid = r.centerX()
        kit.fill.color = Color.rgb(14, 12, 26); c.drawRect(r, kit.fill)
        fun bx(b: Double) = (mid + (b - cursor) * ppb).toFloat()
        // ruler: bars and beats
        val first = floor(cursor - mid / ppb).toInt().coerceAtLeast(0)
        val last = (cursor + mid / ppb).toInt().coerceAtMost(l.beats)
        for (b in first..last) {
            val x = bx(b.toDouble())
            val bar = b % 4 == 0
            kit.stroke.color = kit.alpha(Color.WHITE, if (bar) 0.3f else 0.08f); kit.stroke.strokeWidth = if (bar) 2f else 1f
            c.drawLine(x, r.top + (if (bar) 0f else s * 0.03f), x, r.bottom, kit.stroke)
            if (bar) kit.label(c, "${b / 4 + 1}", x + 4, r.top + s * 0.03f, s * 0.026f, kit.alpha(Color.WHITE, 0.5f), Align.LEFT)
        }
        // past the end
        val endX = bx(l.beats.toDouble())
        if (endX < r.right) { kit.fill.color = kit.alpha(Color.BLACK, 0.6f); c.drawRect(endX, r.top, r.right, r.bottom, kit.fill) }
        // fairness warnings
        for (u in unsafe) { kit.fill.color = kit.alpha(kit.pink, 0.35f); c.drawRect(bx(u), r.top, bx(u + 1), r.bottom, kit.fill) }
        // rows: 0 lines, 1 objects, 2 pickups, 3 modes/fx
        val rowTop = r.top + s * 0.045f
        val rowH = (r.height() - s * 0.05f) / 4
        for (e in l.events) {
            val x0 = bx(e.appears)
            val x1 = bx(e.beat + if (e.type == EvType.CHUNK) e.len * 4 else if (e.type.hasLen && e.type.telegraphed) e.len else 0.0)
            if (x1 < r.left - 20 || x0 > r.right + 20) continue
            val y0 = rowTop + e.type.row * rowH + 3
            val y1 = y0 + rowH - 6
            val isSel = e === sel
            if (e.type.telegraphed) { kit.fill.color = kit.alpha(e.type.color, 0.18f); c.drawRect(x0, y0, bx(e.beat), y1, kit.fill) }
            kit.fill.color = kit.alpha(e.type.color, if (isSel) 1f else 0.75f)
            val hx = bx(e.beat)
            c.drawRect(hx - 3, y0, maxOf(hx + 3, x1), y1, kit.fill)
            if (isSel) { kit.stroke.color = Color.WHITE; kit.stroke.strokeWidth = 2f; c.drawRect(hx - 5, y0 - 2, maxOf(hx + 5, x1) + 2, y1 + 2, kit.stroke) }
        }
        // cursor
        kit.stroke.color = Color.WHITE; kit.stroke.strokeWidth = 3f
        c.drawLine(mid, r.top, mid, r.bottom, kit.stroke)

        // drag = scrub; tap = select the marker under the finger; drag on the selected marker = move it in time
        kit.dragArea(RectF(r)) { x, y, end ->
            val drag = timelineDrag
            if (drag == null) {
                val beatAt = cursor + (x - mid) / ppb
                val row = ((y - rowTop) / rowH).toInt()
                val hit = l.events.filter { it.type.row == row }.minByOrNull { abs(it.beat - beatAt) }?.takeIf { abs(it.beat - beatAt) * ppb < s * 0.03f }
                if (hit != null && hit === sel) { snapshot(); timelineDrag = x to -(hit.beat + 1) } // negative = moving an event
                else { if (hit != null) { sel = hit }; timelineDrag = x to cursor }
            } else {
                val (startX, startV) = drag
                if (startV < 0) {
                    val orig = -startV - 1
                    sel?.beat = snapBeat(orig + (x - startX) / ppb)
                } else {
                    cursor = (startV - (x - startX) / ppb).coerceIn(0.0, l.beats.toDouble())
                    playing = false
                }
            }
            if (end) {
                if (drag != null && drag.second >= 0 && abs(x - drag.first) < s * 0.01f) {
                    // a tap on the timeline: jump the cursor there, select what's under it
                    val beatAt = cursor + (x - mid) / ppb
                    cursor = snapBeat(beatAt).coerceIn(0.0, l.beats.toDouble())
                }
                if (drag != null && drag.second < 0) changed()
                timelineDrag = null
            }
        }
    }

    private val tools = EvType.entries

    private fun drawPalette(c: Gfx, top: Float) {
        val w = kit.w; val s = kit.s
        kit.label(c, if (tool == null) "pick a tool, then tap the arena to place it at the cursor" else "placing: ${tool!!.label}  ·  tap the tool again to stop",
            w / 2, top + s * 0.03f, s * 0.027f, kit.alpha(Color.WHITE, 0.55f))
        val cols = 4
        val cw = (w - s * 0.04f) / cols
        val chH = s * 0.075f
        for ((i, t) in tools.withIndex()) {
            val row = i / cols; val col = i % cols
            val x0 = s * 0.02f + col * cw
            val y0 = top + s * 0.05f + row * (chH + s * 0.012f)
            kit.chip(c, RectF(x0 + 3, y0, x0 + cw - 3, y0 + chH), t.label, t.color, tool == t) {
                tool = if (tool == t) null else t
                sel = null
            }
        }
    }

    private fun drawInspector(c: Gfx, l: CustomLevel, e: Ev, top: Float) {
        val w = kit.w; val s = kit.s
        val t = e.type
        kit.label(c, "${t.label} at beat ${"%.2f".format(e.beat)}", w / 2, top + s * 0.03f, s * 0.032f, t.color)
        data class Knob(val name: String, val value: String, val dec: () -> Unit, val inc: () -> Unit)
        val knobs = ArrayList<Knob>()
        fun edit(f: () -> Unit): () -> Unit = { snapshot(); f(); changed() }
        knobs += Knob("beat", "%.2f".format(e.beat), edit { e.beat = (e.beat - snap).coerceAtLeast(0.0) }, edit { e.beat += snap })
        if (t.hasWarn) knobs += Knob("warning", "%.2f".format(e.warn), edit { e.warn = (e.warn - 0.25).coerceAtLeast(0.5) }, edit { e.warn = (e.warn + 0.25).coerceAtMost(8.0) })
        if (t.hasLen) knobs += Knob(if (t == EvType.BLOCK || t == EvType.BAR || t == EvType.RAM) "cross time" else "length", "%.2f".format(e.len),
            edit { e.len = (e.len - 0.25).coerceAtLeast(0.25) }, edit { e.len = (e.len + 0.25).coerceAtMost(32.0) })
        if (t == EvType.CHUNK) knobs += Knob("bars", "${e.len.toInt()}", edit { e.len = (e.len - 1).coerceAtLeast(1.0) }, edit { e.len = (e.len + 1).coerceAtMost(64.0) })
        if (t.positional || t == EvType.SHAKE || t == EvType.FLASH) knobs += Knob("size", "%.1f".format(e.size), edit { e.size = (e.size - 0.1).coerceAtLeast(0.3) }, edit { e.size = (e.size + 0.1).coerceAtMost(4.0) })
        if (t.hasAngle) knobs += Knob("angle", "${e.angle.roundToInt()}°", edit { e.angle = (e.angle - 15 + 360) % 360 }, edit { e.angle = (e.angle + 15) % 360 })
        if (t.hasDir) {
            val names = when (t) { EvType.SPOKES -> listOf("clockwise", "counter"); else -> listOf("from top", "from right", "from bottom", "from left") }
            knobs += Knob("direction", names[e.dir % names.size], edit { e.dir = (e.dir + names.size - 1) % names.size }, edit { e.dir = (e.dir + 1) % names.size })
        }
        if (t == EvType.SPOKES) knobs += Knob("arms", "${e.count}", edit { e.count = (e.count - 1).coerceAtLeast(1) }, edit { e.count = (e.count + 1).coerceAtMost(6) })
        if (t == EvType.CHUNK) knobs += Knob("mode", Palette.chunkName(e.count),
            edit { e.count = (e.count + Palette.chunkCount - 1) % Palette.chunkCount }, edit { e.count = (e.count + 1) % Palette.chunkCount })

        val cols = 2
        val cw = (w - s * 0.06f) / cols
        val kh = s * 0.068f
        for ((i, k) in knobs.withIndex()) {
            val col = i % cols; val row = i / cols
            val x0 = s * 0.03f + col * cw
            val y0 = top + s * 0.085f + row * (kh + s * 0.045f)
            kit.stepper(c, RectF(x0 + 6, y0, x0 + cw - 6, y0 + kh), k.name, k.value, t.color, k.dec, k.inc)
        }
        val by = top + s * 0.085f + ((knobs.size + 1) / 2) * (kh + s * 0.045f)
        val bw = (w - s * 0.06f) / 3
        kit.chip(c, RectF(s * 0.03f + 4, by, s * 0.03f + bw - 4, by + kh), "duplicate", kit.cyan) {
            snapshot(); val d = e.copy().also { it.beat += snap }; l.events += d; sel = d; changed()
        }
        kit.chip(c, RectF(s * 0.03f + bw + 4, by, s * 0.03f + bw * 2 - 4, by + kh), "delete", kit.pink) { deleteSel() }
        kit.chip(c, RectF(s * 0.03f + bw * 2 + 4, by, s * 0.03f + bw * 3 - 4, by + kh), "done", kit.green) { sel = null }
    }

    // ------------------------------------------------------------ my levels list

    fun drawList(c: Gfx) {
        val w = kit.w; val h = kit.h; val s = kit.s
        val all = session.levels.all()
        val rowH = s * 0.2f
        val top = s * 0.48f
        val contentH = all.size * rowH
        ui.maxScroll = (contentH - (h - top)).coerceAtLeast(0f)
        ui.scroll = ui.scroll.coerceIn(0f, ui.maxScroll)
        c.save(); c.clipRect(0f, top, w, h)
        var y = top - ui.scroll
        for (l in all) {
            if (y + rowH > top && y < h) {
                val r = RectF(w * 0.05f, y, w * 0.95f, y + rowH * 0.88f)
                kit.panel(c, r, l.accent, 0.07f)
                kit.label(c, l.name, r.left + s * 0.04f, r.top + rowH * 0.3f, kit.fit(c, l.name, s * 0.045f, r.width() * 0.5f), Color.WHITE, Align.LEFT)
                val badge = when { l.onlineId.isNotEmpty() -> "online"; l.verified -> "verified"; else -> "not verified" }
                kit.label(c, "${l.bars} bars · ${l.bpm.toInt()} bpm · ${l.events.size} events · $badge", r.left + s * 0.04f, r.top + rowH * 0.52f,
                    s * 0.026f, kit.alpha(Color.WHITE, 0.55f), Align.LEFT)
                val bw = r.width() * 0.22f
                val by0 = r.top + rowH * 0.6f; val by1 = r.bottom - rowH * 0.06f
                kit.chip(c, RectF(r.left + s * 0.03f, by0, r.left + s * 0.03f + bw, by1), "edit", kit.cyan, defer = true) { open(l) }
                kit.chip(c, RectF(r.left + s * 0.04f + bw, by0, r.left + s * 0.04f + bw * 2, by1), "play", kit.green, defer = true) {
                    ui.returnTo = Screen.CREATE; ui.playNow { session.startCustom(l) }
                }
                when {
                    l.onlineId.isNotEmpty() -> kit.label(c, "uploaded", r.left + s * 0.05f + bw * 2.5f, (by0 + by1) / 2 + s * 0.01f, s * 0.028f, kit.violet)
                    else -> kit.chip(c, RectF(r.left + s * 0.05f + bw * 2, by0, r.left + s * 0.05f + bw * 3, by1), "upload", kit.violet,
                        enabled = l.verified, defer = true) { upload(l) }
                }
                kit.chip(c, RectF(r.right - bw * 0.7f - s * 0.03f, by0, r.right - s * 0.03f, by1), "delete", kit.pink, defer = true) {
                    ui.entry = TextEntry("type DELETE to delete \"${l.name}\"", "", 6) { if (it == "DELETE") { session.levels.delete(l.id); ui.toast("deleted", l.name) } }
                }
            }
            y += rowH
        }
        c.restore()
        kit.header(c, "create", "make levels, beat them, upload them") { ui.go(Screen.TITLE, back = true) }
        kit.shard(c, RectF(w * 0.08f, s * 0.31f, w * 0.92f, s * 0.43f), "new level", kit.gold, Art.Icon.CREATE, "opens the editor") { newLevel() }
        if (all.isEmpty()) kit.wrap(c, "nothing here yet. make a level, beat it once to verify it, then upload it for everyone.",
            w / 2, h * 0.55f, w * 0.8f, s * 0.035f, kit.alpha(Color.WHITE, 0.5f))
    }

    fun upload(l: CustomLevel) {
        if (!l.verified) { ui.toast("not verified", "beat your level once from the start first"); return }
        if (ui.api.creatorName.isBlank()) {
            ui.entry = TextEntry("pick a creator name", "", 20) { if (it.isNotBlank()) { ui.api.creatorName = it; upload(l) } }
            return
        }
        ui.toast("uploading...", l.name)
        ui.api.upload(l) { res ->
            ui.post {
                res.onSuccess { id ->
                    val saved = session.levels.load(l.id) ?: l
                    saved.onlineId = id; saved.creator = ui.api.creatorName
                    session.levels.save(saved)
                    if (level?.id == l.id) level = saved
                    ui.toast("uploaded!", "everyone can play ${l.name} now")
                }.onFailure { ui.toast("upload failed", it.message ?: "network error") }
            }
        }
    }

    // ------------------------------------------------------------ level settings

    fun drawSettings(c: Gfx) {
        val l = level ?: run { ui.go(Screen.CREATE, true); return }
        val w = kit.w; val s = kit.s
        kit.header(c, "level settings", if (l.verified) "verified" else "not verified yet") { save(); ui.go(Screen.EDITOR, back = true) }
        val left = w * 0.08f; val right = w * 0.92f
        val rowH = s * 0.09f
        var y = s * 0.34f
        fun edit(f: () -> Unit): () -> Unit = { snapshot(); f(); changed() }
        kit.chip(c, RectF(left, y, right, y + rowH), "name: ${l.name}", l.accent) {
            ui.entry = TextEntry("level name", l.name, 32) { if (it.isNotBlank()) { snapshot(); l.name = it; changed() } }
        }
        y += s * 0.15f
        val half = (right - left - s * 0.03f) / 2
        kit.stepper(c, RectF(left, y, left + half, y + rowH), "bpm", "${l.bpm.toInt()}", kit.cyan,
            edit { l.bpm = (l.bpm - 2).coerceAtLeast(60.0) }, edit { l.bpm = (l.bpm + 2).coerceAtMost(240.0) })
        kit.stepper(c, RectF(left + half + s * 0.03f, y, right, y + rowH), "length (bars)", "${l.bars}", kit.cyan,
            edit { l.bars = (l.bars - 1).coerceAtLeast(1) }, edit { l.bars = (l.bars + 1).coerceAtMost(256) })
        y += s * 0.15f
        val si = Palette.styles.indexOf(l.style).coerceAtLeast(0)
        kit.stepper(c, RectF(left, y, right, y + rowH), "music", l.style, kit.violet,
            edit { l.style = Palette.styles[(si + Palette.styles.size - 1) % Palette.styles.size] },
            edit { l.style = Palette.styles[(si + 1) % Palette.styles.size] })
        y += s * 0.15f
        kit.stepper(c, RectF(left, y, right, y + rowH), "background", Palette.backgrounds[l.background.coerceIn(0, Palette.backgrounds.size - 1)], kit.violet,
            edit { l.background = (l.background + Palette.backgrounds.size - 1) % Palette.backgrounds.size },
            edit { l.background = (l.background + 1) % Palette.backgrounds.size })
        y += s * 0.13f
        kit.label(c, "color", w / 2, y, s * 0.03f, kit.alpha(Color.WHITE, 0.55f))
        y += s * 0.02f
        val sw = (right - left) / Palette.colors.size
        for ((i, col) in Palette.colors.withIndex()) {
            val r = RectF(left + i * sw + 4, y, left + (i + 1) * sw - 4, y + sw - 8)
            kit.fill.color = col; c.drawRoundRect(r, 10f, 10f, kit.fill)
            if (i == l.color) { kit.stroke.color = Color.WHITE; kit.stroke.strokeWidth = 4f; c.drawRoundRect(r, 10f, 10f, kit.stroke) }
            kit.tap(r) { snapshot(); l.color = i; changed() }
        }
        y += sw + s * 0.05f
        kit.shard(c, RectF(left, y, right, y + s * 0.12f), if (l.verified) "verified" else "beat it to verify", if (l.verified) kit.yellow else kit.gold,
            Art.Icon.CHECK, "play from the start, no practice") { test() }
        y += s * 0.15f
        kit.shard(c, RectF(left, y, right, y + s * 0.12f), if (l.onlineId.isNotEmpty()) "uploaded" else "upload", kit.violet, Art.Icon.UPLOAD,
            if (l.verified) "as ${ui.api.creatorName.ifBlank { "(pick a name)" }}" else "verify first", enabled = l.verified && l.onlineId.isEmpty()) { upload(l) }
    }
}
