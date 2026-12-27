class_name ShelfPage
extends Page

var _list: VBoxContainer


func _init() -> void:
	super()
	heading("old tales")
	_list = scroller()


func opening() -> void:
	for c in _list.get_children():
		c.queue_free()
	var all := Store.shelf()
	if all.is_empty():
		_list.add_child(Look.space(60))
		_list.add_child(Look.picture("snail", 220))
		var l := Look.note("nothing here yet. the snail is reading the wood.", 38)
		l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		_list.add_child(l)
	for s: Dictionary in all:
		var b := Look.button(s.title, func() -> void: _open(s.id), 42)
		b.alignment = HORIZONTAL_ALIGNMENT_LEFT
		_list.add_child(Look.row([Look.grow(b), Look.icon_button("close", "throw away", func() -> void:
			book.ask("throw this tale away?", "yes, burn it", func() -> void:
				Store.delete_story(s.id)
				opening()))]))
		_list.add_child(Look.note("%s, %s" % [Story.opening(s.kind), s.rule], 30))


func _open(id: String) -> void:
	var story := Store.load_story(id)
	if story.is_empty():
		return
	book.story_id = id
	book.from_surprise = false
	var ink := InkPage.new()
	ink.ready_story = story
	book.open(ink)
