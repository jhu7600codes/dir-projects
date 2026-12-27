class_name Book
extends Control
## the book itself: holds the pages, turns them, and owns the things pages share.

var stage := Stage.new()
var offline := OfflineTeller.new()
var online := OnlineTeller.new()

## the story that is open right now
var story := {}
var story_id := ""
var voices: Array = []
var voice_problem := ""
var from_surprise := false

var _pages: Array[Page] = []
var _safe := MarginContainer.new()
var _turning := false
var _picker: Control


func _ready() -> void:
	randomize()
	var cover := ColorRect.new()
	cover.color = Look.NIGHT
	cover.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(cover)
	_safe.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(_safe)
	add_child(stage)
	add_child(online)
	get_viewport().size_changed.connect(_fit)
	_fit()
	open(HomePage.new())


## keeps clear of the status bar, the camera hole and the keyboard
func _fit(keyboard := 0.0) -> void:
	var window := Vector2(DisplayServer.window_get_size())
	var k := size.x / maxf(1.0, window.x)
	var top := 0.0
	var bottom := 0.0
	if OS.has_feature("mobile"):
		var free := DisplayServer.get_display_safe_area()
		top = maxf(0.0, free.position.y * k)
		bottom = maxf(0.0, (window.y - free.end.y) * k)
	_safe.add_theme_constant_override("margin_top", int(top) + 8)
	_safe.add_theme_constant_override("margin_bottom", int(maxf(bottom, keyboard * k)) + 8)
	_safe.add_theme_constant_override("margin_left", 8)
	_safe.add_theme_constant_override("margin_right", 8)


var _keyboard := 0

func _process(_dt: float) -> void:
	if not DisplayServer.has_feature(DisplayServer.FEATURE_VIRTUAL_KEYBOARD):
		return
	var now := DisplayServer.virtual_keyboard_get_height()
	if now != _keyboard:
		_keyboard = now
		_fit(now)
		_show_focused.call_deferred()


func _show_focused() -> void:
	await get_tree().process_frame
	var c := get_viewport().gui_get_focus_owner()
	var p: Node = c
	while p and not p is ScrollContainer:
		p = p.get_parent()
	if p:
		(p as ScrollContainer).ensure_control_visible(c)


func _notification(what: int) -> void:
	if what == NOTIFICATION_WM_GO_BACK_REQUEST:
		back()


func _unhandled_input(event: InputEvent) -> void:
	if event.is_action_pressed("ui_cancel"):
		back()


func page() -> Page:
	return _pages[-1] if _pages else null


func open(p: Page) -> void:
	if _turning:
		p.free()
		return
	var old := page()
	_pages.append(p)
	_turn(old, p, true)


## swaps the open page for another one, so "back" skips the old one
func swap(p: Page) -> void:
	var old := page()
	_pages.pop_back()
	_pages.append(p)
	_turn(old, p, true, true)


func back() -> void:
	if _picker:
		close_picker()
		return
	if _turning or not page().may_leave():
		return
	if _pages.size() == 1:
		get_tree().quit()
		return
	var old: Page = _pages.pop_back()
	_turn(old, page(), false, true)


func home() -> void:
	while _pages.size() > 2:
		var p: Page = _pages[-2]
		_pages.remove_at(_pages.size() - 2)
		p.queue_free()
	back()


## the old page folds away to the left (or comes back from there)
func _turn(old: Page, new: Page, ahead: bool, drop_old := false) -> void:
	_turning = true
	if old:
		old.closing()
		Store.noise("page", 0.35)
	new.book = self
	if new.get_parent() == null:
		_safe.add_child(new)
	new.visible = true
	new.opening()
	if old:
		var moving := old if ahead else new
		_safe.move_child(moving, -1)
		await get_tree().process_frame
		moving.pivot_offset = Vector2(0, moving.size.y / 2)
		var t := create_tween().set_trans(Tween.TRANS_SINE)
		if ahead:
			t.tween_property(moving, "scale:x", 0.0, 0.26).set_ease(Tween.EASE_IN)
		else:
			moving.scale.x = 0.0
			t.tween_property(moving, "scale:x", 1.0, 0.26).set_ease(Tween.EASE_OUT)
		await t.finished
		old.visible = false
		old.scale.x = 1.0
		if drop_old:
			old.queue_free()
	_turning = false
	new.opened()


# --- choosing from a list ---------------------------------------------------------------------

## options: {id: label}. calls done(id)
func pick(title: String, options: Dictionary, current: String, done: Callable) -> void:
	close_picker()
	var shade := ColorRect.new()
	shade.color = Color(Look.NIGHT, 0.72)
	shade.set_anchors_preset(Control.PRESET_FULL_RECT)
	shade.gui_input.connect(func(e: InputEvent) -> void:
		if e is InputEventMouseButton and not e.pressed:
			close_picker())
	add_child(shade)
	_picker = shade
	var sheet := PanelContainer.new()
	sheet.add_theme_stylebox_override("panel", Page.paper())
	sheet.set_anchors_preset(Control.PRESET_FULL_RECT)
	sheet.offset_left = 50
	sheet.offset_right = -50
	var wish := mini(options.size() * 100 + 230, int(size.y) - 260)
	sheet.offset_top = (size.y - wish) / 2
	sheet.offset_bottom = -(size.y - wish) / 2
	shade.add_child(sheet)
	var all := VBoxContainer.new()
	all.add_theme_constant_override("separation", 16)
	sheet.add_child(all)
	var head := Look.label(title, 46, true)
	head.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	all.add_child(head)
	var scroll := ScrollContainer.new()
	scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	scroll.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	scroll.scroll_deadzone = 14
	all.add_child(scroll)
	var list := VBoxContainer.new()
	list.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	list.add_theme_constant_override("separation", 10)
	scroll.add_child(list)
	for id: String in options:
		var b := Look.button(options[id], func() -> void:
			close_picker()
			done.call(id), 36, id == current)
		list.add_child(b)


func close_picker() -> void:
	if _picker:
		_picker.queue_free()
		_picker = null


func ask(question: String, yes: String, done: Callable) -> void:
	pick(question, {"yes": yes, "no": "no, keep it"}, "", func(id: String) -> void:
		if id == "yes":
			done.call())
