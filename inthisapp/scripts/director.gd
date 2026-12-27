class_name Director
## turns plain lines of a story into shots: where it is, who is there, what they do, which camera.
## a line can bring its own directions ("> who action emotion"), otherwise the words decide.

const FEMALE := ["girl", "mom", "her_mom", "old_woman", "teacher"]
const MALE := ["friend", "dad", "her_dad", "old", "mayor", "stranger"]

const PLACES := {
	"classroom": "school|class|classroom|teacher|homework|lesson|exam",
	"graveyard": "graveyard|cemetery|funeral|grave|buried",
	"diner": "restaurant|diner|cafe|coffee shop|on a date|burger",
	"kitchen": "kitchen|breakfast|cooking|fridge",
	"bedroom": "bed|bedroom|my room|her room|his room|woke up|fell asleep|pillow",
	"living_room": "home|house|couch|sofa|living room|my parents|mom and dad|our family|my family|the bell rang",
	"main_street": "street|road|car|bus|drive|drove|truck|store|shop|on the way",
	"pine_forest": "forest|woods", "lake_shore": "lake|sea|ocean|beach|river",
	"rooftop": "roof|rooftop", "hilltop": "hill|mountain",
	"back_alley": "alley|police|stole|steal", "old_crypt": "crypt|tomb|cave",
	"town_square": "town hall|square|mayor|crowd|party|festival|contest",
}
const HOURS := {
	"night": "night|midnight|dark|moon|stars", "dawn": "morning|sunrise|woke up", "dusk": "evening|sunset|after school",
	"day": "next day|at noon|lunch|at school|in class",
}
## who is meant, longest first
const PEOPLE := [
	["her_mom", "(her|his) (mom|mum|mother)"], ["her_dad", "(her|his) (dad|father)"],
	["mom", "mom|mum|mother|parents"], ["dad", "dad|father|parents"],
	["teacher", "teacher"], ["mayor", "mayor|judge|president|king"], ["old", "old man|grandpa|grandfather"],
	["old_woman", "old woman|old lady|grandma|grandmother"], ["kid", "little (brother|sister)|brother|sister|baby"],
	["stranger", "stranger|a man|the man|a guy|somebody i don't know"], ["friend", "(best )?friend"],
	["girl", "(a|the|this) girl|girlfriend|crush"],
	["crowd", "everyone|everybody|nobody|no one|people|whole (town|world|class|school)|kids|neighbours|neighbors"],
]
## somebody died. nothing of it is ever shown: that person is just not in the picture
const DEATH := "taken (his|her|their) own life|killed (himself|herself|themselves)|suicide|dies|died|is dead|was dead|is gone|was gone|passed away|funeral"
## words, action, emotion. the first one that fits wins
const DEEDS := [
	["cry|crying|cried|tears|sob|sad|miss (him|her|them|you)", "sit", "sad"],
	["disappear|disappears|disappeared|vanish|vanished|vanishes", "vanish", "surprised"],
	["panic|scared|afraid|terrified|scream|screamed|collapse|horror|remember the rule", "shake", "scared"],
	["ran|run|running|hurry|rush", "run_in", "scared"],
	["say no|says no|said no|refuse|angry|yell|yelled|shout|shouted|fight|argue", "argue", "angry"],
	["say yes|says yes|said yes|kiss|love|like her|like him|girl i like|hug|date", "jump", "in_love"],
	["text|texts|phone|message|call|called", "use_item", "surprised"],
	["notice|noticed|realize|realized|realise|suddenly|but then|strange|weird|doesn't exist|imagining|remember|remembered", "step_back", "confused"],
	["laugh|laughed|happy|fun|smile|smiled|win|won|together|dance|party", "cheer", "happy"],
	["ask|asks|asked|say|says|said|tell|told|talk|talks|talking|decide", "talk", "neutral"],
	["sleep|sleeps|slept|tired|asleep", "sleep", "sleepy"],
	["walk|walks|walked|go|goes|went|came|come|arrive", "walk_in", "neutral"],
	["don't know|why|how|what|confused", "idle", "confused"],
	["eat|cook|make|made|use|build|open|opened", "use_item", "neutral"],
	["must|rule|never|every", "idle", "suspicious"],
]
const THINGS := {
	"phone": "phone|text|texts|message|messages", "open_book": "letter|note|notebook|napkin|napkins|newspaper|paper|poster|posters",
	"book": "book|homework|file|drawer", "burger": "sandwich|burger|popcorn|lunch", "mug": "coffee|tea|soup|cup",
	"candle": "candle|candles|cake", "picture": "photo|picture",
}
const SEATS := ["left", "right", "center", "back_right", "back_left"]
const BUILTIN := {
	"mom": "mom", "dad": "dad", "her_mom": "aunt", "her_dad": "uncle", "teacher": "teacher", "mayor": "mayor",
	"old": "wizard", "old_woman": "witch", "kid": "child", "stranger": "stranger",
}
const CROWD := ["neighbour", "baker", "traveller", "woodcutter", "captain", "thief", "aunt", "uncle"]

