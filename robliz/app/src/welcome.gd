class_name Welcome
extends Control
# the purple screen: words slide in, log in and sign up happen right here, then they slide out
signal done
var word := UI.label("Welcome to", 36, Color.WHITE, 300)
var logo := UI.pic(load("res://assets/logo.png"))
var holder := Control.new() # keeps panels in the middle column
var choices := UI.v(12)
var form := UI.v(12)
var err: Label
var title: Label
var fields := {}
var go: Button
var swap: Button
var note: Label
var mode := ""
var where := "off" # off, mid, top, out
var busy := false
var tw: Tween

func _ready() -> void:
	theme = UI.theme(); clip_contents = true
	add_child(UI.full(Tris.new())); add_child(word); add_child(logo); word.size = word.get_combined_minimum_size()
	add_child(UI.full(holder)); holder.mouse_filter = MOUSE_FILTER_IGNORE; holder.add_child(choices); holder.add_child(form)
	choices.add_child(UI.button("Log In", open.bind("in"), Color.WHITE, UI.INK, 19, 52)); choices.add_child(UI.button("Sign Up", open.bind("up"), UI.GREEN, Color.WHITE, 19, 52)); choices.add_child(UI.button("Play as Guest", _guest, Color.TRANSPARENT, Color.WHITE, 17, 48))
	var top := UI.h(4); top.add_child(UI.icon_button("back", close, 26, Color.WHITE, 6)); title = UI.label("", 26, Color.WHITE, 300); top.add_child(title); form.add_child(top)
	for f in [["name", "Username", 16], ["pass", "Password", 72], ["again", "Repeat password", 72]]:
		fields[f[0]] = UI.input(f[1], f[0] != "name", f[2]); form.add_child(fields[f[0]]); fields[f[0]].text_submitted.connect(func(_t): _next(f[0]))
	note = UI.para("No email needed, so a lost password can't be reset. Don't use your real name.", 14, Color(1, 1, 1, .85)); form.add_child(note)
	err = UI.para("", 15, Color("#ffd0ca")); form.add_child(err)
	go = UI.button("", _submit, UI.GREEN, Color.WHITE, 19, 52); form.add_child(go)
	swap = UI.button("", func(): _swap(), Color.TRANSPARENT, Color.WHITE, 16, 44); form.add_child(swap)
	for p in [choices, form]: p.visible = false
	resized.connect(_layout); _layout()

func _spots() -> Dictionary:
	var w := minf(size.x - 48, 340); var x := (size.x - w) / 2; var lh := w * 577 / 1801; var kb := _kb()
	var mid := size.y * .31; var top := maxf(18, size.y * .1 - kb * .2)
	var y := top if where == "top" else mid
	if kb > 0 and where == "top": y = -lh - 60 # make room for the keyboard
	return {"w": w, "x": x, "lh": lh, "word": Vector2(x, y), "logo": Vector2(x, y + 46), "ch": Vector2(x, minf(size.y * .66, size.y - 190)), "fo": Vector2(x, 14.0 if kb > 0 else y + lh + 74)}

func _kb() -> float: return DisplayServer.virtual_keyboard_get_height() * size.y / maxf(1, DisplayServer.window_get_size().y) if OS.has_feature("mobile") else 0.0

func _layout() -> void:
	var s := _spots(); logo.size = Vector2(s.w, s.lh)
	for p in [choices, form]: p.size.x = s.w
	if tw and tw.is_running(): return
	word.position = Vector2(-word.size.x - 30, s.word.y) if where == "off" else Vector2(size.x + 30, s.word.y) if where == "out" else s.word
	logo.position = Vector2(size.x + 30, s.logo.y) if where == "off" else Vector2(-s.w - 30, s.logo.y) if where == "out" else s.logo
	choices.position = s.ch if mode == "" else Vector2(-s.w - 40, s.ch.y); form.position = s.fo if mode else Vector2(size.x + 40, s.fo.y)

var _k := 0.0
func _process(_dt: float) -> void:
	var k := _kb()
	if k != _k:
		_k = k; if where == "top": _slide(.22)

