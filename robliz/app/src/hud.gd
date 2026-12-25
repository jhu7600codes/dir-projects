class_name Hud
extends CanvasLayer
# everything drawn over the game, and all touch, mouse and key input
var game
var root := Control.new()
var bar := ColorRect.new()
var icons := {}
var hot := HBoxContainer.new()
var log_box := RichTextLabel.new()
var chat_panel := Panel.new()
var chat_in: LineEdit
var board := VBoxContainer.new()
var dances: Control
var menu: Control
var stick := Panel.new()
var knob := Panel.new()
var jump := Panel.new()
var hpbar := ColorRect.new()
var hpback := ColorRect.new()
var stat := VBoxContainer.new()
var stat_n: Label
var koscreen := ColorRect.new()
var ko_a: Label
var ko_b: Label
var big_a: Label
var big_b: Label
var hurt := ColorRect.new()
var fps: Label
var net: Label
var aim: Label
var fingers := {} # finger -> {kind, start, at, moved, time}
var taps: Array = [] # [Control, Callable]
var touch := DisplayServer.is_touchscreen_available()
var big_t := 0.0
var quiet := 0.0
var show_log := true
var safe_l := 0.0
const SHADE := Color(.13, .14, .16, .58)
var show_board := not touch
static func _knob() -> StyleBoxFlat:
	var s := UI.box(Color(.36, .37, .39, .75), 40); s.set_border_width_all(3); s.border_color = Color(.55, .56, .58, .9); return s

