class_name OfflineTeller
## invents stories without any internet, by mixing hand written rules, people, places, conflicts,
## twists and endings from data/*.json. add your own lines there.

var _rules: Array = JSON.parse_string(FileAccess.get_file_as_string("res://data/rules.json"))
var _parts: Dictionary = JSON.parse_string(FileAccess.get_file_as_string("res://data/parts.json"))
var _words := {}
var _cast := {}

const NIGHT_WORDS := ["night", "dark", "midnight", "moon", "sleep", "dream", "star"]
## words in a typed rule that point to a place
const HINTS := {
	"graveyard": ["dead", "grave", "ghost", "bury", "funeral"], "old_crypt": ["crypt", "tomb", "stairs", "skeleton"],
	"pine_forest": ["tree", "forest", "wood", "wolf", "bear"], "lake_shore": ["water", "lake", "sea", "fish", "swim", "boat"],
	"bedroom": ["sleep", "dream", "bed", "mirror", "wake"], "kitchen": ["cook", "soup", "bread", "spoon"],
	"diner": ["eat", "food", "dinner", "burger", "coffee", "restaurant"], "main_street": ["car", "road", "street", "bus", "drive", "shop"],
	"rooftop": ["roof", "bird", "fly", "moon"], "hilltop": ["hill", "sun", "sky", "wind", "echo"],
	"pumpkin_field": ["pumpkin", "farm", "grow", "harvest"], "living_room": ["house", "home", "door", "family", "tv", "phone"],
	"back_alley": ["steal", "secret", "trash", "hide", "crime"],
}
const NAMES_FOR := {"skeleton": ["skeleton", "bones"], "wizard": ["wizard", "magic"], "witch": ["witch", "spell"],
	"knight": ["knight", "sword", "king"], "child": ["child", "children", "kid", "school"], "baker": ["bread", "cake", "baker"]}


## a random story. nothing to ask, nothing to choose
func surprise() -> Dictionary:
	var mood: String = Store.fresh_pick("moods", Catalog.MOODS, 3)
	var told: Array = Store.history.rules
	# hand written rules first. the more of them were told, the more often a new one is invented
	var left := _rules.filter(func(r: Dictionary) -> bool: return not r.id in told)
	if left.is_empty() or randf() < 0.1 + 0.6 * told.size() / _rules.size():
		if left.is_empty() and Store.history.invented.size() > 250:
			Store.history.invented = Store.history.invented.slice(-100)
			Store.forget("rules")
		return _with_rule(_invent(), ["town", "world"].pick_random(), "", mood)
	var fits := left.filter(func(r: Dictionary) -> bool: return mood in r.moods)
	if fits.is_empty():
		fits = left
	var rule: Dictionary = fits.pick_random()
	Store.remember("rules", rule.id, _rules.size())
	if not mood in rule.moods:
		mood = rule.moods.pick_random()
	var genre: String = _least_used("genres", rule.genres)
	return _tell(rule, ["town", "town", "world"].pick_random(), genre, mood)


## a story around a rule somebody typed
func from_idea(idea: String, kind: String, genre := "", mood := "") -> Dictionary:
	return _with_rule(clean_rule(idea), kind, genre, mood)


## "In this town, nobody sleeps..." -> "nobody sleeps"
static func clean_rule(idea: String) -> String:
	var re := RegEx.create_from_string("(?i)^\\s*in\\s+(this|a|the)\\s+(world|town)\\s*(where\\b)?[\\s,.:…-]*")
	var text := re.sub(idea.strip_edges(), "").replace("\n", " ").strip_edges()
	while text.length() > 0 and text.right(1) in [".", "…", ",", " "]:
		text = text.left(-1)
	if text.length() > 1 and not text.begins_with("I ") and not text.begins_with("I'") and text[1] == text[1].to_lower():
		text = text[0].to_lower() + text.substr(1)
	return text.left(200)


func _least_used(kind: String, options: Array) -> String:
	return Store.fresh_pick(kind, options, 4)


func _invent() -> String:
	var p: Dictionary = _parts.invented
	var rule := ""
	for i in 40:
		rule = "%s %s %s" % [p.who.pick_random(), p.must.pick_random(), p.when.pick_random()]
		rule = rule.strip_edges()
		if not rule in Store.history.invented:
			break
	Store.remember("invented", rule, 300)
	return rule


