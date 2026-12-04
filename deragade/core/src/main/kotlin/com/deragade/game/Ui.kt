package com.deragade.game

import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import com.deragade.game.logic.Achievements
import com.deragade.game.logic.Difficulty
import com.deragade.game.logic.Fx
import com.deragade.game.logic.Levels
import com.deragade.game.logic.Modifier
import com.deragade.game.logic.RunKind
import com.deragade.game.logic.Session
import com.deragade.game.logic.Shape
import com.deragade.game.logic.Skin
import com.deragade.game.logic.Skins
import com.deragade.game.logic.State
import com.deragade.game.online.LevelApi
import com.deragade.game.ui.EditorScreen
import com.deragade.game.ui.Kit
import com.deragade.game.ui.OnlineScreen
import com.deragade.game.ui.TextEntry
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.floor

enum class Screen { TITLE, LEVELS, ACHIEVEMENTS, CHEATS, SETTINGS, SKINS, GAME, CREATE, EDITOR, LEVEL_SETTINGS, ONLINE, ONLINE_DETAIL }

/**
 * all the menus, drawn straight onto the canvas with [Kit]. screens slide in, touches hit
 * last frame's buttons. the editor and online browser live in their own classes.
 */
class Ui(
    val session: Session,
    val r: Renderer,
    private val pauseAudio: () -> Unit,
    private val resumeAudio: () -> Unit,
    val applySettings: () -> Unit,
) {
    var screen = Screen.TITLE
        private set
    val kit = Kit()
    val g get() = session.game
    val p get() = session.progress
    val api = LevelApi(session.progress.store)
    val editor = EditorScreen(this)
    val online = OnlineScreen(this)

    /** where "back" goes after a custom run */
    var returnTo = Screen.TITLE
    private var slideT = 0f
    private var slideDir = 1f
    private var logoTaps = 0
    private val logo = RectF()

    // scrolling lists
    var scroll = 0f
    var maxScroll = 0f
    private var lastY = -1f
    private var downX = 0f
    private var downY = 0f
    private var dragged = false
    private var pendingTap: (() -> Unit)? = null
    private var dragging: ((Float, Float, Boolean) -> Unit)? = null

    /** text entry modal (on-screen keyboard), null when closed */
    var entry: TextEntry? = null

    /** work from background threads (network) runs here, on the draw thread */
    private val posted = ConcurrentLinkedQueue<() -> Unit>()
    fun post(f: () -> Unit) { posted += f }

    fun toast(title: String, body: String = "") { session.toasts += Session.Toast(title, body) }

    /** landscape screens show the menus as a centered column, the arena still fills everything */
    val landscape get() = r.w > r.h
    private val w get() = if (landscape) minOf(r.w, r.h * 0.5625f * 1.45f) else r.w
    private val h get() = r.h
    private val s get() = if (landscape) r.h * 0.5625f else r.w
    /** left edge of the menu column */
    val offX get() = (r.w - w) / 2
    private val scrolls get() = screen in setOf(Screen.LEVELS, Screen.ACHIEVEMENTS, Screen.SKINS, Screen.CREATE, Screen.ONLINE)

    /** true when the game itself should see touches (a live, unpaused run) */
    val gameInput get() = screen == Screen.GAME && g.inRun && !g.paused && entry == null

    // ------------------------------------------------------------ navigation

    fun go(sc: Screen, back: Boolean = false) {
        if (sc == screen) return
        screen = sc; scroll = 0f; slideT = 1f; slideDir = if (back) -1f else 1f
        g.fx(Fx.CLICK)
        if (sc == Screen.ONLINE) online.opened()
    }

    /** jump straight to a screen (screenshots, deep links) */
    fun open(sc: Screen) { screen = sc; scroll = 0f; slideT = 0f; if (sc == Screen.ONLINE) online.opened() }

    fun playNow(start: () -> Unit) {
        g.fx(Fx.CLICK)
        start()
        screen = Screen.GAME
        slideT = 0f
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

    fun leaveRun() {
        if (g.paused) { g.paused = false; resumeAudio() }
        g.quit()
        go(if (g.kind == RunKind.CUSTOM) returnTo else Screen.TITLE, back = true)
    }

    /** android back / escape. false = nothing left, let the app close */
    fun back(): Boolean {
        if (entry != null) { entry = null; return true }
        when (screen) {
            Screen.TITLE -> return false
            Screen.GAME -> when {
                g.inRun && !g.paused -> pause()
                g.inRun && g.paused -> unpause()
                else -> leaveRun()
            }
            Screen.EDITOR -> { editor.close(); go(Screen.CREATE, back = true) }
            Screen.LEVEL_SETTINGS -> go(Screen.EDITOR, back = true)
            Screen.ONLINE_DETAIL -> go(Screen.ONLINE, back = true)
            else -> go(Screen.TITLE, back = true)
        }
        return true
    }

    // ------------------------------------------------------------ input

    /** true when the ui ate the touch */
    fun down(sx: Float, y: Float): Boolean {
        if (gameInput) {
            if (sx > r.w - s * 0.16f && y < s * 0.16f) { pause(); return true }
            return false
        }
        val x = sx - offX
        if (screen == Screen.TITLE && entry == null && logo.contains(x, y)) {
            logoTaps++
            if (logoTaps >= 7 && !p.cheatsUnlocked) {
                p.cheatsUnlocked = true
                toast("cheats unlocked", "progression is off while any cheat is on")
                g.fx(Fx.UNLOCK)
            }
            return true
        }
        lastY = y; downX = x; downY = y; dragged = false
        val hit = kit.hits.asReversed().firstOrNull { it.r.contains(x, y) }
        if (hit == null) {
            if (screen == Screen.EDITOR && entry == null) editor.emptyDown(x, y)
            return true
        }
        if (hit.drag != null) { dragging = hit.drag; pendingTap = hit.tap; hit.drag.invoke(x, y, false); return true }
        if (scrolls || hit.deferTap) pendingTap = hit.tap else hit.tap?.invoke()
        return true
    }

    fun move(sx: Float, y: Float) {
        val x = sx - offX
        if (kotlin.math.hypot(x - downX, y - downY) > s * 0.025f) dragged = true
        val d = dragging
        if (d != null) { if (dragged) d(x, y, false); return }
        if (!scrolls || lastY < 0) return
        scroll = (scroll - (y - lastY)).coerceIn(0f, maxScroll)
        lastY = y
    }

    fun up(sx: Float, y: Float) {
        val x = sx - offX
        val d = dragging
        if (d != null) {
            // drag areas always get their end call, so they can tell a tap from a drag themselves
            d(x, y, true)
            dragging = null; pendingTap = null
            return
        }
        if (!dragged) pendingTap?.invoke()
        pendingTap = null
        lastY = -1f
    }

    fun wheel(amount: Float) {
        if (screen == Screen.EDITOR) { editor.wheel(amount); return }
        if (scrolls) scroll = (scroll + amount * s * 0.15f).coerceIn(0f, maxScroll)
    }

    fun key(k: Key) {
        if (entry != null) { entry?.key(k); return }
        if (screen == Screen.EDITOR) editor.key(k)
    }

    fun typed(ch: Char) { entry?.typed(ch) }

    // ------------------------------------------------------------ frame

    fun draw(c: Gfx, beat: Double, dt: Double) {
        while (true) { (posted.poll() ?: break)() }
        kit.begin(w, h, s, offX)
        slideT = (slideT - dt.toFloat() * 4.5f).coerceAtLeast(0f)
        val off = slideT * slideT * w * 0.22f * slideDir
        c.save()
        c.translate(offX + off, 0f)
        when (screen) {
            Screen.TITLE -> title(c, beat)
            Screen.LEVELS -> levels(c)
            Screen.ACHIEVEMENTS -> achievements(c)
            Screen.CHEATS -> cheats(c)
            Screen.SETTINGS -> settings(c)
            Screen.SKINS -> skins(c)
            Screen.GAME -> game(c)
            Screen.CREATE -> editor.drawList(c)
            Screen.EDITOR -> editor.draw(c, dt)
            Screen.LEVEL_SETTINGS -> editor.drawSettings(c)
            Screen.ONLINE -> online.draw(c)
            Screen.ONLINE_DETAIL -> online.drawDetail(c)
        }
        c.restore()
        if (slideT > 0) { kit.fill.color = kit.alpha(Color.BLACK, slideT * 0.5f); c.drawRect(0f, 0f, r.w, h, kit.fill) }
        c.save()
        c.translate(offX, 0f)
        entry?.let { if (it.done) entry = null else it.draw(c, kit) }
        toasts(c)
        c.restore()
    }

    // ------------------------------------------------------------ title

    private fun title(c: Gfx, beat: Double) {
        val pulse = (1 - (beat - floor(beat))).toFloat().let { it * it }
        val lh = s * 0.105f
        val ly = h * 0.12f
        Art.logo(c, w / 2, ly, lh, beat)
        val lw = Art.wordWidth("DERAGADE", lh)
        logo.set(w / 2 - lw / 2, ly - lh, w / 2 + lw / 2, ly + lh)
        kit.label(c, "dash. dodge. don't get tagged.", w / 2, ly + lh * 0.95f, s * 0.034f, kit.alpha(Color.WHITE, 0.5f))

        // difficulty as a segmented control
        var y = h * 0.215f
        val segW = w * 0.76f / 3
        for ((i, d) in Difficulty.entries.withIndex()) {
            val col = when (d) { Difficulty.CHILL -> kit.green; Difficulty.NORMAL -> kit.cyan; Difficulty.HARD -> kit.pink }
            kit.chip(c, RectF(w * 0.12f + i * segW + 4, y, w * 0.12f + (i + 1) * segW - 4, y + s * 0.075f), d.label, col, p.difficulty == d) {
                p.difficulty = d; g.fx(Fx.CLICK)
            }
        }
        kit.label(c, p.difficulty.blurb, w / 2, y + s * 0.11f, s * 0.028f, kit.alpha(Color.WHITE, 0.45f))

        y = h * 0.3f
        val bh = s * 0.155f
        val gap = s * 0.178f
        val left = w * 0.08f; val right = w * 0.92f
        val beaten = p.levelsCleared.coerceAtMost(Levels.all.size)
        kit.shard(c, RectF(left, y, right, y + bh), "play", kit.cyan, Art.Icon.PLAY, "$beaten/${Levels.all.size} levels beaten", pulse = pulse) { go(Screen.LEVELS) }
        y += gap
        val best = p.bestEndless
        val half = (right - left - s * 0.03f) / 2
        kit.shard(c, RectF(left, y, left + half, y + bh), "endless", kit.pink, Art.Icon.LEVELS, if (best > 0) "best $best" else "forever") {
            playNow { session.startEndless() }
        }
        val day = session.today()
        kit.shard(c, RectF(left + half + s * 0.03f, y, right, y + bh), "daily", kit.mint, Art.Icon.DAILY, Modifier.forDay(day).label) {
            playNow { session.startDaily() }
        }
        y += gap
        kit.shard(c, RectF(left, y, left + half, y + bh), "create", kit.gold, Art.Icon.CREATE, "${session.levels.all().size} levels") { go(Screen.CREATE) }
        kit.shard(c, RectF(left + half + s * 0.03f, y, right, y + bh), "online", kit.violet, Art.Icon.ONLINE, "play others' levels") { go(Screen.ONLINE) }
        y += gap + s * 0.06f

        // small round buttons
        val items = buildList {
            add(Triple(Art.Icon.TUTORIAL, "tutorial", if (p.tutorialDone) kit.green else kit.yellow))
            add(Triple(Art.Icon.AWARDS, "${Achievements.all.count { p.has(it) }}/${Achievements.all.size}", kit.gold))
            add(Triple(Art.Icon.SKINS, "skins", r.skin.color))
            add(Triple(Art.Icon.SETTINGS, "settings", Color.LTGRAY))
            if (p.cheatsUnlocked) add(Triple(Art.Icon.CHEATS, if (g.cheats.any) "cheats on" else "cheats", kit.violet))
        }
        val step = (right - left) / items.size
        for ((i, it) in items.withIndex()) {
            val cx = left + step * (i + 0.5f)
            kit.iconButton(c, cx, y, s * 0.06f, it.first, it.third, it.second) {
                when (it.first) {
                    Art.Icon.TUTORIAL -> playNow { session.startTutorial() }
                    Art.Icon.AWARDS -> go(Screen.ACHIEVEMENTS)
                    Art.Icon.SKINS -> go(Screen.SKINS)
                    Art.Icon.SETTINGS -> go(Screen.SETTINGS)
                    else -> go(Screen.CHEATS)
                }
            }
        }
        val foot = when {
            !p.tutorialDone -> "new? start with the tutorial"
            g.cheats.any -> "cheats on: nothing gets saved"
            else -> ""
        }
        if (foot.isNotEmpty()) kit.label(c, foot, w / 2, h - s * 0.06f, s * 0.032f, kit.alpha(if (g.cheats.any) kit.pink else kit.yellow, 0.5f + pulse * 0.4f))
    }

    // ------------------------------------------------------------ lists

    /** clipped scrolling list area between the header and the bottom */
    private inline fun scrollArea(c: Gfx, contentH: Float, top: Float = s * 0.3f, bottom: Float = h - s * 0.05f, body: (Float) -> Unit) {
        maxScroll = (contentH - (bottom - top)).coerceAtLeast(0f)
        scroll = scroll.coerceIn(0f, maxScroll)
        c.save(); c.clipRect(0f, top, w, bottom)
        body(top - scroll)
        c.restore()
        if (maxScroll > 0) {
            val frac = scroll / maxScroll
            val barH = (bottom - top) * ((bottom - top) / contentH).coerceIn(0.1f, 1f)
            kit.fill.color = kit.alpha(Color.WHITE, 0.25f)
            c.drawRect(w - 6f, top + (bottom - top - barH) * frac, w - 2f, top + (bottom - top - barH) * frac + barH, kit.fill)
        }
    }

    private fun levels(c: Gfx) {
        val rowH = s * 0.17f
        val top = s * 0.3f
        scrollArea(c, Levels.all.size * rowH, top) { y0 ->
            var y = y0
            for (l in Levels.all) {
                if (y + rowH > top && y < h) {
                    val open = session.levelOpen(l.id)
                    val done = l.id < p.levelsCleared
                    val flawless = p.levelFlawless(l.id)
                    val best = p.levelBest(l.id)
                    val sub = when {
                        !open -> "locked"
                        flawless -> "flawless  ·  best $best"
                        done -> "beaten  ·  best $best"
                        else -> l.blurb
                    }
                    val color = when { l.boss -> kit.pink; flawless -> kit.yellow; done -> kit.green; else -> kit.cyan }
                    val icon = when { !open -> Art.Icon.LOCK; l.boss -> Art.Icon.BOSS; done -> Art.Icon.CHECK; else -> Art.Icon.PLAY }
                    kit.shard(c, RectF(w * 0.06f, y, w * 0.94f, y + rowH * 0.86f), "${l.id + 1}  ${l.name}", color, icon, sub, open, defer = true) {
                        playNow { session.startLevel(l.id) }
                    }
                }
                y += rowH
            }
        }
        kit.header(c, "levels", "on ${p.difficulty.label}") { go(Screen.TITLE, back = true) }
    }

    private fun achievements(c: Gfx) {
        val rowH = s * 0.13f
        scrollArea(c, Achievements.all.size * rowH) { y0 ->
            var y = y0
            for (a in Achievements.all) {
                val has = p.has(a)
                val color = if (has) kit.gold else Color.WHITE
                val rect = RectF(w * 0.06f, y, w * 0.94f, y + rowH * 0.88f)
                kit.panel(c, rect, color, if (has) 0.1f else 0.03f)
                Art.icon(c, if (has) Art.Icon.AWARDS else Art.Icon.LOCK, rect.left + rowH * 0.42f, rect.centerY(), rowH * 0.36f, kit.alpha(color, if (has) 1f else 0.3f))
                kit.label(c, a.name, rect.left + rowH * 0.8f, rect.top + rowH * 0.38f, s * 0.042f, if (has) color else kit.alpha(Color.WHITE, 0.6f), Align.LEFT)
                kit.label(c, a.desc, rect.left + rowH * 0.8f, rect.top + rowH * 0.7f, s * 0.028f, kit.alpha(Color.WHITE, if (has) 0.7f else 0.4f), Align.LEFT)
                y += rowH
            }
        }
        kit.header(c, "awards", "${Achievements.all.count { p.has(it) }}/${Achievements.all.size}" +
            if (!session.progressionOn) "  ·  paused, cheats on" else "") { go(Screen.TITLE, back = true) }
    }

    private fun skins(c: Gfx) {
        val cols = 3
        val cell = (w * 0.88f) / cols
        val rows = (Skins.all.size + cols - 1) / cols
        val top = s * 0.3f
        scrollArea(c, rows * cell, top) { y0 ->
            for ((i, k) in Skins.all.withIndex()) {
                val x0 = w * 0.06f + (i % cols) * cell
                val yy = y0 + (i / cols) * cell
                val rect = RectF(x0 + 8, yy + 8, x0 + cell - 8, yy + cell - 8)
                val open = p.skinOpen(k)
                val picked = p.skin == k.id
                kit.panel(c, rect, k.color, if (picked) 0.2f else 0.05f)
                if (picked) { kit.stroke.color = k.color; kit.stroke.strokeWidth = 5f; c.drawRoundRect(rect, s * 0.025f, s * 0.025f, kit.stroke) }
                skinIcon(c, k, rect.centerX(), rect.centerY() - s * 0.02f, s * 0.045f, if (open) 1f else 0.2f)
                kit.label(c, k.name, rect.centerX(), rect.bottom - s * 0.03f, s * 0.03f, if (open) Color.WHITE else kit.alpha(Color.WHITE, 0.35f))
                if (!open) {
                    val ach = Achievements.all.firstOrNull { it.id == k.unlock }
                    Art.icon(c, Art.Icon.LOCK, rect.right - s * 0.04f, rect.top + s * 0.04f, s * 0.035f, kit.dim)
                    kit.label(c, ach?.name ?: "locked", rect.centerX(), rect.top + s * 0.05f, s * 0.024f, kit.alpha(Color.WHITE, 0.4f))
                }
                if (open && yy + cell > top) kit.tap(rect, true) { p.skin = k.id; applySettings(); g.fx(Fx.CLICK) }
            }
        }
        kit.header(c, "skins", "earn awards to unlock more") { go(Screen.TITLE, back = true) }
    }

    private val iconPath = Path()
    fun skinIcon(c: Gfx, k: Skin, x: Float, y: Float, rad: Float, a: Float) {
        iconPath.reset()
        when (k.shape) {
            Shape.DIAMOND -> { iconPath.moveTo(x, y - rad * 1.3f); iconPath.lineTo(x + rad, y); iconPath.lineTo(x, y + rad * 1.3f); iconPath.lineTo(x - rad, y); iconPath.close() }
            Shape.CIRCLE -> iconPath.addCircle(x, y, rad)
            Shape.SQUARE -> iconPath.addRect(x - rad * 0.9f, y - rad * 0.9f, x + rad * 0.9f, y + rad * 0.9f)
            Shape.TRIANGLE -> { iconPath.moveTo(x, y - rad * 1.3f); iconPath.lineTo(x + rad * 1.1f, y + rad * 0.8f); iconPath.lineTo(x - rad * 1.1f, y + rad * 0.8f); iconPath.close() }
            Shape.STAR -> {
                for (i in 0 until 10) {
                    val an = i * Math.PI.toFloat() / 5 - Math.PI.toFloat() / 2
                    val rr = if (i % 2 == 0) rad * 1.3f else rad * 0.55f
                    val px = x + kotlin.math.cos(an) * rr; val py = y + kotlin.math.sin(an) * rr
                    if (i == 0) iconPath.moveTo(px, py) else iconPath.lineTo(px, py)
                }
                iconPath.close()
            }
        }
        kit.fill.color = kit.alpha(k.color, a)
        c.drawPath(iconPath, kit.fill)
    }

    private fun settings(c: Gfx) {
        kit.header(c, "settings") { go(Screen.TITLE, back = true) }
        val left = w * 0.12f; val right = w * 0.88f
        var y = s * 0.42f
        val gap = s * 0.19f
        val rowH = s * 0.1f
        kit.stepper(c, RectF(left, y, right, y + rowH), "drag sensitivity", "%.1f".format(p.sensitivity), kit.cyan,
            { p.sensitivity = (p.sensitivity - 0.1).coerceAtLeast(0.6); applySettings() },
            { p.sensitivity = (p.sensitivity + 0.1).coerceAtMost(3.0); applySettings() })
        y += gap
        kit.label(c, "controls", w / 2, y - s * 0.012f, s * 0.03f, kit.alpha(Color.WHITE, 0.55f))
        val half = (right - left - s * 0.02f) / 2
        kit.chip(c, RectF(left, y, left + half, y + rowH), "trackpad", kit.cyan, p.controlStyle == 0) { p.controlStyle = 0; applySettings() }
        kit.chip(c, RectF(left + half + s * 0.02f, y, right, y + rowH), "follow finger", kit.cyan, p.controlStyle == 1) { p.controlStyle = 1; applySettings() }
        kit.label(c, if (p.controlStyle == 0) "drag anywhere, the shard moves with you" else "the shard sits just above your finger",
            w / 2, y + rowH + s * 0.04f, s * 0.027f, kit.alpha(Color.WHITE, 0.4f))
        y += gap
        kit.chip(c, RectF(left, y, right, y + rowH), "vibration: ${if (p.haptics) "on" else "off"}", if (p.haptics) kit.green else Color.GRAY, p.haptics) {
            p.haptics = !p.haptics; applySettings()
        }
        y += gap
        kit.stepper(c, RectF(left, y, right, y + rowH), "music", "${p.musicVol}", kit.violet,
            { p.musicVol = (p.musicVol - 1).coerceAtLeast(0); applySettings() }, { p.musicVol = (p.musicVol + 1).coerceAtMost(10); applySettings() })
        y += gap
        kit.stepper(c, RectF(left, y, right, y + rowH), "sound effects", "${p.sfxVol}", kit.violet,
            { p.sfxVol = (p.sfxVol - 1).coerceAtLeast(0); applySettings() }, { p.sfxVol = (p.sfxVol + 1).coerceAtMost(10); applySettings() })
        y += gap
        kit.chip(c, RectF(left, y, right, y + rowH), "creator name: ${api.creatorName.ifBlank { "not set" }}", kit.gold) {
            entry = TextEntry("creator name", api.creatorName, 20) { api.creatorName = it }
        }
        kit.wrap(c, "dash: tap with a 2nd finger, or double-tap. on linux: click, space or shift. wasd/arrows or the mouse to move",
            w / 2, h - s * 0.16f, w * 0.85f, s * 0.028f, kit.alpha(Color.WHITE, 0.4f))
    }

    private fun cheats(c: Gfx) {
        kit.header(c, "cheats", "any cheat on = no saves, no awards") { go(Screen.TITLE, back = true) }
        val ch = g.cheats
        val left = w * 0.12f; val right = w * 0.88f
        var y = s * 0.4f
        val rowH = s * 0.1f
        fun toggle(name: String, on: Boolean, set: (Boolean) -> Unit) {
            kit.chip(c, RectF(left, y, right, y + rowH), "$name: ${if (on) "on" else "off"}", if (on) kit.green else Color.GRAY, on) { set(!on) }
            y += s * 0.14f
        }
        toggle("invincible", ch.invincible) { ch.invincible = it }
        toggle("slow world", ch.slowWorld) { ch.slowWorld = it }
        toggle("free shield", ch.freeShield) { ch.freeShield = it }
        toggle("all levels", ch.unlockAll) { ch.unlockAll = it }
        y += s * 0.06f
        kit.stepper(c, RectF(left, y, right, y + rowH), "endless starts at mode", "${ch.startMode + 1}", kit.violet,
            { ch.startMode = (ch.startMode - 1).coerceAtLeast(0) }, { ch.startMode = (ch.startMode + 1).coerceAtMost(19) })
    }

    // ------------------------------------------------------------ in a run

    private fun game(c: Gfx) {
        if (g.inRun) {
            val px = r.w - offX - s * 0.09f; val py = s * 0.08f
            kit.fill.color = kit.alpha(Color.WHITE, 0.6f)
            c.drawRect(px - s * 0.022f, py - s * 0.03f, px - s * 0.008f, py + s * 0.03f, kit.fill)
            c.drawRect(px + s * 0.008f, py - s * 0.03f, px + s * 0.022f, py + s * 0.03f, kit.fill)
            if (g.paused) pauseMenu(c)
            return
        }
        if (g.state == State.DEAD || g.state == State.WON) results(c)
    }

    private fun pauseMenu(c: Gfx) {
        kit.fill.color = kit.alpha(Color.BLACK, 0.78f)
        c.drawRect(-offX, 0f, w + offX, h, kit.fill)
        Art.logo(c, w / 2, h * 0.18f, s * 0.07f, 0.5)
        kit.label(c, "paused", w / 2, h * 0.3f, s * 0.07f, Color.WHITE)
        val left = w * 0.14f; val right = w * 0.86f
        var y = h * 0.38f
        val bh = s * 0.14f
        kit.shard(c, RectF(left, y, right, y + bh), "resume", kit.cyan, Art.Icon.PLAY) { unpause() }; y += s * 0.17f
        kit.shard(c, RectF(left, y, right, y + bh), "restart", kit.yellow, Art.Icon.UNDO) { g.paused = false; resumeAudio(); session.retry() }; y += s * 0.17f
        kit.shard(c, RectF(left, y, right, y + bh), if (g.kind == RunKind.CUSTOM && returnTo == Screen.EDITOR) "back to editor" else "quit",
            kit.pink, Art.Icon.BACK) { leaveRun() }
    }

    private fun results(c: Gfx) {
        kit.fill.color = kit.alpha(Color.BLACK, (g.deadT * 1.5).toFloat().coerceAtMost(0.72f))
        c.drawRect(-offX, 0f, w + offX, h, kit.fill)
        val won = g.state == State.WON
        val head = when {
            won && g.kind == RunKind.TUTORIAL -> "you're ready"
            won && g.level?.boss == true -> "boss down"
            won && session.justVerified -> "verified!"
            won -> "cleared"
            else -> "tagged"
        }
        kit.label(c, head, w / 2, h * 0.16f, s * 0.11f, if (won) kit.yellow else kit.pink)
        kit.label(c, "${g.score}", w / 2, h * 0.25f, s * 0.1f, Color.WHITE)
        val sub = when {
            g.kind == RunKind.CUSTOM && session.justVerified -> "you beat it, it can go online now"
            g.kind == RunKind.CUSTOM && g.practice -> "practice run"
            !session.progressionOn -> "cheats on, not saved"
            session.newBest -> "new best!"
            g.kind == RunKind.ENDLESS -> "best ${p.bestEndless} on ${g.difficulty.label}"
            g.kind == RunKind.LEVEL -> "best ${p.levelBest(g.level?.id ?: 0)}"
            g.kind == RunKind.DAILY -> "today's best ${p.dailyBest(g.dailySeed)}"
            else -> ""
        }
        kit.label(c, sub, w / 2, h * 0.29f, s * 0.038f, kit.alpha(Color.WHITE, 0.6f))
        val st = g.stats
        val lines = listOfNotNull(
            when (g.kind) {
                RunKind.ENDLESS -> "reached mode ${g.modeIndex + 1}"
                RunKind.LEVEL, RunKind.CUSTOM -> "${g.custom?.name ?: "${(g.level?.id ?: 0) + 1}. ${g.level?.name}"}  ${if (won) "done" else "${(g.levelProgress * 100).toInt()}%"}"
                RunKind.TUTORIAL -> null
                RunKind.DAILY -> "daily: ${g.modifier.label}, mode ${g.modeIndex + 1}"
            },
            "perfects ${st.perfects}   best combo x${st.maxCombo}",
            "near misses ${st.nearMisses}   hits taken ${st.hitsTaken}",
        )
        var ly = h * 0.36f
        for (l in lines) { kit.label(c, l, w / 2, ly, s * 0.034f, kit.alpha(Color.WHITE, 0.75f)); ly += s * 0.052f }

        if (g.deadT < 0.6) return
        val left = w * 0.14f; val right = w * 0.86f
        var y = h * 0.53f
        val bh = s * 0.135f
        val gap = s * 0.16f
        if (g.kind == RunKind.CUSTOM && g.custom?.onlineId?.isNotEmpty() == true && returnTo == Screen.ONLINE_DETAIL) {
            online.likeButton(c, RectF(left, y, right, y + bh)); y += gap
        }
        if (session.hasNextLevel()) {
            val next = (g.level?.id ?: 0) + 1
            kit.shard(c, RectF(left, y, right, y + bh), "next level", kit.green, Art.Icon.PLAY) { session.startLevel(next) }; y += gap
        }
        if (g.kind != RunKind.TUTORIAL || !won) {
            kit.shard(c, RectF(left, y, right, y + bh), "retry", kit.yellow, Art.Icon.UNDO) { g.fx(Fx.CLICK); session.retry() }; y += gap
        } else {
            kit.shard(c, RectF(left, y, right, y + bh), "play level 1", kit.pink, Art.Icon.PLAY) { session.startLevel(0) }; y += gap
        }
        val backLabel = when {
            g.kind == RunKind.CUSTOM && returnTo == Screen.EDITOR -> "back to editor"
            g.kind == RunKind.CUSTOM && returnTo == Screen.ONLINE_DETAIL -> "back to online"
            g.kind == RunKind.CUSTOM -> "back"
            else -> "menu"
        }
        kit.shard(c, RectF(left, y, right, y + bh), backLabel, kit.cyan, Art.Icon.BACK) { leaveRun() }
    }

    private fun toasts(c: Gfx) {
        val t = session.toasts.firstOrNull() ?: return
        val slide = when {
            t.t < 0.25 -> (t.t / 0.25).toFloat()
            t.t > 2.3 -> ((2.6 - t.t) / 0.3).toFloat()
            else -> 1f
        }.coerceIn(0f, 1f)
        val th = s * 0.15f
        val top = -th + slide * (th + s * 0.04f)
        val rect = RectF(w * 0.06f, top, w * 0.94f, top + th)
        kit.fill.color = Color.rgb(24, 18, 30); c.drawRoundRect(rect, 20f, 20f, kit.fill)
        kit.stroke.color = kit.gold; kit.stroke.strokeWidth = 3f; c.drawRoundRect(rect, 20f, 20f, kit.stroke)
        Art.icon(c, Art.Icon.AWARDS, rect.left + th * 0.45f, rect.centerY(), th * 0.4f, kit.gold)
        kit.label(c, t.title, rect.left + th * 0.85f, rect.top + th * 0.45f, s * 0.042f, kit.gold, Align.LEFT)
        if (t.body.isNotEmpty()) kit.label(c, t.body, rect.left + th * 0.85f, rect.top + th * 0.76f, kit.fit(c, t.body, s * 0.028f, rect.width() - th), kit.alpha(Color.WHITE, 0.75f), Align.LEFT)
    }
}
