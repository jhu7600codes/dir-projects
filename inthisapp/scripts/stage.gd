class_name Stage
extends SubViewport
## the place where a story is acted out. preview and export both use it, so what you see is what
## ends up in the video. it only moves when somebody calls advance().

signal scene_changed(index: int)
signal finished

const FULL := Vector2i(720, 1280)
const TITLE_TIME := 1.9
const END_TIME := 2.3
const WIPE := 0.42

var story := {}
## [{type: title|scene|end, start, length, scene}]
var parts: Array = []
var total := 0.0
var now := 0.0
var part := -1

var _voices: Array = []  # per scene {"path", "seconds"}
var _world: Node3D
var _set: Node3D
var _weather: ShaderMaterial
var _actors: Array[Actor] = []
var _camera := Camera3D.new()
var _shot := "wide"
var _focus := Vector3.ZERO
var _subject := Vector3.ZERO
var _card: Control
var _card_title: Label
var _card_small: Label
var _strip: TextureRect
var _words: RichTextLabel
var _wipe: ColorRect
var _lines: Array = []
var _shown := ""


func _init() -> void:
	size = FULL
	size_2d_override = FULL
	size_2d_override_stretch = true
	own_world_3d = true
	msaa_3d = Viewport.MSAA_2X
	render_target_update_mode = SubViewport.UPDATE_DISABLED
	disable_3d = false
	gui_disable_input = true
	_world = Node3D.new()
	add_child(_world)
	_camera.far = 140.0
	_camera.near = 0.1
	_world.add_child(_camera)
	_build_page()


func _build_page() -> void:
	var page := Control.new()
	page.size = FULL
	add_child(page)
	_strip = TextureRect.new()
	_strip.texture = load("res://assets/art/strip.png")
	_strip.position = Vector2(30, 930)
	page.add_child(_strip)
	_words = RichTextLabel.new()
	_words.bbcode_enabled = true
	_words.scroll_active = false
	_words.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_words.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_words.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	_words.position = Vector2(34, 26)
	_words.size = Vector2(592, 178)
	_words.add_theme_font_override("normal_font", Look.body_font())
	_words.add_theme_font_size_override("normal_font_size", 50)
	_words.add_theme_color_override("default_color", Look.INK)
	_words.add_theme_constant_override("line_separation", -4)
	_strip.add_child(_words)
	_card = TextureRect.new()
	_card.texture = load("res://assets/art/card.png")
	page.add_child(_card)
	var moon := TextureRect.new()
	moon.texture = load("res://assets/art/moon.png")
	moon.position = Vector2(150, 190)
	_card.add_child(moon)
	_card_small = Look.label("", 40, false)
	_card_small.position = Vector2(80, 520)
	_card_small.size = Vector2(560, 60)
	_card_small.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_card.add_child(_card_small)
	_card_title = Look.label("", 88, true)
	_card_title.position = Vector2(60, 590)
	_card_title.size = Vector2(600, 380)
	_card_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_card_title.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	_card_title.add_theme_constant_override("line_spacing", -12)
	_card.add_child(_card_title)
	var flourish := TextureRect.new()
	flourish.texture = load("res://assets/art/flourish.png")
	flourish.position = Vector2(150, 1010)
	_card.add_child(flourish)
	var frame := TextureRect.new()
	frame.texture = load("res://assets/art/frame.png")
	page.add_child(frame)
	_wipe = ColorRect.new()
	_wipe.size = FULL
	var m := ShaderMaterial.new()
	m.shader = preload("res://shaders/ink_wipe.gdshader")
	m.set_shader_parameter("noise", load("res://assets/art/noise.png"))
	_wipe.material = m
	page.add_child(_wipe)


## voices: one {"path", "seconds"} per scene, seconds 0 when there is no voice
func setup(new_story: Dictionary, voices: Array) -> void:
	story = new_story
	_voices = voices
	parts = [{"type": "title", "start": 0.0, "length": TITLE_TIME, "scene": -1}]
	var at := TITLE_TIME
	for i in story.scenes.size():
		var spoken := voice_seconds(i)
		var length := maxf(2.8, 0.35 + spoken + 0.6)
		parts.append({"type": "scene", "start": at, "length": length, "scene": i})
		at += length
	parts.append({"type": "end", "start": at, "length": END_TIME, "scene": -1})
	total = at + END_TIME
	go_to(0)


