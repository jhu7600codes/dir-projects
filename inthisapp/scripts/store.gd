extends Node
## settings, what was already told, and the shelf of finished stories

const DEFAULTS := {
	"size": "720", "voice_rate": 1.05, "voice_pitch": 1.0, "music": 0.4, "length": "normal",
	"aloud": "yes", "voice_fell": "no", "engine": "", "voice_en": "", "voice_ru": "",
	"drawing": "nice",  # nice, simple
	"film_way": "fast",  # fast, careful
	"narrator": "boy",  # boy, girl, any
	"brain": "offline",  # offline, gemini, server
	"gemini_model": "gemini-flash-latest", "gemini_proxy": "auto", "krala_site": "",
	"server_url": "", "server_model": "",
}

var settings := DEFAULTS.duplicate()
var history := {"rules": [], "invented": [], "names": [], "genres": [], "moods": [], "places": [], "whys": [], "ideas": []}
var _players := {}


func _ready() -> void:
	DirAccess.make_dir_recursive_absolute("user://stories")
	DirAccess.make_dir_recursive_absolute("user://voice")
	DirAccess.make_dir_recursive_absolute("user://sounds")
	var saved: Variant = _read("user://settings.json")
	if saved is Dictionary:
		for k: String in DEFAULTS:
			if saved.has(k) and typeof(saved[k]) == typeof(DEFAULTS[k]):
				settings[k] = saved[k]
	var past: Variant = _read("user://history.json")
	if past is Dictionary:
		for k: String in history:
			if past.get(k) is Array:
				history[k] = past[k]


func set_value(key: String, value: Variant) -> void:
	settings[key] = value
	_write("user://settings.json", settings)


## keeps the last things that were used, newest last
func remember(kind: String, value: String, keep: int) -> void:
	var list: Array = history[kind]
	list.erase(value)
	list.append(value)
	while list.size() > keep:
		list.pop_front()
	_write("user://history.json", history)


func forget(kind: String) -> void:
	history[kind] = []
	_write("user://history.json", history)


## random choice that avoids what was used lately
func fresh_pick(kind: String, from: Array, keep: int) -> Variant:
	var left := from.filter(func(x: Variant) -> bool: return not x in history[kind])
	if left.is_empty():
		left = from
	var pick: Variant = left.pick_random()
	remember(kind, pick, mini(keep, from.size() - 1))
	return pick


# --- shelf ------------------------------------------------------------------------------------

func save_story(id: String, story: Dictionary) -> String:
	if id.is_empty():
		id = "%d_%04d" % [Time.get_unix_time_from_system(), randi() % 10000]
	_write("user://stories/%s.json" % id, story)
	return id


## newest first: [{id, title, rule, kind}]
func shelf() -> Array:
	var out: Array = []
	var files := DirAccess.get_files_at("user://stories")
	files.reverse()
	for f in files:
		if f.ends_with(".json"):
			var s := load_story(f.trim_suffix(".json"))
			if not s.is_empty():
				out.append({"id": f.trim_suffix(".json"), "title": s.title, "rule": s.rule, "kind": s.kind})
	return out


func load_story(id: String) -> Dictionary:
	var s: Variant = _read("user://stories/%s.json" % id)
	return s if s is Dictionary and Story.check(s).is_empty() else {}


func delete_story(id: String) -> void:
	DirAccess.remove_absolute("user://stories/%s.json" % id)


func _read(path: String) -> Variant:
	if not FileAccess.file_exists(path):
		return null
	return JSON.parse_string(FileAccess.get_file_as_string(path))


## writes next to the file first, so a crash never leaves half a file
func _write(path: String, data: Variant) -> void:
	var f := FileAccess.open(path + ".new", FileAccess.WRITE)
	if f == null:
		push_error("cannot write %s: %s" % [path, error_string(FileAccess.get_open_error())])
		return
	f.store_string(JSON.stringify(data, "  "))
	f.close()
	DirAccess.rename_absolute(path + ".new", path)


# --- noises -----------------------------------------------------------------------------------

func noise(sound: String, volume := 0.6) -> void:
	if not _players.has(sound):
		var p := AudioStreamPlayer.new()
		p.stream = load("res://assets/sounds/%s.wav" % sound)
		add_child(p)
		_players[sound] = p
	_players[sound].volume_linear = volume
	_players[sound].play()


## music that starts again at its end. godot also plays the sample at loop_end itself, so it has
## to be the last one: one more reads memory behind the sound and kills the app
func music(mood: String) -> AudioStreamWAV:
	var song: AudioStreamWAV = load("res://assets/sounds/music_%s.wav" % mood).duplicate()
	@warning_ignore("integer_division")
	var samples := song.data.size() / (4 if song.stereo else 2)
	song.loop_mode = AudioStreamWAV.LOOP_FORWARD
	song.loop_begin = 0
	song.loop_end = samples - 1
	return song


## a wav on disk with the same sound, because the mp4 mixer cannot look inside the apk
func sound_file(sound: String) -> String:
	var path := "user://sounds/%s.wav" % sound
	if not FileAccess.file_exists(path):
		var stream: AudioStreamWAV = load("res://assets/sounds/%s.wav" % sound)
		stream.save_to_wav(path)
	return ProjectSettings.globalize_path(path)
