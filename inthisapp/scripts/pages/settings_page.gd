class_name SettingsPage
extends Page

var _list: VBoxContainer
var _result: Label
var _heard: Label


func _init() -> void:
	super()
	heading("settings")
	_list = scroller()


func opening() -> void:
	_fill()


func closing() -> void:
	DisplayServer.virtual_keyboard_hide()


func _fill() -> void:
	for c in _list.get_children():
		_list.remove_child(c)
		c.queue_free()
	var s := Store.settings
	_title("the video")
	_choice("size", {"720": "720 x 1280", "1080": "1080 x 1920, slower"}, "size")
	_choice("making it", {"fast": "fast", "careful": "careful, slower"}, "film_way")
	_choice("picture", {"nice": "nice", "simple": "simpler, for tired phones"}, "picture")
	_choice("story", {"short": "short", "normal": "normal"}, "length")
	_choice("told by", {"boy": "a boy", "girl": "a girl", "any": "sometimes this, sometimes that"}, "narrator")
	_slider("music", "music", 0.0, 1.0)
	_title("the voice")
	_choice("voice", {"yes": "reads the story", "no": "off, only words on the page"}, "aloud")
	_voice_choices()
	_slider("speed", "voice_rate", 0.6, 1.5)
	_slider("pitch", "voice_pitch", 0.5, 1.5)
	_list.add_child(Look.button("let me hear it", _hear, 34))
	_heard = Look.note("the same voice krala uses. if you hear nothing, get a voice here:", 28)
	_list.add_child(_heard)
	_list.add_child(Look.button("download voices", func() -> void:
		if Phone.press:
			Phone.press.voiceInstall(), 34))
	_title("who writes the stories")
	_choice("writer", {"offline": "this phone, no internet", "gemini": "gemini", "server": "my own server"}, "brain", true)
	if s.brain == "gemini":
		_secret("gemini key", "gemini_key", "from aistudio.google.com")
		_field("model", "gemini_model", "gemini-flash-latest")
		_list.add_child(Look.button("show the models i can use", _models, 34))
		_choice("proxy", {"auto": "when i am in russia", "always": "always", "off": "never"}, "gemini_proxy")
		_list.add_child(Look.note("this is krala's proxy. your key passes through it and is not kept there.", 28))
		_field("krala site", "krala_site", "https://... (backup proxy, optional)")
	elif s.brain == "server":
		_list.add_child(Look.note("anything that speaks the openai language: groq, openrouter, mistral, your own computer...", 28))
		_field("address", "server_url", "https://.../v1")
		_field("model", "server_model", "model name")
		_secret("key", "server_key", "api key")
		_list.add_child(Look.button("show the models i can use", _models, 34))
	if s.brain != "offline":
		_list.add_child(Look.button("try it", _try, 40, true))
		_result = Look.note("if it fails, stories are written offline.", 30)
		_list.add_child(_result)
	_title("thanks")
	_list.add_child(Look.note("people, places and things: KayKit by Kay Lousberg (kaylousberg.com), cc0.\nletters: IM Fell English by Igino Marini, Underdog by Jovanny Lemonad, Kurale by Eduardo Tunni, all sil open font license.\nmusic, noises and ink drawings: made for this app.\nengine: godot, mit license.", 28))
	_list.add_child(Look.button("read the licenses", _licenses, 34))
	if Diary.report():
		_list.add_child(Look.button("the last crash", func() -> void: book.open(CrashPage.new()), 34))


## which engine and which voice, like in krala
func _voice_choices() -> void:
	var here := Phone.voices()
	var engines := {"": "choose for me"}
	engines.merge(here.engines)
	_named("engine", chooser("engine", engines, Store.settings.engine, func(id: String) -> void:
		# the voices belong to the engine, so they are chosen anew
		for k: String in ["voice_en", "voice_ru"]:
			Store.set_value(k, "")
		Store.set_value("engine", id)
		await Phone.voice_ready()
		if is_inside_tree() and visible:
			_fill()))
	for l: Array in [["en", "english"], ["ru", "russian"]]:
		var names := {"": "choose for me"}
		for v: Dictionary in here.voices:
			if v.language == l[0] and v.installed:
				names[v.name] = v.name + (", needs internet" if v.network else "")
		if names.size() > 1:
			_choice(l[1], names, "voice_" + l[0])