func _ready() -> void:
	add_child(root); UI.full(root); root.theme = UI.theme(); root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var sa := DisplayServer.get_display_safe_area(); var win := DisplayServer.window_get_size()
	if OS.has_feature("mobile") and win.x > 0: safe_l = maxf(sa.position.x, win.x - sa.end.x) * root.get_viewport_rect().size.x / win.x
	hurt.color = Color(1, 0, 0, 0); root.add_child(UI.full(hurt)); hurt.mouse_filter = Control.MOUSE_FILTER_IGNORE
	for x in [[stick, 84, "stick"], [jump, 84, "jump"]]:
		var p: Panel = x[0]; var s := UI.box(Color(.55, .57, .6, .22), 60); s.set_border_width_all(3); s.border_color = Color(.62, .63, .65, .9)
		p.add_theme_stylebox_override("panel", s); p.size = Vector2(74, 74); p.mouse_filter = Control.MOUSE_FILTER_IGNORE; p.visible = touch; root.add_child(p)
		if x[2] == "jump":
			var g := Panel.new(); var w := UI.box(Color(0, 0, 0, 0), 60); w.set_border_width_all(2); w.border_color = Color(1, 1, 1, .75); g.add_theme_stylebox_override("panel", w); g.position = Vector2(4, 4); g.size = Vector2(66, 66); g.mouse_filter = Control.MOUSE_FILTER_IGNORE; p.add_child(g)
	knob.add_theme_stylebox_override("panel", _knob()); knob.size = Vector2(36, 36); knob.position = Vector2(19, 19); knob.mouse_filter = Control.MOUSE_FILTER_IGNORE; stick.add_child(knob)
	var j := UI.icon("jump", 42); jump.add_child(j); j.position = Vector2(16, 16)
	bar.color = SHADE; bar.mouse_filter = Control.MOUSE_FILTER_IGNORE; root.add_child(bar); bar.set_anchors_and_offsets_preset(Control.PRESET_TOP_WIDE); bar.offset_bottom = 38
	var x := 14.0 + safe_l
	for n in [["menu", _menu], ["cam", func(): show_log = not show_log; quiet = 0; _paint()], ["chat", _chat], ["bag", _dances]]:
		var c := Control.new(); c.position = Vector2(x - 8, 0); c.size = Vector2(46, 38); c.mouse_filter = Control.MOUSE_FILTER_IGNORE; bar.add_child(c)
		var i := UI.icon(n[0], 28); c.add_child(i); i.position = Vector2(9, 5); icons[n[0]] = i; taps.append([c, n[1]]); x += 54
	var r := UI.h(18); bar.add_child(r); r.set_anchors_and_offsets_preset(Control.PRESET_TOP_RIGHT); r.grow_horizontal = Control.GROW_DIRECTION_BEGIN; r.offset_right = -14 - safe_l; r.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var me := UI.v(4); r.add_child(me); var nm := UI.label(Api.me.name, 14, Color.WHITE, 600); me.add_child(nm); me.mouse_filter = Control.MOUSE_FILTER_IGNORE
	taps.append([me, func(): show_board = not show_board; refresh()])
	hpback.color = Color(0, 0, 0, .4); hpback.custom_minimum_size = Vector2(190, 4); me.add_child(hpback); hpbar.color = Color("#1be25f"); hpbar.size = Vector2(190, 4); hpback.add_child(hpbar)
	if game.place.id != "town":
		r.add_child(stat); stat.add_theme_constant_override("separation", -2); stat.alignment = BoxContainer.ALIGNMENT_CENTER
		var a := UI.label("KOs" if game.place.id == "battle" else "Stage", 13, Color.WHITE); stat_n = UI.label("0", 14, Color.WHITE, 600)
		for l in [a, stat_n]: l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; stat.add_child(l)
	chat_panel.add_theme_stylebox_override("panel", UI.box(SHADE, 3)); root.add_child(chat_panel); chat_panel.position = Vector2(6 + safe_l, 49); chat_panel.size = Vector2(430, 190); chat_panel.visible = false
	log_box.bbcode_enabled = true; log_box.scroll_following = true; log_box.position = Vector2(12 + safe_l, 52); log_box.size = Vector2(418, 146); log_box.mouse_filter = Control.MOUSE_FILTER_IGNORE
	log_box.add_theme_font_override("normal_font", UI.font(600)); log_box.add_theme_font_size_override("normal_font_size", 15); log_box.add_theme_color_override("font_outline_color", Color(0, 0, 0, .75)); log_box.add_theme_constant_override("outline_size", 4); log_box.add_theme_color_override("default_color", Color.WHITE)
	log_box.scroll_active = false; root.add_child(log_box)
	chat_in = UI.input("Tap here to chat" if touch else "Press / or Enter to chat", false, 120); chat_in.custom_minimum_size.y = 34; chat_panel.add_child(chat_in); chat_in.position = Vector2(6, 150); chat_in.size = Vector2(418, 34)
	chat_in.add_theme_font_size_override("font_size", 15)
	chat_in.text_submitted.connect(func(t: String): chat_in.clear(); game.chat(t); if not touch: _chat())
	board.position.y = 52; root.add_child(board); board.set_anchors_and_offsets_preset(Control.PRESET_TOP_RIGHT); board.offset_top = 52; board.offset_left = -210 - safe_l; board.offset_right = -10 - safe_l; board.add_theme_constant_override("separation", 2); board.mouse_filter = Control.MOUSE_FILTER_IGNORE
	hot.add_theme_constant_override("separation", 5); hot.mouse_filter = Control.MOUSE_FILTER_IGNORE; root.add_child(hot)
	hot.set_anchors_and_offsets_preset(Control.PRESET_CENTER_BOTTOM); hot.grow_horizontal = Control.GROW_DIRECTION_BOTH; hot.offset_top = -74; hot.offset_bottom = -8
	koscreen.color = Color(0, .02, .05, .45); koscreen.mouse_filter = Control.MOUSE_FILTER_IGNORE; root.add_child(UI.full(koscreen)); koscreen.visible = false
	ko_a = _mid(koscreen, 36, 600, -30); ko_b = _mid(koscreen, 20, 400, 12)
	big_a = _mid(root, 34, 600, -120); big_b = _mid(root, 19, 400, -80)
	aim = _mid(root, 30, 600, 0); aim.text = "x"; aim.modulate = Color("#ff5a4c"); aim.visible = false
	fps = UI.label("", 14, Color.WHITE, 600); root.add_child(fps); fps.set_anchors_and_offsets_preset(Control.PRESET_BOTTOM_LEFT); fps.offset_top = -26; fps.offset_left = 10
	net = UI.label("Connecting to players..", 14, Color.WHITE, 600); root.add_child(net); net.set_anchors_and_offsets_preset(Control.PRESET_CENTER_TOP); net.grow_horizontal = Control.GROW_DIRECTION_BOTH; net.offset_top = 50
	get_viewport().size_changed.connect(_place); _place(); refresh(); health()

