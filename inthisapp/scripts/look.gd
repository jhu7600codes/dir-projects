class_name Look
## colours, fonts and paper widgets of the storybook

const INK := Color("2b1d1a")
const PAPER := Color("e9d9b6")
const RED := Color("8c2b22")
const FADED := Color("6e5a48")
const NIGHT := Color("211714")

static var _fonts := {}


static func title_font() -> Font:
	return _font("Underdog-Regular")


static func body_font() -> Font:
	return _font("IMFellEnglish")


## kurale steps in for letters the old english types never had, like cyrillic
static func _font(file: String) -> Font:
	if not _fonts.has(file):
		var f := FontVariation.new()
		f.base_font = load("res://assets/fonts/%s.ttf" % file)
		f.fallbacks = [load("res://assets/fonts/Kurale.ttf")]
		_fonts[file] = f
	return _fonts[file]


static func label(text: String, size: int, title := false, color := INK) -> Label:
	var l := Label.new()
	l.text = text
	l.add_theme_font_override("font", title_font() if title else body_font())
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", color)
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return l


static func note(text: String, size := 32, color := FADED) -> Label:
	var l := label(text, size, false, color)
	l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	return l


static func box(name: String, margin := 22) -> StyleBoxTexture:
	var s := StyleBoxTexture.new()
	s.texture = load("res://assets/art/%s.png" % name)
	s.set_texture_margin_all(28)
	s.content_margin_left = margin
	s.content_margin_right = margin
	s.content_margin_top = margin * 0.65
	s.content_margin_bottom = margin * 0.65
	return s


static func button(text: String, action: Callable, size := 40, red := false) -> Button:
	var b := Button.new()
	b.text = text
	b.add_theme_font_override("font", title_font())
	b.add_theme_font_size_override("font_size", size)
	var up := "box_red" if red else "box"
	var down := "box_red_down" if red else "box_down"
	b.add_theme_stylebox_override("normal", box(up))
	b.add_theme_stylebox_override("hover", box(up))
	b.add_theme_stylebox_override("pressed", box(down))
	b.add_theme_stylebox_override("hover_pressed", box(down))
	b.add_theme_stylebox_override("disabled", box("box_field"))
	b.add_theme_stylebox_override("focus", StyleBoxEmpty.new())
	var front := PAPER if red else INK
	for c in ["font_color", "font_hover_color", "font_focus_color", "icon_normal_color", "icon_hover_color", "icon_focus_color"]:
		b.add_theme_color_override(c, front)
	for c in ["font_pressed_color", "font_hover_pressed_color", "icon_pressed_color", "icon_hover_pressed_color"]:
		b.add_theme_color_override(c, PAPER)
	b.add_theme_color_override("font_disabled_color", Color(FADED, 0.6))
	b.mouse_filter = Control.MOUSE_FILTER_PASS
	b.custom_minimum_size = Vector2(0, 92)
	b.pressed.connect(func() -> void:
		Store.noise("tap")
		action.call())
	return b


static func icon_button(icon: String, hint: String, action: Callable, red := false) -> Button:
	var b := button("", action, 40, red)
	b.icon = load("res://assets/art/icon_%s.png" % icon)
	if red:
		# the icons are drawn in dark ink, so tinting cannot make them light. invert instead
		b.icon = _light(icon)
	b.expand_icon = true
	b.icon_alignment = HORIZONTAL_ALIGNMENT_CENTER
	b.tooltip_text = hint
	b.accessibility_name = hint
	b.custom_minimum_size = Vector2(92, 92)
	for c in ["icon_normal_color", "icon_hover_color", "icon_focus_color", "icon_pressed_color", "icon_hover_pressed_color"]:
		b.add_theme_color_override(c, Color.WHITE)
	return b


static func _light(icon: String) -> Texture2D:
	var image: Image = load("res://assets/art/icon_%s.png" % icon).get_image()
	if image.is_compressed():
		image.decompress()
	image.convert(Image.FORMAT_RGBA8)
	var bytes := image.get_data()
	for i in range(0, bytes.size(), 4):
		bytes[i] = 245
		bytes[i + 1] = 233
		bytes[i + 2] = 205
	return ImageTexture.create_from_image(Image.create_from_data(image.get_width(), image.get_height(), false, Image.FORMAT_RGBA8, bytes))


static func _dress_field(c: Control, size: int) -> void:
	c.add_theme_font_override("font", body_font())
	c.add_theme_font_size_override("font_size", size)
	c.add_theme_color_override("font_color", INK)
	c.add_theme_color_override("font_placeholder_color", Color(FADED, 0.75))
	c.add_theme_color_override("caret_color", RED)
	c.add_theme_color_override("selection_color", Color(RED, 0.35))
	c.add_theme_stylebox_override("normal", box("box_field"))
	c.add_theme_stylebox_override("focus", box("box_field"))
	c.add_theme_constant_override("caret_width", 3)


static func field(text: String, hint: String, secret := false) -> LineEdit:
	var f := LineEdit.new()
	f.text = text
	f.placeholder_text = hint
	f.secret = secret
	f.mouse_filter = Control.MOUSE_FILTER_PASS
	f.custom_minimum_size = Vector2(0, 88)
	_dress_field(f, 36)
	return f


static func area(text: String, hint: String, height: int) -> TextEdit:
	var f := TextEdit.new()
	f.text = text
	f.placeholder_text = hint
	f.wrap_mode = TextEdit.LINE_WRAPPING_BOUNDARY
	f.custom_minimum_size = Vector2(0, height)
	f.scroll_fit_content_height = false
	_dress_field(f, 40)
	return f


static func picture(name: String, wide: float) -> TextureRect:
	var t := TextureRect.new()
	t.texture = load("res://assets/art/%s.png" % name)
	t.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	t.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	t.custom_minimum_size = Vector2(wide, wide * t.texture.get_height() / t.texture.get_width())
	t.size_flags_horizontal = Control.SIZE_SHRINK_CENTER
	t.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return t


static func row(children: Array, gap := 14) -> HBoxContainer:
	var h := HBoxContainer.new()
	h.add_theme_constant_override("separation", gap)
	for c: Control in children:
		h.add_child(c)
	return h


static func grow(c: Control) -> Control:
	c.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	if c is Button:
		# long words may shrink here, the row decides the width
		c.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
	return c


static func space(height: int) -> Control:
	var c := Control.new()
	c.custom_minimum_size = Vector2(0, height)
	c.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return c
