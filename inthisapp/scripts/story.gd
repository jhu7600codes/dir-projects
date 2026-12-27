class_name Story
## the one json shape every story source has to produce, and the strict check for it.

const MAX_SCENES := 14
const MAX_CHARACTERS := 4
const MAX_NARRATION := 320

const STORY_KEYS := ["title", "kind", "rule", "genre", "mood", "scenes"]
const SCENE_KEYS := ["location", "time", "weather", "camera", "narration", "characters"]
const CHARACTER_KEYS := ["model", "name", "position", "action", "emotion", "prop"]


## returns what is wrong, in words an llm can act on. empty means the story is fine.
static func check(story: Variant) -> PackedStringArray:
	var bad := PackedStringArray()
	if not story is Dictionary:
		bad.append("the answer must be one json object")
		return bad
	_keys(story, STORY_KEYS, "story", bad)
	_text(story, "title", 80, "story", bad)
	_text(story, "rule", 200, "story", bad)
	_one_of(story, "kind", Catalog.KINDS.keys(), "story", bad)
	_one_of(story, "genre", Catalog.GENRES, "story", bad)
	_one_of(story, "mood", Catalog.MOODS, "story", bad)
	var scenes: Variant = story.get("scenes")
	if not scenes is Array:
		bad.append("story.scenes must be a list")
		return bad
	if scenes.is_empty() or scenes.size() > MAX_SCENES:
		bad.append("story.scenes must have 1 to %d scenes" % MAX_SCENES)
	for i in scenes.size():
		_check_scene(scenes[i], "scenes[%d]" % i, bad)
	return bad


static func _check_scene(scene: Variant, at: String, bad: PackedStringArray) -> void:
	if not scene is Dictionary:
		bad.append(at + " must be an object")
		return
	_keys(scene, SCENE_KEYS, at, bad)
	_one_of(scene, "location", Catalog.LOCATIONS.keys(), at, bad)
	_one_of(scene, "time", Catalog.TIMES.keys(), at, bad)
	_one_of(scene, "weather", Catalog.WEATHERS.keys(), at, bad)
	_one_of(scene, "camera", Catalog.CAMERAS.keys(), at, bad)
	_text(scene, "narration", MAX_NARRATION, at, bad)
	var people: Variant = scene.get("characters")
	if not people is Array:
		bad.append(at + ".characters must be a list")
		return
	if people.size() > MAX_CHARACTERS:
		bad.append("%s.characters: at most %d" % [at, MAX_CHARACTERS])
	var taken := {}
	for i in people.size():
		var who := "%s.characters[%d]" % [at, i]
		var c: Variant = people[i]
		if not c is Dictionary:
			bad.append(who + " must be an object")
			continue
		_keys(c, CHARACTER_KEYS, who, bad)
		_one_of(c, "model", Catalog.CHARACTERS.keys(), who, bad)
		_one_of(c, "position", Catalog.POSITIONS.keys(), who, bad)
		_one_of(c, "action", Catalog.ACTIONS.keys(), who, bad)
		_one_of(c, "emotion", Catalog.EMOTIONS.keys(), who, bad)
		_one_of(c, "prop", Catalog.PROPS.keys(), who, bad)
		if not c.get("name") is String or c.name.length() > 40:
			bad.append(who + ".name must be a short text")
		if taken.has(c.get("position")):
			bad.append(who + ".position is already taken in this scene")
		taken[c.get("position")] = true


static func _keys(d: Dictionary, allowed: Array, at: String, bad: PackedStringArray) -> void:
	for k in d:
		if not k in allowed:
			bad.append("%s has an unknown key \"%s\"" % [at, k])


static func _text(d: Dictionary, key: String, longest: int, at: String, bad: PackedStringArray) -> void:
	var v: Variant = d.get(key)
	if not v is String or v.strip_edges().is_empty():
		bad.append("%s.%s must be a text" % [at, key])
	elif v.length() > longest:
		bad.append("%s.%s is longer than %d letters" % [at, key, longest])


static func _one_of(d: Dictionary, key: String, allowed: Array, at: String, bad: PackedStringArray) -> void:
	var v: Variant = d.get(key)
	if not v is String or not v in allowed:
		bad.append("%s.%s is \"%s\", allowed: %s" % [at, key, str(v), ", ".join(allowed)])


static func opening(kind: String) -> String:
	return "in this %s" % kind


static func blank_scene(like: Dictionary = {}) -> Dictionary:
	return {
		"location": like.get("location", "town_square"), "time": like.get("time", "day"),
		"weather": like.get("weather", "none"), "camera": "wide", "narration": "and then...",
		"characters": like.get("characters", []).duplicate(true),
	}


static func blank_character(position: String) -> Dictionary:
	return {
		"model": "neighbour", "name": "", "position": position,
		"action": "idle", "emotion": "neutral", "prop": "none",
	}


## the first thing that was ever filmed here. handy to test the export without any generator.
static func example() -> Dictionary:
	return {
		"title": "The Second Verse", "kind": "town", "genre": "horror", "mood": "eerie",
		"rule": "nobody is allowed to whistle after dark",
		"scenes": [{
			"location": "main_street", "time": "night", "weather": "fog", "camera": "push_in",
			"narration": "in this town, nobody is allowed to whistle after dark.",
			"characters": [
				{"model": "traveller", "name": "Pim", "position": "left", "action": "walk_in", "emotion": "neutral", "prop": "lantern"},
				{"model": "stranger", "name": "", "position": "far", "action": "idle", "emotion": "suspicious", "prop": "none"},
			],
		}],
	}
