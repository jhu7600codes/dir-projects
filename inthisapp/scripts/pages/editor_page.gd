class_name EditorPage
extends Page
## all scenes of the story. tap one to change it

var _list: VBoxContainer
var _title: LineEdit
var _changed := false


func _init() -> void:
	super()
	heading("the pages")
	_list = scroller()
	body.add_child(Look.button("show it", _show, 48, true))


func opening() -> void:
	for c in _list.get_children():
		_list.remove_child(c)
		c.queue_free()
	var s := book.story
	_list.add_child(Look.note("title"))
	_title = Look.field(s.title, "title")
	_title.max_length = 80
	_title.text_changed.connect(func(t: String) -> void:
		if not t.strip_edges().is_empty():
			s.title = t.strip_edges())
	_list.add_child(_title)
	var moods := {}
	for m: String in Catalog.MOODS:
		moods[m] = m
	var mood_label := Look.label("music", 34)
	mood_label.custom_minimum_size.x = 170
	_list.add_child(Look.row([mood_label, Look.grow(chooser("music", moods, s.mood, func(id: String) -> void: s.mood = id))]))
	_list.add_child(Look.picture("flourish", 380))
	for i in s.scenes.size():
		_add_scene(i)
	if s.scenes.size() < Story.MAX_SCENES:
		_list.add_child(Look.button("one more page", func() -> void:
			s.scenes.append(Story.blank_scene(s.scenes[-1]))
			_edit(s.scenes.size() - 1)))


func _add_scene(i: int) -> void:
	var scene: Dictionary = book.story.scenes[i]
	var b := Look.button("%d.  %s, %s" % [i + 1, Catalog.LOCATIONS[scene.location], Catalog.TIMES[scene.time]], func() -> void: _edit(i), 36)
	b.alignment = HORIZONTAL_ALIGNMENT_LEFT
	_list.add_child(Look.row([
		Look.grow(b),
		Look.icon_button("up", "move up", func() -> void: _move(i, -1)),
		Look.icon_button("down", "move down", func() -> void: _move(i, 1)),
	], 8))
	_list.add_child(Look.note(scene.narration, 32))


func _move(i: int, by: int) -> void:
	var s: Array = book.story.scenes
	var j := i + by
	if j < 0 or j >= s.size():
		return
	var other: Dictionary = s[j]
	s[j] = s[i]
	s[i] = other
	opening()


func _edit(i: int) -> void:
	var p := ScenePage.new()
	p.index = i
	book.open(p)


func closing() -> void:
	DisplayServer.virtual_keyboard_hide()
	book.story_id = Store.save_story(book.story_id, book.story)


func may_leave() -> bool:
	# the show below this page may be older than what was changed here
	if book.from_surprise or book._pages.any(func(p: Page) -> bool: return p is PreviewPage):
		_show()
		return false
	return true


func _show() -> void:
	var ink := InkPage.new()
	ink.ready_story = book.story
	# do not stack a second show on top of the first one
	for p: Page in book._pages.duplicate():
		if p is PreviewPage:
			book._pages.erase(p)
			p.queue_free()
	book.swap(ink)
