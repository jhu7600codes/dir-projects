extends Control
# the app around the game: top bar, bottom tabs and switching between pages
const TABS := [["home", "HOME"], ["games", "GAMES"], ["friends", "FRIENDS"], ["chat", "CHAT"], ["more", "MORE"]]
var shell := VBoxContainer.new()
var top := PanelContainer.new()
var title: Label
var coins: Label
var back_b: Control
var gear: Control
var body := Control.new()
var nav := PanelContainer.new()
var tabs := {}
var welcome: Welcome
var game: Game
var loader: Control
var stack: Array = [] # [page name, args]
var page: Pages
var note: PanelContainer
var pad: Control # room for the keyboard
var _size := Vector2i.ZERO
var starting := false

func _ready() -> void:
	add_to_group("shell"); theme = UI.theme(); mouse_filter = MOUSE_FILTER_IGNORE
	get_tree().auto_accept_quit = false
	_scale(false)
	var bg := ColorRect.new(); bg.color = UI.PAGE; shell.add_child(bg); bg.visible = false
	shell.add_theme_constant_override("separation", 0); add_child(UI.full(shell)); shell.visible = false
	top.add_theme_stylebox_override("panel", UI.box(UI.BAR, 0, Vector2(8, 0))); top.custom_minimum_size.y = 50; shell.add_child(top)
	var h := UI.h(2); top.add_child(h)
	back_b = UI.icon_button("back", back, 24, Color.WHITE, 5); h.add_child(back_b); h.add_child(UI.gap(4))
	var l := UI.pic(load("res://assets/logo_small.png"), Vector2(98, 32)); h.add_child(l); h.add_child(UI.gap(8))
	title = UI.clip(UI.label("", 20, Color.WHITE, 600)); h.add_child(title)
	h.add_child(UI.icon_button("search", go.bind("friends", ["find"]), 26, Color.WHITE, 6))
	var c := UI.h(5); c.add_child(UI.icon("coin", 26)); coins = UI.label("", 18, Color.WHITE, 600); c.add_child(coins); h.add_child(UI.tap(c, go.bind("blizbux"))); gear = UI.icon_button("gear", go.bind("settings"), 26, Color.WHITE, 6); h.add_child(gear)
	body.size_flags_vertical = SIZE_EXPAND_FILL; body.clip_contents = true; shell.add_child(body)
	var pb := ColorRect.new(); pb.color = UI.PAGE; body.add_child(UI.full(pb))
	pad = UI.gap(); pad.size_flags_horizontal = SIZE_FILL; shell.add_child(pad)
	nav.add_theme_stylebox_override("panel", UI.box(Color("#fafafa"))); nav.custom_minimum_size.y = 60; shell.add_child(nav); var n := UI.h(0); nav.add_child(n)
	for t in TABS:
		var v := UI.v(1); v.size_flags_horizontal = SIZE_EXPAND_FILL; v.alignment = BoxContainer.ALIGNMENT_CENTER; var i := UI.icon(t[0], 28); i.size_flags_horizontal = SIZE_SHRINK_CENTER; v.add_child(i)
		var x := UI.label(t[1], 11, Color.WHITE, 600); x.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(x)
		var d := Panel.new(); d.add_theme_stylebox_override("panel", UI.box(Color("#e0342b"), 5)); d.size = Vector2(9, 9); d.position = Vector2(24, -1); d.visible = false; d.mouse_filter = MOUSE_FILTER_IGNORE; i.add_child(d); v.set_meta("dot", d)
		n.add_child(UI.tap(v, _tab.bind(t[0]))); tabs[t[0]] = v
	Api.me_changed.connect(_me)
	if OS.is_debug_build() and "--drive" in OS.get_cmdline_user_args(): add_child(load("res://tests/drive.gd").new())
	_begin()

func _scale(playing: bool) -> void:
	var w := get_window(); w.content_scale_size = Vector2i(860, 478) if playing else Vector2i(390, 700)
	if OS.has_feature("mobile"): DisplayServer.screen_set_orientation(DisplayServer.SCREEN_SENSOR_LANDSCAPE if playing else DisplayServer.SCREEN_PORTRAIT)
	elif playing:
		if w.mode == Window.MODE_WINDOWED and w.size.x < w.size.y: _size = w.size; w.size = Vector2i(1180, 660); w.position = Vector2i(maxi(0, w.position.x - 370), w.position.y + 60)
	elif _size != Vector2i.ZERO: w.size = _size; w.position = Vector2i(w.position.x + 370, maxi(0, w.position.y - 60)); _size = Vector2i.ZERO

