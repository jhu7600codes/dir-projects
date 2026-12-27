class_name LicensePage
extends Page


func _init() -> void:
	super()
	heading("licenses")
	var v := scroller()
	for f in DirAccess.get_files_at("res://assets/licenses"):
		if f.ends_with(".txt"):
			v.add_child(Look.label(f.trim_suffix(".txt"), 34, true))
			v.add_child(Look.note(FileAccess.get_file_as_string("res://assets/licenses/" + f), 24))
	v.add_child(Look.label("godot engine", 34, true))
	v.add_child(Look.note(Engine.get_license_text(), 24))