## says a line out loud, then checks that it can also be written into a video
func _hear() -> void:
	var note := _heard
	note.text = "..."
	if not await Phone.voice_ready():
		_tell(note, (Phone.press.voiceProblem() if Phone.press else "") + " (engine did not start)")
		return
	var s := Store.settings
	var line := "in this town, everybody can hear me. can you?"
	var why: String = Phone.press.voiceSay(line, s.voice_rate, s.voice_pitch)
	if why:
		_tell(note, why)
		return
	await get_tree().create_timer(4.0).timeout
	var v := Voices.new()
	var file := "try %d" % Time.get_ticks_msec()
	var made := await v.read_out({"scenes": [{"narration": file}]})
	var found := Phone.voices()
	_tell(note, "engine: %s, voices here: %d, for videos: %s" % [found.engine, found.voices.filter(func(x: Dictionary) -> bool: return x.installed).size(),
		"ok" if made[0].seconds > 0.0 else ("off" if s.aloud == "no" else v.problem)])


func _tell(note: Label, text: String) -> void:
	if is_instance_valid(note):
		note.text = text


func _title(text: String) -> void:
	_list.add_child(Look.picture("flourish", 380))
	_list.add_child(Look.label(text, 44, true))


func _named(text: String, c: Control) -> void:
	var l := Look.label(text, 33)
	l.custom_minimum_size.x = 170
	_list.add_child(Look.row([l, Look.grow(c)]))


func _choice(text: String, options: Dictionary, key: String, redraw := false) -> void:
	_named(text, chooser(text, options, Store.settings[key], func(id: String) -> void:
		Store.set_value(key, id)
		if redraw:
			_fill()))


func _field(text: String, key: String, hint: String) -> void:
	var f := Look.field(Store.settings[key], hint)
	f.text_changed.connect(func(t: String) -> void: Store.set_value(key, t.strip_edges()))
	_named(text, f)


func _secret(text: String, key: String, hint: String) -> void:
	var f := Look.field(Phone.secret(key), hint, true)
	var save := func(_t: Variant = null) -> void: Phone.set_secret(key, f.text.strip_edges())
	f.text_changed.connect(save)
	_named(text, f)


func _slider(text: String, key: String, low: float, high: float) -> void:
	var h := HSlider.new()
	h.min_value = low
	h.max_value = high
	h.step = 0.05
	h.value = Store.settings[key]
	h.custom_minimum_size = Vector2(0, 70)
	var line := StyleBoxFlat.new()
	line.bg_color = Look.INK
	line.content_margin_top = 3
	line.content_margin_bottom = 3
	h.add_theme_stylebox_override("slider", line)
	h.add_theme_stylebox_override("grabber_area", line)
	h.add_theme_stylebox_override("grabber_area_highlight", line)
	var knob: Image = (load("res://assets/art/seal.png") as Texture2D).get_image()
	if knob.is_compressed():
		knob.decompress()
	knob.resize(64, 64, Image.INTERPOLATE_LANCZOS)
	var tex := ImageTexture.create_from_image(knob)
	h.add_theme_icon_override("grabber", tex)
	h.add_theme_icon_override("grabber_highlight", tex)
	h.value_changed.connect(func(v: float) -> void: Store.set_value(key, v))
	_named(text, h)


func _models() -> void:
	_say("looking...")
	var found := await book.online.models()
	if not is_inside_tree() or not visible:
		return
	if found.is_empty():
		_say(book.online.error if book.online.error else "no models found", true)
		return
	_say("found %d, %s" % [found.size(), book.online.route])
	var options := {}
	for m in found:
		options[m] = m
	var key := "gemini_model" if Store.settings.brain == "gemini" else "server_model"
	book.pick("models", options, Store.settings[key], func(id: String) -> void:
		Store.set_value(key, id)
		_fill())


func _try() -> void:
	if not book.online.is_on():
		_say("the %s is missing" % ("key" if Store.settings.brain == "gemini" else "address"), true)
		return
	_say("asking for a story, this can take a minute...")
	var story := await book.online.tell("", "town", Catalog.GENRES.pick_random(), Catalog.MOODS.pick_random())
	if not is_inside_tree():
		return
	if story.is_empty():
		_say(book.online.error, true)
	else:
		_say("it works (%s): in this town, %s" % [book.online.route, story.rule])


func _say(text: String, bad := false) -> void:
	if is_instance_valid(_result):
		_result.text = text
		_result.add_theme_color_override("font_color", Look.RED if bad else Look.FADED)


func _licenses() -> void:
	book.open(LicensePage.new())