func _with_rule(text: String, kind: String, genre: String, mood: String) -> Dictionary:
	if mood.is_empty():
		mood = Store.fresh_pick("moods", Catalog.MOODS, 3)
	if genre.is_empty():
		genre = Store.fresh_pick("genres", Catalog.GENRES, 4)
	var low := " " + text.to_lower() + " "
	var ban := false
	for w in ["never", "nobody", "no one", "must", "can't", "cannot", "not allowed", "forbidden", "don't", "illegal", "banned", "has to", "have to", "may only", "нельзя", "никто", "запрещ"]:
		ban = ban or w in low
	var places: Array = []
	for place: String in HINTS:
		for w: String in HINTS[place]:
			if w in low and not place in places:
				places.append(place)
	if places.is_empty():
		places = [Store.fresh_pick("places", Catalog.LOCATIONS.keys(), 8)]
	var style := "ban" if ban else "state"
	var rule := {
		"id": "", "rule": text, "places": places,
		"normal": _parts.normals.pick_random(),
		"want": _parts["wants_" + style].pick_random(), "break": _parts["breaks_" + style].pick_random(),
		"result": _parts["results_" + style].pick_random(), "twist": _parts.twists[mood].pick_random(),
		"end": _parts.ends[mood].pick_random(), "act": ["sneak", "use_item", "walk_in", "step_back", "talk"].pick_random(),
		"time": "night" if NIGHT_WORDS.any(func(w: String) -> bool: return w in low) else ["dusk", "night", "day"].pick_random(),
	}
	for w in ["rain", "snow"]:
		if w in low:
			rule.weather = w
	for model: String in NAMES_FOR:
		for w: String in NAMES_FOR[model]:
			if w in low:
				rule.guest = model
	return _tell(rule, kind, genre, mood)


# --- telling ----------------------------------------------------------------------------------

func _tell(rule: Dictionary, kind: String, genre: String, mood: String) -> Dictionary:
	_choose_people(rule, genre)
	var home: String = rule.places[0]
	var other: String = rule.places[-1]
	var town: String = Store.fresh_pick("places", ["town_square", "main_street", "hilltop", "rooftop", "diner"], 3)
	var sky: String = rule.get("weather", {
		"eerie": ["fog", "none", "leaves"], "tense": ["rain", "fog", "none"], "sad": ["rain", "snow", "leaves"],
		"cozy": ["none", "leaves", "snow", "fireflies"], "silly": ["none", "none", "leaves"], "hopeful": ["none", "fireflies", "leaves"],
	}[mood].pick_random())
	var day: String = rule.time
	var before := "day" if day in ["night", "dusk"] else "dawn"
	var dark := mood in ["eerie", "tense"]

	var twist: String = rule.twist
	var end: String = rule.end

	var scenes: Array = []
	scenes.append(_scene(home, day, sky, "push_in" if dark else "wide", "%s, %s." % [Story.opening(kind), rule.rule], [
		_who("elder", "left", "talk", "neutral"), _who("friend", "right", "idle", "suspicious" if dark else "happy"),
	]))
	scenes.append(_scene(town, before, "none" if sky == "fog" else sky, "pan_right", rule.normal, [
		_who("friend", "left", "walk_in", "neutral"), _who("crowd", "right", ["talk", "idle", "argue"].pick_random(), ["happy", "confused", "proud"].pick_random()),
	]))
	if Store.settings.length != "short":
		scenes.append(_scene(town, before, "none", "close_up" if dark else "handheld", _parts.warnings.pick_random(), [
			_who("elder", "center", "talk", "suspicious" if dark else "proud"),
		]))
	scenes.append(_scene(home, before, "none", "close_up", _parts.details.pick_random(), [
		_who("hero", "center", ["idle", "cheer", "use_item"].pick_random(), ["happy", "proud", "neutral"].pick_random()),
	]))
	if Store.settings.length != "short" or rule.id != "":
		scenes.append(_scene(other, day, sky, "pan_left", rule.want, [
			_who("hero", "left", "idle", "confused" if mood != "sad" else "sad"), _who("friend", "right", "talk", "neutral"),
		]))
	scenes.append(_scene(home, day, sky, "push_in", rule["break"], [
		_who("hero", "center", rule.act, "scared" if dark else "proud"),
	]))
	var reaction: Array = [["shake", "scared"], ["step_back", "surprised"], ["hide", "scared"]] if dark else [["jump", "surprised"], ["step_back", "surprised"], ["spin", "confused"]]
	var r: Array = reaction.pick_random()
	var result := [_who("hero", "left", r[0], r[1])]
	result.append(_who("guest", "far" if dark else "right", ["rise", "appear", "walk_in"].pick_random(), "suspicious" if dark else "surprised"))
	scenes.append(_scene(home, "night" if dark else day, sky, "crash_zoom" if dark else "low_angle", rule.result, result))
	scenes.append(_scene(other, "night" if dark else day, sky, "orbit", twist, [
		_who("hero", "left", "idle", "surprised" if mood != "sad" else "sad"),
		_who("guest", "right", ["talk", "idle"].pick_random(), {"eerie": "neutral", "tense": "suspicious", "sad": "sad", "cozy": "in_love", "silly": "proud", "hopeful": "happy"}[mood]),
	]))
	scenes.append(_scene(town if mood in ["cozy", "hopeful", "silly"] else home, {"eerie": "night", "tense": "night", "sad": "dusk", "cozy": "dusk", "silly": "day", "hopeful": "dawn"}[mood], sky, "pull_out", end, [
		_who("hero", "left", {"eerie": "idle", "tense": "idle", "sad": "sit", "cozy": "sit", "silly": "dance", "hopeful": "cheer"}[mood], {"eerie": "neutral", "tense": "suspicious", "sad": "sad", "cozy": "happy", "silly": "happy", "hopeful": "happy"}[mood]),
		_who("friend", "right", {"eerie": "idle", "tense": "vanish", "sad": "sit", "cozy": "sit", "silly": "dance", "hopeful": "cheer"}[mood], "neutral" if dark else "happy"),
	]))
	return {
		"title": _title(), "kind": kind, "rule": rule.rule, "genre": genre, "mood": mood, "scenes": scenes,
	}


