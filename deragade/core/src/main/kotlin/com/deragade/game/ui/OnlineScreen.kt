package com.deragade.game.ui

import com.deragade.game.Art
import com.deragade.game.Screen
import com.deragade.game.Ui
import com.deragade.game.editor.CustomLevel
import com.deragade.game.editor.Palette
import com.deragade.game.gfx.Align
import com.deragade.game.gfx.Color
import com.deragade.game.gfx.Gfx
import com.deragade.game.gfx.RectF
import com.deragade.game.online.OnlineLevel

/** browse, play, like and delete levels people uploaded */
class OnlineScreen(private val ui: Ui) {
    private val kit get() = ui.kit
    private var tab = "recent"
    private var search = ""
    private var rows: List<OnlineLevel> = emptyList()
    private var page = 0
    private var loading = false
    private var error = ""
    private var more = true
    private var current: OnlineLevel? = null
    private var currentLevel: CustomLevel? = null
    private var liked = HashSet<String>()

    fun opened() { if (rows.isEmpty() && !loading) reload() }

    private fun reload() { rows = emptyList(); page = 0; more = true; load() }

    private fun load() {
        if (loading || !more) return
        loading = true; error = ""
        val done: (Result<List<OnlineLevel>>) -> Unit = { res ->
            ui.post {
                loading = false
                res.onSuccess { rows = rows + it; more = tab != "mine" && it.size >= 20; page++ }
                    .onFailure { error = it.message ?: "can't reach the server" }
            }
        }
        if (tab == "mine") ui.api.mine(done) else ui.api.list(tab, search, page, done)
    }

    fun draw(c: Gfx) {
        val w = kit.w; val h = kit.h; val s = kit.s
        val top = s * 0.47f
        val rowH = s * 0.17f
        ui.maxScroll = (rows.size * rowH + s * 0.2f - (h - top)).coerceAtLeast(0f)
        ui.scroll = ui.scroll.coerceIn(0f, ui.maxScroll)
        c.save(); c.clipRect(0f, top, w, h)
        var y = top - ui.scroll
        for (o in rows) {
            if (y + rowH > top && y < h) {
                val col = Palette.colors[o.color.coerceIn(0, Palette.colors.size - 1)]
                val r = RectF(w * 0.05f, y, w * 0.95f, y + rowH * 0.88f)
                kit.panel(c, r, col, 0.07f)
                kit.label(c, o.name, r.left + s * 0.04f, r.top + rowH * 0.36f, kit.fit(c, o.name, s * 0.045f, r.width() * 0.62f), Color.WHITE, Align.LEFT)
                kit.label(c, "by ${o.creator} · ${o.bars} bars · ${o.bpm.toInt()} bpm", r.left + s * 0.04f, r.top + rowH * 0.66f,
                    s * 0.027f, kit.alpha(Color.WHITE, 0.55f), Align.LEFT)
                Art.icon(c, Art.Icon.HEART, r.right - s * 0.2f, r.centerY(), s * 0.04f, kit.pink)
                kit.label(c, "${o.likes}", r.right - s * 0.17f, r.centerY() + s * 0.012f, s * 0.032f, Color.WHITE, Align.LEFT)
                Art.icon(c, Art.Icon.PLAY, r.right - s * 0.09f, r.centerY(), s * 0.035f, kit.cyan)
                kit.label(c, "${o.plays}", r.right - s * 0.06f, r.centerY() + s * 0.012f, s * 0.032f, Color.WHITE, Align.LEFT)
                kit.tap(r, true) { openDetail(o) }
            }
            y += rowH
        }
        // footer: load more / status
        val fy = y + s * 0.05f
        when {
            loading -> kit.label(c, "loading...", w / 2, fy, s * 0.035f, kit.dim)
            error.isNotEmpty() -> {
                kit.wrap(c, error, w / 2, fy, w * 0.8f, s * 0.032f, kit.pink)
                kit.chip(c, RectF(w * 0.3f, fy + s * 0.06f, w * 0.7f, fy + s * 0.13f), "try again", kit.cyan, defer = true) { more = true; load() }
            }
            rows.isEmpty() -> kit.label(c, if (tab == "mine") "you haven't uploaded anything yet" else "no levels here yet", w / 2, fy, s * 0.034f, kit.dim)
            more -> kit.chip(c, RectF(w * 0.3f, fy - s * 0.03f, w * 0.7f, fy + s * 0.05f), "load more", kit.cyan, defer = true) { load() }
        }
        c.restore()

        kit.header(c, "online", "levels from everyone") { ui.go(Screen.TITLE, back = true) }
        val tabs = listOf("recent", "popular", "mine")
        val tw = w * 0.84f / tabs.size
        for ((i, t) in tabs.withIndex()) {
            kit.chip(c, RectF(w * 0.08f + i * tw + 4, s * 0.29f, w * 0.08f + (i + 1) * tw - 4, s * 0.36f), t, kit.violet, tab == t) {
                if (tab != t) { tab = t; reload() }
            }
        }
        val sr = RectF(w * 0.08f, s * 0.38f, w * 0.92f, s * 0.45f)
        kit.chip(c, sr, if (search.isEmpty()) "search names and creators" else "search: $search", kit.cyan, search.isNotEmpty()) {
            ui.entry = TextEntry("search", search, 24) { search = it; if (tab == "mine") tab = "recent"; reload() }
        }
        Art.icon(c, Art.Icon.SEARCH, sr.left + s * 0.05f, sr.centerY(), s * 0.035f, kit.cyan)
    }

