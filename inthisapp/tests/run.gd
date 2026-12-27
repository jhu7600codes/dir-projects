extends SceneTree
## godot --headless -s tests/run.gd -- check_stories.gd
## a -s script is compiled before the autoloads exist, so the real test is loaded a moment later


func _init() -> void:
	start.call_deferred()


func start() -> void:
	var file := OS.get_cmdline_user_args()[0]
	var script: GDScript = load(file if file.is_absolute_path() else "res://tests/" + file)
	if script == null or not script.can_instantiate():
		quit(1)
		return
	root.add_child(script.new())
