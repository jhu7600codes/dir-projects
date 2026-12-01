package com.deragade.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.deragade.game.logic.Achievements
import com.deragade.game.logic.Fx
import com.deragade.game.logic.Levels
import com.deragade.game.logic.RunKind
import com.deragade.game.logic.Session
import com.deragade.game.logic.State

enum class Screen { TITLE, LEVELS, ACHIEVEMENTS, CHEATS, GAME }

/**
 * menus, pause, results and achievement toasts, drawn straight onto the canvas.
 * buttons are rebuilt every frame and hit-tested on touch down.
 */
class Ui(
    private val session: Session,
    private val r: Renderer,
    private val pauseAudio: () -> Unit,
    private val resumeAudio: () -> Unit,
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

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val w get() = r.w
    private val h get() = r.h
    private val s get() = r.s

    /** true when the game itself should see touches (a live, unpaused run). */
    val gameInput get() = screen == Screen.GAME && g.inRun && !g.paused

    // ------------------------------------------------------------ navigation

    private fun go(sc: Screen) { screen = sc; scroll = 0f; g.fx(Fx.CLICK) }

    private fun play(start: () -> Unit) {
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
        scrollY = y
        for (b in btns.asReversed()) if (b.rect.contains(x, y)) { b.action(); return true }
        return true
    }

    fun move(y: Float) {
        if (screen != Screen.ACHIEVEMENTS || scrollY < 0) return
        scroll = (scroll - (y - scrollY)).coerceIn(0f, maxScroll)
        scrollY = y
    }

    fun up() { scrollY = -1f }

    // ------------------------------------------------------------ drawing helpers

    private fun alpha(c: Int, a: Float) = r.alpha(c, a)

    private fun label(c: Canvas, str: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER) {
        text.textAlign = align; text.textSize = size; text.color = color
        c.drawText(str, x, y, text)
    }

    private fun button(c: Canvas, rect: RectF, str: String, color: Int, enabled: Boolean = true, sub: String = "", action: () -> Unit) {
        fill.color = alpha(color, if (enabled) 0.12f else 0.04f)
        c.drawRoundRect(rect, 22f, 22f, fill)
        stroke.color = alpha(color, if (enabled) 0.8f else 0.2f); stroke.strokeWidth = 4f
        c.drawRoundRect(rect, 22f, 22f, stroke)
        val ty = if (sub.isEmpty()) rect.centerY() + s * 0.018f else rect.centerY() - s * 0.002f
        label(c, str, rect.centerX(), ty, s * 0.052f, if (enabled) Color.WHITE else alpha(Color.WHITE, 0.3f))
        if (sub.isNotEmpty()) label(c, sub, rect.centerX(), rect.centerY() + s * 0.045f, s * 0.03f, alpha(Color.WHITE, 0.5f))
        if (enabled) btns += Btn(RectF(rect), action)
    }

    private fun col(y: Float, bh: Float = s * 0.14f) = RectF(w * 0.14f, y, w * 0.86f, y + bh)

    private fun backButton(c: Canvas) = button(c, RectF(w * 0.3f, h - s * 0.22f, w * 0.7f, h - s * 0.1f), "back", r.cyan) { go(Screen.TITLE) }

    private fun header(c: Canvas, str: String) {
        label(c, str, w / 2, s * 0.2f, s * 0.1f, Color.WHITE)
    }

    // ------------------------------------------------------------ screens

    fun draw(c: Canvas, beat: Double) {
        btns.clear()
        when (screen) {
            Screen.TITLE -> title(c, beat)
            Screen.LEVELS -> levels(c)
            Screen.ACHIEVEMENTS -> achievements(c)
            Screen.CHEATS -> cheats(c)
            Screen.GAME -> game(c)
        }
        toasts(c)
    }

    private fun title(c: Canvas, beat: Double) {
        val pulse = (1 - (beat - kotlin.math.floor(beat))).toFloat().let { it * it }
        val ly = h * 0.2f
        label(c, "deragade", w / 2, ly, s * (0.15f + pulse * 0.008f), Color.WHITE)
        text.textSize = s * 0.15f
        val tw = text.measureText("deragade")
        logo.set(w / 2 - tw / 2, ly - s * 0.15f, w / 2 + tw / 2, ly + s * 0.03f)
        label(c, "dash. dodge. don't get tagged.", w / 2, ly + s * 0.08f, s * 0.038f, alpha(Color.WHITE, 0.55f))

        var y = h * 0.33f
        val gap = s * 0.175f
        val open = p.levelsCleared.coerceAtMost(Levels.all.size)
        button(c, col(y), "levels", r.cyan, sub = "$open/${Levels.all.size} beaten") { go(Screen.LEVELS) }; y += gap
        val best = p.bestEndless
        button(c, col(y), "endless", r.pink, sub = if (best > 0) "best $best" else "how long can you last") { g.fx(Fx.CLICK); play { session.startEndless() } }; y += gap
        val tutColor = if (p.tutorialDone) r.green else r.yellow
        button(c, col(y), "tutorial", tutColor, sub = if (p.tutorialDone) "done" else "start here") { g.fx(Fx.CLICK); play { session.startTutorial() } }; y += gap
        val got = Achievements.all.count { p.has(it) }
        button(c, col(y), "achievements", Color.rgb(255, 194, 58), sub = "$got/${Achievements.all.size}") { go(Screen.ACHIEVEMENTS) }; y += gap
        if (p.cheatsUnlocked) {
            button(c, col(y), "cheats", Color.rgb(224, 64, 255), sub = if (g.cheats.any) "on, progression off" else "off") { go(Screen.CHEATS) }
        }
        if (g.cheats.any) label(c, "cheats on: nothing gets saved", w / 2, h - s * 0.08f, s * 0.035f, alpha(r.pink, 0.8f))
    }

    private fun levels(c: Canvas) {
        header(c, "levels")
        var y = s * 0.3f
        val rowH = (h - s * 0.6f) / Levels.all.size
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
            val color = when { flawless -> r.yellow; done -> r.green; else -> r.cyan }
            button(c, RectF(w * 0.08f, y, w * 0.92f, y + rowH * 0.86f), "${l.id + 1}. ${l.name}", color, open, sub) {
                g.fx(Fx.CLICK); play { session.startLevel(l.id) }
            }
            y += rowH
        }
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
            label(c, a.desc, rect.left + s * 0.03f, rect.top + rowH * 0.72f, s * 0.032f, alpha(Color.WHITE, if (has) 0.7f else 0.4f), Paint.Align.LEFT)
            y += rowH
        }
        c.restore()
        fill.color = r.bg
        c.drawRect(0f, 0f, w, top, fill)
        header(c, "achievements")
        val got = Achievements.all.count { p.has(it) }
        label(c, "$got/${Achievements.all.size}", w / 2, s * 0.26f, s * 0.035f, alpha(Color.WHITE, 0.5f))
        if (!session.progressionOn) label(c, "cheats on: achievements paused", w / 2, bottom + s * 0.03f, s * 0.032f, r.pink)
        backButton(c)
    }

    private fun cheats(c: Canvas) {
        header(c, "cheats")
        label(c, "any cheat on = no saves, no unlocks,", w / 2, s * 0.28f, s * 0.035f, alpha(r.pink, 0.85f))
        label(c, "no achievements", w / 2, s * 0.325f, s * 0.035f, alpha(r.pink, 0.85f))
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
        val row = col(y, s * 0.12f)
        label(c, "endless starts at mode ${ch.startMode + 1}", w / 2, row.top - s * 0.01f, s * 0.035f, alpha(Color.WHITE, 0.6f))
        button(c, RectF(row.left, row.top + s * 0.02f, row.left + row.width() * 0.3f, row.bottom), "-", Color.WHITE) {
            ch.startMode = (ch.startMode - 1).coerceAtLeast(0); g.fx(Fx.CLICK)
        }
        button(c, RectF(row.right - row.width() * 0.3f, row.top + s * 0.02f, row.right, row.bottom), "+", Color.WHITE) {
            ch.startMode = (ch.startMode + 1).coerceAtMost(19); g.fx(Fx.CLICK)
        }
        label(c, "${ch.startMode + 1}", w / 2, row.centerY() + s * 0.04f, s * 0.06f, Color.WHITE)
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
            won -> "cleared"
            else -> "tagged"
        }
        label(c, head, w / 2, h * 0.16f, s * 0.12f, if (won) r.yellow else r.pink)
        label(c, "${g.score}", w / 2, h * 0.25f, s * 0.11f, Color.WHITE)
        val sub = when {
            !session.progressionOn -> "cheats on, not saved"
            session.newBest -> "new best!"
            g.kind == RunKind.ENDLESS -> "best ${p.bestEndless}"
            g.kind == RunKind.LEVEL -> "best ${p.levelBest(g.level?.id ?: 0)}"
            else -> ""
        }
        label(c, sub, w / 2, h * 0.29f, s * 0.04f, alpha(Color.WHITE, 0.6f))
        val st = g.stats
        val lines = listOfNotNull(
            when (g.kind) {
                RunKind.ENDLESS -> "reached mode ${g.modeIndex + 1}"
                RunKind.LEVEL -> "${(g.level?.id ?: 0) + 1}. ${g.level?.name}  ${if (won) "done" else "${(g.levelProgress * 100).toInt()}%"}"
                RunKind.TUTORIAL -> null
            },
            "perfects ${st.perfects}   best combo x${st.maxCombo}",
            "hits taken ${st.hitsTaken}   modes cleared ${st.modesCleared}",
        )
        var ly = h * 0.36f
        for (l in lines) { label(c, l, w / 2, ly, s * 0.036f, alpha(Color.WHITE, 0.75f)); ly += s * 0.055f }

        if (g.deadT < 0.6) return
        var y = h * 0.52f
        if (session.hasNextLevel()) {
            val next = (g.level?.id ?: 0) + 1
            button(c, col(y), "next level", r.green) { g.fx(Fx.CLICK); session.startLevel(next) }; y += s * 0.18f
        }
        if (g.kind != RunKind.TUTORIAL || !won) {
            button(c, col(y), "retry", r.yellow) { g.fx(Fx.CLICK); session.retry() }; y += s * 0.18f
        } else {
            button(c, col(y), "play endless", r.pink) { g.fx(Fx.CLICK); session.startEndless() }; y += s * 0.18f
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
