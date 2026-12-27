class_name OfflineTeller
## tells stories without any internet. the stories are in data/tales.txt, every one with its own
## reason behind the rule; scripts/director.gd puts them on the stage.

const GIRLS := ["Maya", "Nina", "Lena", "Zoe", "Alice", "Mila", "Vera", "Ruby", "Nora", "Ivy", "Dasha", "Emma", "Luna", "Kira"]
const BOYS := ["Dan", "Leo", "Max", "Sam", "Oscar", "Milo", "Ben", "Alex", "Finn", "Hugo", "Mark", "Timur", "Theo", "Nick"]
const BANS := ["never", "nobody", "no one", "must", "can't", "cannot", "not allowed", "forbidden", "don't", "illegal", "banned", "has to", "have to", "only", "нельзя", "никто", "запрещ"]
## a text with at least this many sentences is a finished story, not a rule
const OWN_STORY := 4
const MOST_LETTERS := 6000

static var _tales: Array = []


static func tales() -> Array:
	if _tales.is_empty():
		_tales = _load(FileAccess.get_file_as_string("res://data/tales.txt"))
	return _tales


static func _load(text: String) -> Array:
	var out: Array = []
	var t := {}
	var place := {}
	for raw in text.split("\n"):
		var line := raw.strip_edges()
		if line.is_empty() or line.begins_with("#"):
			continue
		if line.begins_with("== "):
			t = {"id": line.substr(3), "why": "", "genre": [], "mood": [], "kind": "", "sets": [], "lines": []}
			out.append(t)
			place = {}
		elif line.begins_with("@ "):
			var p := line.substr(2).split(" ", false)
			place = {"at": p[0], "time": p[1] if p.size() > 1 else "", "weather": p[2] if p.size() > 2 else "none"}
		elif line.begins_with("> "):
			var people: Array = []
			for who in line.substr(2).split(",", false):
				people.append(Array(who.strip_edges().split(" ", false)))
			t.lines[-1]["do"] = people
		elif t.lines.is_empty() and place.is_empty():
			var key := line.get_slice(" ", 0)
			var value := line.substr(key.length() + 1)
			if key == "set":
				var words := {}
				for pair in value.split(";", false):
					words[pair.get_slice("=", 0).strip_edges()] = pair.get_slice("=", 1).strip_edges()
				t.sets.append(words)
			elif key == "genre":
				t.genre = Array(Catalog.GENRES).filter(func(g: String) -> bool: return g in value)
			elif key == "mood":
				t.mood = Array(value.split(" ", false))
			else:
				t[key] = value
		else:
			var l := place.duplicate()
			l["text"] = line.trim_prefix("~")
			l["extra"] = line.begins_with("~")
			t.lines.append(l)
	for tale: Dictionary in out:
		if tale.sets.is_empty():
			tale.sets.append({})
	return out


## a random story. nothing to ask, nothing to choose
func surprise() -> Dictionary:
	var all: Array = []  # [tale, number of the set, key]
	for t: Dictionary in tales():
		if not t.id.begins_with("idea_"):
			for i in t.sets.size():
				all.append([t, i, "%s/%d" % [t.id, i]])
	var told: Array = Store.history.rules
	var left := all.filter(func(a: Array) -> bool: return not a[2] in told)
	# another version of a story comes much later than the story itself
	var new := left.filter(func(a: Array) -> bool: return not told.any(func(k: String) -> bool: return k.get_slice("/", 0) == a[0].id))
	if new:
		left = new
	if left.is_empty():
		# everything was told. begin again with what was told longest ago
		left = all.duplicate()
		left.sort_custom(func(a: Array, b: Array) -> bool: return told.find(a[2]) < told.find(b[2]))
		left = left.slice(0, 8)
	# not the same kind of reason twice in a row
	var other := left.filter(func(a: Array) -> bool: return not a[0].why in Store.history.whys)
	var pick: Array = (other if other else left).pick_random()
	Store.remember("rules", pick[2], all.size())
	Store.remember("whys", pick[0].why, 3)
	var t: Dictionary = pick[0]
	return _tell(t, t.sets[pick[1]], t.kind if t.kind else ["town", "world"].pick_random() as String, "", "")


## a story around a rule somebody typed, or their own whole story acted out
func from_idea(idea: String, kind: String, genre := "", mood := "") -> Dictionary:
	if is_story(idea):
		return act_out(idea, kind, genre, mood)
	var rule := clean_rule(idea)
	var low := " %s " % rule.to_lower()
	var style := "idea_ban" if BANS.any(func(w: String) -> bool: return w in low) else "idea_state"
	var fits := tales().filter(func(t: Dictionary) -> bool: return t.id.begins_with(style))
	for want: Array in [[mood, "mood"], [genre, "genre"]]:
		var better := fits.filter(func(t: Dictionary) -> bool: return want[0] in t[want[1]])
		if better:
			fits = better
	var ids := fits.map(func(t: Dictionary) -> String: return t.id)
	var id: String = Store.fresh_pick("ideas", ids, 2)
	return _tell(fits[ids.find(id)], {"rule": rule}, kind, genre, mood)