func _mid(p: Control, s: int, w: int, y: int) -> Label:
	var l := UI.label("", s, Color.WHITE, w); p.add_child(l); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.add_theme_color_override("font_outline_color", Color(0, 0, 0, .5)); l.add_theme_constant_override("outline_size", 6)
	l.set_anchors_and_offsets_preset(Control.PRESET_CENTER); l.grow_horizontal = Control.GROW_DIRECTION_BOTH; l.offset_top = y; l.offset_bottom = y; return l

func _place() -> void:
	var s := root.get_viewport_rect().size
	stick.position = Vector2(27 + safe_l, s.y - 97); jump.position = Vector2(s.x - 101 - safe_l, s.y - 97)

func set_online(ok: bool) -> void: net.visible = not ok
func typing() -> bool: return chat_in.has_focus() or menu != null

# ---- text
func _add(t: String) -> void:
	log_box.append_text(("\n" if log_box.get_parsed_text() != "" else "") + t); quiet = 0
	if log_box.get_paragraph_count() > 60: log_box.remove_paragraph(0)
func sys(t: String) -> void: _add(t.replace("[", "[lb]"))
func say(n: String, t: String) -> void:
	_add("[color=%s][lb]%s]:[/color] %s" % [["#ff8a80", "#c7a4ff", "#ffb277", "#8fc4ff", "#8be59a", "#ffe07a"][absi(hash(n)) % 6], n, t.replace("[", "[lb]")])

func big(a: String, b: String) -> void: big_a.text = a; big_b.text = b; big_t = 4
func ko(t: String) -> void: koscreen.visible = true; ko_a.text = t
func flash() -> void: hurt.color.a = .28
func mark() -> void:
	aim.visible = true; await get_tree().create_timer(.12).timeout; aim.visible = false

func health() -> void:
	if not is_node_ready(): return
	hpbar.size.x = 190 * clampf(game.hp / 100, 0, 1); hpbar.color = Color("#1be25f") if game.hp > 50 else Color("#f0a92c") if game.hp > 25 else Color("#e8402f")

func refresh() -> void:
	if not is_node_ready(): return
	if game.out <= 0: koscreen.visible = false
	var mine: int = game.stage + 1 if game.place.id == "obby" else game.score
	if stat_n: stat_n.text = str(mine)
	UI.clear(board); board.visible = show_board
	var rows := [[Api.me.name, mine]]
	for i in game.folk: rows.append([game.folk[i].name, game.folk[i].score])
	rows.sort_custom(func(a, b): return a[1] > b[1] if a[1] != b[1] else a[0] < b[0])
	for r in rows.slice(0, 12):
		var p := UI.panel(SHADE, Vector2(9, 4), false); p.mouse_filter = Control.MOUSE_FILTER_IGNORE; var h := UI.h(); p.add_child(h); h.mouse_filter = Control.MOUSE_FILTER_IGNORE
		h.add_child(UI.clip(UI.label(r[0], 14, Color.WHITE, 600 if r[0] == Api.me.name else 400)))
		if game.place.id != "town": h.add_child(UI.label(str(r[1]), 14, Color.WHITE))
		board.add_child(p)
	UI.clear(hot); taps = taps.filter(func(t): return is_instance_valid(t[0]) and not t[0].is_queued_for_deletion())
	for t in game.tools + ["Dances"]:
		var p := Panel.new(); p.custom_minimum_size = Vector2(62, 62); p.mouse_filter = Control.MOUSE_FILTER_IGNORE
		var on: bool = game.tool == t or (t == "Dances" and dances != null)
		var s := UI.box(Color(.12, .13, .15, .55)); s.set_border_width_all(4 if on else 0); s.border_color = UI.ACC; p.add_theme_stylebox_override("panel", s)
		var l := UI.icon(t, 46); p.add_child(l); l.position = Vector2(8, 8); hot.add_child(p)
		taps.append([p, _dances if t == "Dances" else game.pick.bind(t)])

