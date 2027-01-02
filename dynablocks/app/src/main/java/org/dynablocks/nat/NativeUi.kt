package org.dynablocks.nat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/**
 * experimental native front end (1.14.12-EXP): the site's browsing pages as native
 * screens fed by the site's api. the game itself still runs in the webview.
 */
@SuppressLint("ViewConstructor")
class NativeUi(ctx: Context, private val host: Host) : FrameLayout(ctx) {

    interface Host {
        val token: String
        fun saveToken(token: String)
        /** path + query on dynablocks.org, opens the game in the webview */
        fun playGame(pathAndQuery: String)
        /** any other site page, in the webview, with a way back */
        fun openSite(path: String)
        fun openSettings()
        fun logout()
    }

    private val api = Api(host.token)
    private var me: Me? = null
    private val tabs = listOf("home" to "Home", "games" to "Games", "catalog" to "Catalog", "friends" to "Friends", "more" to "More")
    private var tab = "home"
    private val content = FrameLayout(ctx)
    private val stack = ArrayList<View>()      // pushed screens (game details) over the tab
    private val tabViews = HashMap<String, View>()
    private lateinit var tabBar: LinearLayout
    private lateinit var bucks: TextView
    private lateinit var titleView: TextView

    init {
        setBackgroundColor(T.BG)
        if (api.token.isEmpty()) showLogin() else showMain()
    }

    fun refreshToken(token: String) {
        if (token == api.token) return
        api.token = token
        removeAllViews(); stack.clear(); tabViews.clear()
        if (token.isEmpty()) showLogin() else showMain()
    }

    /** back button: pop a pushed screen. false if there was nothing to pop */
    fun back(): Boolean {
        if (stack.isEmpty()) {
            if (tab != "home" && api.token.isNotEmpty() && ::tabBar.isInitialized) { select("home"); return true }
            return false
        }
        content.removeView(stack.removeAt(stack.size - 1))
        (stack.lastOrNull() ?: tabViews[tab])?.visibility = View.VISIBLE
        return true
    }

    // ------------------------------------------------------------------ login

