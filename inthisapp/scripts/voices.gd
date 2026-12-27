class_name Voices
## has the phone read every scene into a wav file. files are kept, so an edit only re-reads
## the scenes that changed.

signal progress(done: int, all: int)

var _answers := {}
var cancelled := false
## why some page has no voice, "" when all is well
var problem := ""


## one {"path", "seconds"} per scene. seconds is 0 where there is no voice
func read_out(story: Dictionary) -> Array:
	var out: Array = []
	for s: Dictionary in story.scenes:
		out.append({"path": "", "seconds": 0.0})
	if Store.settings.aloud == "no":
		return out
	Diary.doing("voice", "waking up")
	if not await Phone.voice_ready():
		Diary.doing("")
		problem = Phone.press.voiceProblem() if Phone.press else "voices only work on the phone"
		if problem.is_empty():
			problem = "the voice engine did not wake up"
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
		var id := "%s|%.2f|%.2f|%s|%s|%s" % [text, rate, pitch, Store.settings.engine, Store.settings.voice_en, Store.settings.voice_ru]
		var file := "%s.wav" % id.md5_text()
		var path := ProjectSettings.globalize_path("user://voice/" + file)
		keep[file] = true
		var ms := _length("user://voice/" + file)
		if ms == 0:
			Diary.doing("voice", "scene %d of %d" % [i + 1, story.scenes.size()])
			ms = await _read(file, text, path)
			# not a word on the first page: maybe another engine on this phone can do it
			while ms == 0 and i == 0 and not cancelled and Store.settings.engine == "" and Phone.press.voiceNextEngine():
				if await Phone.voice_ready():
					ms = await _read(file, text, path)
		if ms > 0:
			out[i] = {"path": path, "seconds": ms / 1000.0}
			problem = ""
		elif i == 0:
			break  # it will not work for the others either, don't make anybody wait
	Phone.voice_done.disconnect(_on_done)
	if story.scenes.size() > 1:
		_tidy(keep)
	Diary.doing("")
	if not cancelled and Store.settings.voice_fell == "yes":
		Store.set_value("voice_fell", "no")
	return out


## milliseconds, 0 when it failed. the second try takes another voice that is really on the phone
func _read(file: String, text: String, path: String) -> int:
	for again: bool in [false, true]:
		_answers.erase(file)
		Phone.press.speak(file, text, path, Store.settings.voice_rate, Store.settings.voice_pitch, again)
		var start := Time.get_ticks_msec()
		while not _answers.has(file) and not cancelled and Time.get_ticks_msec() - start < 15000:
			await Phone.get_tree().process_frame
		var ms: int = _answers.get(file, 0)
		if ms > 0 or cancelled:
			return ms
		if not _answers.has(file):
			Phone.press.voiceStop()
		if not again or problem.is_empty():
			problem = Phone.press.voiceProblem()
			if problem.is_empty():
				problem = "the voice engine takes too long"
	return 0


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
