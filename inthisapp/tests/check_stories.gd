extends Node
## godot --headless -s tests/run.gd -- check_stories.gd
## tells a lot of offline stories and checks each one like an llm answer


func _ready() -> void:
	run()


func run() -> void:
	var bad := 0
	var teller := OfflineTeller.new()
	var stories: Array = []
	var last := ""
	var ids := {}
	for i in 100:
		stories.append(teller.surprise())
		var id: String = Store.history.rules[-1]
		if i < 20 and ids.has(id):
			bad += 1
			print("told again too early: ", id)
		ids[id] = true
		if i < 12 and Store.history.whys[-1] == last:
			bad += 1
			print("same reason twice in a row: ", last)
		last = Store.history.whys[-1]
	print("%d different stories" % ids.size())
	for idea in ["In this town, nobody is allowed to sleep after midnight.", "everyone has a pet skeleton", "in this world where the sea is asleep...", "никто не говорит правду", "x {hero} {0} [b]"]:
		for mood in [""] + Catalog.MOODS:
			stories.append(teller.from_idea(idea, "town", "", mood))
	var text := FileAccess.get_file_as_string("res://tests/my_story.txt")
	var mine := teller.from_idea(text, "town")
	stories.append(mine)
	stories.append(Story.example())
	var spoken := " ".join(mine.scenes.map(func(s: Dictionary) -> String: return s.narration))
	if " ".join(text.split("\n", false)) != spoken:
		bad += 1
		print("a pasted story lost words")
	for s: Dictionary in stories:
		var wrong := Story.check(s)
		if s.scenes.size() == Story.MAX_SCENES:
			wrong.append("too long")
		for scene: Dictionary in s.scenes:
			if "{" in scene.narration and not "{hero} {0}" in s.rule:
				wrong.append("a word was not filled in: " + scene.narration)
			if s != mine and scene.narration.length() > 160:
				wrong.append("long line: " + scene.narration)
		if wrong:
			bad += 1
			print(s.title, ": ", wrong)
	print("%d stories, %d broken" % [stories.size(), bad])
	for sc: Dictionary in mine.scenes:
		print(sc.location, " ", sc.time, " ", sc.camera, " | ", sc.narration, " | ", ", ".join(sc.characters.map(func(c: Dictionary) -> String: return "%s %s %s %s" % [c.name if c.name else c.model, c.action, c.emotion, c.prop])))
	var broken := Story.example()
	broken.scenes[0].characters[0].action = "explode"
	broken.extra = 1
	print("must complain twice: ", Story.check(broken).size())
	for f: String in Catalog.PROP_FILES:
		assert(ResourceLoader.exists("res://assets/props/%s.gltf" % Catalog.PROP_FILES[f][0]))
	print(OfflineTeller.clean_rule("In this town, nobody sleeps..."), " | ", OfflineTeller.clean_rule("in this world where the sea is asleep..."))
	get_tree().quit(1 if bad else 0)