func voice_seconds(scene: int) -> float:
	if scene < _voices.size() and _voices[scene].seconds > 0.0:
		return _voices[scene].seconds
	# nobody to read it: leave as much time as reading it would take
	return story.scenes[scene].narration.split(" ", false).size() / 2.7


## jumps to the start of a part
func go_to(index: int) -> void:
	part = -1
	now = parts[clampi(index, 0, parts.size() - 1)].start
	_update(0.0)


func advance(dt: float) -> void:
	if part < 0 or now >= total:
		return
	now += dt
	if now >= total:
		now = total
		finished.emit()
		return
	_update(dt)


func _update(dt: float) -> void:
	var i := parts.size() - 1
	while i > 0 and now < parts[i].start - 0.0001:
		i -= 1
	var fresh := i != part
	if fresh:
		part = i
		_open(parts[i])
	var p: Dictionary = parts[part]
	var t := now - float(p.start)
	if p.type == "scene":
		_act(t, 0.0 if fresh else dt, p.length)
	var cover := 1.0 - clampf(t / WIPE, 0.0, 1.0) if part > 0 else 0.0
	if part < parts.size() - 1:
		cover = maxf(cover, 1.0 - clampf((p.length - t) / (WIPE * 0.6), 0.0, 1.0))
	(_wipe.material as ShaderMaterial).set_shader_parameter("amount", cover)
	_wipe.visible = cover > 0.001
	if fresh:
		scene_changed.emit(p.scene)


func _open(p: Dictionary) -> void:
	_card.visible = p.type != "scene"
	_strip.visible = p.type == "scene"
	_clear()
	if p.type == "title":
		_card_small.text = "%s..." % Story.opening(story.kind)
		_card_title.text = story.title
		_fit_title()
	elif p.type == "end":
		_card_small.text = ""
		_card_title.text = "the end"
		_fit_title()
	else:
		_build_scene(story.scenes[p.scene])
		_lines = _split(story.scenes[p.scene].narration)
		_shown = ""


func _fit_title() -> void:
	var longest := 0
	for w in _card_title.text.split(" "):
		longest = maxi(longest, w.length())
	_card_title.add_theme_font_size_override("font_size", 88 if longest < 10 and _card_title.text.length() < 32 else 62)


func _clear() -> void:
	_actors.clear()
	_weather = null
	if _set:
		_world.remove_child(_set)
		_set.queue_free()
		_set = null


func _build_scene(scene: Dictionary) -> void:
	_set = SetBuilder.new().build(scene.location, scene.time, scene.weather)
	_world.add_child(_set)
	var w := _set.get_node_or_null("Weather")
	if w:
		_weather = w.material_override
	_focus = Vector3.ZERO
	for c: Dictionary in scene.characters:
		var a := Actor.new()
		_set.add_child(a)
		a.setup(c, scene.characters.size() > 1)
		_actors.append(a)
		_focus += a.face()
	_focus = _focus / _actors.size() if _actors else Vector3(0, 1.6, 0)
	_subject = _actors[0].face() if _actors else _focus
	_shot = scene.camera


func _act(t: float, dt: float, length: float) -> void:
	for a in _actors:
		a.advance(dt, t)
	if _weather:
		_weather.set_shader_parameter("now", t + 20.0)
	_film(t, length)
	_subtitle(t)


# --- camera -----------------------------------------------------------------------------------

