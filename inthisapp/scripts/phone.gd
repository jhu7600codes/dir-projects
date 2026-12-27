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
		_wake_voice.call_deferred()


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


## krala's rule: the chosen engine, or google's, or whatever the phone has
func _wake_voice() -> void:
	var s: Dictionary = Store.settings
	press.voiceStart(s.engine, s.voice_en, s.voice_ru)


## {engine, engines, voices}, see Narrator.list
func voices() -> Dictionary:
	var found: Variant = JSON.parse_string(press.voiceList()) if press else null
	return found if found is Dictionary else {"engine": "", "engines": {}, "voices": []}


## waits until the text to speech engine woke up. false: this phone has none
func voice_ready() -> bool:
	if press == null:
		return false
	_wake_voice()
	var start := Time.get_ticks_msec()
	while press.voiceState() == "waiting" and Time.get_ticks_msec() - start < 20000:
		await get_tree().process_frame
	return press.voiceState() == "ready"