func _tween() -> Tween:
	if tw: tw.kill()
	tw = create_tween().set_parallel().set_trans(Tween.TRANS_CUBIC).set_ease(Tween.EASE_OUT); return tw

func _slide(t := .5) -> void:
	var s := _spots(); var a := _tween(); choices.visible = true; form.visible = true
	a.tween_property(word, "position", s.word, t); a.tween_property(logo, "position", s.logo, t)
	a.tween_property(choices, "position", s.ch if mode == "" else Vector2(-s.w - 40, s.ch.y), t); a.tween_property(form, "position", s.fo if mode else Vector2(size.x + 40, s.fo.y), t)
	a.tween_property(choices, "modulate:a", 0.0 if mode else 1.0, t * .8); a.tween_property(form, "modulate:a", 1.0 if mode else 0.0, t * .8)

# welcome from the left, logo from the right
func enter() -> void:
	where = "off"; mode = ""; choices.visible = false; form.visible = false; _layout(); where = "mid"
	var s := _spots(); var a := _tween()
	a.tween_property(word, "position", s.word, .85); a.tween_property(logo, "position", s.logo, .85); await a.finished

func ask() -> void: # logged out: the buttons come up
	choices.visible = true; mode = ""; var s := _spots(); choices.modulate.a = 0; choices.position = s.ch + Vector2(0, 50); form.position.x = size.x + 40; form.modulate.a = 0
	var a := _tween(); a.tween_property(choices, "position", s.ch, .45); a.tween_property(choices, "modulate:a", 1.0, .45)

func leave() -> void: # logged in: both keep going the same way
	where = "out"; var a := _tween(); a.set_ease(Tween.EASE_IN); var lw := logo.size.x
	a.tween_property(word, "position:x", size.x + 30, .5); a.tween_property(logo, "position:x", -lw - 30, .5)
	for p in [choices, form]: a.tween_property(p, "modulate:a", 0.0, .25)
	await a.finished; done.emit()

func open(m: String) -> void:
	if busy: return
	mode = m; where = "top"; _words(); _slide()

func _words() -> void:
	var up := mode == "up"; err.text = ""; title.text = "Sign Up" if up else "Log In"; go.text = title.text; fields.again.visible = up; note.visible = up
	swap.text = "I already have an account" if up else "Make a new account"; fields.pass.text = ""; fields.again.text = ""; form.size.y = 0

func _swap() -> void:
	if busy: return
	var a := create_tween(); a.tween_property(form, "modulate:a", 0.0, .13); a.tween_callback(func(): mode = "in" if mode == "up" else "up"; _words()); a.tween_property(form, "modulate:a", 1.0, .18)

func close() -> void:
	if busy: return
	mode = ""; where = "mid"; get_viewport().gui_release_focus(); DisplayServer.virtual_keyboard_hide(); _slide()

func back() -> bool:
	if mode: close(); return true
	return false

func _next(f: String) -> void:
	if f == "name": fields.pass.grab_focus()
	elif f == "pass" and mode == "up": fields.again.grab_focus()
	else: _submit()

func _submit() -> void:
	if busy: return
	if mode == "up" and fields.pass.text != fields.again.text: err.text = "The passwords don't match."; return
	_wait(true); var r := await Api.raw("signup" if mode == "up" else "login", {"p_name": fields.name.text.strip_edges(), "p_pass": fields.pass.text}); _finish(r)

func _guest() -> void:
	if busy: return
	_wait(true); _finish(await Api.raw("guest", {}))

func _wait(b: bool) -> void:
	busy = b; go.disabled = b; for c in choices.get_children(): c.disabled = b
	go.text = "Wait.." if b else title.text

func _finish(r: Dictionary) -> void:
	if r.ok:
		Cfg.put("token", r.data.token); r = await Api.load_me()
	_wait(false)
	if not r.ok:
		if mode: err.text = r.error
		else: get_tree().call_group("shell", "toast", r.error)
		return
	fields.pass.text = ""; fields.again.text = ""; get_viewport().gui_release_focus(); DisplayServer.virtual_keyboard_hide(); leave()
