class_name Voices
## has the phone read every scene into a wav file. files are kept, so an edit only re-reads
## the scenes that changed.

signal progress(done: int, all: int)

var _answers := {}
var cancelled := false


## one {"path", "seconds"} per scene. seconds is 0 where there is no voice
func read_out(story: Dictionary) -> Array:
	var out: Array = []
	for s: Dictionary in story.scenes:
		out.append({"path": "", "seconds": 0.0})
	if Store.settings.read_aloud == "no":
		return out
	Diary.doing("voice", "waking up")
	if not await Phone.voice_ready():
		Diary.doing("")
		return out
	Phone.voice_done.connect(_on_done)
	var rate: float = Store.settings.voice_rate
	var pitch: float = Store.settings.voice_pitch
	var keep := {}
	for i in story.scenes.size():
		if cancelled:
			break
		progress.emit(i, story.scenes.size())
		var text: String = story.scenes[i].narration
		var id := "%s|%.2f|%.2f" % [text, rate, pitch]
		var file := "%s.wav" % id.md5_text()
		var path := ProjectSettings.globalize_path("user://voice/" + file)
		keep[file] = true
		var ms := _length("user://voice/" + file)
		if ms == 0:
			_answers.erase(file)
			Diary.doing("voice", "scene %d of %d" % [i + 1, story.scenes.size()])
			Phone.press.speak(file, text, path, rate, pitch)
			var start := Time.get_ticks_msec()
			while not _answers.has(file) and not cancelled and Time.get_ticks_msec() - start < 25000:
				await Phone.get_tree().process_frame
			ms = _answers.get(file, 0)
		if ms > 0:
			out[i] = {"path": path, "seconds": ms / 1000.0}
	Phone.voice_done.disconnect(_on_done)
	_tidy(keep)
	Diary.doing("")
	return out


func _on_done(id: String, ok: bool, ms: int) -> void:
	_answers[id] = ms if ok else 0


## the plugin always writes a plain 44 byte header, 16 bit mono
static func _length(path: String) -> int:
	var f := FileAccess.open(path, FileAccess.READ)
	if f == null or f.get_length() < 1000:
		return 0
	f.seek(24)
	var rate := f.get_32()
	f.seek(40)
	var bytes := f.get_32()
	# a half written file from a crash does not match its own header
	if rate < 4000 or bytes != f.get_length() - 44:
		return 0
	return int(bytes * 500.0 / rate)


static func _tidy(keep: Dictionary) -> void:
	var files := DirAccess.get_files_at("user://voice")
	if files.size() > 200:
		for f in files:
			if not keep.has(f):
				DirAccess.remove_absolute("user://voice/" + f)