static var _made := {}

## role -> {"model", "name"}
var cast := {}
var _names := {}  # name in small letters -> role
var _last := {"she": "girl", "he": "friend"}
var _near: Array = ["crowd"]  # who was in the shot before
var _gone := {}
var _seats := {}
var _crowd: Array = CROWD.duplicate()
var _shot := ""


func _init(names := {}) -> void:
	_crowd.shuffle()
	cast = {"me": {"model": narrator(), "name": "me"}}
	for role: String in BUILTIN:
		cast[role] = {"model": BUILTIN[role], "name": ""}
	cast.girl = {"model": "girl", "name": ""}
	cast.friend = {"model": "friend", "name": ""}
	for role: String in names:
		add(role, names[role])


## the "i" of the story
static func narrator() -> String:
	var who: String = Store.settings.narrator
	return {"boy": "boy", "girl": "girl_b"}.get(who, ["boy", "girl_b"].pick_random())


func add(role: String, called: String) -> void:
	if not cast.has(role):
		cast[role] = {"model": ["friend", "neighbour", "traveller", "thief", "baker"][cast.size() % 5], "name": ""}
	cast[role].name = called.left(40)
	_names[called.to_lower()] = role


## lines: [{"text", and maybe "at", "time", "weather", "do": [[who, action, emotion]]}]
func shoot(lines: Array, at := "town_square", time := "day", weather := "none") -> Array:
	var scenes: Array = []
	for i in lines.size():
		var line: Dictionary = lines[i]
		var low: String = " %s " % String(line.text).to_lower().replace("’", "'")
		var place := at
		if line.has("at"):
			place = line.at
			time = line.get("time", time)
			weather = line.get("weather", "none")
		elif not line.has("do"):
			place = _pick(PLACES, low, at)
			time = _pick(HOURS, low, time)
		if place != at:
			_seats.clear()
			at = place
		var people: Array = line.do if line.has("do") else _read(low)
		var shown := _seat(people)
		var thing := _prop(low)
		if thing != "none" and shown:
			var holder: Dictionary = shown[0]
			for c: Dictionary in shown:
				if c.action == "use_item" or c.action == "pick_up":
					holder = c
					break
			holder.prop = thing
		scenes.append({
			"location": at, "time": time, "weather": "none" if at in Catalog.INDOORS else weather,
			"camera": _camera(i, lines.size(), shown), "narration": line.text, "characters": shown,
		})
	return scenes


static func has(words: String, text: String) -> bool:
	return _find(words, text) >= 0


## where the first of these words stands, whole words only. -1 when none does
static func _find(words: String, text: String) -> int:
	if not _made.has(words):
		_made[words] = RegEx.create_from_string("\\b(?:%s)\\b" % words)
	var m: RegExMatch = _made[words].search(text)
	return m.get_start() if m else -1


static func _pick(from: Dictionary, text: String, otherwise: String) -> String:
	# something said out loud, "come home", does not mean that we are there now
	var plain := RegEx.create_from_string("[\"“”][^\"“”]*[\"“”]").sub(text, " ", true).replace("day and night", "").replace("night and day", "")
	var best := 100000
	var out := otherwise
	for id: String in from:
		var at := _find(from[id], plain)
		if at >= 0 and at < best:
			best = at
			out = id
	return out


