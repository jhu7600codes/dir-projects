class_name Page
extends PanelContainer
## one sheet of paper with a heading and room for things

var book: Book
var body := VBoxContainer.new()


static func paper() -> StyleBoxTexture:
	var s := StyleBoxTexture.new()
	s.texture = load("res://assets/art/page.png")
	s.set_texture_margin_all(60)
	s.content_margin_left = 40
	s.content_margin_right = 40
	s.content_margin_top = 34
	s.content_margin_bottom = 34
	return s


func _init() -> void:
	add_theme_stylebox_override("panel", paper())
	body.add_theme_constant_override("separation", 18)
	add_child(body)


## the row on top: back arrow, title, maybe one more button
func heading(title: String, extra: Control = null) -> void:
	var l := Look.label(title, 52, true)
	l.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
	var right := extra if extra else Look.space(0)
	right.custom_minimum_size.x = 92
	body.add_child(Look.row([Look.icon_button("back", "back", func() -> void: book.back()), l, right]))


## a part of the page that scrolls
func scroller() -> VBoxContainer:
	var s := ScrollContainer.new()
	s.size_flags_vertical = Control.SIZE_EXPAND_FILL
	s.horizontal_scroll_mode = ScrollContainer.SCROLL_MODE_DISABLED
	s.scroll_deadzone = 14
	body.add_child(s)
	var v := VBoxContainer.new()
	v.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	v.add_theme_constant_override("separation", 16)
	s.add_child(v)
	return v


## a button that shows a choice and opens the list for it
func chooser(title: String, options: Dictionary, current: String, done: Callable) -> Button:
	var b := Look.button("", func() -> void: pass, 32)
	var show := func(id: String) -> void: b.text = str(options.get(id, id))
	show.call(current)
	b.set_meta("id", current)
	b.pressed.connect(func() -> void:
		book.pick(title, options, b.get_meta("id"), func(id: String) -> void:
			b.set_meta("id", id)
			show.call(id)
			done.call(id)))
	return b


func opening() -> void: pass   ## about to be seen
func opened() -> void: pass    ## the page finished turning
func closing() -> void: pass   ## about to be covered or closed
func may_leave() -> bool: return true
