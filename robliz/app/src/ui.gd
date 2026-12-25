class_name UI
# small helpers so every screen looks the same
const BAR := Color("#5e19b0")
const BG := Color("#7a35d0")
const ACC := Color("#a06bff")
const GREEN := Color("#02a551")
const PAGE := Color("#e3e3e3")
const INK := Color("#222222")
const GREY := Color("#808080")
const GOLD := Color("#a06e00")
const IC := {
	"home": '<path d="M3 11 12 3l9 8M5 10v11h5v-6h4v6h5V10"/>',
	"games": '<rect x="2" y="7" width="20" height="11" rx="4"/><path d="M7 10v5M4.5 12.5h5"/><circle cx="15.5" cy="14" r=".8"/><circle cx="18" cy="11" r=".8"/>',
	"friends": '<circle cx="9" cy="8" r="4"/><path d="M2 21c0-5 3-7 7-7s7 2 7 7zM15 4.5a4 4 0 0 1 0 7M18 14.5c3 1 4 3 4 6.5"/>',
	"chat": '<path d="M3 4h18v13h-8l-5 4v-4H3z"/><path d="M8 10.5h.1M12 10.5h.1M16 10.5h.1"/>',
	"more": '<path d="M4 12h.1M12 12h.1M20 12h.1" stroke-width="5"/>',
	"search": '<circle cx="10" cy="10" r="7"/><path d="m15.5 15.5 6 6"/>',
	"coin": '<circle cx="12" cy="12" r="10"/><path d="M13.5 5.5 8 13h4l-1.5 5.5L16 11h-4z" fill="#fff"/>',
	"bag": '<path d="M5 9a7 6 0 0 1 14 0v12H5zM5 13h14M9 13v3M15 13v3M9.5 4V2h5v2"/>',
	"menu": '<path d="M3 5h18M3 12h18M3 19h18"/>',
	"jump": '<g stroke="none"><g fill="#8d9298"><rect x="8.700" y="1.500" width="6.600" height="5.500" rx="1.500"/><path d="M7.500 8h9v7.500h-9z"/><path d="M3 2h3.900v9H3zM17.100 2H21v9h-3.900z"/><path d="M7.500 16h4.200v6H7.500zM12.300 16h4.200v6h-4.200z"/></g></g>',
	"home_on": '<path d="M3 11 12 3l9 8h-2v10h-5v-6h-4v6H5V11z" fill="#fff"/>',
	"Slingshot": '<g stroke-width="2.600"><path d="M12 22v-8" stroke="#3b3f9e" stroke-width="3.400"/><path d="M12 14c-4 0-5-3-5-7M12 14c4 0 5-3 5-7" stroke="#f2c516"/><path d="M7 6.500 4 9l13-2.500" stroke="#c22f28" stroke-width="1"/></g><circle cx="4.500" cy="9" r="2.600" fill="#e0343c" stroke="none"/>',
	"Sword": '<path d="M20.500 3.500 9 15" stroke="#d5dbe2" stroke-width="3"/><path d="M20.500 3.500 9 15" stroke="#fff" stroke-width=".8"/><path d="m5.500 12.500 6 6" stroke="#e0b23a" stroke-width="2.200"/><path d="m7.500 16.500-4 4" stroke="#7a4a2a" stroke-width="2.600"/>',
	"Balloon": '<ellipse cx="12" cy="8" rx="5.500" ry="6.500" fill="#2f9e44" stroke="none"/><path d="M9.500 5.500c.5-1.500 1.500-2 2.500-2" stroke="#9be0a8" stroke-width="1.200"/><path d="M12 15c1 2-1 4 0 7" stroke="#ddd" stroke-width=".9"/>',
	"Spring": '<path d="M6 20h12M6 16.500l12 2M6 13l12 2M6 9.500l12 2M6 6h12" stroke="#c9ccd4" stroke-width="2"/>',
	"Dances": '<circle cx="12" cy="4.500" r="2.600" fill="#fff" stroke="none"/><path d="M12 8v6M12 9.500 6.500 6M12 9.500l6-1.500M12 14l-4 3 1 5M12 14l4.500 2.500L16 21.500" stroke-width="2.600"/>',
	"gear": '<path d="M10 2h4l.6 3 2 1.200 2.900-1 2 3.500-2.300 2v2.600l2.300 2-2 3.500-2.900-1-2 1.200-.6 3h-4l-.6-3-2-1.200-2.900 1-2-3.500 2.300-2v-2.600l-2.300-2 2-3.500 2.900 1 2-1.200z"/><circle cx="12" cy="12" r="3.200"/>',
	"cart": '<path d="M2 4h3l3 11h10l3-8H6"/><circle cx="9" cy="19" r="1.500"/><circle cx="17" cy="19" r="1.500"/>',
	"user": '<circle cx="12" cy="8" r="4.500"/><path d="M4 21c0-5 4-7 8-7s8 2 8 7z"/>',
	"pen": '<path d="M4 20v-6L15 3l6 6-11 11zM12 6l6 6"/>',
	"mail": '<path d="M3 5h18v14H3zM3 6l9 7 9-7"/>',
	"help": '<circle cx="12" cy="12" r="10"/><path d="M9 9.500a3 3 0 1 1 4 3c-1 .5-1 1-1 2M12 17.500h.1"/>',
	"out": '<path d="M11 3H4v18h7M9 12h12M16 7l5 5-5 5"/>',
	"send": '<path d="M3 11 21 3l-7 18-3-8z"/>',
	"back": '<path d="M15 4l-8 8 8 8"/>',
	"next": '<path d="M9 4l8 8-8 8"/>',
	"x": '<path d="M4 4l16 16M20 4 4 20"/>',
	"flag": '<path d="M5 22V3h14l-4 5 4 5H5"/>',
	"cam": '<path d="M3 4h18v13h-8l-5 4v-4H3z"/><path d="M7 11.500c2-4 8-4 10 0"/>',
	"up": '<path d="M7 11v10H3V11zM7 11l5-9c2 0 3 1 3 3l-1 4h6l-2 12H7"/>',
	"down": '<path d="M7 13V3H3v10zM7 13l5 9c2 0 3-1 3-3l-1-4h6L18 3H7"/>',
}
static var _ic := {}
static var _f := {}

