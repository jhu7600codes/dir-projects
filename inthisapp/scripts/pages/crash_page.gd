class_name CrashPage
extends Page
## what the phone wrote down when the app fell over


func _init() -> void:
	super()
	heading("what happened")
	var text := Diary.report()
	var copy := Look.button("copy all of it", func() -> void: pass, 40, true)
	copy.pressed.connect(func() -> void:
		DisplayServer.clipboard_set(text)
		copy.text = "copied")
	body.add_child(copy)
	scroller().add_child(Look.note(text, 22))