static func is_story(text: String) -> bool:
	return Director.lines_of(text).size() >= OWN_STORY


## "In this town, nobody sleeps..." -> "nobody sleeps"
static func clean_rule(idea: String) -> String:
	var re := RegEx.create_from_string("(?i)^\\s*in\\s+(this|a|the)\\s+(world|town)\\s*(where\\b)?[\\s,.:…-]*")
	var text := re.sub(idea.strip_edges(), "").replace("\n", " ").strip_edges()
	while text.length() > 0 and text.right(1) in [".", "…", ",", " "]:
		text = text.left(-1)
	if text.length() > 1 and not text.begins_with("I ") and not text.begins_with("I'") and text[1] == text[1].to_lower():
		text = text[0].to_lower() + text.substr(1)
	return text.left(200)


## somebody's own story, word for word. only the pictures are made up
func act_out(text: String, kind: String, genre := "", mood := "") -> Dictionary:
	var lines := Director.lines_of(text.left(MOST_LETTERS)).slice(0, Story.MAX_SCENES)
	var low := text.to_lower()
	var opening := low.strip_edges().left(20)
	if opening.begins_with("in this town"):
		kind = "town"
	elif opening.begins_with("in this world"):
		kind = "world"
	if mood.is_empty():
		mood = "hopeful"
		for guess: Array in [["sad", Director.DEATH + "|cry|cried|sad|goodbye"], ["tense", "panic|run|ran|scared|danger|escape"], ["eerie", "dark|ghost|whisper|shadow|disappear|disappears"], ["silly", "funny|laugh|goose|potato|joke"]]:
			if Director.has(guess[1], low):
				mood = guess[0]
				break
	if genre.is_empty():
		genre = {"sad": "tragedy", "tense": "adventure", "eerie": "mystery", "silly": "comedy", "hopeful": "fairy tale"}.get(mood, "fairy tale")
	var director := Director.new()
	director.learn(text)
	var shots: Array = []
	for l in lines:
		shots.append({"text": l})
	var rule := clean_rule(lines[0])
	return {
		"title": _title(rule), "kind": kind, "rule": rule, "genre": genre, "mood": mood,
		"scenes": director.shoot(shots, "town_square", "day", "none"),
	}


# --- telling ----------------------------------------------------------------------------------

func _tell(tale: Dictionary, words: Dictionary, kind: String, genre: String, mood: String) -> Dictionary:
	var girl: String = Store.fresh_pick("names", GIRLS, 16)
	var friend: String = Store.fresh_pick("names", BOYS, 16)
	var fill := words.duplicate()
	# "role" in a set picks who plays, see swap_day
	fill.merge({"kind": kind, "girl": girl, "friend": friend})
	var typed: String = fill.get("rule", "")
	fill.erase("rule")
	var home := _place_for(typed)
	var lines: Array = []
	for l: Dictionary in tale.lines:
		if l.extra and Store.settings.length == "short":
			continue
		# what somebody typed goes in last, so that {brackets} of theirs stay what they are
		var line := {"text": String(l.text).format(fill).replace("{rule}", typed), "at": home[0] if l.at == "auto" else l.at}
		line["time"] = l.time if l.time else home[1]
		line["weather"] = l.weather
		if l.has("do"):
			line["do"] = l.do.map(func(p: Array) -> Array: return [String(p[0]).format(fill if p[0] == "{role}" else {}), p[1], p[2]])
		lines.append(line)
	var director := Director.new({"girl": girl, "friend": friend})
	var rule: String = typed if typed else clean_rule(lines[0].text)
	return {
		"title": _title(rule), "kind": kind, "rule": rule.left(200),
		"genre": genre if genre else tale.genre[0] as String, "mood": mood if mood else tale.mood[0] as String,
		"scenes": director.shoot(lines),
	}


## place and time of day that fit a typed rule
func _place_for(rule: String) -> Array:
	var low := " %s " % rule.to_lower()
	return [
		Director._pick(Director.PLACES, low, Store.fresh_pick("places", ["town_square", "main_street", "hilltop", "lake_shore"], 3)),
		Director._pick(Director.HOURS, low, "night" if Director.has("sleep|sleeps|dream|dreams", low) else "day"),
	]


static func _title(rule: String) -> String:
	var out := ""
	for w in rule.split(" ", false):
		if out.length() + w.length() > 44:
			return out.rstrip(",;:.") + "..."
		out += (" " if out else "") + w
	return out if out else "in this app"
