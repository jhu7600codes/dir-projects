extends Node
## needs tests/fake_llm.py running on port 8765


func _ready() -> void:
	var t := OnlineTeller.new()
	add_child(t)
	Store.settings.brain = "server"
	Store.settings.server_url = "http://127.0.0.1:8765/v1/"
	Store.settings.server_model = "good-later"
	var story: Dictionary = await t.tell("nobody sneezes", "town", "comedy", "silly")
	print("after mistakes: ", story.get("title", "NOTHING"), " / ", story.get("rule"), " / ", t.error)
	Store.settings.server_model = "always-bad"
	story = await t.tell("", "town", "comedy", "silly")
	print("always bad gives nothing: ", story.is_empty(), " / ", t.error)
	Store.settings.server_model = "denied"
	story = await t.tell("", "town", "comedy", "silly")
	print("denied: ", story.is_empty(), " / ", t.error)
	Store.settings.server_url = "http://127.0.0.1:1"
	story = await t.tell("", "town", "comedy", "silly")
	print("offline: ", story.is_empty(), " / ", t.error)
	Store.settings.server_url = "http://127.0.0.1:8765/v1"
	print("models: ", await t.models())
	get_tree().quit()