# ---- start, log in, log out
func _begin() -> void:
	if starting: return
	starting = true
	shell.visible = false; stack.clear()
	if page: page.queue_free(); page = null
	if welcome: welcome.queue_free()
	welcome = Welcome.new(); add_child(UI.full(welcome)); if note: move_child(note, -1)
	welcome.done.connect(_in)
	var had: bool = Cfg.d.token != ""
	var res := []; if had: _fetch(res)
	await get_tree().process_frame; await welcome.enter()
	if had:
		while true:
			while res.is_empty(): await get_tree().process_frame
			if res[0].ok: starting = false; welcome.leave(); return
			if not res[0].net: break
			toast(res[0].error + " Trying again.."); await get_tree().create_timer(3).timeout; res.clear(); _fetch(res)
	starting = false; welcome.ask()

func _fetch(res: Array) -> void: res.append(await Api.load_me())

func _in() -> void:
	shell.visible = true; shell.modulate.a = 0; move_child(shell, -1); if note: move_child(note, -1)
	_tab("home")
	var t := create_tween(); t.tween_property(shell, "modulate:a", 1.0, .35)
	var w := welcome; welcome = null; t.tween_callback(w.queue_free)
	var r := await Api.req("block_list")
	if r.ok: Api.blocked.clear(); for b in r.data: Api.blocked[b.name] = true

func logged_out() -> void:
	if welcome: return
	if game: _stop_game()
	Api.me = {}; Cfg.put("token", ""); _begin()

func _me() -> void:
	if Api.me.is_empty(): return
	tabs.chat.get_meta("dot").visible = int(Api.me.unread) > 0; tabs.friends.get_meta("dot").visible = int(Api.me.requests) > 0; coins.text = str(int(Api.me.bux))

# ---- pages
func _tab(t: String) -> void: stack.clear(); go(t)
func go(n: String, args := []) -> void:
	if stack and stack[-1][0] == n and stack[-1][1] == args: stack.pop_back()
	stack.append([n, args]); _show()
func back() -> void:
	if stack.size() > 1: stack.pop_back(); _show()
	elif stack and stack[0][0] != "home": _tab("home")

func _show() -> void:
	var s: Array = stack[-1]; get_viewport().gui_release_focus()
	var old := page; if old: old.queue_free()
	page = Pages.new(); page.app = self; page.kind = s[0]; page.args = s[1]; body.add_child(UI.full(page)); page.modulate.a = 0
	create_tween().tween_property(page, "modulate:a", 1.0, .13)
	back_b.visible = stack.size() > 1; title.get_parent().get_child(2).visible = true
	for k in tabs:
		var c := (UI.GREEN if k == "games" else UI.INK if k == "more" else UI.BAR) if stack[0][0] == k else Color("#7d7d7d")
		if k == "home": tabs[k].get_child(0).texture = UI.svg("home_on" if stack[0][0] == k else "home")
		tabs[k].get_child(0).self_modulate = c; tabs[k].get_child(1).add_theme_color_override("font_color", c)
	coins.visible = s[0] in ["home", "catalog", "item"]; gear.visible = not s[0] in ["catalog", "item"]
	_me()

func set_title(t: String) -> void: title.text = t

func toast(t: String) -> void:
	if note: note.queue_free()
	var p := UI.panel(Color("#2b2d36"), Vector2(16, 10), true, 4); note = p; p.mouse_filter = MOUSE_FILTER_IGNORE; var l := UI.para(t, 16, Color.WHITE); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; p.add_child(l); add_child(p)
	p.z_index = 50; p.set_anchors_and_offsets_preset(PRESET_BOTTOM_WIDE); p.offset_left = 24; p.offset_right = -24; p.grow_vertical = GROW_DIRECTION_BEGIN; p.offset_bottom = -76; p.offset_top = -76
	var a := create_tween(); p.modulate.a = 0; a.tween_property(p, "modulate:a", 1.0, .15); a.tween_interval(2.6); a.tween_property(p, "modulate:a", 0.0, .3)
	a.tween_callback(func(): if is_instance_valid(p): p.queue_free(); if note == p: note = null)