func _paint() -> void:
	icons.menu.modulate = UI.ACC if menu else Color.WHITE; icons.chat.modulate = UI.ACC if chat_panel.visible else Color.WHITE
	icons.bag.modulate = UI.ACC if dances else Color.WHITE; icons.cam.modulate = UI.ACC if show_log else Color.WHITE

# ---- panels
func _chat() -> void:
	chat_panel.visible = not chat_panel.visible
	if chat_panel.visible: show_log = true; chat_in.grab_focus()
	else: chat_in.release_focus()
	log_box.scroll_active = chat_panel.visible; log_box.mouse_filter = Control.MOUSE_FILTER_PASS if chat_panel.visible else Control.MOUSE_FILTER_IGNORE; _paint()

func _dances() -> void:
	if dances: dances.queue_free(); dances = null
	else:
		var p := UI.panel(Color(.05, .06, .08, .8), Vector2(14, 12), false, 3); dances = p; p.mouse_filter = Control.MOUSE_FILTER_STOP; root.add_child(p)
		var v := UI.v(10); p.add_child(v); v.add_child(UI.label("Dances", 18, Color.WHITE, 600))
		var g := GridContainer.new(); g.columns = 4; g.add_theme_constant_override("h_separation", 6); g.add_theme_constant_override("v_separation", 6); v.add_child(g)
		for n in Avatar.DANCES:
			var b := UI.button(n, func(): game.dance = n; _dances(), Color(1, 1, 1, .12), Color.WHITE, 16, 60); b.custom_minimum_size.x = 116; g.add_child(b)
		p.set_anchors_and_offsets_preset(Control.PRESET_CENTER); p.grow_horizontal = Control.GROW_DIRECTION_BOTH; p.grow_vertical = Control.GROW_DIRECTION_BOTH
	refresh(); _paint()

func _menu() -> void:
	if menu: menu.queue_free(); menu = null
	else:
		if dances: _dances()
		if chat_panel.visible: _chat()
		_release(); menu = GameMenu.new(); menu.hud = self; root.add_child(menu); UI.full(menu); menu.offset_top = 44
	for c in [stick, jump]: c.visible = touch and menu == null
	hot.visible = menu == null; board.visible = menu == null; log_box.visible = menu == null and show_log; bar.color = Color("#1f1f1f") if menu else SHADE; _paint()

# ---- input
func _release() -> void: fingers.clear(); game.stick = Vector2.ZERO; game.want_jump = false; knob.position = Vector2(19, 19); _place()

func _tapped(p: Vector2) -> bool:
	for t in taps:
		if is_instance_valid(t[0]) and t[0].is_visible_in_tree() and t[0].get_global_rect().has_point(p): Cfg.sfx("click", .5); t[1].call(); return true
	return false

func _over(p: Vector2) -> bool:
	if menu: return true
	if chat_panel.visible and chat_panel.get_global_rect().has_point(p): return true
	return dances != null and dances.get_global_rect().has_point(p)

func _input(e: InputEvent) -> void:
	if e is InputEventScreenTouch:
		touch = true
		if not stick.visible and menu == null: stick.visible = true; jump.visible = true
		if e.pressed: _down(e.index, e.position)
		else: _up(e.index, e.position)
	elif e is InputEventScreenDrag: _drag(e.index, e.position, e.relative)
	elif e is InputEventMouseButton and e.device != InputEvent.DEVICE_ID_EMULATION:
		if e.button_index == MOUSE_BUTTON_LEFT and e.pressed:
			if _over(e.position) and e.position.y > 44: return
			if chat_in.has_focus(): chat_in.release_focus()
			if not _tapped(e.position) and menu == null and e.position.y > 44: game.use(e.position)
		elif e.button_index == MOUSE_BUTTON_RIGHT and menu == null: Input.mouse_mode = Input.MOUSE_MODE_CAPTURED if e.pressed else Input.MOUSE_MODE_VISIBLE
		elif e.pressed and not _over(e.position) and e.button_index in [MOUSE_BUTTON_WHEEL_UP, MOUSE_BUTTON_WHEEL_DOWN]: _zoom(.9 if e.button_index == MOUSE_BUTTON_WHEEL_UP else 1.1)
	elif e is InputEventMouseMotion and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED: _look(e.relative)
	elif e is InputEventKey and e.pressed and not e.echo:
		if e.keycode == KEY_ESCAPE:
			if chat_in.has_focus(): _chat()
			else: _menu()
			get_viewport().set_input_as_handled()
		elif typing(): return
		elif e.keycode in [KEY_SLASH, KEY_ENTER] or e.physical_keycode == KEY_SLASH:
			if not chat_panel.visible: _chat()
			else: chat_in.grab_focus()
			get_viewport().set_input_as_handled()
		elif e.keycode >= KEY_1 and e.keycode <= KEY_4:
			var i: int = e.keycode - KEY_1; var l: Array = game.tools + ["Dances"]
			if i < l.size():
				if l[i] == "Dances": _dances()
				else: game.pick(l[i])