    private fun openDetail(o: OnlineLevel) {
        current = o
        currentLevel = null
        ui.go(Screen.ONLINE_DETAIL)
        ui.api.get(o.id) { res -> ui.post { res.onSuccess { currentLevel = it }.onFailure { ui.toast("couldn't load level", it.message ?: "") } } }
    }

    fun drawDetail(c: Gfx) {
        val o = current ?: run { ui.go(Screen.ONLINE, true); return }
        val w = kit.w; val s = kit.s
        val col = Palette.colors[o.color.coerceIn(0, Palette.colors.size - 1)]
        kit.header(c, "level") { ui.go(Screen.ONLINE, back = true) }
        var y = s * 0.42f
        kit.label(c, o.name, w / 2, y, kit.fit(c, o.name, s * 0.08f, w * 0.9f), col)
        y += s * 0.07f
        kit.label(c, "by ${o.creator}", w / 2, y, s * 0.04f, kit.alpha(Color.WHITE, 0.7f))
        y += s * 0.1f
        val stats = listOf("${o.plays}" to "plays", "${o.likes}" to "likes", "${o.bars}" to "bars", "${o.bpm.toInt()}" to "bpm")
        val cw = w * 0.84f / stats.size
        for ((i, st) in stats.withIndex()) {
            val cx = w * 0.08f + cw * (i + 0.5f)
            kit.label(c, st.first, cx, y, s * 0.06f, Color.WHITE)
            kit.label(c, st.second, cx, y + s * 0.045f, s * 0.028f, kit.dim)
        }
        y += s * 0.12f
        val l = currentLevel
        kit.label(c, if (l == null) "downloading..." else "${l.events.size} events · music: ${l.style}", w / 2, y, s * 0.03f, kit.dim)
        y += s * 0.06f
        val left = w * 0.1f; val right = w * 0.9f
        kit.shard(c, RectF(left, y, right, y + s * 0.14f), "play", kit.cyan, Art.Icon.PLAY, enabled = l != null) {
            val lv = currentLevel ?: return@shard
            ui.api.play(o.id)
            ui.returnTo = Screen.ONLINE_DETAIL
            ui.playNow { ui.session.startCustom(lv) }
        }
        y += s * 0.17f
        likeButton(c, RectF(left, y, right, y + s * 0.14f))
        y += s * 0.17f
        if (ui.api.canDelete(o.id)) {
            kit.shard(c, RectF(left, y, right, y + s * 0.12f), "delete from online", kit.pink, Art.Icon.TRASH, "only you can do this") {
                ui.entry = TextEntry("type DELETE to remove it", "", 6) { txt ->
                    if (txt == "DELETE") ui.api.delete(o.id) { res ->
                        ui.post {
                            if (res.getOrDefault(false)) {
                                ui.toast("deleted", o.name)
                                rows = rows.filter { it.id != o.id }
                                // let the local copy be uploaded again
                                ui.session.levels.all().firstOrNull { it.onlineId == o.id }?.let { it.onlineId = ""; ui.session.levels.save(it) }
                                ui.go(Screen.ONLINE, back = true)
                            } else ui.toast("couldn't delete", res.exceptionOrNull()?.message ?: "")
                        }
                    }
                }
            }
        }
    }

    fun likeButton(c: Gfx, r: RectF) {
        val o = current ?: return
        val done = o.id in liked
        kit.shard(c, r, if (done) "liked" else "like", kit.pink, Art.Icon.HEART, "${o.likes} likes", enabled = !done) {
            liked += o.id
            ui.api.like(o.id) { res -> ui.post { res.onSuccess { o.likes = it }.onFailure { liked -= o.id; ui.toast("couldn't like", it.message ?: "") } } }
        }
    }
}
