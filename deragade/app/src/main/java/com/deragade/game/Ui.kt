package com.deragade.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.deragade.game.logic.Achievements
import com.deragade.game.logic.Difficulty
import com.deragade.game.logic.Fx
import com.deragade.game.logic.Levels
import com.deragade.game.logic.Modifier
import com.deragade.game.logic.RunKind
import com.deragade.game.logic.Session
import com.deragade.game.logic.Skins
import com.deragade.game.logic.State

enum class Screen { TITLE, LEVELS, ACHIEVEMENTS, CHEATS, SETTINGS, SKINS, GAME }

/**
 * menus, pause, results and achievement toasts, drawn straight onto the canvas.
 * buttons are rebuilt every frame and hit-tested on touch down.
 */
class Ui(
    private val session: Session,
    private val r: Renderer,
    private val pauseAudio: () -> Unit,
    private val resumeAudio: () -> Unit,
    private val applySettings: () -> Unit,
) {
    var screen = Screen.TITLE
        private set

    private val g get() = session.game
    private val p get() = session.progress

    private class Btn(val rect: RectF, val action: () -> Unit)
    private val btns = ArrayList<Btn>()
    private var logoTaps = 0
    private val logo = RectF()
    private var scroll = 0f
    private var maxScroll = 0f
    private var scrollY = -1f
    private var downY = 0f
    private var dragged = false
    private var pendingTap: (() -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val w get() = r.w
    private val h get() = r.h
    private val s get() = r.s
    private val scrolls get() = screen == Screen.LEVELS || screen == Screen.ACHIEVEMENTS || screen == Screen.SKINS

    /** true when the game itself should see touches (a live, unpaused run). */
    val gameInput get() = screen == Screen.GAME && g.inRun && !g.paused

    // ------------------------------------------------------------ navigation

    private fun go(sc: Screen) { screen = sc; scroll = 0f; g.fx(Fx.CLICK) }

    private fun play(start: () -> Unit) {
        g.fx(Fx.CLICK)
        start()
        screen = Screen.GAME
    }

    fun pause() {
        if (screen == Screen.GAME && g.inRun && !g.paused) {
            g.paused = true
            pauseAudio()
        }
    }

    private fun unpause() {
        g.paused = false
        g.player.invuln = maxOf(g.player.invuln, 0.8)
        resumeAudio()
    }

    private fun toMenu() {
        if (g.paused) { g.paused = false; resumeAudio() }
        g.quit()
        go(Screen.TITLE)
    }

    /** android back. false = let the activity close. */
    fun back(): Boolean {
        when (screen) {
            Screen.TITLE -> return false
            Screen.GAME -> when {
                g.inRun && !g.paused -> pause()
                g.inRun && g.paused -> unpause()
                else -> toMenu()
            }
            else -> go(Screen.TITLE)
        }
        return true
    }

    // ------------------------------------------------------------ input

    /** returns true when the ui ate the touch. */
    fun down(x: Float, y: Float): Boolean {
        if (gameInput) {
            // only the pause button is ours during play
            if (x > w - s * 0.16f && y < s * 0.16f) { pause(); return true }
            return false
        }
        if (screen == Screen.TITLE && logo.contains(x, y)) {
            logoTaps++
            if (logoTaps >= 7 && !p.cheatsUnlocked) {
                p.cheatsUnlocked = true
                session.toasts += Session.Toast("cheats unlocked", "progression is off while any cheat is on")
                g.fx(Fx.UNLOCK)
            }
            return true
        }
        scrollY = y; downY = y; dragged = false
        val hit = btns.asReversed().firstOrNull { it.rect.contains(x, y) } ?: return true
        // in scrolling lists, wait for the finger to lift so a scroll doesn't press things
        if (scrolls) pendingTap = hit.action else hit.action()
        return true
    }

    fun move(y: Float) {
        if (!scrolls || scrollY < 0) return
        if (kotlin.math.abs(y - downY) > s * 0.03f) dragged = true
        scroll = (scroll - (y - scrollY)).coerceIn(0f, maxScroll)
        scrollY = y
    }

    fun up() {
        if (!dragged) pendingTap?.invoke()
        pendingTap = null
        scrollY = -1f
    }

    // ------------------------------------------------------------ drawing helpers

    private fun alpha(c: Int, a: Float) = r.alpha(c, a)

    private fun label(c: Canvas, str: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER) {
        text.textAlign = align; text.textSize = size; text.color = color
        c.drawText(str, x, y, text)
    }

    private fun button(c: Canvas, rect: RectF, str: String, color: Int, enabled: Boolean = true, sub: String = "",
                       size: Float = 0.052f, action: () -> Unit) {
        fill.color = alpha(color, if (enabled) 0.12f else 0.04f)
        c.drawRoundRect(rect, 22f, 22f, fill)
        stroke.color = alpha(color, if (enabled) 0.8f else 0.2f); stroke.strokeWidth = 4f
        c.drawRoundRect(rect, 22f, 22f, stroke)
        val ty = if (sub.isEmpty()) rect.centerY() + s * size * 0.35f else rect.centerY() - s * 0.002f
        label(c, str, rect.centerX(), ty, s * size, if (enabled) Color.WHITE else alpha(Color.WHITE, 0.3f))
        if (sub.isNotEmpty()) label(c, sub, rect.centerX(), rect.centerY() + s * 0.045f, s * 0.03f, alpha(Color.WHITE, 0.55f))
        if (enabled) btns += Btn(RectF(rect), action)
    }

    private fun col(y: Float, bh: Float = s * 0.14f) = RectF(w * 0.12f, y, w * 0.88f, y + bh)

    private fun backButton(c: Canvas) {
        fill.color = r.bg; c.drawRect(0f, h - s * 0.26f, w, h, fill)
        button(c, RectF(w * 0.3f, h - s * 0.22f, w * 0.7f, h - s * 0.1f), "back", r.cyan) { go(Screen.TITLE) }
    }

    private fun header(c: Canvas, str: String) {
        fill.color = r.bg; c.drawRect(0f, 0f, w, s * 0.3f, fill)
        label(c, str, w / 2, s * 0.2f, s * 0.1f, Color.WHITE)
    }

    /** a −/value/+ row */
    private fun stepper(c: Canvas, y: Float, name: String, value: String, dec: () -> Unit, inc: () -> Unit) {
        val row = col(y, s * 0.12f)
        label(c, name, w / 2, row.top - s * 0.015f, s * 0.035f, alpha(Color.WHITE, 0.6f))
        button(c, RectF(row.left, row.top, row.left + row.width() * 0.28f, row.bottom), "-", Color.WHITE) { dec(); applySettings(); g.fx(Fx.CLICK) }
        button(c, RectF(row.right - row.width() * 0.28f, row.top, row.right, row.bottom), "+", Color.WHITE) { inc(); applySettings(); g.fx(Fx.CLICK) }
        label(c, value, w / 2, row.centerY() + s * 0.02f, s * 0.055f, Color.WHITE)
    }

    // ------------------------------------------------------------ screens

    fun draw(c: Canvas, beat: Double) {
        btns.clear()
        when (screen) {
            Screen.TITLE -> title(c, beat)
            Screen.LEVELS -> levels(c)
            Screen.ACHIEVEMENTS -> achievements(c)
            Screen.CHEATS -> cheats(c)
            Screen.SETTINGS -> settings(c)
            Screen.SKINS -> skins(c)
            Screen.GAME -> game(c)
        }
        toasts(c)
    }

    private fun title(c: Canvas, beat: Double) {
        val pulse = (1 - (beat - kotlin.math.floor(beat))).toFloat().let { it * it }
        val ly = h * 0.15f
        label(c, "deragade", w / 2, ly, s * (0.15f + pulse * 0.008f), Color.WHITE)
        text.textSize = s * 0.15f
        val tw = text.measureText("deragade")
        logo.set(w / 2 - tw / 2, ly - s * 0.15f, w / 2 + tw / 2, ly + s * 0.03f)
        label(c, "dash. dodge. don't get tagged.", w / 2, ly + s * 0.07f, s * 0.036f, alpha(Color.WHITE, 0.55f))

        // difficulty: tap to cycle
        val d = p.difficulty
        val dColor = when (d) { Difficulty.CHILL -> r.green; Difficulty.NORMAL -> r.cyan; Difficulty.HARD -> r.pink }
        var y = h * 0.24f
        button(c, col(y, s * 0.12f), "< ${d.label} >", dColor, sub = d.blurb, size = 0.045f) {
            p.difficulty = Difficulty.entries[(d.ordinal + 1) % Difficulty.entries.size]; g.fx(Fx.CLICK)
        }
        y += s * 0.17f
        val gap = s * 0.165f
        val open = p.levelsCleared.coerceAtMost(Levels.all.size)
        button(c, col(y), "levels", r.cyan, sub = "$open/${Levels.all.size} beaten") { go(Screen.LEVELS) }; y += gap
        val best = p.bestEndless
        button(c, col(y), "endless", r.pink, sub = if (best > 0) "best $best on ${d.label}" else "how long can you last") { play { session.startEndless() } }; y += gap
        val day = session.today()
        val mod = Modifier.forDay(day)
        val dBest = p.dailyBest(day)
        button(c, col(y), "daily", Color.rgb(74, 242, 200), sub = "${mod.label}${if (dBest > 0) "  best $dBest" else ""}") { play { session.startDaily() } }; y += gap

        // small buttons, two per row
        val half = (w * 0.76f - s * 0.03f) / 2
        fun small(i: Int, name: String, color: Int, sub: String = "", act: () -> Unit) {
            val rowY = y + (i / 2) * s * 0.14f
            val x0 = w * 0.12f + (i % 2) * (half + s * 0.03f)
            button(c, RectF(x0, rowY, x0 + half, rowY + s * 0.115f), name, color, sub = sub, size = 0.042f, action = act)
        }
        val tutColor = if (p.tutorialDone) r.green else r.yellow
        small(0, "tutorial", tutColor) { play { session.startTutorial() } }
        val got = Achievements.all.count { p.has(it) }
        small(1, "awards $got/${Achievements.all.size}", Color.rgb(255, 194, 58)) { go(Screen.ACHIEVEMENTS) }
        small(2, "skins", r.skin.color) { go(Screen.SKINS) }
        small(3, "settings", Color.LTGRAY) { go(Screen.SETTINGS) }
        if (p.cheatsUnlocked) small(4, if (g.cheats.any) "cheats: on" else "cheats", Color.rgb(224, 64, 255)) { go(Screen.CHEATS) }
        if (!p.tutorialDone) label(c, "new? start with the tutorial", w / 2, h - s * 0.06f, s * 0.035f, alpha(r.yellow, 0.5f + pulse * 0.4f))
        else if (g.cheats.any) label(c, "cheats on: nothing gets saved", w / 2, h - s * 0.06f, s * 0.035f, alpha(r.pink, 0.8f))
    }

    private fun levels(c: Canvas) {
        val rowH = s * 0.16f
        val top = s * 0.3f
        val bottom = h - s * 0.26f
        maxScroll = (Levels.all.size * rowH - (bottom - top)).coerceAtLeast(0f)
        c.save(); c.clipRect(0f, top, w, bottom)
        var y = top - scroll
        for (l in Levels.all) {
            val open = session.levelOpen(l.id)
            val done = l.id < p.levelsCleared
            val best = p.levelBest(l.id)
            val flawless = p.levelFlawless(l.id)
            val sub = when {
                !open -> "locked"
                flawless -> "flawless  best $best"
                done -> "beaten  best $best"
                else -> l.blurb
            }
            val color = when { l.boss -> r.pink; flawless -> r.yellow; done -> r.green; else -> r.cyan }
            val name = "${l.id + 1}. ${l.name}" + if (l.boss) "  [boss]" else ""
            if (y + rowH > top && y < bottom) {
                button(c, RectF(w * 0.06f, y, w * 0.94f, y + rowH * 0.86f), name, color, open, sub, size = 0.046f) {
                    play { session.startLevel(l.id) }
                }
            }
            y += rowH
        }
        c.restore()
        header(c, "levels")
        label(c, "on ${p.difficulty.label}", w / 2, s * 0.27f, s * 0.035f, alpha(Color.WHITE, 0.5f))
        backButton(c)
    }

    private fun achievements(c: Canvas) {
        val rowH = s * 0.13f
        val top = s * 0.3f
        val bottom = h - s * 0.26f
        maxScroll = (Achievements.all.size * rowH - (bottom - top)).coerceAtLeast(0f)
        c.save()
        c.clipRect(0f, top, w, bottom)
        var y = top - scroll
        for (a in Achievements.all) {
            val has = p.has(a)
            val color = if (has) Color.rgb(255, 194, 58) else Color.WHITE
            val rect = RectF(w * 0.06f, y, w * 0.94f, y + rowH * 0.88f)
            fill.color = alpha(color, if (has) 0.12f else 0.04f)
            c.drawRoundRect(rect, 18f, 18f, fill)
            label(c, (if (has) "* " else "  ") + a.name, rect.left + s * 0.03f, rect.top + rowH * 0.38f, s * 0.045f,
                if (has) color else alpha(Color.WHITE, 0.6f), Paint.Align.LEFT)
            label(c, a.desc, rect.left + s * 0.03f, rect.top + rowH * 0.72f, s * 0.03f, alpha(Color.WHITE, if (has) 0.7f else 0.4f), Paint.Align.LEFT)
            y += rowH
        }
        c.restore()
        header(c, "awards")
        val got = Achievements.all.count { p.has(it) }
        label(c, "$got/${Achievements.all.size}", w / 2, s * 0.27f, s * 0.035f, alpha(Color.WHITE, 0.5f))
        backButton(c)
        if (!session.progressionOn) label(c, "cheats on: awards paused", w / 2, bottom + s * 0.03f, s * 0.032f, r.pink)
    }

    private fun skins(c: Canvas) {
        val cols = 3
        val cell = (w * 0.88f) / cols
        val top = s * 0.3f
        val bottom = h - s * 0.26f
        val rows = (Skins.all.size + cols - 1) / cols
        maxScroll = (rows * cell - (bottom - top)).coerceAtLeast(0f)
        c.save(); c.clipRect(0f, top, w, bottom)
        for ((i, k) in Skins.all.withIndex()) {
            val x0 = w * 0.06f + (i % cols) * cell
            val y0 = top + (i / cols) * cell - scroll
            val rect = RectF(x0 + 8, y0 + 8, x0 + cell - 8, y0 + cell - 8)
            val open = p.skinOpen(k)
            val picked = p.skin == k.id
            fill.color = alpha(k.color, if (picked) 0.25f else 0.06f); c.drawRoundRect(rect, 20f, 20f, fill)
            stroke.color = alpha(k.color, if (picked) 1f else if (open) 0.5f else 0.15f); stroke.strokeWidth = if (picked) 6f else 3f
            c.drawRoundRect(rect, 20f, 20f, stroke)
            drawSkinIcon(c, k, rect.centerX(), rect.centerY() - s * 0.02f, s * 0.045f, if (open) 255 else 60)
            label(c, k.name, rect.centerX(), rect.bottom - s * 0.035f, s * 0.032f, if (open) Color.WHITE else alpha(Color.WHITE, 0.35f))
            if (!open) {
                val ach = Achievements.all.firstOrNull { it.id == k.unlock }
                label(c, ach?.name ?: "locked", rect.centerX(), rect.top + s * 0.04f, s * 0.026f, alpha(Color.WHITE, 0.4f))
            }
            if (open && y0 + cell > top && y0 < bottom) btns += Btn(RectF(rect)) { p.skin = k.id; applySettings(); g.fx(Fx.CLICK) }
        }
        c.restore()
        header(c, "skins")
        label(c, "earn awards to unlock more", w / 2, s * 0.27f, s * 0.035f, alpha(Color.WHITE, 0.5f))
        backButton(c)
    }

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun drawSkinIcon(c: Canvas, k: com.deragade.game.logic.Skin, x: Float, y: Float, rad: Float, a: Int) {
        val path = android.graphics.Path()
        when (k.shape) {
            com.deragade.game.logic.Shape.DIAMOND -> { path.moveTo(x, y - rad * 1.3f); path.lineTo(x + rad, y); path.lineTo(x, y + rad * 1.3f); path.lineTo(x - rad, y); path.close() }
            com.deragade.game.logic.Shape.CIRCLE -> path.addCircle(x, y, rad, android.graphics.Path.Direction.CW)
            com.deragade.game.logic.Shape.SQUARE -> path.addRect(x - rad * 0.9f, y - rad * 0.9f, x + rad * 0.9f, y + rad * 0.9f, android.graphics.Path.Direction.CW)
            com.deragade.game.logic.Shape.TRIANGLE -> { path.moveTo(x, y - rad * 1.3f); path.lineTo(x + rad * 1.1f, y + rad * 0.8f); path.lineTo(x - rad * 1.1f, y + rad * 0.8f); path.close() }
            com.deragade.game.logic.Shape.STAR -> {
                for (i in 0 until 10) {
                    val a = i * Math.PI.toFloat() / 5 - Math.PI.toFloat() / 2
                    val rr = if (i % 2 == 0) rad * 1.3f else rad * 0.55f
                    val px = x + kotlin.math.cos(a) * rr; val py = y + kotlin.math.sin(a) * rr
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
        }
        iconPaint.color = k.color
        iconPaint.alpha = a
        c.drawPath(path, iconPaint)
    }

    private fun settings(c: Canvas) {
        header(c, "settings")
        var y = s * 0.42f
        val gap = s * 0.2f
        stepper(c, y, "drag sensitivity", "%.1f".format(p.sensitivity),
            { p.sensitivity = (p.sensitivity - 0.1).coerceAtLeast(0.6) }, { p.sensitivity = (p.sensitivity + 0.1).coerceAtMost(3.0) })
        y += gap
        val style = if (p.controlStyle == 0) "trackpad" else "follow finger"
        button(c, col(y, s * 0.12f), "controls: $style", r.cyan,
            sub = if (p.controlStyle == 0) "drag anywhere, the shard moves with you" else "shard sits just above your finger", size = 0.042f) {
            p.controlStyle = 1 - p.controlStyle; applySettings(); g.fx(Fx.CLICK)
        }
        y += gap
        button(c, col(y, s * 0.12f), "vibration: ${if (p.haptics) "on" else "off"}", if (p.haptics) r.green else Color.GRAY, size = 0.042f) {
            p.haptics = !p.haptics; applySettings(); g.fx(Fx.CLICK)
        }
        y += gap
        stepper(c, y, "music", "${p.musicVol}", { p.musicVol = (p.musicVol - 1).coerceAtLeast(0) }, { p.musicVol = (p.musicVol + 1).coerceAtMost(10) })
        y += gap
        stepper(c, y, "sound effects", "${p.sfxVol}", { p.sfxVol = (p.sfxVol - 1).coerceAtLeast(0) }, { p.sfxVol = (p.sfxVol + 1).coerceAtMost(10) })
        label(c, "dash: tap with a 2nd finger, or double-tap", w / 2, h - s * 0.3f, s * 0.032f, alpha(Color.WHITE, 0.45f))
        backButton(c)
    }

    private fun cheats(c: Canvas) {
        header(c, "cheats")
        label(c, "any cheat on = no saves, no unlocks,", w / 2, s * 0.28f, s * 0.035f, alpha(r.pink, 0.85f))
        label(c, "no awards", w / 2, s * 0.325f, s * 0.035f, alpha(r.pink, 0.85f))
        val ch = g.cheats
        var y = s * 0.42f
        val gap = s * 0.16f
        fun toggle(name: String, on: Boolean, set: (Boolean) -> Unit) {
            button(c, col(y, s * 0.12f), "$name: ${if (on) "on" else "off"}", if (on) r.green else Color.GRAY) { set(!on); g.fx(Fx.CLICK) }
            y += gap
        }
        toggle("invincible", ch.invincible) { ch.invincible = it }
        toggle("slow world", ch.slowWorld) { ch.slowWorld = it }
        toggle("free shield", ch.freeShield) { ch.freeShield = it }
        toggle("all levels", ch.unlockAll) { ch.unlockAll = it }
        y += s * 0.04f
        stepper(c, y, "endless starts at mode", "${ch.startMode + 1}",
            { ch.startMode = (ch.startMode - 1).coerceAtLeast(0) }, { ch.startMode = (ch.startMode + 1).coerceAtMost(19) })
        backButton(c)
    }

    private fun game(c: Canvas) {
        if (g.inRun) {
            // pause button
            val px = w - s * 0.09f; val py = s * 0.08f
            fill.color = alpha(Color.WHITE, 0.6f)
            c.drawRect(px - s * 0.022f, py - s * 0.03f, px - s * 0.008f, py + s * 0.03f, fill)
            c.drawRect(px + s * 0.008f, py - s * 0.03f, px + s * 0.022f, py + s * 0.03f, fill)
            if (g.paused) pauseMenu(c)
            return
        }
        if (g.state == State.DEAD || g.state == State.WON) results(c)
    }

    private fun pauseMenu(c: Canvas) {
        fill.color = alpha(Color.BLACK, 0.75f)
        c.drawRect(0f, 0f, w, h, fill)
        label(c, "paused", w / 2, h * 0.28f, s * 0.12f, Color.WHITE)
        var y = h * 0.38f
        button(c, col(y), "resume", r.cyan) { unpause() }; y += s * 0.18f
        button(c, col(y), "restart", r.yellow) { g.paused = false; resumeAudio(); session.retry() }; y += s * 0.18f
        button(c, col(y), "quit", r.pink) { toMenu() }
    }

    private fun results(c: Canvas) {
        fill.color = alpha(Color.BLACK, (g.deadT * 1.5).toFloat().coerceAtMost(0.7f))
        c.drawRect(0f, 0f, w, h, fill)
        val won = g.state == State.WON
        val head = when {
            won && g.kind == RunKind.TUTORIAL -> "you're ready"
            won && g.level?.boss == true -> "boss down"
            won -> "cleared"
            else -> "tagged"
        }
        label(c, head, w / 2, h * 0.16f, s * 0.12f, if (won) r.yellow else r.pink)
        label(c, "${g.score}", w / 2, h * 0.25f, s * 0.11f, Color.WHITE)
        val sub = when {
            !session.progressionOn -> "cheats on, not saved"
            session.newBest -> "new best!"
            g.kind == RunKind.ENDLESS -> "best ${p.bestEndless} on ${g.difficulty.label}"
            g.kind == RunKind.LEVEL -> "best ${p.levelBest(g.level?.id ?: 0)}"
            g.kind == RunKind.DAILY -> "today's best ${p.dailyBest(g.dailySeed)}"
            else -> ""
        }
        label(c, sub, w / 2, h * 0.29f, s * 0.04f, alpha(Color.WHITE, 0.6f))
        val st = g.stats
        val lines = listOfNotNull(
            when (g.kind) {
                RunKind.ENDLESS -> "reached mode ${g.modeIndex + 1}"
                RunKind.LEVEL -> "${(g.level?.id ?: 0) + 1}. ${g.level?.name}  ${if (won) "done" else "${(g.levelProgress * 100).toInt()}%"}"
                RunKind.TUTORIAL -> null
                RunKind.DAILY -> "daily: ${g.modifier.label}, mode ${g.modeIndex + 1}"
            },
            "perfects ${st.perfects}   best combo x${st.maxCombo}",
            "near misses ${st.nearMisses}   hits taken ${st.hitsTaken}",
        )
        var ly = h * 0.36f
        for (l in lines) { label(c, l, w / 2, ly, s * 0.036f, alpha(Color.WHITE, 0.75f)); ly += s * 0.055f }

        if (g.deadT < 0.6) return
        var y = h * 0.54f
        if (session.hasNextLevel()) {
            val next = (g.level?.id ?: 0) + 1
            button(c, col(y), "next level", r.green) { g.fx(Fx.CLICK); session.startLevel(next) }; y += s * 0.18f
        }
        if (g.kind != RunKind.TUTORIAL || !won) {
            button(c, col(y), "retry", r.yellow) { g.fx(Fx.CLICK); session.retry() }; y += s * 0.18f
        } else {
            button(c, col(y), "play level 1", r.pink) { g.fx(Fx.CLICK); session.startLevel(0) }; y += s * 0.18f
        }
        button(c, col(y), "menu", r.cyan) { toMenu() }
    }

    private fun toasts(c: Canvas) {
        val t = session.toasts.firstOrNull() ?: return
        val slide = when {
            t.t < 0.25 -> (t.t / 0.25).toFloat()
            t.t > 2.3 -> ((2.6 - t.t) / 0.3).toFloat()
            else -> 1f
        }.coerceIn(0f, 1f)
        val th = s * 0.16f
        val top = -th + slide * (th + s * 0.04f)
        val rect = RectF(w * 0.06f, top, w * 0.94f, top + th)
        fill.color = Color.rgb(30, 24, 10); c.drawRoundRect(rect, 20f, 20f, fill)
        stroke.color = Color.rgb(255, 194, 58); stroke.strokeWidth = 4f; c.drawRoundRect(rect, 20f, 20f, stroke)
        label(c, t.title, w / 2, rect.top + th * 0.45f, s * 0.048f, Color.rgb(255, 194, 58))
        label(c, t.body, w / 2, rect.top + th * 0.78f, s * 0.032f, alpha(Color.WHITE, 0.75f))
    }
}
