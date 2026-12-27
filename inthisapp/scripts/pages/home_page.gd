class_name HomePage
extends Page

var _seal: TextureButton
var _t := 0.0
var _eye: TextureRect


func _init() -> void:
	super()
	_eye = Look.picture("eye", 96)
	_eye.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_eye.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	var top := Look.row([
		Look.button("old tales", func() -> void: book.open(ShelfPage.new()), 32), _eye,
		Look.button("settings", func() -> void: book.open(SettingsPage.new()), 32),
	])
	body.add_child(top)
	body.add_child(_stretch(0.5))
	# the note about a crash needs the room of the moon and the snail
	if Diary.notice.is_empty():
		body.add_child(Look.picture("moon", 330))
	var name_label := Look.label("in this app", 104, true)
	name_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	body.add_child(name_label)
	var under := Look.label("every place has one rule it never talks about", 33, false, Look.FADED)
	under.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	body.add_child(under)
	body.add_child(_stretch(0.5))
	_seal = TextureButton.new()
	_seal.texture_normal = load("res://assets/art/seal.png")
	_seal.size_flags_horizontal = Control.SIZE_SHRINK_CENTER
	_seal.pivot_offset = Vector2(230, 230)
	_seal.accessibility_name = "surprise me"
	_seal.pressed.connect(_surprise)
	_seal.button_down.connect(func() -> void: _seal.scale = Vector2.ONE * 0.95)
	_seal.button_up.connect(func() -> void: _seal.scale = Vector2.ONE)
	body.add_child(_seal)
	var words := Look.label("surprise\nme", 72, true, Color("f0c9a0"))
	words.set_anchors_preset(Control.PRESET_FULL_RECT)
	words.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	words.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	words.add_theme_constant_override("line_spacing", -14)
	words.add_theme_color_override("font_shadow_color", Color("4a120e"))
	words.add_theme_constant_override("shadow_offset_y", 4)
	words.rotation = -0.05
	words.pivot_offset = Vector2(230, 230)
	_seal.add_child(words)
	body.add_child(_stretch(0.4))
	if Diary.notice:
		var fell := Look.note(Diary.notice, 30)
		fell.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		body.add_child(fell)
		body.add_child(Look.button("show what happened", func() -> void: book.open(CrashPage.new()), 32))
	body.add_child(Look.button("i have my own idea", func() -> void: book.open(IdeaPage.new()), 46))
	if Diary.notice.is_empty():
		body.add_child(Look.picture("snail", 120))


func _stretch(part: float) -> Control:
	var c := Look.space(0)
	c.size_flags_vertical = Control.SIZE_EXPAND_FILL
	c.size_flags_stretch_ratio = part
	return c


func _process(dt: float) -> void:
	_t += dt
	if visible:
		_seal.rotation = sin(_t * 0.8) * 0.025
		# the eye blinks when you are not looking
		var blink := fmod(_t, 5.3)
		_eye.pivot_offset = _eye.size / 2
		_eye.scale.y = 0.12 if blink < 0.13 else 1.0


func _surprise() -> void:
	Store.noise("tap")
	book.from_surprise = true
	book.story_id = ""
	book.open(InkPage.new())
