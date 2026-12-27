extends Node
## remembers on disk what the app is doing, so after a crash the next start knows where it died.
## it also turns off what the phone could not handle: the voice, or the finer 3d picture.

const FILE := "user://doing.txt"
const REPORT := "user://last_crash.txt"

## "" or the words for the first page
var notice := ""
var _doing := ""
var _asleep := false


func _ready() -> void:
	var last := FileAccess.get_file_as_string(FILE) if FileAccess.file_exists(FILE) else ""
	doing("")
	if last.is_empty():
		return
	var text := "inthisapp %s\nit was: %s\n%s\n%s" % [
		ProjectSettings.get_setting("application/config/version"), last,
		RenderingServer.get_video_adapter_name(), Phone.last_crash()]
	var f := FileAccess.open(REPORT, FileAccess.WRITE)
	if f:
		f.store_string(text)
		f.close()
	match last.get_slice("|", 0):
		"voice":
			# once can be bad luck. the voice only goes away when it happens again right after
			if Store.settings.voice_fell == "yes":
				Store.set_value("aloud", "no")
				notice = "the voice made the app fall over twice, so it is off for now"
			else:
				Store.set_value("voice_fell", "yes")
				notice = "the app fell over while making the voice"
		"3d":
			# the sound has its own thread. when that one died, the picture is not to blame
			if text.contains("name: AudioTrack"):
				notice = "the app fell over while playing a sound"
			else:
				Store.set_value("drawing", "simple")
				notice = "the app fell over while drawing the story, so the picture is simpler now"
		"video":
			Store.set_value("film_way", "careful")
			notice = "the app fell over while making the video, so it works slower and more carefully now"
		_:
			notice = "the app fell over last time"


## what: "voice", "3d", "video" or "" when nothing risky is going on
func doing(what: String, more := "") -> void:
	_doing = what + "|" + more if what else ""
	_save(_doing)


func report() -> String:
	return FileAccess.get_file_as_string(REPORT) if FileAccess.file_exists(REPORT) else ""


## android may close a sleeping app whenever it wants, that is no crash
func _notification(what: int) -> void:
	if what == NOTIFICATION_APPLICATION_PAUSED:
		_asleep = true
		_save("")
	elif what == NOTIFICATION_APPLICATION_RESUMED and _asleep:
		_asleep = false
		_save(_doing)
	elif what == NOTIFICATION_WM_CLOSE_REQUEST:
		_save("")


func _exit_tree() -> void:
	_save("")


func _save(text: String) -> void:
	var f := FileAccess.open(FILE, FileAccess.WRITE)
	if f:
		f.store_string(text)
		f.close()