## who is in this line and what are they doing, only from the words
func _read(low: String) -> Array:
	var found := {}  # role -> where in the line
	var rest := low
	for p: Array in PEOPLE:
		var at := _find(p[1], rest)
		if at < 0 or found.has(p[0]):
			continue
		if p[0] == "friend" and cast.friend.name == "" or p[0] != "friend":
			found[p[0]] = at
		if p[0] in ["her_mom", "her_dad"]:
			# so that "her mom" is not my mom as well
			rest = RegEx.create_from_string("\\b(her|his) (mom|mum|mother|dad|father)\\b").sub(rest, " ", true)
	for called: String in _names:
		var at := low.find(called)
		if at >= 0:
			found[_names[called]] = at
	for word: String in ["she", "he"]:
		var at := _find("she|her" if word == "she" else "he|him|his", rest)
		if at >= 0 and _last[word] != "" and not found.has(_last[word]):
			found[_last[word]] = at
	var i := _find("i|i'm|me|my|we|us|our", low)
	if i >= 0:
		found["me"] = i
	if has("we|us|together|both", low):
		for who: String in _near:
			if not found.has(who) and who != "crowd":
				found[who] = 900
		if found.size() < 2:
			found[_last.she] = 901
	if has("they|them|their", low) and found.size() < 2:
		for who: String in _near:
			if who != "me" and not found.has(who):
				found[who] = 902
	if found.is_empty():
		for who: String in _near:
			found[who] = 0
	var order := found.keys()
	order.sort_custom(func(a: String, b: String) -> bool: return found[a] < found[b])

	if has(DEATH, low):
		for who: String in order.duplicate():
			if who in ["her_dad", "her_mom", "old", "old_woman"] and found[who] < _find(DEATH, low):
				_gone[who] = true
		var sad: Array = []
		# only who was already there. "his" and "her" here mean the one who died
		for who: String in _near + ["me"]:
			if who != "crowd" and not _gone.has(who) and not sad.any(func(s: Array) -> bool: return s[0] == who):
				sad.append([who, "sit", "sad"])
		return sad.slice(0, 4) if sad else [["me", "sit", "sad"]]

	order = order.filter(func(who: String) -> bool: return not _gone.has(who))
	if order.is_empty():
		order = ["me"]
	for who: String in order:
		if who in FEMALE:
			_last.she = who
		elif who in MALE:
			_last.he = who
	var deed := ["idle", "neutral"]
	for d: Array in DEEDS:
		if has(d[0], low):
			deed = [d[1], d[2]]
			break
	if deed[0] == "vanish" and order == ["me"]:
		order = ["crowd"]
	if deed[1] == "surprised" and deed[0] == "use_item":
		# whoever writes or calls is somewhere else
		var from := _find("from|by", low)
		order = order.filter(func(who: String) -> bool: return from < 0 or found[who] < from)
		if order.is_empty():
			order = ["me"]
	_near = order.slice(0, 4)
	var out: Array = []
	for n in mini(order.size(), 4):
		var shared: bool = deed[1] in ["sad", "happy"] or deed[0] in ["vanish", "run_in"]
		var talks: bool = deed[0] in ["talk", "argue"]
		if n == 0 or (shared and not talks):
			out.append([order[n], deed[0], deed[1]])
		else:
			out.append([order[n], "idle", {"in_love": "happy", "angry": "sad", "confused": "neutral", "scared": "confused"}.get(deed[1], "neutral")])
	return out


## gives everybody a spot. in one place people keep the spot they had
func _seat(people: Array) -> Array:
	var out: Array = []
	var taken := {}
	var crowd: Array = []
	var known: Array = []
	for p: Array in people:
		(crowd if p[0] == "crowd" else known).append(p)
	if known.size() == 1 and crowd.is_empty():
		_put(out, known[0], "center", taken)
		return out
	for p: Array in known:
		var spot: String = _seats.get(p[0], "")
		if spot.is_empty() or taken.has(spot):
			var free := SEATS.filter(func(s: String) -> bool: return not taken.has(s))
			# better not on the spot of somebody who was just here, but nobody hides in the back row for that
			var fresh := free.filter(func(s: String) -> bool: return not s in _seats.values() and not s.begins_with("back"))
			if fresh:
				free = fresh
			spot = free[0]
		_seats[p[0]] = spot
		_put(out, p, spot, taken)
	if crowd:
		var spots := ["left", "right", "back_left", "back_right"] if known.is_empty() else ["back_left", "back_right", "right", "left"]
		for spot: String in spots:
			if out.size() >= (4 if known.is_empty() else mini(4, known.size() + 2)):
				break
			if not taken.has(spot):
				var n: int = spots.find(spot)
				taken[spot] = true
				out.append(_person(_crowd[n], "", spot, crowd[0][1], crowd[0][2]))
	return out


func _put(out: Array, p: Array, spot: String, taken: Dictionary) -> void:
	taken[spot] = true
	var c: Dictionary = cast[p[0]]
	out.append(_person(c.model, c.name, spot, p[1], p[2]))


