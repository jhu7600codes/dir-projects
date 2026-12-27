class_name ScenePage
extends Page
## one scene: words, place, camera and people, with a small live picture of it

var index := 0
var _scene: Dictionary
var _list: VBoxContainer
var _picture := TextureRect.new()
var _here := false
var _dirty := 0.0


func _init() -> void:
	super()


func _ready() -> void:
	heading("page %d" % (index + 1), Look.icon_button("copy", "copy this page", _copy))
	_picture.custom_minimum_size = Vector2(0, 470)
	_picture.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_picture.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	body.add_child(_picture)
	_list = scroller()
	_scene = book.story.scenes[index]
	_fill()


func opening() -> void:
	_here = true
	_picture.texture = book.stage.get_texture()
	book.stage.render_target_update_mode = SubViewport.UPDATE_ALWAYS
	_scene = book.story.scenes[index]
	_replay()


func closing() -> void:
	_here = false
	DisplayServer.virtual_keyboard_hide()
	if _scene.narration.strip_edges().is_empty():
		_scene.narration = "..."
	book.stage.render_target_update_mode = SubViewport.UPDATE_DISABLED
	Diary.doing("")


func _replay() -> void:
	var one := book.story.duplicate()
	one.scenes = [_scene.duplicate(true)]
	if one.scenes[0].narration.strip_edges().is_empty():
		one.scenes[0].narration = "..."
	book.stage.setup(one, [])
	book.stage.go_to(0)


func _process(dt: float) -> void:
	if not _here:
		return
	if _dirty > 0.0:
		_dirty -= dt
		if _dirty <= 0.0:
			_replay()
	book.stage.advance(minf(dt, 0.1))
	if book.stage.now >= book.stage.total:
		book.stage.go_to(0)


func _change(key: String, value: String) -> void:
	_scene[key] = value
	_replay()


func _named(text: String, c: Control) -> void:
	var l := Look.label(text, 32)
	l.custom_minimum_size.x = 170
	_list.add_child(Look.row([l, Look.grow(c)]))


func _fill() -> void:
	for c in _list.get_children():
		_list.remove_child(c)
		c.queue_free()
	var words := Look.area(_scene.narration, "what does the voice say?", 190)
	words.text_changed.connect(func() -> void:
		if words.text.length() > Story.MAX_NARRATION:
			words.text = words.text.left(Story.MAX_NARRATION)
			words.set_caret_line(words.get_line_count())
			words.set_caret_column(9999)
		_scene.narration = words.text.replace("\n", " ")
		_dirty = 0.7)
	_list.add_child(words)
	_named("place", chooser("place", Catalog.LOCATIONS, _scene.location, func(id: String) -> void: _change("location", id)))
	_named("time", chooser("time", Catalog.TIMES, _scene.time, func(id: String) -> void: _change("time", id)))
	_named("weather", chooser("weather", Catalog.WEATHERS, _scene.weather, func(id: String) -> void: _change("weather", id)))
	_named("camera", chooser("camera", Catalog.CAMERAS, _scene.camera, func(id: String) -> void: _change("camera", id)))
	for i in _scene.characters.size():
		_person(i)
	if _scene.characters.size() < Story.MAX_CHARACTERS:
		_list.add_child(Look.button("somebody else is here", _add_person, 38))
	if book.story.scenes.size() > 1:
		_list.add_child(Look.space(20))
		_list.add_child(Look.button("tear this page out", func() -> void:
			book.ask("tear this page out?", "yes, tear it", func() -> void:
				book.story.scenes.remove_at(index)
				index = 0
				_scene = book.story.scenes[0]
				book.back()), 34))


func _person(i: int) -> void:
	var c: Dictionary = _scene.characters[i]
	_list.add_child(Look.picture("flourish", 380))
	var models := {}
	for id: String in Catalog.CHARACTERS:
		models[id] = Catalog.CHARACTERS[id].label
	var who := chooser("who is it?", models, c.model, func(id: String) -> void: _set_person(c, "model", id))
	_list.add_child(Look.row([Look.grow(who), Look.icon_button("close", "send away", func() -> void:
		_scene.characters.remove_at(i)
		_fill()
		_replay())]))
	var free := {}
	for id: String in Catalog.POSITIONS:
		if id == c.position or not _scene.characters.any(func(o: Dictionary) -> bool: return o.position == id):
			free[id] = Catalog.POSITIONS[id]
	_named("stands", chooser("where?", free, c.position, func(id: String) -> void:
		_set_person(c, "position", id)
		_fill()))
	_named("does", chooser("what do they do?", Catalog.ACTIONS, c.action, func(id: String) -> void: _set_person(c, "action", id)))
	_named("feels", chooser("how do they feel?", Catalog.EMOTIONS, c.emotion, func(id: String) -> void: _set_person(c, "emotion", id)))
	_named("holds", chooser("what is in the hand?", Catalog.PROPS, c.prop, func(id: String) -> void: _set_person(c, "prop", id)))


func _set_person(c: Dictionary, key: String, value: String) -> void:
	c[key] = value
	_replay()


func _add_person() -> void:
	for id: String in ["center", "left", "right", "back_left", "back_right", "far"]:
		if not _scene.characters.any(func(o: Dictionary) -> bool: return o.position == id):
			_scene.characters.append(Story.blank_character(id))
			break
	_fill()
	_replay()


func _copy() -> void:
	if book.story.scenes.size() >= Story.MAX_SCENES:
		return
	book.story.scenes.insert(index + 1, _scene.duplicate(true))
	book.back()
