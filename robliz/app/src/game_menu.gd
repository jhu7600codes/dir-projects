class_name GameMenu
extends ColorRect
var hud
var tab := "Players"
var tabs := {}
var inner := ScrollContainer.new()
var rep := {"what": 0, "who": 0, "kind": 0}
const KINDS := ["Bad words", "Bullying", "Cheating", "Personal info", "Scam", "Bad name", "Other"]

func _ready() -> void:
	color = Color(.02, .04, .07, .62); mouse_filter = Control.MOUSE_FILTER_STOP
	var v := UI.v(10); add_child(UI.full(v)); v.offset_left = 6 + hud.safe_l; v.offset_right = -6 - hud.safe_l; v.offset_top = 4; v.offset_bottom = -6
	var t := UI.h(0); var p := UI.panel(Color("#4c5160"), Vector2.ZERO, false, 4); p.add_child(t); v.add_child(p)
	for x in [["Players", "friends"], ["Settings", "gear"], ["Report", "flag"], ["Help", "help"]]:
		var c := PanelContainer.new(); c.size_flags_horizontal = SIZE_EXPAND_FILL; c.custom_minimum_size.y = 48
		var h := UI.h(10); h.alignment = BoxContainer.ALIGNMENT_CENTER; h.add_child(UI.icon(x[1], 28)); h.add_child(UI.label(x[0], 18, Color.WHITE, 600)); c.add_child(h); t.add_child(c); tabs[x[0]] = c
		UI.tap(c, func(): show_tab(x[0]))
	inner.size_flags_vertical = SIZE_EXPAND_FILL; inner.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED; v.add_child(inner)
	show_tab("Players")

func show_tab(n: String) -> void:
	tab = n
	for k in tabs:
		var s := UI.box(Color.TRANSPARENT); s.border_color = UI.ACC; s.border_width_bottom = 5 if k == n else 0; tabs[k].add_theme_stylebox_override("panel", s); tabs[k].get_child(0).modulate.a = 1.0 if k == n else .55
	UI.clear(inner)
	var v := UI.v(6); v.size_flags_horizontal = SIZE_EXPAND_FILL; inner.add_child(v)
	call("_" + n.to_lower(), v)

func _players(v: Control) -> void:
	var g = hud.game; var h := UI.h(40); h.alignment = BoxContainer.ALIGNMENT_CENTER; v.add_child(UI.gap(6)); v.add_child(h)
	for b in [["Reset Character", func(): hud._menu(); g.knocked(0)], ["Leave Game", func(): g.quit.emit("")], ["Resume Game", func(): hud._menu()]]:
		var x := UI.button(b[0], b[1], Color("#4c5160"), Color.WHITE, 19, 58, 4); x.custom_minimum_size.x = 220; x.add_theme_font_override("font", UI.font(600)); h.add_child(x)
	v.add_child(UI.gap(6)); _row(v, Api.me.name, Api.me.outfit, true)
	for i in g.folk: _row(v, g.folk[i].name, g.folk[i].outfit, false)

func _row(v: Control, n: String, o, me: bool) -> void:
	var p := UI.panel(Color(.75, .78, .8, .3), Vector2(18, 4), false, 3); v.add_child(p); var h := UI.h(16); p.add_child(h)
	var r := UI.pic(null, Vector2(48, 50)); h.add_child(r); Thumbs.put(r, o); h.add_child(UI.clip(UI.label(n, 19, Color.WHITE)))
	if me or n.begins_with("Guest_"): return
	var add := UI.button("Add Friend", func(): pass, Color.TRANSPARENT, Color.WHITE, 15, 40); h.add_child(add)
	add.pressed.connect(func():
		var q := await Api.req("friend", {"p_name": n, "p_do": "add"}); if is_instance_valid(add): add.text = "Sent" if q.ok else "Can't add"; add.disabled = true
		if not q.ok: hud.sys(q.error))
	var b := UI.button("Block", func(): pass, Color.TRANSPARENT, Color("#ffb3ab"), 15, 40); h.add_child(b)
	b.pressed.connect(func():
		var q := await Api.req("friend", {"p_name": n, "p_do": "block"}); hud.game.muted[n] = true; Api.blocked[n] = true; if is_instance_valid(b): b.text = "Blocked"; b.disabled = true
		if not q.ok: hud.sys("Muted for now. " + q.error))
	var pr := await Api.req("profile", {"p_name": n})
	if pr.ok and is_instance_valid(add):
		if pr.data.friend == "yes": add.text = "Friend"; add.disabled = true
		elif pr.data.friend == "sent": add.text = "Sent"; add.disabled = true
		elif pr.data.friend == "asked": add.text = "Accept"