static func font(w := 400) -> Font:
	if not _f.has(w):
		var f: FontFile = load("res://fonts/latin-%d.woff2" % w).duplicate()
		f.fallbacks = [load("res://fonts/latin-ext-%d.woff2" % w), load("res://fonts/cyrillic-%d.woff2" % w)]
		_f[w] = f
	return _f[w]

static func theme() -> Theme:
	var t := Theme.new()
	t.default_font = font(400); t.default_font_size = 16
	t.set_color("font_color", "Label", INK)
	t.set_stylebox("focus", "Button", StyleBoxEmpty.new())
	t.set_stylebox("scroll", "VScrollBar", StyleBoxEmpty.new())
	t.set_stylebox("grabber", "VScrollBar", box(Color(0, 0, 0, .18), 2))
	return t

static func svg(name: String) -> Texture2D:
	if not _ic.has(name):
		var im := Image.new()
		im.load_svg_from_string('<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2" stroke-linejoin="round" stroke-linecap="round">' + IC[name] + '</svg>', 6.0)
		im.generate_mipmaps()
		_ic[name] = ImageTexture.create_from_image(im)
	return _ic[name]

static func icon(name: String, size := 26, c := Color.WHITE) -> TextureRect:
	var r := pic(svg(name), Vector2(size, size))
	r.modulate = c
	return r

static func pic(t: Texture2D, size := Vector2.ZERO, cover := false) -> TextureRect:
	var r := TextureRect.new()
	r.texture = t; r.custom_minimum_size = size
	r.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	r.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_COVERED if cover else TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	r.texture_filter = CanvasItem.TEXTURE_FILTER_LINEAR_WITH_MIPMAPS
	r.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return r

static func box(c: Color, r := 0, pad := Vector2.ZERO, shadow := false) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = c; s.set_corner_radius_all(r)
	s.content_margin_left = pad.x; s.content_margin_right = pad.x
	s.content_margin_top = pad.y; s.content_margin_bottom = pad.y
	if shadow: s.shadow_color = Color(0, 0, 0, .13); s.shadow_size = 3; s.shadow_offset = Vector2(0, 1)
	return s

static func label(t: String, size := 16, c := INK, w := 400) -> Label:
	var l := Label.new()
	l.text = t
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", c)
	l.add_theme_font_override("font", font(w))
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return l

static func para(t: String, size := 16, c := INK) -> Label:
	var l := label(t, size, c)
	l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	return l

static func clip(l: Label) -> Label:
	l.clip_text = true; l.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
	l.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	return l

static func h2(t: String) -> Label:
	return label(t, 24, INK, 300)

