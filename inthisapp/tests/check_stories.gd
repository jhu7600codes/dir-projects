extends Node
## godot --headless -s tests/run.gd -- check_stories.gd
## tells a few hundred offline stories and checks each one like an llm answer


func _ready() -> void:
	run()


func run() -> void:
	var bad := 0
	var teller := OfflineTeller.new()
	var stories: Array = []
	for i in 300:
		stories.append(teller.surprise())
	for idea in ["In this town, nobody is allowed to sleep after midnight.", "everyone has a pet skeleton", "in this world where the sea is asleep...", "никто не говорит правду", "x {hero} {0} [b]"]:
		for kind in ["town", "world"]:
			stories.append(teller.from_idea(idea, kind))
	stories.append(Story.example())
	for s: Dictionary in stories:
		var wrong := Story.check(s)
		for scene: Dictionary in s.scenes:
			if "{" in scene.narration and not "{hero} {0}" in s.rule:
				wrong.append("a word was not filled in: " + scene.narration)
			for c: Dictionary in scene.characters:
				if not Catalog.PROPS.has(c.prop):
					wrong.append("prop")
		if wrong:
			bad += 1
			print(s.title, ": ", wrong)
	var rules := {}
	for i in 300:
		rules[stories[i].rule] = true
	print("%d stories, %d broken, %d different rules in 300 surprises" % [stories.size(), bad, rules.size()])
	var broken := Story.example()
	broken.scenes[0].characters[0].action = "explode"
	broken.extra = 1
	print("must complain twice: ", Story.check(broken).size())
	for f: String in Catalog.PROP_FILES:
		assert(ResourceLoader.exists("res://assets/props/%s.gltf" % Catalog.PROP_FILES[f][0]))
	print(JSON.stringify(stories[0], " ").left(700))
	for i in 3:
		print("---- ", stories[i].title, " / ", stories[i].mood)
		for sc in stories[i].scenes:
			print("  ", sc.narration)
	print(OfflineTeller.clean_rule("In this town, nobody sleeps..."), " | ", OfflineTeller.clean_rule("in this world where the sea is asleep..."))
	get_tree().quit(1 if bad else 0)
