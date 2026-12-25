extends Node
# saved settings and sounds
signal changed
const PATH := "user://robliz.cfg"
var d := {"token": "", "volume": 7, "graphics": "Auto", "fps": false, "camera": "Classic", "move": "Thumbstick", "recent": [], "stage": {}}
var _players: Array[AudioStreamPlayer] = []
var _next := 0

func _ready() -> void:
	var suffix := "" if not OS.is_debug_build() else OS.get_environment("ROBLIZ_USER")
	_path = PATH + suffix
	var f := ConfigFile.new()
	if f.load(_path) == OK:
		for k in d:
			var v = f.get_value("robliz", k, d[k])
			if typeof(v) == typeof(d[k]): d[k] = v
	for i in 8:
		var p := AudioStreamPlayer.new()
		add_child(p); _players.append(p)
	apply()

var _path := PATH

func put(k: String, v) -> void:
	d[k] = v
	var f := ConfigFile.new()
	for x in d: f.set_value("robliz", x, d[x])
	f.save(_path)
	apply(); changed.emit()

func apply() -> void:
	var v: float = d.volume / 10.0
	AudioServer.set_bus_mute(0, v <= 0.0)
	AudioServer.set_bus_volume_db(0, linear_to_db(maxf(v, 0.001)))

func sfx(n: String, vol := 1.0) -> void:
	var p := _players[_next]
	_next = (_next + 1) % _players.size()
	p.stream = load("res://assets/%s.wav" % n)
	p.volume_db = linear_to_db(clampf(vol, 0.001, 1.0)) - 4.0
	p.play()

func quality() -> int: # 0 low, 1 medium, 2 high
	match d.graphics:
		"Low": return 0
		"Medium": return 1
		"High": return 2
	return 1 if OS.has_feature("mobile") else 2
