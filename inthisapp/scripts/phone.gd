extends Node
## the android side (addons/storypress). on a computer everything still runs, just without
## voices, export and saved keys.

signal voice_done(id: String, ok: bool, milliseconds: int)
signal export_done(ok: bool, uri: String, message: String)

var press: Object
var _desk_secrets := {}


func _ready() -> void:
	if Engine.has_singleton("StoryPress"):
		press = Engine.get_singleton("StoryPress")
		# the plugin answers from its own threads, so come back to the main one first
		press.connect("voice_done", func(id: String, ok: bool, ms: int) -> void: voice_done.emit(id, ok, ms), CONNECT_DEFERRED)
		press.connect("export_done", func(ok: bool, uri: String, text: String) -> void: export_done.emit(ok, uri, text), CONNECT_DEFERRED)
		press.voiceStart()


func can_export() -> bool:
	return press != null


func secret(key: String) -> String:
	return press.secretGet(key) if press else _desk_secrets.get(key, "")


func set_secret(key: String, value: String) -> void:
	if press:
		if not press.secretSet(key, value):
			push_warning("the key could not be stored")
	else:
		_desk_secrets[key] = value


func last_crash() -> String:
	return press.lastCrash() if press else ""


func network() -> String:
	return press.networkKey() if press else "desk"


## waits until the text to speech engine woke up. false: this phone has none
func voice_ready() -> bool:
	if press == null:
		return false
	var waited := 0.0
	while press.voiceState() == "waiting" and waited < 8.0:
		waited += get_process_delta_time()
		await get_tree().process_frame
	return press.voiceState() == "ready"