static func _person(model: String, called: String, spot: String, action: String, emotion: String) -> Dictionary:
	return {"model": model, "name": called, "position": spot, "action": action, "emotion": emotion, "prop": "none"}


## something in the hand, when the words are about it
static func _prop(low: String) -> String:
	for id: String in THINGS:
		if has(THINGS[id], low):
			return id
	return "none"


func _camera(i: int, count: int, people: Array) -> String:
	var pick: Array
	if i == 0:
		pick = ["push_in", "wide"]
	elif i == count - 1:
		pick = ["pull_out"]
	elif people.size() == 1:
		pick = ["close_up", "push_in", "low_angle", "close_up", "handheld"]
		if people[0].emotion in ["surprised", "scared"]:
			pick = ["crash_zoom", "close_up", "handheld"]
		if people[0].action in ["run_away", "run_in", "walk_away", "walk_in", "grow", "float", "vanish"]:
			pick = ["wide", "pan_right", "low_angle"]
	elif people.size() == 2:
		pick = ["push_in", "orbit", "pan_left", "pan_right", "handheld", "close_up"]
		if people[0].position.begins_with("back") or people.any(func(c: Dictionary) -> bool: return c.position == "center"):
			pick.erase("close_up")  # somebody would stand in the way
	else:
		pick = ["wide", "pan_left", "pan_right", "high_angle", "orbit"]
	pick = pick.filter(func(c: String) -> bool: return c != _shot)
	_shot = pick.pick_random() if pick else "wide"
	return _shot


# --- a whole story that somebody wrote --------------------------------------------------------

## the lines of a text, one per shot. every word stays as it was written
static func lines_of(text: String) -> PackedStringArray:
	var out := PackedStringArray()
	for paragraph: String in text.replace("\r", "").split("\n", false):
		var first := true
		var ends := RegEx.create_from_string("[^.!?…]+(?:[.!?…]+[\"”'’»)]*(?=\\s|$)|$|[.!?…]+)")
		var bit := ""
		for m in ends.search_all(paragraph):
			bit += m.get_string()
			if m.get_end() < paragraph.length() and not paragraph[m.get_end()] in [" ", "\t"]:
				continue  # 3.5, a.m., www.
			var line := bit.strip_edges()
			bit = ""
			if line.is_empty():
				continue
			# single words stay with the sentence before: "EVERY. PAIR."
			if not first and line.length() < 10 and out[-1].length() < 110:
				out[-1] += " " + line
			else:
				out.append_array(_halves(line))
			first = false
		if not bit.strip_edges().is_empty():
			out.append_array(_halves(bit.strip_edges()))
	return out


## very long sentences become two or more shots, cut at a comma if there is one
static func _halves(line: String) -> PackedStringArray:
	if line.length() <= 130:
		return PackedStringArray([line])
	var best := -1
	for i in range(30, line.length() - 20):
		if line[i] == " " and (best < 0 or _cut(line, i) < _cut(line, best)):
			best = i
	if best < 0:
		best = 120
	var out := _halves(line.left(best).strip_edges())
	out.append_array(_halves(line.substr(best).strip_edges()))
	return out


static func _cut(line: String, i: int) -> float:
	return absf(i - line.length() / 2.0) + (0.0 if line[i - 1] in [",", ":", ";", "—", "-"] else 60.0)


## finds the names in a text and guesses who they are from the words around them
func learn(text: String) -> void:
	var seen := {}
	var skip := ["I", "In", "The", "But", "And", "Then", "She", "He", "They", "We", "My", "Her", "His", "Mom", "Dad", "Mum", "God", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
	for m in RegEx.create_from_string("(?<=[a-z,;:] )\\p{Lu}[\\p{Ll}]{1,20}\\b").search_all(text):
		var called := m.get_string()
		if called in skip or seen.has(called) or seen.size() >= 6:
			continue
		seen[called] = true
		var before := text.substr(maxi(0, m.get_start() - 30), mini(30, m.get_start())).to_lower()
		var after := text.substr(m.get_end(), 90).to_lower()
		var she := _find("she|her|girl", after)
		var he := _find("he|him|his|boy", after)
		var is_she := has("her name|girl|girlfriend|sister|miss|mrs", before) or (she >= 0 and (he < 0 or she < he))
		if has("his name|boyfriend|brother|mr|with", before) and not has("her name", before):
			is_she = false
		if is_she and cast.girl.name == "":
			add("girl", called)
		elif not is_she and cast.friend.name == "":
			add("friend", called)
		else:
			add("person_%d" % seen.size(), called)