func _choose_people(rule: Dictionary, genre: String) -> void:
	var models := ["traveller", "neighbour", "child", "professor", "captain", "baker", "woodcutter", "witch", "thief", "knight"]
	models.shuffle()
	var hero: String = rule.get("hero", models.pop_back())
	models.erase(hero)
	var friend: String = models.pop_back()
	var guest: String = rule.get("guest", "")
	if guest.is_empty() or guest == hero:
		var odd := ["stranger", "skeleton", "skeleton_wizard", "stranger"] if genre in ["horror", "mystery", "tragedy"] else ["skeleton", "skeleton_thief", "mayor", "stranger", "skeleton_king"]
		odd.erase(hero)
		guest = odd.pick_random()
	models.erase(guest)
	_cast = {
		"hero": {"model": hero, "name": _name(), "prop": ["none", "none", "lantern", "book", "mug", "candle"].pick_random()},
		"friend": {"model": friend, "name": _name(), "prop": ["none", "none", "none", "burger", "book", "pumpkin"].pick_random()},
		"elder": {"model": ["wizard", "mayor", "wizard", "professor"].filter(func(m: String) -> bool: return m != hero and m != friend).pick_random(), "name": _name(), "prop": ["staff", "book", "none"].pick_random()},
		"guest": {"model": guest, "name": "", "prop": "none"},
		"crowd": {"model": models.pop_back(), "name": "", "prop": ["none", "cheese", "mug", "carrot"].pick_random()},
	}
	_words = {
		"hero": _cast.hero.name, "friend": _cast.friend.name, "elder": _cast.elder.name,
		"thing": _parts.things_noun.pick_random(),
	}


func _name() -> String:
	return Store.fresh_pick("names", _parts.names, 24)


func _title() -> String:
	var form: String = _parts.titles.pick_random()
	var words := _words.duplicate()
	if form == "The {thing} Rule":
		words.thing = _parts.things.pick_random()
	return form.format(words)


func _who(role: String, position: String, action: String, emotion: String) -> Dictionary:
	var c: Dictionary = _cast[role]
	return {"model": c.model, "name": c.name, "position": position, "action": action, "emotion": emotion, "prop": c.prop}


func _scene(location: String, time: String, weather: String, camera: String, text: String, people: Array) -> Dictionary:
	return {
		"location": location, "time": time, "weather": weather, "camera": camera,
		"narration": text.format(_words), "characters": people,
	}
