class_name ExportPage
extends Page

var _title: Label
var _note: Label
var _bar: ProgressBar
var _picture := TextureRect.new()
var _buttons := VBoxContainer.new()
var _exporter: Exporter
var _uri := ""
var _busy := false
var _started := 0


func _init() -> void:
	super()
	_title = Look.label("printing", 60, true)
	_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	body.add_child(_title)
	_picture.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_picture.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_picture.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	body.add_child(_picture)
	_bar = ProgressBar.new()
	_bar.max_value = 1.0
	_bar.step = 0.001
	_bar.show_percentage = false
	_bar.custom_minimum_size = Vector2(0, 40)
	_bar.add_theme_stylebox_override("background", Look.box("box_field", 0))
	_bar.add_theme_stylebox_override("fill", Look.box("box_dark", 0))
	body.add_child(_bar)
	_note = Look.note("")
	_note.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	body.add_child(_note)
	_buttons.add_theme_constant_override("separation", 14)
	body.add_child(_buttons)


func opening() -> void:
	_picture.texture = book.stage.get_texture()


func opened() -> void:
	_start()


func closing() -> void:
	_stop()


func may_leave() -> bool:
	if _busy:
		_ask_stop()
		return false
	return true


func _ask_stop() -> void:
	book.ask("stop the printing?", "yes, stop", func() -> void:
		_stop()
		if _busy:
			return
		book.back())


func _show(buttons: Array) -> void:
	for b in _buttons.get_children():
		b.queue_free()
	for b: Control in buttons:
		_buttons.add_child(b)


func _start() -> void:
	if not Phone.can_export():
		_fail("videos can only be made on the phone")
		return
	_busy = true
	_started = Time.get_ticks_msec()
	_title.text = "printing"
	_note.text = "keep the app open, please"
	_bar.value = 0
	_show([Look.button("stop", _ask_stop)])
	DisplayServer.screen_set_keep_on(true)
	book.stage.setup(book.story, book.voices)
	_exporter = Exporter.new()
	_exporter.progress.connect(_on_progress)
	var problem := await _exporter.run(book.stage, book.voices)
	if problem.is_empty():
		_note.text = "sewing the pages together"
		_show([])
		var done: Array = await Phone.export_done
		_uri = done[1]
		problem = "" if done[0] else done[2]
		Diary.doing("")
	_busy = false
	DisplayServer.screen_set_keep_on(false)
	if not is_inside_tree():
		return
	if problem == "stopped":
		book.close_picker()
		book.back()
	elif problem.is_empty():
		book.close_picker()
		_finish()
	else:
		_fail(problem)


func _on_progress(part: float) -> void:
	_bar.value = part
	var spent := (Time.get_ticks_msec() - _started) / 1000.0
	if part > 0.08:
		_note.text = "about %d seconds left. keep the app open, please" % ceili(spent / part * (1.0 - part))


func _finish() -> void:
	Store.noise("ding")
	_title.text = "it is done"
	_note.text = "saved in your gallery, in movies / inthisapp"
	_show([
		Look.row([
			Look.grow(Look.button("watch", func() -> void: Phone.press.openVideo(_uri))),
			Look.grow(Look.button("share", func() -> void: Phone.press.shareVideo(_uri), 40, true)),
		]),
		Look.button("back to the first page", func() -> void: book.home()),
	])


func _fail(why: String) -> void:
	_title.text = "the press is jammed"
	_note.text = why
	_show([
		Look.button("try again", _start),
		Look.button("go back", func() -> void: book.back()),
	])


func _stop() -> void:
	if _exporter:
		_exporter.cancelled = true