    private fun showLogin() {
        val c = context
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(28), c.dp(60), c.dp(28), c.dp(28)) }
        col.addView(c.label("DynaBlocks", 34f, T.TEXT, T.BOLD).apply { gravity = Gravity.CENTER })
        col.addView(c.label("1.14.12-EXP  ·  native mode", 12f, T.DIM).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(6), 0, c.dp(36)) })
        val user = field("Username", false)
        val pass = field("Password", true)
        val err = c.label("", 13f, T.RED).apply { setPadding(0, c.dp(10), 0, 0) }
        lateinit var go: TextView
        val submit = {
            err.text = ""
            go.isEnabled = false; go.text = "Logging in..."
            api.call({ api.login(user.text.toString().trim(), pass.text.toString()) }) { r ->
                go.isEnabled = true; go.text = "Log In"
                r.onSuccess { t -> host.saveToken(t); refreshToken(t) }
                r.onFailure { err.text = it.message ?: "login failed" }
            }
        }
        pass.imeOptions = EditorInfo.IME_ACTION_GO
        pass.setOnEditorActionListener { _, _, _ -> submit(); true }
        go = c.button("Log In", T.BLUE) { submit() }
        col.addView(user, lp(MATCH, WRAP, b = 10))
        col.addView(pass, lp(MATCH, WRAP, b = 4))
        col.addView(err)
        col.addView(go, lp(MATCH, WRAP, t = 18))
        col.addView(c.label("Sign up or log in on the website instead", 13f, T.BLUE).apply {
            gravity = Gravity.CENTER; setPadding(0, c.dp(22), 0, c.dp(8)); onTap { host.openSite("/login") }
        })
        col.addView(c.label("App settings", 13f, T.SUB).apply {
            gravity = Gravity.CENTER; setPadding(0, c.dp(8), 0, 0); onTap { host.openSettings() }
        })
        addView(ScrollView(c).apply { addView(col) }, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun field(hint: String, password: Boolean) = EditText(context).apply {
        this.hint = hint
        setHintTextColor(T.DIM); setTextColor(T.TEXT)
        textSize = 16f
        background = context.rounded(T.BAR, 3f, T.LINE)
        setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
        isSingleLine = true
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
    }

    // ------------------------------------------------------------------ shell

    private fun showMain() {
        val c = context
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        // top bar
        val top = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(T.BAR); setPadding(c.dp(14), c.dp(10), c.dp(10), c.dp(10))
        }
        titleView = c.label("Home", 20f, T.TEXT, T.BOLD)
        top.addView(titleView, LinearLayout.LayoutParams(0, WRAP, 1f))
        bucks = c.label("D$ ...", 14f, T.TEXT, T.BOLD).apply {
            background = c.rounded(T.CARD2, 12f); setPadding(c.dp(10), c.dp(5), c.dp(10), c.dp(5))
            onTap { host.openSite("/buy-bucks") }
        }
        top.addView(bucks)
        top.addView(c.label("⚙", 20f, T.SUB).apply { setPadding(c.dp(14), 0, c.dp(4), 0); onTap { host.openSettings() } })
        col.addView(top)
        col.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        // tab bar
        tabBar = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(T.BAR) }
        col.addView(View(c).apply { setBackgroundColor(T.LINE) }, LinearLayout.LayoutParams(MATCH, 1))
        val icons = mapOf("home" to "⌂", "games" to "▶", "catalog" to "☗", "friends" to "☺", "more" to "≡")
        for ((key, name) in tabs) {
            val t = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(0, c.dp(7), 0, c.dp(7)); tag = key
                addView(c.label(icons[key] ?: "", 20f, T.SUB, T.BOLD).apply { gravity = Gravity.CENTER })
                addView(c.label(name, 11f, T.SUB, T.MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(2), 0, 0) })
                onTap { select(key) }
            }
            tabBar.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        col.addView(tabBar)
        addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        select("home")
        loadMe()
    }

    private fun loadMe(then: (() -> Unit)? = null) {
        api.call({ api.me() }) { r ->
            r.onSuccess { m -> me = m; bucks.text = if (m.bucks >= 0) "D$ ${compact(m.bucks)}" else "D$"; then?.invoke() }
            r.onFailure { e -> if (e is Api.ApiError && e.code == 401) { host.saveToken(""); refreshToken("") } }
        }
    }

    private fun select(key: String) {
        while (stack.isNotEmpty()) content.removeView(stack.removeAt(stack.size - 1))
        tab = key
        titleView.text = tabs.first { it.first == key }.second
        for (i in 0 until tabBar.childCount) {
            val t = tabBar.getChildAt(i) as LinearLayout
            val on = t.tag == key
            for (j in 0 until t.childCount) (t.getChildAt(j) as TextView).setTextColor(if (on) T.TEXT else T.DIM)
        }
        tabViews.values.forEach { it.visibility = View.GONE }
        val v = tabViews.getOrPut(key) {
            when (key) {
                "home" -> homeTab(); "games" -> gamesTab(); "catalog" -> catalogTab()
                "friends" -> friendsTab(); else -> moreTab()
            }.also { content.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
        }
        v.visibility = View.VISIBLE
    }

    private fun push(v: View) {
        (stack.lastOrNull() ?: tabViews[tab])?.visibility = View.GONE
        stack.add(v)
        content.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    // ------------------------------------------------------------------ helpers

    private fun scrollCol(): Pair<ScrollView, LinearLayout> {
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, context.dp(6), 0, context.dp(20)) }
        val sv = ScrollView(context).apply { addView(col); isVerticalScrollBarEnabled = false }
        return sv to col
    }

    private fun header(text: String, action: String? = null, onAction: (() -> Unit)? = null): View {
        val c = context
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(c.dp(14), c.dp(18), c.dp(14), c.dp(8))
        }
        row.addView(c.label(text, 18f, T.TEXT, T.BOLD), LinearLayout.LayoutParams(0, WRAP, 1f))
        if (action != null) row.addView(c.label(action, 13f, T.BLUE, T.MEDIUM).apply { onTap { onAction?.invoke() } })
        return row
    }

    private fun spinner() = FrameLayout(context).apply {
        addView(ProgressBar(context).apply { isIndeterminate = true },
            FrameLayout.LayoutParams(context.dp(32), context.dp(32), Gravity.CENTER))
        setPadding(0, context.dp(24), 0, context.dp(24))
    }

    private fun note(text: String) = context.label(text, 14f, T.SUB).apply {
        setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
    }

    private fun image(): ImageView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = context.rounded(T.CARD2, 3f)
        clipToOutline = true
    }

    /** square-icon card for horizontal rows (home) */
    private fun smallCard(g: Game): View {
        val c = context
        val w = c.dp(112)
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(image().also { Images.load(it, g.icon ?: g.thumb, 320); placeholder(it, g) }, LinearLayout.LayoutParams(w, w))
            addView(c.label(g.title, 13f, T.TEXT, T.MEDIUM, 2).apply { setPadding(0, c.dp(6), 0, 0) }, LinearLayout.LayoutParams(w, WRAP))
            addView(c.label("☺ ${compact(g.players)} playing", 11f, T.DIM).apply { setPadding(0, c.dp(3), 0, 0) })
            onTap { openGame(g) }
        }
    }

    /** when a game has no image, show its initial on a colored tile like the old apps did */
    private fun placeholder(v: ImageView, g: Game) {
        if (g.icon != null || g.thumb != null) return
        val hues = intArrayOf(0xFF0D69AC.toInt(), 0xFF02B757.toInt(), 0xFFE2231A.toInt(), 0xFFF5A623.toInt(), 0xFF8B5CF6.toInt())
        v.background = context.rounded(hues[Math.floorMod(g.id.hashCode(), hues.size)], 3f)
    }

    private fun gameRow(title: String, games: List<Game>): View? {
        if (games.isEmpty()) return null
        val c = context
        val box = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        box.addView(header(title))
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(c.dp(14), 0, c.dp(4), 0) }
        games.forEach { row.addView(smallCard(it), LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = c.dp(10) }) }
        box.addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        return box
    }

    /** wide card with 16:9 thumbnail (games list, 2 per row) */
    private fun wideCard(g: Game): View {
        val c = context
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            background = c.rounded(T.CARD, 3f)
            val img = object : ImageView(c) {
                override fun onMeasure(w: Int, h: Int) {
                    val width = MeasureSpec.getSize(w)
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(width * 9 / 16, MeasureSpec.EXACTLY))
                }
            }.apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = c.rounded(T.CARD2, 3f); clipToOutline = true }
            Images.load(img, g.thumb ?: g.icon, 480); placeholder(img, g)
            addView(img, LinearLayout.LayoutParams(MATCH, WRAP))
            val info = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(8), c.dp(7), c.dp(8), c.dp(8)) }
            info.addView(c.label(g.title, 13f, T.TEXT, T.MEDIUM, 2))
            info.addView(c.label("by ${g.owner}", 11f, T.DIM, T.REG, 1).apply { setPadding(0, c.dp(3), 0, 0) })
            info.addView(c.label("☺ ${compact(g.players)}   ▶ ${compact(g.visits)}", 11f, T.SUB).apply { setPadding(0, c.dp(4), 0, 0) })
            addView(info)
            onTap { openGame(g) }
        }
    }

    private fun grid(into: LinearLayout, games: List<Game>) {
        val c = context
        games.chunked(2).forEach { pair ->
            val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(c.dp(10), c.dp(5), c.dp(10), c.dp(5)) }
            pair.forEach { g -> row.addView(wideCard(g), LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(c.dp(4), 0, c.dp(4), 0) }) }
            if (pair.size == 1) row.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(c.dp(4), 0, c.dp(4), 0) })
            into.addView(row)
        }
    }

    // ------------------------------------------------------------------ tabs

    private fun homeTab(): View {
        val (sv, col) = scrollCol()
        val c = context
        val hero = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(c.dp(14), c.dp(14), c.dp(14), c.dp(4))
        }
        val av = ImageView(c).apply { background = c.rounded(T.CARD, 3f) }
        hero.addView(av, LinearLayout.LayoutParams(c.dp(64), c.dp(64)))
        val hello = c.label("Hello!", 22f, T.TEXT, T.BOLD).apply { setPadding(c.dp(14), 0, 0, 0) }
        hero.addView(hello)
        col.addView(hero)
        val friendsBox = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(friendsBox)
        val rows = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(rows)
        rows.addView(spinner())
        val fillMe = {
            me?.let { m ->
                av.setImageDrawable(AvatarDrawable(m.avatar))
                hello.text = "Hello, ${m.displayName}!"
                friendsBox.removeAllViews()
                friendsBox.addView(header("Friends (${m.friends.size})", "See all") { select("friends") })
                if (m.friends.isEmpty()) friendsBox.addView(note("No friends yet. Find some on the website."))
                else friendsBox.addView(friendStrip(m.friends.take(20)))
            }
        }
        if (me != null) fillMe() else loadMe { fillMe() }
        api.call({ api.home() }) { r ->
            rows.removeAllViews()
            r.onSuccess { h ->
                listOf("recent" to "Recently Played", "favorites" to "Favorites", "popular" to "Popular",
                       "added" to "Recently Added", "explore" to "Explore").forEach { (k, t) ->
                    gameRow(t, h[k].orEmpty())?.let { rows.addView(it) }
                }
            }
            r.onFailure { rows.addView(note("Couldn't load games: ${it.message}")) }
        }
        return sv
    }

    private fun friendTile(f: Friend, size: Int): View {
        val c = context
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            val frame = FrameLayout(c)
            frame.addView(ImageView(c).apply {
                background = c.rounded(T.CARD, size / 2f / resources.displayMetrics.density)
                setImageDrawable(AvatarDrawable(f.avatar))
                setPadding(c.dp(6), c.dp(6), c.dp(6), c.dp(6))
            }, FrameLayout.LayoutParams(size, size))
            if (f.status == "online" || f.status == "in-game") {
                frame.addView(View(c).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL; setColor(if (f.status == "in-game") T.INGAME else T.ONLINE)
                        setStroke(c.dp(2), T.BG)
                    }
                }, FrameLayout.LayoutParams(c.dp(16), c.dp(16), Gravity.BOTTOM or Gravity.END))
            }
            addView(frame)
            addView(c.label(f.username, 12f, T.SUB, T.REG, 1).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(5), 0, 0) },
                LinearLayout.LayoutParams(size + c.dp(8), WRAP))
            onTap { host.openSite("/profile/${f.id}") }
        }
    }

    private fun friendStrip(fs: List<Friend>): View {
        val c = context
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(c.dp(12), 0, c.dp(4), 0) }
        fs.forEach { row.addView(friendTile(it, c.dp(64)), LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = c.dp(8) }) }
        return HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    private fun gamesTab(): View {
        val c = context
        val outer = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val bar = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(c.dp(12), c.dp(10), c.dp(12), c.dp(4)); gravity = Gravity.CENTER_VERTICAL }
        val search = field("Search games", false).apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(c.dp(12), c.dp(8), c.dp(12), c.dp(8))
        }
        bar.addView(search, LinearLayout.LayoutParams(0, WRAP, 1f))
        outer.addView(bar)
        val chips = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(c.dp(12), c.dp(6), c.dp(12), c.dp(2)) }
        outer.addView(chips)
        val (sv, list) = scrollCol()
        outer.addView(sv, LinearLayout.LayoutParams(MATCH, 0, 1f))

        var sort = "popular"; var page = 0; var more = true; var loading = false; var searching = false
        val loader = spinner()
        fun loadMore() {
            if (loading || !more || searching) return
            loading = true
            list.addView(loader)
            val p = page + 1; val s = sort
            api.call({ api.games(s, p) }) { r ->
                list.removeView(loader); loading = false
                if (s != sort || searching) return@call
                r.onSuccess { (items, next) -> page = p; more = next; grid(list, items) }
                r.onFailure { more = false; list.addView(note("Couldn't load games: ${it.message}")) }
            }
        }
        fun reset(newSort: String) {
            sort = newSort; page = 0; more = true; searching = false; list.removeAllViews(); loadMore()
            for (i in 0 until chips.childCount) {
                val ch = chips.getChildAt(i) as TextView
                ch.background = c.rounded(if (ch.tag == sort) T.BLUE else T.CARD2, 14f)
            }
        }
        listOf("popular" to "Popular", "newest" to "Newest").forEach { (k, n) ->
            chips.addView(c.label(n, 13f, T.TEXT, T.MEDIUM).apply {
                tag = k; setPadding(c.dp(14), c.dp(6), c.dp(14), c.dp(6)); onTap { search.setText(""); reset(k) }
            }, LinearLayout.LayoutParams(WRAP, WRAP).apply { rightMargin = c.dp(8) })
        }
        search.setOnEditorActionListener { _, _, _ ->
            val q = search.text.toString().trim()
            if (q.length < 2) { reset(sort); return@setOnEditorActionListener true }
            searching = true; list.removeAllViews(); list.addView(loader)
            api.call({ api.searchGames(q) }) { r ->
                list.removeView(loader)
                r.onSuccess { if (it.isEmpty()) list.addView(note("No games found for \"$q\".")) else grid(list, it) }
                r.onFailure { list.addView(note("Search failed: ${it.message}")) }
            }
            search.clearFocus()
            (c.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(search.windowToken, 0)
            true
        }
        sv.setOnScrollChangeListener { _, _, y, _, _ ->
            if (y + sv.height > list.height - c.dp(600)) loadMore()
        }
        reset("popular")
        return outer
    }

    private fun catalogTab(): View {
        val (sv, col) = scrollCol()
        val c = context
        col.addView(note("Tap an item to buy or try it on the website."))
        val loader = spinner(); col.addView(loader)
        api.call({ api.shop() }) { r ->
            col.removeView(loader)
            r.onSuccess { items ->
                items.filter { !it.offsale }.groupBy { it.category.ifEmpty { "other" } }.forEach { (cat, list) ->
                    col.addView(header(cat.replaceFirstChar { it.uppercase() } + "s"))
                    list.chunked(3).forEach { chunk ->
                        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; setPadding(c.dp(10), c.dp(4), c.dp(10), c.dp(4)) }
                        chunk.forEach { item ->
                            val tile = LinearLayout(c).apply {
                                orientation = LinearLayout.VERTICAL
                                background = c.rounded(T.CARD, 3f)
                                setPadding(c.dp(8), c.dp(8), c.dp(8), c.dp(8))
                                val sw = View(c).apply {
                                    background = c.rounded(runCatching { Color.parseColor(item.color) }.getOrDefault(T.CARD2), 3f)
                                }
                                addView(sw, LinearLayout.LayoutParams(MATCH, c.dp(64)))
                                addView(c.label(item.name, 12f, T.TEXT, T.MEDIUM, 2).apply { setPadding(0, c.dp(6), 0, 0) })
                                addView(c.label(if (item.price > 0) "D$ ${compact(item.price)}" else "Free", 12f, T.GREEN, T.BOLD).apply { setPadding(0, c.dp(3), 0, 0) })
                                if (item.limited) addView(c.label("LIMITED", 10f, 0xFFF5A623.toInt(), T.BOLD).apply { setPadding(0, c.dp(2), 0, 0) })
                                onTap { host.openSite("/shop/items/${Api.enc(item.id)}") }
                            }
                            row.addView(tile, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(c.dp(4), 0, c.dp(4), 0) })
                        }
                        repeat(3 - chunk.size) { row.addView(View(c), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(c.dp(4), 0, c.dp(4), 0) }) }
                        col.addView(row)
                    }
                }
            }
            r.onFailure { col.addView(note("Couldn't load the catalog: ${it.message}")) }
        }
        return sv
    }

    private fun friendsTab(): View {
        val (sv, col) = scrollCol()
        val c = context
        val fill = fill@{
            col.removeAllViews()
            val m = me ?: return@fill
            if (m.friends.isEmpty()) { col.addView(note("No friends yet.")); return@fill }
            val ids = m.friends.filter { it.status == "in-game" && it.gameId.isNotEmpty() }.map { it.gameId }.toSet()
            val rows = HashMap<Long, TextView>()
            listOf("in-game" to "In a game", "online" to "Online", "offline" to "Offline").forEach { (st, title) ->
                val group = m.friends.filter { (it.status.ifEmpty { "offline" }) == st || (st == "offline" && it.rank == 2) }
                if (group.isEmpty()) return@forEach
                col.addView(header("$title (${group.size})"))
                group.forEach { f ->
                    val row = LinearLayout(c).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(c.dp(14), c.dp(6), c.dp(14), c.dp(6))
                        background = c.pressable(T.BG, 0f)
                    }
                    row.addView(friendTile(f, c.dp(48)).apply { isClickable = false }, LinearLayout.LayoutParams(WRAP, WRAP))
                    val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(12), 0, 0, 0) }
                    texts.addView(c.label(f.username, 15f, T.TEXT, T.MEDIUM))
                    val status = c.label(when (f.status) { "in-game" -> "In a game"; "online" -> "Online"; else -> "Offline" }, 12f,
                        when (f.status) { "in-game" -> T.INGAME; "online" -> T.ONLINE; else -> T.DIM }).apply { setPadding(0, c.dp(3), 0, 0) }
                    texts.addView(status)
                    rows[f.id] = status
                    row.addView(texts, LinearLayout.LayoutParams(0, WRAP, 1f))
                    if (f.status == "in-game" && f.gameId.isNotEmpty()) {
                        row.addView(c.button("Join", T.GREEN, 13f) { openGameById(f.gameId) }.apply { setPadding(c.dp(14), c.dp(7), c.dp(14), c.dp(7)) })
                    }
                    row.onTap { host.openSite("/profile/${f.id}") }
                    col.addView(row)
                }
            }
            if (ids.isNotEmpty()) api.call({ api.gameTitles(ids) }) { r ->
                r.onSuccess { titles -> m.friends.forEach { f -> titles[f.gameId]?.let { t -> rows[f.id]?.text = "Playing $t" } } }
            }
        }
        col.addView(spinner())
        loadMe { fill() }
        return sv
    }

    private fun moreTab(): View {
        val (sv, col) = scrollCol()
        val c = context
        fun item(icon: String, name: String, onClick: () -> Unit) {
            val row = LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(c.dp(16), c.dp(14), c.dp(16), c.dp(14))
                background = c.pressable(T.BG, 0f)
                addView(c.label(icon, 18f, T.SUB, T.BOLD).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(c.dp(30), WRAP))
                addView(c.label(name, 16f, T.TEXT, T.MEDIUM).apply { setPadding(c.dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(c.label("›", 20f, T.DIM))
                onTap(onClick)
            }
            col.addView(row)
            col.addView(View(c).apply { setBackgroundColor(T.LINE) }, LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = c.dp(58) })
        }
        col.addView(header("Website"))
        item("☺", "Profile") { me?.let { host.openSite("/profile/${it.id}") } ?: host.openSite("/profile") }
        item("✎", "Avatar") { host.openSite("/avatar-editor") }
        item("▦", "Builder Studio") { host.openSite("/builder-studio") }
        item("✉", "Forum") { host.openSite("/forums") }
        item("⚑", "Guilds") { host.openSite("/guilds") }
        item("★", "Badges") { host.openSite("/badges") }
        item("♛", "Leaderboards") { host.openSite("/leaderboards") }
        item("✦", "Contest") { host.openSite("/contest") }
        item("✪", "News") { host.openSite("/news") }
        item("$", "Buy DynaBucks") { host.openSite("/buy-bucks") }
        item("⚙", "Site settings") { host.openSite("/settings") }
        col.addView(header("App"))
        item("⚙", "App settings") { host.openSettings() }
        item("⏻", "Log out") { host.logout() }
        col.addView(c.label("native mode 1.14.12-EXP", 11f, T.DIM).apply { gravity = Gravity.CENTER; setPadding(0, c.dp(20), 0, 0) },
            LinearLayout.LayoutParams(MATCH, WRAP))
        return sv
    }

    // ------------------------------------------------------------------ game details

    private fun openGameById(id: String) = showGame(id, null)
    private fun openGame(g: Game) = showGame(g.id, g)

    private fun showGame(id: String, preview: Game?) {
        val (sv, col) = scrollCol()
        val c = context
        push(sv)
        val body = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(body)
        val status = c.label("", 13f, T.SUB).apply { setPadding(c.dp(14), c.dp(8), c.dp(14), 0) }

        fun render(g: Game) {
            body.removeAllViews()
            val img = object : ImageView(c) {
                override fun onMeasure(w: Int, h: Int) {
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 9 / 16, MeasureSpec.EXACTLY))
                }
            }.apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(T.CARD2) }
            Images.load(img, g.thumb ?: g.icon, 1280); placeholder(img, g)
            body.addView(img, LinearLayout.LayoutParams(MATCH, WRAP))
            val pad = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(c.dp(14), c.dp(12), c.dp(14), 0) }
            pad.addView(c.label(g.title, 22f, T.TEXT, T.BOLD))
            pad.addView(c.label("By ${g.owner}", 13f, T.SUB).apply { setPadding(0, c.dp(4), 0, c.dp(10)) })
            val stats = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
            listOf("Playing" to g.players, "Visits" to g.visits, "Favorites" to g.favorites).forEach { (n, v) ->
                stats.addView(LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    background = c.rounded(T.CARD, 3f); setPadding(0, c.dp(8), 0, c.dp(8))
                    addView(c.label(compact(v), 17f, T.TEXT, T.BOLD))
                    addView(c.label(n, 11f, T.DIM).apply { setPadding(0, c.dp(2), 0, 0) })
                }, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(0, 0, c.dp(6), 0) })
            }
            pad.addView(stats)
            lateinit var play: TextView
            play = c.button("▶  Play", T.GREEN, 20f) { play(g, play, status) }.apply { setPadding(0, c.dp(14), 0, c.dp(14)) }
            pad.addView(play, lp(MATCH, WRAP, t = 14))
            body.addView(pad)
            body.addView(status)
            if (g.description.isNotBlank()) {
                body.addView(header("Description"))
                body.addView(note(g.description))
            }
        }
        preview?.let { render(it) } ?: body.addView(spinner())

        val servers = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(servers)
        val recs = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(recs)

        api.call({ api.game(id) }) { r ->
            r.onSuccess { d ->
                if (d.game.id.isNotEmpty()) render(d.game)
                gameRow("Recommended", d.recommendations)?.let { recs.addView(it) }
                loadServers(d.game.takeIf { it.id.isNotEmpty() } ?: preview ?: return@onSuccess, servers)
            }
            r.onFailure { if (preview == null) { body.removeAllViews(); body.addView(note("Couldn't load this game: ${it.message}")) } }
        }
    }

    private fun loadServers(g: Game, into: LinearLayout) {
        val c = context
        into.removeAllViews()
        into.addView(header("Servers", "Refresh") { loadServers(g, into) })
        val loader = spinner(); into.addView(loader)
        api.call({ api.sessions(g.id) }) { r ->
            into.removeView(loader)
            r.onSuccess { list ->
                if (list.isEmpty()) into.addView(note("No servers running right now. Press Play, or host one on the website."))
                list.forEach { s ->
                    val card = LinearLayout(c).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        background = c.rounded(T.CARD, 3f); setPadding(c.dp(12), c.dp(10), c.dp(10), c.dp(10))
                    }
                    val t = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
                    t.addView(c.label(s.name, 14f, T.TEXT, T.MEDIUM, 1))
                    t.addView(c.label(if (s.offline && s.playerCount == 0) "Offline server by ${s.hostName} · starts when you join"
                                      else "${s.playerCount}/${s.maxPlayers} players" + if (s.players.isNotEmpty()) " · " + s.players.joinToString(", ") else "",
                        12f, T.SUB, T.REG, 2).apply { setPadding(0, c.dp(3), 0, 0) })
                    card.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
                    val full = s.playerCount >= s.maxPlayers
                    card.addView(c.button(if (full) "Full" else "Join", if (full) T.CARD2 else T.GREEN, 13f) {
                        if (!full) joinSession(g, s, null)
                    }.apply { setPadding(c.dp(16), c.dp(8), c.dp(16), c.dp(8)) })
                    into.addView(card, lp(MATCH, WRAP, l = 14, r = 14, b = 8))
                }
            }
            r.onFailure { into.addView(note("Couldn't load servers: ${it.message}")) }
            into.addView(c.button("Host a server / more options (website)", T.CARD2, 13f) {
                host.openSite("/games/${Api.enc(g.id)}")
            }, lp(MATCH, WRAP, l = 14, r = 14, t = 6))
        }
    }

    /** same as the site's play button: an open public lobby, else an offline server, else say so */
    private fun play(g: Game, btn: TextView, status: TextView) {
        btn.isEnabled = false; btn.text = "Finding a server..."; status.text = ""
        api.call({ api.sessions(g.id) }) { r ->
            btn.isEnabled = true; btn.text = "▶  Play"
            r.onSuccess { list ->
                val open = list.filter { it.playerCount < it.maxPlayers }
                val pick = open.firstOrNull { !it.offline && it.privacy == "public" } ?: open.firstOrNull { it.offline }
                if (pick != null) joinSession(g, pick, status)
                else status.text = "No open servers. Host one with the button below (opens the website)."
            }
            r.onFailure { status.text = "Couldn't find servers: ${it.message}" }
        }
    }

    private fun joinSession(g: Game, s: Session, status: TextView?) {
        if (s.offline) { host.playGame("${g.route}?offline=1&session=${Api.enc(s.id)}"); return }
        status?.text = "Joining ${s.name}..."
        val myId = me?.id ?: -1
        api.call({ api.joinSession(s.id, g.id, "", myId) }) { r ->
            r.onSuccess { mine -> status?.text = ""; host.playGame("${g.route}?${if (mine) "hosting=1" else "hosted=1"}&session=${Api.enc(s.id)}") }
            r.onFailure { e -> status?.text = "Couldn't join: ${e.message}"
                if (status == null) android.widget.Toast.makeText(context, "Couldn't join: ${e.message}", android.widget.Toast.LENGTH_SHORT).show() }
        }
    }

    // ------------------------------------------------------------------ layout params

    private fun lp(w: Int, h: Int, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { setMargins(context.dp(l), context.dp(t), context.dp(r), context.dp(b)) }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