func _film(t: float, length: float) -> void:
	var k := smoothstep(0.0, 1.0, clampf(t / length, 0.0, 1.0))
	var at := Vector3(sin(t * 0.3) * 0.2, 2.7, 10.4)
	# look below the faces, because the subtitle covers the lowest part of the picture
	var look := Vector3(_focus.x * 0.4, 1.15, _focus.z * 0.5)
	var fov := 46.0
	match _shot:
		"push_in": at = Vector3(0.0, 2.6, 11.2).lerp(Vector3(_focus.x * 0.7, 2.2, 7.4), k)
		"pull_out": at = Vector3(_focus.x * 0.7, 2.2, 7.0).lerp(Vector3(0, 3.2, 11.6), k)
		"pan_left":
			at = Vector3(lerpf(1.7, -1.7, k), 2.5, 9.4)
			look.x += lerpf(0.9, -0.9, k)
		"pan_right":
			at = Vector3(lerpf(-1.7, 1.7, k), 2.5, 9.4)
			look.x += lerpf(-0.9, 0.9, k)
		"orbit":
			var a := lerpf(-0.42, 0.42, k)
			at = Vector3(sin(a) * 9.4, 2.7, cos(a) * 9.4 - 0.4)
		"low_angle":
			at = Vector3(0.4, 0.5, 8.9 - k * 0.8)
			look.y = 1.35
		"high_angle":
			at = Vector3(0.0, 7.4 - k, 9.6)
			look = Vector3(0, 0.6, -0.6)
		"close_up":
			at = _subject + Vector3(0.35 - k * 0.25, 0.15, 4.9 - k * 0.5)
			look = _subject + Vector3(0, -0.42, 0)
		"handheld":
			at = Vector3(sin(t * 1.3) * 0.2 + sin(t * 3.1) * 0.05, 2.0 + sin(t * 1.9) * 0.1, 8.6 - k * 1.4)
			look += Vector3(sin(t * 1.7) * 0.1, sin(t * 2.3) * 0.07, 0)
		"crash_zoom":
			at = Vector3(_subject.x * 0.5, 2.4, 9.8)
			var z := smoothstep(0.38, 0.45, clampf(t / length, 0.0, 1.0))
			look = look.lerp(_subject + Vector3(0, -0.4, 0), z)
			fov = lerpf(46.0, 25.0, z)
	_camera.fov = fov
	_camera.look_at_from_position(at, look)
	_camera.current = true


# --- subtitles --------------------------------------------------------------------------------

## cuts the narration into short bits. each word gets its share of the voice by its length
static func _split(text: String) -> Array:
	var words := text.strip_edges().split(" ", false)
	var weights: Array[float] = []
	var sum := 0.0
	for w in words:
		var last := w.right(1)
		var n := w.length() + 1.6 + (4.5 if last in [".", "?", "!", ":"] else (2.0 if last in [",", ";"] else 0.0))
		weights.append(n)
		sum += n
	var lines: Array = []
	var line := {"words": [], "from": 0.0, "to": 0.0}
	var letters := 0
	var left := text.strip_edges().length()
	var at := 0.0
	for i in words.size():
		line.words.append({"text": words[i], "at": at / sum})
		at += weights[i]
		letters += words[i].length() + 1
		left -= words[i].length() + 1
		line.to = at / sum
		var stop := words[i].right(1) in [".", "?", "!", ":"]
		var next := words[i + 1].length() if i + 1 < words.size() else 0
		if i == words.size() - 1 or (letters + next > 40 and left > 14) or (stop and letters > 12):
			lines.append(line)
			line = {"words": [], "from": line.to, "to": line.to}
			letters = 0
	return lines


func _subtitle(t: float) -> void:
	var p := clampf((t - 0.35) / maxf(0.1, voice_seconds(parts[part].scene)), 0.0, 1.0)
	var line: Dictionary = _lines[-1]
	for l: Dictionary in _lines:
		if p < l.to:
			line = l
			break
	var text := ""
	for i in line.words.size():
		var w: Dictionary = line.words[i]
		var next: float = line.words[i + 1].at if i + 1 < line.words.size() else line.to
		var plain: String = w.text.replace("[", "[lb]")
		if t > 0.35 and p >= w.at and p < next:
			text += "[color=#a3261d]%s[/color] " % plain
		else:
			text += plain + " "
	if text != _shown:
		_shown = text
		_words.text = text.strip_edges()
	_strip.pivot_offset = _strip.size / 2
	_strip.rotation = sin(float(parts[part].start) * 7.0) * 0.012
