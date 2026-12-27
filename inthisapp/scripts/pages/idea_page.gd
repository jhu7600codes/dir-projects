class_name IdeaPage
extends Page

const HINT := "write one rule and the rest finds itself. or paste your whole story, then every word stays yours."

var _kind := "town"
var _genre := ""
var _mood := ""
var _text: TextEdit
var _town: Button
var _world: Button
var _hint: Label


func _init() -> void:
	super()
	heading("my idea")
	var v := scroller()
	_town = Look.button("in this town...", func() -> void: _choose("town"), 38)
	_world = Look.button("in this world...", func() -> void: _choose("world"), 38)
	v.add_child(Look.row([Look.grow(_town), Look.grow(_world)]))
	_text = Look.area("", "nobody is allowed to...", 420)
	_text.text_changed.connect(_look_at)
	v.add_child(_text)
	_hint = Look.note(HINT)
	v.add_child(_hint)
	v.add_child(Look.picture("flourish", 380))
	var any := {"": "whatever fits"}
	var genres := any.duplicate()
	for g: String in Catalog.GENRES:
		genres[g] = g
	var moods := any.duplicate()
	for m: String in Catalog.MOODS:
		moods[m] = m
	v.add_child(Look.row([_side("kind of tale"), Look.grow(chooser("kind of tale", genres, "", func(id: String) -> void: _genre = id))]))
	v.add_child(Look.row([_side("mood"), Look.grow(chooser("mood", moods, "", func(id: String) -> void: _mood = id))]))
	body.add_child(Look.button("write it down", _go, 50, true))
	_choose("town")


func _look_at() -> void:
	_hint.add_theme_color_override("font_color", Look.FADED)
	if not OfflineTeller.is_story(_text.text):
		_hint.text = HINT
		return
	var shots := Director.lines_of(_text.text).size()
	_hint.text = "a whole story, %d shots. i won't change a word." % shots
	if shots > Story.MAX_SCENES or _text.text.length() > OfflineTeller.MOST_LETTERS:
		_hint.text = "this is very long. only the first %d shots or %d letters fit." % [Story.MAX_SCENES, OfflineTeller.MOST_LETTERS]
		_hint.add_theme_color_override("font_color", Look.RED)


func _side(text: String) -> Label:
	var l := Look.label(text, 34)
	l.custom_minimum_size.x = 210
	return l


func _choose(kind: String) -> void:
	_kind = kind
	for pair: Array in [[_town, "town"], [_world, "world"]]:
		var on: bool = pair[1] == kind
		pair[0].add_theme_stylebox_override("normal", Look.box("box_down" if on else "box"))
		pair[0].add_theme_stylebox_override("hover", Look.box("box_down" if on else "box"))
		for c in ["font_color", "font_hover_color", "font_focus_color"]:
			pair[0].add_theme_color_override(c, Look.PAPER if on else Look.INK)


func _go() -> void:
	var whole := OfflineTeller.is_story(_text.text)
	var rule := _text.text.strip_edges() if whole else OfflineTeller.clean_rule(_text.text)
	if rule.length() < 4:
		_hint.text = "the page is still empty. what is not allowed there?"
		_hint.add_theme_color_override("font_color", Look.RED)
		return
	DisplayServer.virtual_keyboard_hide()
	book.from_surprise = false
	book.story_id = ""
	var ink := InkPage.new()
	ink.idea = rule
	ink.kind = _kind
	ink.genre = _genre
	ink.mood = _mood
	book.open(ink)