# asks something in a small window. fields: [[hint, secret]]
func ask(t: String, text: String, yes: String, cb: Callable, fields := [], color := UI.BAR) -> void:
	var s := ColorRect.new(); s.color = Color(0, 0, 0, .5); s.z_index = 40; add_child(UI.full(s)); s.name = "Ask"
	var p := UI.panel(Color.WHITE, Vector2(18, 16), true, 3); p.mouse_filter = MOUSE_FILTER_STOP; s.add_child(p); p.custom_minimum_size.x = minf(size.x - 40, 360); p.set_anchors_and_offsets_preset(PRESET_CENTER_TOP); p.grow_horizontal = GROW_DIRECTION_BOTH; p.offset_top = size.y * .16
	var v := UI.v(10); p.add_child(v); v.add_child(UI.label(t, 22, UI.INK, 600)); if text: v.add_child(UI.para(text, 16))
	var ins := []; for f in fields: var i := UI.input(f[0], f[1], 72); v.add_child(i); ins.append(i)
	var h := UI.h(10); v.add_child(h); var a := UI.button("Cancel", s.queue_free, Color("#dcdcdc"), UI.INK, 17, 46); var b := UI.button(yes, func(): var o := ins.map(func(i): return i.text); s.queue_free(); cb.call(o), color, Color.WHITE, 17, 46)
	for x in [a, b]: x.size_flags_horizontal = SIZE_EXPAND_FILL; h.add_child(x)

func _process(_dt: float) -> void:
	if not shell.visible or not OS.has_feature("mobile"): return
	var k := DisplayServer.virtual_keyboard_get_height() * size.y / maxf(1, DisplayServer.window_get_size().y)
	pad.custom_minimum_size.y = k; nav.visible = k < 1

func _notification(w: int) -> void:
	if w == NOTIFICATION_WM_GO_BACK_REQUEST:
		var a := get_node_or_null("Ask")
		if a: a.queue_free()
		elif game: game.hud.back()
		elif loader: pass
		elif welcome:
			if not welcome.back(): get_tree().quit()
		elif stack.size() > 1 or (stack and stack[0][0] != "home"): back()
		else: get_tree().quit()
	elif w == NOTIFICATION_WM_CLOSE_REQUEST:
		if game: game.close(); await get_tree().create_timer(.4).timeout
		get_tree().quit()

# ---- playing
func play(id: String, server = null, friend = null) -> void:
	if loader or game: return
	loader = Loader.new(); add_child(UI.full(loader)); shell.visible = false; _scale(true)
	var my := loader; var stop := [false]
	loader.cancel.connect(func(): stop[0] = true; if loader == my: _end_load("") ; Api.req("leave"))
	if Api.places.is_empty(): await Api.load_places()
	if stop[0]: return
	if id: my.show_place(Api.place(id).get("name", ""))
	var t0 := Time.get_ticks_msec()
	var a := {"p_place": id if id else "battle"}; if server: a["p_server"] = server
	if friend: a["p_friend"] = friend
	var r := await Api.req("join", a)
	if stop[0]: if r.ok: Api.req("leave")
	if stop[0]: return
	if not r.ok: _end_load(r.error); return
	my.show_place(Api.place(r.data.place).get("name", ""))
	var rec: Array = Cfg.d.recent.duplicate(); rec.erase(r.data.place); rec.push_front(r.data.place); Cfg.put("recent", rec)
	while Time.get_ticks_msec() - t0 < 900: await get_tree().process_frame
	if stop[0]: return
	game = Game.new(); game.setup(Api.place(r.data.place), r.data); game.quit.connect(func(why): leave_game(why), CONNECT_DEFERRED); add_child(game); RenderingServer.set_default_clear_color(Color("#cfe8fb"))
	await get_tree().process_frame; await get_tree().process_frame
	if loader == my: loader = null; var t := create_tween(); t.tween_property(my, "modulate:a", 0.0, .3); t.tween_callback(my.queue_free)

func _end_load(why: String) -> void:
	if loader: loader.queue_free(); loader = null
	_scale(false); shell.visible = true; if why: toast(why)

func _stop_game() -> void:
	game.close(); game.queue_free(); game = null; _scale(false); RenderingServer.set_default_clear_color(UI.BG)

func leave_game(why := "") -> void:
	if game == null: return
	_stop_game(); shell.visible = true; _show(); if why: toast(why)
	Api.load_me()