func _down(i: int, p: Vector2) -> void:
	if _over(p) and p.y > 44: return
	if chat_in.has_focus(): chat_in.release_focus(); DisplayServer.virtual_keyboard_hide()
	if _tapped(p) or menu or p.y < 44: return
	var s := root.get_viewport_rect().size
	if jump.get_global_rect().grow(14).has_point(p): fingers[i] = {"kind": "jump"}; game.want_jump = true; jump.modulate = Color(1.4, 1.4, 1.4); return
	var follow: bool = Cfg.d.move == "Follow finger"
	var has := false
	for f in fingers.values(): if f.kind == "stick": has = true
	if not has and (stick.get_global_rect().grow(40).has_point(p) or (follow and p.x < s.x * .4 and p.y > s.y * .35)):
		if follow: stick.position = p - Vector2(37, 37)
		fingers[i] = {"kind": "stick"}; _drag(i, p, Vector2.ZERO); return
	fingers[i] = {"kind": "look", "at": p, "moved": 0.0, "time": Time.get_ticks_msec()}

func _drag(i: int, p: Vector2, r: Vector2) -> void:
	if not fingers.has(i): return
	var f: Dictionary = fingers[i]
	if f.kind == "stick":
		var o := (p - stick.position - Vector2(37, 37)) / 37; o = o.limit_length(1); knob.position = Vector2(19, 19) + o * 26
		game.stick = o if o.length() > .18 else Vector2.ZERO
	elif f.kind == "look":
		f.moved += r.length(); var other = null
		for k in fingers: if k != i and fingers[k].kind == "look": other = fingers[k]
		if other:
			var a: float = f.at.distance_to(other.at); var b: float = p.distance_to(other.at); other.moved = 99
			if a > 10 and b > 10: _zoom(a / b)
		elif f.moved > 8: _look(r * 1.5)
		f.at = p

func _up(i: int, p: Vector2) -> void:
	if not fingers.has(i): return
	var f: Dictionary = fingers[i]; fingers.erase(i)
	match f.kind:
		"stick": game.stick = Vector2.ZERO; knob.position = Vector2(19, 19); _place()
		"jump": game.want_jump = false; jump.modulate = Color.WHITE
		"look": if f.moved < 14 and Time.get_ticks_msec() - f.time < 500: game.use(p)

func _look(r: Vector2) -> void: game.yaw -= r.x * .0052; game.pitch = clampf(game.pitch - r.y * .0045, -1.4, 1.2)
func _zoom(k: float) -> void: game.dist = clampf(game.dist * k, 5, 45)

func tick(dt: float) -> void:
	hurt.color.a = maxf(0, hurt.color.a - dt); big_t -= dt; quiet += dt
	for l in [big_a, big_b]: l.modulate.a = clampf(big_t * 2, 0, 1)
	log_box.modulate.a = 1.0 if chat_panel.visible else clampf(12 - quiet, 0, 1); log_box.visible = show_log and menu == null
	if koscreen.visible: ko_b.text = "Respawning in %d" % ceili(game.out)
	fps.visible = Cfg.d.fps
	if fps.visible: fps.text = "%d fps" % Engine.get_frames_per_second()

func back() -> void: # the android back button
	if chat_panel.visible: _chat()
	elif dances: _dances()
	else: _menu()