func _line(v: Control, t: String, c: Control) -> void:
	var h := UI.h(10); h.custom_minimum_size.y = 52; v.add_child(h); h.add_child(UI.gap(4)); var l := UI.label(t, 19, Color.WHITE, 600); l.size_flags_horizontal = SIZE_EXPAND_FILL; h.add_child(l); c.size_flags_horizontal = SIZE_EXPAND_FILL; h.add_child(c)

func _pick(opts: Array, now: int, cb: Callable) -> Control:
	var h := UI.h(4); var l := UI.label(str(opts[now]), 19, Color.WHITE); l.size_flags_horizontal = SIZE_EXPAND_FILL; l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; var at := [now]
	var go := func(d: int): at[0] = posmod(at[0] + d, opts.size()); l.text = str(opts[at[0]]); cb.call(at[0])
	h.add_child(UI.icon_button("back", go.bind(-1), 26)); h.add_child(l); h.add_child(UI.icon_button("next", go.bind(1), 26)); return h

func _settings(v: Control) -> void:
	for x in [["Camera Mode", "camera", ["Classic", "Follow"]], ["Movement Mode", "move", ["Thumbstick", "Follow finger"]], ["Graphics", "graphics", ["Auto", "Low", "Medium", "High"]], ["Performance Stats", "fps", [false, true]]]:
		var o: Array = x[2]
		_line(v, x[0], _pick(o.map(func(q): return "On" if q is bool and q else "Off" if q is bool else q), maxi(0, o.find(Cfg.d[x[1]])), func(i): Cfg.put(x[1], o[i])))
	var h := UI.h(4); var bars := []; var set_v := func(d: int): Cfg.put("volume", clampi(Cfg.d.volume + d, 0, 10)); for i in 10: bars[i].color = Color("#8a4be0") if i < Cfg.d.volume else Color(.4, .4, .4, .8)
	h.add_child(UI.icon_button("back", set_v.bind(-1), 26)); h.add_child(UI.gap())
	for i in 10: var c := ColorRect.new(); c.custom_minimum_size = Vector2(26, 26); c.size_flags_vertical = SIZE_SHRINK_CENTER; c.mouse_filter = MOUSE_FILTER_IGNORE; bars.append(c); h.add_child(c)
	h.add_child(UI.gap()); h.add_child(UI.icon_button("next", set_v.bind(1), 26)); set_v.call(0); _line(v, "Volume", h)

func _report(v: Control) -> void:
	var names := []; for i in hud.game.folk: names.append(hud.game.folk[i].name)
	_line(v, "Game or Player?", _pick(["Game", "Player"], rep.what, func(i): rep.what = i))
	if names: _line(v, "Which Player?", _pick(names, clampi(rep.who, 0, names.size() - 1), func(i): rep.who = i))
	_line(v, "What's wrong?", _pick(KINDS, rep.kind, func(i): rep.kind = i))
	var d := UI.input("(Optional)", false, 300); _line(v, "Description", d)
	var h := UI.h(); v.add_child(h); h.add_child(UI.gap()); var b := UI.button("Submit", func(): pass, Color("#4c5160"), Color.WHITE, 19, 50, 4); b.custom_minimum_size.x = 220; h.add_child(b)
	b.pressed.connect(func():
		if rep.what == 1 and names.is_empty(): b.text = "Nobody else is here"; return
		b.disabled = true; var r := await Api.req("report", {"p_target": names[clampi(rep.who, 0, names.size() - 1)] if rep.what == 1 else "", "p_kind": KINDS[rep.kind], "p_body": d.text})
		if is_instance_valid(b): b.text = "Thanks, sent!" if r.ok else "Try again"; b.disabled = r.ok)

func _help(v: Control) -> void:
	var g := GridContainer.new(); g.columns = 3; g.size_flags_horizontal = SIZE_EXPAND_FILL; g.add_theme_constant_override("v_separation", 40); v.add_child(UI.gap(20)); v.add_child(g)
	var a := [["Zoom", "pinch with two fingers"], ["Rotate Camera", "drag the screen"], ["Use Tool", "tap the screen"], ["Move", "thumbstick"], ["Equip Tools", "tap the hotbar"], ["Jump", "jump button"]] if hud.touch else [["Zoom", "mouse wheel"], ["Rotate Camera", "hold right mouse button"], ["Use Tool", "left click"], ["Move", "W A S D"], ["Equip Tools", "1, 2, 3"], ["Jump", "space"], ["Chat", "/ or enter"], ["Menu", "esc"]]
	for x in a:
		var b := UI.v(4); b.size_flags_horizontal = SIZE_EXPAND_FILL; var p := UI.panel(Color(.6, .62, .64, .7), Vector2(16, 4), false, 16); p.size_flags_horizontal = SIZE_SHRINK_CENTER; p.add_child(UI.label(x[0], 17, Color.WHITE, 600)); b.add_child(p)
		var l := UI.label(x[1], 15, Color.WHITE); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; b.add_child(l); g.add_child(b)