static func button(t: String, cb: Callable, bg := GREEN, fg := Color.WHITE, size := 18, h := 50, rad := 3) -> Button:
	var b := Button.new()
	b.text = t; b.custom_minimum_size.y = h
	b.add_theme_font_size_override("font_size", size)
	for k in ["font_color", "font_hover_color", "font_pressed_color", "font_focus_color", "font_hover_pressed_color"]: b.add_theme_color_override(k, fg)
	b.add_theme_color_override("font_disabled_color", Color.WHITE)
	b.add_theme_stylebox_override("normal", box(bg, rad, Vector2(14, 4)))
	b.add_theme_stylebox_override("hover", box(bg.lightened(.06) if bg.a > 0 else Color(1, 1, 1, .08), rad, Vector2(14, 4)))
	b.add_theme_stylebox_override("pressed", box(bg.darkened(.15) if bg.a > 0 else Color(0, 0, 0, .12), rad, Vector2(14, 4)))
	b.add_theme_stylebox_override("disabled", box(Color("#8f8f8f"), rad, Vector2(14, 4)))
	b.mouse_filter = Control.MOUSE_FILTER_PASS
	b.pressed.connect(func(): Cfg.sfx("click", .5); cb.call())
	return b

# makes any control tappable while still letting lists scroll
static func tap(c: Control, cb: Callable) -> Control:
	c.mouse_filter = Control.MOUSE_FILTER_PASS
	c.mouse_default_cursor_shape = Control.CURSOR_POINTING_HAND
	c.gui_input.connect(func(e: InputEvent):
		if e is InputEventMouseButton and e.button_index == MOUSE_BUTTON_LEFT:
			if e.pressed: c.set_meta("down", e.global_position)
			elif c.has_meta("down"):
				var from: Vector2 = c.get_meta("down")
				c.remove_meta("down")
				if from.distance_to(e.global_position) < 12: Cfg.sfx("click", .5); cb.call())
	return c

static func icon_button(n: String, cb: Callable, size := 26, c := Color.WHITE, pad := 8) -> Control:
	var m := MarginContainer.new()
	for s in ["left", "right", "top", "bottom"]: m.add_theme_constant_override("margin_" + s, pad)
	m.add_child(icon(n, size, c))
	return tap(m, cb)

static func input(hint: String, secret := false, maxlen := 0) -> LineEdit:
	var e := LineEdit.new()
	e.placeholder_text = hint; e.secret = secret; e.max_length = maxlen
	e.custom_minimum_size.y = 46
	e.add_theme_color_override("font_color", INK)
	e.add_theme_color_override("font_placeholder_color", GREY)
	e.add_theme_color_override("caret_color", BAR)
	e.add_theme_color_override("selection_color", Color(ACC, .5))
	e.add_theme_font_size_override("font_size", 17)
	var s := box(Color.WHITE, 0, Vector2(12, 8)); s.set_border_width_all(1); s.border_color = Color("#c3c3c3")
	var f := s.duplicate(); f.border_color = ACC; f.set_border_width_all(2)
	e.add_theme_stylebox_override("normal", s); e.add_theme_stylebox_override("focus", f)
	if secret: e.virtual_keyboard_type = LineEdit.KEYBOARD_TYPE_PASSWORD
	return e

static func panel(c := Color.WHITE, pad := Vector2(12, 9), shadow := true, r := 0) -> PanelContainer:
	var p := PanelContainer.new()
	p.add_theme_stylebox_override("panel", box(c, r, pad, shadow))
	p.mouse_filter = Control.MOUSE_FILTER_PASS
	return p

static func v(sep := 8) -> VBoxContainer:
	var b := VBoxContainer.new(); b.add_theme_constant_override("separation", sep); b.mouse_filter = Control.MOUSE_FILTER_PASS; return b

static func h(sep := 10) -> HBoxContainer:
	var b := HBoxContainer.new(); b.add_theme_constant_override("separation", sep); b.mouse_filter = Control.MOUSE_FILTER_PASS; return b

static func gap(n := 0) -> Control:
	var c := Control.new(); c.custom_minimum_size = Vector2(n, n); c.mouse_filter = Control.MOUSE_FILTER_IGNORE
	if n == 0: c.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	return c

static func full(c: Control) -> Control:
	c.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT); return c

static func clear(n: Node) -> void:
	for c in n.get_children(): n.remove_child(c); c.queue_free()

static func round_pic(size: int, bg := Color("#eceef1")) -> Control:
	var p := Panel.new()
	p.custom_minimum_size = Vector2(size, size)
	p.add_theme_stylebox_override("panel", box(bg, size))
	p.clip_children = CanvasItem.CLIP_CHILDREN_AND_DRAW
	p.mouse_filter = Control.MOUSE_FILTER_IGNORE
	p.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	p.add_child(full(pic(null)))
	return p
