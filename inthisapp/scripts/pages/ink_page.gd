class_name InkPage
extends Page
## the page you see while a story is being written and read out

var idea := ""
var kind := ""
var genre := ""
var mood := ""
## set when the story already exists and only the voices are missing
var ready_story := {}

var _line: Label
var _small: Label
var _snail: TextureRect
var _t := 0.0
var _voices: Voices
var _gone := false


func _init() -> void:
	super()
	body.alignment = BoxContainer.ALIGNMENT_CENTER
	_snail = Look.picture("snail", 260)
	body.add_child(_snail)
	_line = Look.label("the ink is still wet", 54, true)
	_line.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_line.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	body.add_child(_line)
	_small = Look.note(" ")
	_small.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	body.add_child(_small)


func _process(dt: float) -> void:
	_t += dt
	_snail.rotation = sin(_t * 2.0) * 0.03
	_snail.pivot_offset = _snail.size / 2


func closing() -> void:
	_gone = true
	if _voices:
		_voices.cancelled = true


func opened() -> void:
	var story := ready_story
	if story.is_empty():
		story = await _write()
	if _gone:
		return
	_line.text = "somebody is clearing their throat"
	_voices = Voices.new()
	_voices.progress.connect(func(done: int, all: int) -> void: _small.text = "page %d of %d" % [done + 1, all])
	await get_tree().process_frame
	var voices := await _voices.read_out(story)
	if _gone:
		return
	_line.text = "everybody is taking their places"
	_small.text = " "
	await get_tree().process_frame
	await get_tree().process_frame
	if _gone:
		return
	book.story = story
	book.voices = voices
	book.voice_problem = _voices.problem
	book.story_id = Store.save_story(book.story_id, story)
	# my idea opens the editor first, a surprise goes straight to the show
	if ready_story.is_empty() and not book.from_surprise:
		book.swap(EditorPage.new())
	else:
		book.swap(PreviewPage.new())


func _write() -> Dictionary:
	var teller := book.online
	# a finished story is acted out word for word, there is nothing to ask a model
	if teller.is_on() and not OfflineTeller.is_story(idea):
		_small.text = "asking the machine far away"
		var k := kind if kind else ["town", "town", "world"].pick_random() as String
		var g: String = genre if genre else Store.fresh_pick("genres", Catalog.GENRES, 4)
		var m: String = mood if mood else Store.fresh_pick("moods", Catalog.MOODS, 3)
		var story: Dictionary = await teller.tell(idea, k, g, m)
		if not story.is_empty():
			return story
		_small.text = "it did not work (%s). writing it here instead" % teller.error
		await get_tree().create_timer(2.4).timeout
	for i in 5:
		var story := book.offline.surprise() if idea.is_empty() else book.offline.from_idea(idea, kind, genre, mood)
		var bad := Story.check(story)
		if bad.is_empty():
			return story
		push_error("offline story is broken: " + bad[0])
	return Story.example()
