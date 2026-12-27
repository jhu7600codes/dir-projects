class_name PreviewPage
extends Page

var _picture := TextureRect.new()
var _play: Button
var _where: Label
var _music := AudioStreamPlayer.new()
var _voice := AudioStreamPlayer.new()
var _playing := false
var _voice_due := -1.0
## no file for this page: android speaks it directly, like krala. only the video stays silent then
var _live := false
var _scene := 0
var _slow := 0.0
var _here := false


func _init() -> void:
	super()
	_where = Look.label("", 34, false, Look.FADED)
	_where.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_where.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	body.add_child(Look.row([
		Look.icon_button("back", "back", func() -> void: book.back()), _where,
		Look.button("edit", func() -> void: book.open(EditorPage.new()), 36),
	]))
	_picture.size_flags_vertical = Control.SIZE_EXPAND_FILL
	_picture.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
	_picture.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
	_picture.mouse_filter = Control.MOUSE_FILTER_STOP
	_picture.gui_input.connect(func(e: InputEvent) -> void:
		if e is InputEventMouseButton and e.pressed and e.button_index == MOUSE_BUTTON_LEFT:
			_toggle())
	body.add_child(_picture)
	_play = Look.icon_button("pause", "play or pause", _toggle)
	body.add_child(Look.row([
		Look.grow(Look.icon_button("prev", "previous scene", func() -> void: _jump(-1))),
		Look.grow(_play),
		Look.grow(Look.icon_button("next", "next scene", func() -> void: _jump(1))),
	]))
	add_child(_music)
	add_child(_voice)


func _ready() -> void:
	if book.voice_problem:
		var why := Look.note("no voice in the video: %s. look in settings, the voice" % book.voice_problem, 28, Look.RED)
		why.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		body.add_child(why)
	var make := Look.button("make the video", func() -> void: book.open(ExportPage.new()), 40, true)
	if book.from_surprise:
		body.add_child(Look.row([
			Look.grow(Look.button("another", _another, 40)), Look.grow(make),
		]))
		make.size_flags_stretch_ratio = 1.7
	else:
		body.add_child(make)
	book.stage.scene_changed.connect(_on_scene)
	book.stage.finished.connect(_on_end)


func opening() -> void:
	_here = true
	_picture.texture = book.stage.get_texture()
	book.stage.render_target_update_mode = SubViewport.UPDATE_ALWAYS
	book.stage.setup(book.story, book.voices)
	var music: AudioStreamWAV = load("res://assets/sounds/music_%s.wav" % book.story.mood).duplicate()
	music.loop_mode = AudioStreamWAV.LOOP_FORWARD
	music.loop_end = int(music.get_length() * music.mix_rate)
	_music.stream = music
	_music.volume_linear = Store.settings.music * 0.75


func opened() -> void:
	_set_playing(true)
	if Store.settings.music > 0.0:
		_music.play()


func closing() -> void:
	_here = false
	_set_playing(false)
	_music.stop()
	_voice.stop()
	_hush()
	book.stage.render_target_update_mode = SubViewport.UPDATE_DISABLED
	book.stage.scaling_3d_scale = 1.0
	Diary.doing("")


func _another() -> void:
	book.story_id = ""
	book.swap(InkPage.new())


func _process(dt: float) -> void:
	if not _playing:
		return
	book.stage.advance(minf(dt, 0.1))
	if _voice_due >= 0.0 and book.stage.now >= _voice_due:
		_voice_due = -1.0
		if _live:
			var s: Dictionary = Store.settings
			Phone.press.voiceSay(book.story.scenes[_scene].narration, s.voice_rate, s.voice_pitch)
		else:
			_voice.play()
	# if the phone gets hot and slow, draw the 3d part a little smaller instead of stuttering
	_slow = _slow + dt if dt > 1.0 / 32.0 else maxf(0.0, _slow - dt)
	if _slow > 1.5 and book.stage.scaling_3d_scale > 0.6:
		book.stage.scaling_3d_scale -= 0.15
		_slow = 0.0


func _on_scene(scene: int) -> void:
	if not _here:
		return
	var i := book.stage.part
	_where.text = "%d / %d" % [scene + 1, book.story.scenes.size()]
	_voice.stop()
	_hush()
	_voice_due = -1.0
	_scene = scene
	_live = false
	if i > 0 and _playing and not book.stage.parts[i].cut:
		Store.noise("page", 0.2)
	if scene >= 0 and scene < book.voices.size() and book.voices[scene].seconds > 0.0:
		_voice.stream = AudioStreamWAV.load_from_file(book.voices[scene].path)
		_voice_due = book.stage.now + Stage.LEAD
	elif Phone.press and Store.settings.aloud == "yes":
		_live = true
		_voice_due = book.stage.now + Stage.LEAD


func _hush() -> void:
	if _live and Phone.press:
		Phone.press.voiceStop()


func _on_end() -> void:
	if _here:
		_set_playing(false)


func _toggle() -> void:
	if not _playing and book.stage.now >= book.stage.total:
		book.stage.go_to(0)
	_set_playing(not _playing)


func _set_playing(on: bool) -> void:
	_playing = on
	_voice.stream_paused = not on
	if not on:
		_hush()
	_music.stream_paused = not on
	_play.icon = load("res://assets/art/icon_%s.png" % ("pause" if on else "play"))
	DisplayServer.screen_set_keep_on(on)


func _jump(by: int) -> void:
	book.stage.go_to(clampi(book.stage.part + by, 0, book.stage.parts.size() - 1))
	_set_playing(true)
