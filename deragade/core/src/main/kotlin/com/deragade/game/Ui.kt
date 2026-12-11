package com.deragade.game

import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.Path
import com.deragade.game.gfx.RectF
import com.deragade.game.logic.Achievements
import com.deragade.game.logic.Cast
import com.deragade.game.logic.Scene
import com.deragade.game.logic.Story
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

enum class Screen { TITLE, STORY, STORY_SCENE, LEVELS, ACHIEVEMENTS, CHEATS, SETTINGS, SKINS, GAME, CREATE, EDITOR, LEVEL_SETTINGS, ONLINE, ONLINE_DETAIL }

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
    /** the title and the cutscenes use the whole screen, everything else the column */
    private val fullScreen get() = screen == Screen.TITLE || screen == Screen.STORY_SCENE
    private val w get() = if (landscape && !fullScreen) minOf(r.w, r.h * 0.5625f * 1.45f) else r.w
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
        go(when { g.kind == RunKind.CUSTOM -> returnTo; session.storyRun -> Screen.STORY; else -> Screen.TITLE }, back = true)
    }

    /** android back / escape. false = nothing left, let the app close */
    fun back(): Boolean {
        if (entry != null) { entry = null; return true }
        when (screen) {
            Screen.TITLE -> return false
            Screen.STORY_SCENE -> go(Screen.STORY, back = true)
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
        if (screen == Screen.TITLE && slideT <= 0f) {
            val n = menuItems().size
            when (k) {
                Key.UP -> { menuSel = (menuSel + n - 1) % n; g.fx(Fx.CLICK) }
                Key.DOWN -> { menuSel = (menuSel + 1) % n; g.fx(Fx.CLICK) }
                Key.ENTER, Key.SPACE -> menuItems()[menuSel.coerceIn(0, n - 1)].act()
                else -> {}
            }
            return
        }
        if (screen == Screen.STORY_SCENE && (k == Key.ENTER || k == Key.SPACE)) { advanceScene(); return }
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
            Screen.TITLE -> title(c, beat, dt)
            Screen.STORY -> story(c)
            Screen.STORY_SCENE -> scene(c, beat, dt)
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

    private class MenuItem(val title: String, val sub: String, val color: Int, val icon: Art.Icon, val act: () -> Unit)

    private var menuSel = 0
    private val menuSlide = FloatArray(8)
    private var titleT = 0f
    private val bar = Path()

    private fun menuItems(): List<MenuItem> {
        val sc = p.storyCleared.coerceAtMost(Story.size)
        val storySub = when {
            sc == 0 -> "start here"
            sc >= Story.size -> "finished"
            else -> Story.chapterOf(sc).title
        }
        val beaten = p.levelsCleared.coerceAtMost(Levels.all.size)
        return listOf(
            MenuItem("story", storySub, kit.yellow, Art.Icon.STORY) { go(Screen.STORY) },
            MenuItem("levels", "$beaten/${Levels.all.size} beaten", kit.cyan, Art.Icon.LEVELS) { go(Screen.LEVELS) },
            MenuItem("endless", if (p.bestEndless > 0) "best ${p.bestEndless}" else "forever", kit.pink, Art.Icon.PLAY) { playNow { session.startEndless() } },
            MenuItem("daily", Modifier.forDay(session.today()).label, kit.mint, Art.Icon.DAILY) { playNow { session.startDaily() } },
            MenuItem("create", "${session.levels.all().size} levels", kit.gold, Art.Icon.CREATE) { go(Screen.CREATE) },
            MenuItem("online", "play others' levels", kit.violet, Art.Icon.ONLINE) { go(Screen.ONLINE) },
        )
    }

    /**
     * title: the logo and the cast on the left, the menu as bars stuck to the right edge of the screen.
     * the selected bar sticks out further. arrows / d-pad pick, enter / cross opens, or just tap one.
     */
    private fun title(c: Gfx, beat: Double, dt: Double) {
        val pulse = (1 - (beat - floor(beat))).toFloat().let { it * it }
        titleT = if (slideT > 0.9f) 0f else titleT + dt.toFloat()
        val wide = w > h * 1.1f

        // --- logo, tagline, difficulty
        val lcx = if (wide) w * 0.25f else w / 2
        val lh = s * (if (wide) 0.13f else 0.105f)
        val ly = h * (if (wide) 0.2f else 0.1f)
        Art.logo(c, lcx, ly, lh, beat)
        val lw = Art.wordWidth("DERAGADE", lh)
        logo.set(lcx - lw / 2, ly - lh, lcx + lw / 2, ly + lh)
        kit.label(c, "dash. dodge. don't get tagged.", lcx, ly + lh * 0.95f, s * 0.034f, kit.alpha(Color.WHITE, 0.5f))
        val dy = ly + lh * 1.35f
        val segW = minOf(lw, s * 0.9f) / 3
        val dx0 = lcx - segW * 1.5f
        for ((i, d) in Difficulty.entries.withIndex()) {
            val col = when (d) { Difficulty.CHILL -> kit.green; Difficulty.NORMAL -> kit.cyan; Difficulty.HARD -> kit.pink }
            kit.chip(c, RectF(dx0 + i * segW + 3, dy, dx0 + (i + 1) * segW - 3, dy + s * 0.07f), d.label, col, p.difficulty == d) {
                p.difficulty = d; g.fx(Fx.CLICK)
            }
        }
        kit.label(c, p.difficulty.blurb, lcx, dy + s * 0.1f, s * 0.026f, kit.alpha(Color.WHITE, 0.45f))

        // --- the cast hanging out between the logo and the menu
        if (wide) {
            val cr = s * 0.055f
            r.character(c, Cast.BUTCHER, w * 0.44f, h * 0.5f, cr * 1.15f, beat, -1f)
            r.character(c, Cast.QUEEN, w * 0.4f, h * 0.83f, cr, beat + 0.5, -1f)
            r.character(c, Cast.SWARM, w * 0.3f, h * 0.88f, cr * 0.7f, beat)
            r.character(c, Cast.DERAGADE, w * 0.52f, h * 0.7f, cr * 0.8f, beat + 0.25, -1f)
            r.character(c, Cast.SHARD, w * 0.2f + kotlin.math.sin(beat.toFloat() * 0.8f) * s * 0.03f, h * 0.68f, cr * 0.7f, beat)
        } else {
            r.character(c, Cast.SHARD, w * 0.5f, h * 0.9f, s * 0.04f, beat)
        }

        // --- menu bars, glued to the right edge
        val items = menuItems()
        menuSel = menuSel.coerceIn(0, items.size - 1)
        val top = h * (if (wide) 0.07f else 0.27f)
        val bottom = h * (if (wide) 0.82f else 0.78f)
        val slot = (bottom - top) / items.size
        val bh = slot * 0.84f
        val bw = if (wide) maxOf(w * 0.36f, s * 0.95f) else w * 0.8f
        val out = s * 0.07f
        for ((i, it) in items.withIndex()) {
            val selT = if (i == menuSel) 1f else 0f
            menuSlide[i] += (selT - menuSlide[i]) * (dt.toFloat() * 14f).coerceAtMost(1f)
            val intro = ((titleT * 3.2f - i * 0.18f).coerceIn(0f, 1f)).let { 1 - (1 - it) * (1 - it) }
            val y = top + i * slot
            val x0 = w - bw - out * menuSlide[i] + (1 - intro) * (bw + out)
            val k = bh * 0.38f
            val sel = i == menuSel
            bar.reset()
            bar.moveTo(x0 + k, y); bar.lineTo(w + 4, y); bar.lineTo(w + 4, y + bh); bar.lineTo(x0, y + bh); bar.close()
            kit.fill.color = if (sel) kit.alpha(it.color, 0.92f) else kit.alpha(kit.bg, 0.88f)
            c.drawPath(bar, kit.fill)
            kit.stroke.color = kit.alpha(it.color, if (sel) 1f else 0.55f + pulse * 0.2f); kit.stroke.strokeWidth = if (sel) 3f else 2f
            c.drawLine(x0 + k, y, w, y, kit.stroke)
            c.drawLine(x0 + k, y, x0, y + bh, kit.stroke)
            // a thick stripe on the slanted edge, like a tab
            kit.stroke.strokeWidth = bh * 0.09f
            c.drawLine(x0 + k * 0.55f + bh * 0.08f, y + bh * 0.1f, x0 + bh * 0.08f + k * 0.05f, y + bh * 0.9f, kit.stroke)
            val ink = if (sel) kit.bg else Color.WHITE
            val ih = bh * 0.42f
            val ix = x0 + k + bh * 0.35f
            Art.icon(c, it.icon, ix, y + bh / 2, ih, if (sel) kit.bg else it.color)
            val tx = ix + ih * 0.95f
            kit.label(c, it.title, tx, y + bh * 0.5f, bh * 0.4f, ink, Align.LEFT)
            kit.label(c, it.sub, tx, y + bh * 0.8f, bh * 0.19f, kit.alpha(ink, 0.6f), Align.LEFT)
            kit.tap(RectF(x0, y, w, y + bh)) { menuSel = i; it.act() }
        }

        // --- small round buttons under the bars
        val small = buildList {
            add(Triple(Art.Icon.TUTORIAL, "tutorial", if (p.tutorialDone) kit.green else kit.yellow))
            add(Triple(Art.Icon.AWARDS, "${Achievements.all.count { p.has(it) }}/${Achievements.all.size}", kit.gold))
            add(Triple(Art.Icon.SKINS, "skins", r.skin.color))
            add(Triple(Art.Icon.SETTINGS, "settings", Color.LTGRAY))
            if (p.cheatsUnlocked) add(Triple(Art.Icon.CHEATS, if (g.cheats.any) "cheats on" else "cheats", kit.violet))
        }
        val rowL = w - bw + s * 0.04f; val rowR = w - s * 0.04f
        val step = (rowR - rowL) / small.size
        val rowY = if (wide) h * 0.9f else h * 0.84f
        for ((i, it) in small.withIndex()) {
            kit.iconButton(c, rowL + step * (i + 0.5f), rowY, s * 0.045f, it.first, it.third, it.second) {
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
        if (foot.isNotEmpty()) kit.label(c, foot, if (wide) w * 0.25f else w / 2, h - s * 0.05f, s * 0.03f, kit.alpha(if (g.cheats.any) kit.pink else kit.yellow, 0.5f + pulse * 0.4f))
    }

    // ------------------------------------------------------------ story

    private fun story(c: Gfx) {
        kit.header(c, "story", "the light broke. find the pieces.") { go(Screen.TITLE, back = true) }
        val done = p.storyCleared.coerceAtMost(Story.size)
        val left = w * 0.06f; val right = w * 0.94f
        var y = s * 0.31f
        val ch = s * 0.27f
        for (chap in Story.chapters) {
            val open = session.storyOpen(chap.first)
            val rr = RectF(left, y, right, y + ch * 0.92f)
            kit.fill.color = kit.alpha(chap.color, if (open) 0.12f else 0.04f); c.drawRoundRect(rr, 10f, 10f, kit.fill)
            kit.stroke.color = kit.alpha(chap.color, if (open) 0.7f else 0.2f); kit.stroke.strokeWidth = 2f; c.drawRoundRect(rr, 10f, 10f, kit.stroke)
            kit.label(c, chap.title, rr.left + s * 0.04f, rr.top + ch * 0.3f, s * 0.045f, if (open) Color.WHITE else kit.alpha(Color.WHITE, 0.35f), Align.LEFT)
            kit.label(c, chap.sub, rr.right - s * 0.04f, rr.top + ch * 0.3f, s * 0.03f, kit.alpha(chap.color, if (open) 0.9f else 0.3f), Align.RIGHT)
            // one pip per level: filled = cleared, ring = next up, lock = not yet
            val n = chap.levels.size
            val pw = (rr.width() - s * 0.08f) / n
            for ((k, lv) in chap.levels.withIndex()) {
                val px = rr.left + s * 0.04f + pw * (k + 0.5f)
                val py = rr.top + ch * 0.63f
                val pr = s * 0.032f
                val lvOpen = session.storyOpen(lv)
                when {
                    lv < done -> { kit.fill.color = chap.color; c.drawCircle(px, py, pr, kit.fill) }
                    lvOpen -> { kit.stroke.color = chap.color; kit.stroke.strokeWidth = 3f; c.drawCircle(px, py, pr, kit.stroke) }
                    else -> Art.icon(c, Art.Icon.LOCK, px, py, pr * 1.2f, kit.alpha(Color.WHITE, 0.25f))
                }
                if (Levels.all[lv].boss) Art.icon(c, Art.Icon.BOSS, px, py - pr * 1.9f, pr, kit.alpha(chap.color, if (lvOpen) 0.9f else 0.3f))
                kit.label(c, Levels.all[lv].name, px, py + pr * 2.1f, s * 0.022f, kit.alpha(Color.WHITE, if (lvOpen) 0.6f else 0.2f))
                if (lvOpen) kit.tap(RectF(px - pw / 2, py - pr * 2.5f, px + pw / 2, py + pr * 2.6f)) { playStory(lv) }
            }
            y += ch
        }
        val bh = s * 0.13f
        y += s * 0.02f
        val label = when {
            done == 0 -> "start"
            done >= Story.size -> "watch the ending"
            else -> "continue: ${Levels.all[done].name}"
        }
        kit.shard(c, RectF(left, y, right, y + bh), label, kit.yellow, Art.Icon.STORY,
            if (done >= Story.size) "all 3 chapters done" else Story.chapterOf(done).title) {
            if (done >= Story.size) showScene(Story.ending) { go(Screen.STORY, back = true) } else playStory(done)
        }
    }

    /** start a story level, with its cutscene first if it has one */
    fun playStory(level: Int) {
        val start = { playNow { session.startStoryLevel(level) } }
        val sc = Story.before(level)
        if (sc != null) showScene(sc, start) else start()
    }

    private var sceneNow: Scene? = null
    private var sceneLine = 0
    private var sceneT = 0f
    private var sceneThen: () -> Unit = {}

    fun showScene(sc: Scene, then: () -> Unit) {
        sceneNow = sc; sceneLine = 0; sceneT = 0f; sceneThen = then
        if (screen == Screen.GAME) { screen = Screen.STORY_SCENE; slideT = 1f; slideDir = 1f } else go(Screen.STORY_SCENE)
    }

    private fun lineDone(): Boolean {
        val sc = sceneNow ?: return true
        return sceneT * 40f >= sc.lines[sceneLine].length
    }

    private fun advanceScene() {
        val sc = sceneNow ?: return
        if (!lineDone()) { sceneT = 999f; return }
        if (sceneLine + 1 < sc.lines.size) { sceneLine++; sceneT = 0f; g.fx(Fx.CLICK) }
        else { sceneNow = null; sceneThen() }
    }

    /** a cutscene: the cast on stage, one line at a time, typed out. tap to go on */
    private fun scene(c: Gfx, beat: Double, dt: Double) {
        val sc = sceneNow ?: run { go(Screen.STORY, back = true); return }
        sceneT += dt.toFloat()
        kit.fill.color = kit.alpha(Color.BLACK, 0.55f); c.drawRect(0f, 0f, w, h, kit.fill)
        // tap anywhere to go on (registered first so the skip button wins)
        kit.tap(RectF(0f, 0f, w, h)) { advanceScene() }
        val wide = w > h * 1.1f
        val n = sc.cast.size
        val cy = h * (if (wide) 0.4f else 0.35f)
        val shardX = w * (sc.cast.indexOf(Cast.SHARD) + 1) / (n + 1)
        for ((i, who) in sc.cast.withIndex()) {
            val x = w * (i + 1) / (n + 1)
            val size = s * (if (who == Cast.SHARD || who == Cast.SWARM) 0.07f else 0.1f)
            r.character(c, who, x, cy, size, beat + i * 0.3, if (shardX < x) -1f else if (shardX > x) 1f else 0f)
        }
        val line = sc.lines[sceneLine]
        val shown = line.take((sceneT * 40f).toInt().coerceAtMost(line.length))
        kit.wrap(c, shown, w / 2, h * 0.72f, w * 0.8f, s * 0.05f, Color.WHITE)
        // which line we're on
        val dotW = s * 0.03f
        for (k in sc.lines.indices) {
            kit.fill.color = if (k <= sceneLine) kit.yellow else kit.alpha(Color.WHITE, 0.2f)
            c.drawCircle(w / 2 + (k - (sc.lines.size - 1) / 2f) * dotW, h * 0.9f, s * 0.007f, kit.fill)
        }
        if (lineDone()) kit.label(c, "tap to continue", w / 2, h - s * 0.04f, s * 0.026f, kit.alpha(Color.WHITE, 0.35f + 0.3f * kotlin.math.sin(sceneT * 4f)))
        kit.chip(c, RectF(w - s * 0.26f, s * 0.04f, w - s * 0.04f, s * 0.12f), "skip", kit.pink) { sceneNow = null; sceneThen() }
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
            "phased ${st.phased}   best combo x${st.maxCombo}",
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
        if (session.storyRun && won) {
            val id = g.level?.id ?: 0
            kit.shard(c, RectF(left, y, right, y + bh), if (id + 1 >= Story.size) "the end" else "continue story", kit.green, Art.Icon.STORY) {
                g.quit()
                if (id + 1 >= Story.size) showScene(Story.ending) { go(Screen.STORY, back = true) } else playStory(id + 1)
            }; y += gap
        } else if (session.hasNextLevel()) {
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
            session.storyRun -> "story"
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
