class_name OnlineTeller
extends Node
## asks a language model for a story. works with gemini and with any openai compatible server.
## the answer goes through the same strict check as everything else; broken answers are sent back
## with the list of mistakes. whoever calls this falls back to OfflineTeller on "".

const TRIES := 3
const FEWEST := 8
const REASONS := {
	"price": "a price: something normal costs something strange", "gift": "a gift: it helps, until it gets complicated",
	"law": "a silly law that people take very seriously", "joke": "a joke that got out of hand",
	"sad": "there because of something sad, and it turns out kind", "secret": "hiding a secret about the narrator or someone close",
	"danger": "a real danger, and the people are smarter than the rule", "mistake": "about mistakes, second chances and who pays for them",
}
const GEMINI := "https://generativelanguage.googleapis.com/v1beta/openai"
## krala's supabase project. this key is the publishable one that also ships inside krala: it only
## lets the app log in as a guest. your gemini key is never stored there, only passed through.
const KRALA := "https://xapllhxqppdaeprsyfix.supabase.co"
const KRALA_PUBLIC := "sb_publishable_x4gytLbwd9aXbagPRrJT7Q_-D3B8YUI"

## what went wrong last time, for the settings page and the notice
var error := ""
var route := ""  # "straight" or "krala proxy" or "krala site"

var _country := {}  # network key -> [country, when]
var _blocked_on := ""
var _use_site := false
var _guest := {}  # token, until


func is_on() -> bool:
	match Store.settings.brain:
		"gemini": return not Phone.secret("gemini_key").is_empty()
		"server": return not Store.settings.server_url.strip_edges().is_empty()
	return false


## idea "" means: invent the rule as well. returns {} when it did not work out
func tell(idea: String, kind: String, genre: String, mood: String) -> Dictionary:
	error = ""
	var talk: Array = [
		{"role": "system", "content": _instructions()},
		{"role": "user", "content": _wish(idea, kind, genre, mood)},
	]
	for i in TRIES:
		var answer := await _chat(talk)
		if answer.is_empty():
			return {}
		var from := answer.find("{")
		var to := answer.rfind("}")
		var json := JSON.new()
		var bad := PackedStringArray()
		if from < 0 or to < from or json.parse(answer.substr(from, to - from + 1)) != OK:
			bad.append("that was not valid json")
		else:
			var story: Variant = json.data
			bad = Story.check(story)
			if bad.is_empty() and story.scenes.size() < FEWEST:
				bad.append("story.scenes needs at least %d scenes" % FEWEST)
			if bad.is_empty():
				story.kind = kind
				if not idea.is_empty():
					story.rule = idea
				Store.remember("invented", story.rule, 300)
				return story
		error = "the model made mistakes: " + bad[0].left(90)
		talk.append({"role": "assistant", "content": answer})
		talk.append({"role": "user", "content": "fix these mistakes and send the whole json again:\n- " + "\n- ".join(bad.slice(0, 20))})
	return {}


func _instructions() -> String:
	var why: String = Store.fresh_pick("whys", REASONS.keys(), 3)
	return """you write "in this world..." / "in this town..." shorts: one impossible rule, told by a teenager it happened to, as fast 3d shots.
answer with one json object and nothing else. no markdown.
shape (a real story has many more scenes):
%s
how these stories work:
- the first narration is "in this world, <rule>." or "in this town, <rule>.": short, strange, easy to picture. never explain where the rule comes from.
- then 2 to 4 quick examples of daily life with it, each bigger or funnier than the last. one of them quietly sets up the ending.
- then it gets personal: the narrator says "i" and tells about real people: a crush, a best friend, parents, a sister, a teacher. they want something, and the rule is in the way.
- then a turn that follows from the rule itself. every detail of the rule counts, the viewer should think "oh no, of course".
- the last line is short and flat: it flips the rule or brings back an earlier detail. never explain the joke, never write a moral.
- the reason behind the rule and what it does to people must be different from story to story. rules do not always hurt or kill. this time the rule is %s.
- past tense, deadpan, simple spoken words. warm underneath.
- fine for teenagers: no gore, no sex. when somebody dies it is told in a few quiet words and never shown, and never how.
format:
- %s scenes. one scene is one shot with one sentence, two if they are tiny. mostly 4 to 16 words, never over 160 letters. lowercase, names with a capital, no emojis.
- 0 to 4 characters in a scene, each at a different position. the narrator is in most scenes. the same person keeps the same model and name everywhere. good models for this: boy, girl, friend, mom, dad, aunt, uncle, teacher, child.
- stay 2 to 5 shots in one location, change the camera every shot.
- use only these ids, exactly as written:
location: %s
time: %s
weather: %s
camera: %s
model: %s
position: %s
action: %s
emotion: %s
prop: %s
kind: world, town
genre: %s
mood: %s
- do not add or leave out any key.""" % [
		JSON.stringify(Story.example()), REASONS[why], "10 to 13" if Store.settings.length == "short" else "15 to 22",
		", ".join(Catalog.LOCATIONS.keys()), ", ".join(Catalog.TIMES.keys()),
		", ".join(Catalog.WEATHERS.keys()), ", ".join(Catalog.CAMERAS.keys()), ", ".join(Catalog.CHARACTERS.keys()),
		", ".join(Catalog.POSITIONS.keys()), ", ".join(Catalog.ACTIONS.keys()), ", ".join(Catalog.EMOTIONS.keys()),
		", ".join(Catalog.PROPS.keys()), ", ".join(Catalog.GENRES), ", ".join(Catalog.MOODS),
	]


func _wish(idea: String, kind: String, genre: String, mood: String) -> String:
	var text := "kind: %s\ngenre: %s\nmood: %s\nthe narrator is the model \"%s\"\n" % [kind, genre, mood, Director.narrator()]
	if idea.is_empty():
		text += "invent a rule nobody has heard before. start somewhere near: %s.\n" % Catalog.LOCATIONS.values().pick_random()
		var told: Array = Store.history.invented.slice(-25)
		if told:
			text += "do not repeat or resemble these: " + "; ".join(told)
	else:
		text += "the rule: %s\nwrite the narration in the language of the rule. ids stay english." % idea
	return text


# --- talking to the model ---------------------------------------------------------------------

func _chat(talk: Array) -> String:
	var gemini: bool = Store.settings.brain == "gemini"
	var model: String = Store.settings.gemini_model if gemini else Store.settings.server_model
	var body := {"model": model.strip_edges(), "messages": talk, "temperature": 1.0, "response_format": {"type": "json_object"}}
	var got := await _call("/chat/completions", body)
	if got.code == 400 and not _is_place_error(got):
		# some servers do not know response_format. the prompt asks for json anyway
		body.erase("response_format")
		got = await _call("/chat/completions", body)
	if got.code != 200:
		error = _explain(got)
		return ""
	var choices: Variant = got.data.get("choices") if got.data is Dictionary else null
	if choices is Array and choices.size() > 0 and choices[0] is Dictionary and choices[0].get("message") is Dictionary:
		var content: Variant = choices[0].message.get("content")
		if content is String and not content.is_empty():
			return content
	error = "the model sent an empty answer"
	return ""


## names of the models this key can use
func models() -> PackedStringArray:
	error = ""
	var got := await _call("/models", null)
	var out := PackedStringArray()
	if got.code != 200:
		error = _explain(got)
		return out
	var list: Variant = got.data.get("data") if got.data is Dictionary else null
	if list is Array:
		for m: Variant in list:
			if m is Dictionary and m.get("id") is String:
				var id: String = m.id.trim_prefix("models/")
				if Store.settings.brain != "gemini" or (id.begins_with("gemini") and not "embedding" in id and not "tts" in id and not "image" in id and not "live" in id and not "audio" in id):
					out.append(id)
	return out


func _call(path: String, body: Variant) -> Dictionary:
	if Store.settings.brain != "gemini":
		route = "straight"
		var headers := PackedStringArray(["Content-Type: application/json"])
		var key := Phone.secret("server_key")
		if not key.is_empty():
			headers.append("Authorization: Bearer " + key)
		return await _http(Store.settings.server_url.strip_edges().trim_suffix("/") + path, headers, body)
	var proxy := await _needs_proxy()
	var got := await _gemini(path, body, proxy)
	if not proxy and Store.settings.gemini_proxy != "off" and _is_place_error(got):
		_blocked_on = Phone.network()
		proxy = true
		got = await _gemini(path, body, true)
	# supabase slow or blocked: the proxy on the krala site, if there is one
	if proxy and not _use_site and _site() != "" and got.code in [0, 502, 503, 504, 520, 522, 524]:
		_use_site = true
		got = await _gemini(path, body, true)
	return got


func _gemini(path: String, body: Variant, proxy: bool) -> Dictionary:
	var key := Phone.secret("gemini_key")
	var headers := PackedStringArray(["Content-Type: application/json"])
	if not proxy:
		route = "straight"
		headers.append("Authorization: Bearer " + key)
		return await _http(GEMINI + path, headers, body)
	headers.append("x-krala-key: " + key)
	if _use_site:
		route = "krala site"
		return await _http(_site() + "/gemini" + path, headers, body)
	route = "krala proxy"
	var token := await _guest_token()
	if token.is_empty():
		return {"code": 0, "data": null, "text": "could not log in to krala's proxy"}
	headers.append("Authorization: Bearer " + token)
	headers.append("apikey: " + KRALA_PUBLIC)
	headers.append("x-region: eu-central-1")
	return await _http(KRALA + "/functions/v1/gemini-proxy" + path, headers, body)


func _site() -> String:
	var s: String = Store.settings.krala_site.strip_edges().trim_suffix("/")
	return s if s.begins_with("http") else ""


## like krala: what counts is where the traffic comes out, not whether a vpn is on
func _needs_proxy() -> bool:
	match Store.settings.gemini_proxy:
		"off": return false
		"always": return true
	var net := Phone.network()
	if _blocked_on == net:
		return true
	var known: Array = _country.get(net, ["", -1e9])
	if Time.get_ticks_msec() - known[1] > 600000.0:
		var got := await _http("https://www.cloudflare.com/cdn-cgi/trace", PackedStringArray(), null, 6.0)
		var where := ""
		for line: String in got.text.split("\n"):
			if line.begins_with("loc="):
				where = line.trim_prefix("loc=").strip_edges()
		if where.is_empty():
			got = await _http("https://api.country.is/", PackedStringArray(), null, 6.0)
			if got.data is Dictionary:
				where = str(got.data.get("country", ""))
		if where.is_empty():
			return false
		known = [where, Time.get_ticks_msec()]
		_country[net] = known
	return known[0] == "RU"


## krala's proxy wants a login; a guest is enough. the same guest is used again next time
func _guest_token() -> String:
	if _guest.get("until", 0.0) > Time.get_unix_time_from_system() + 60.0:
		return _guest.token
	var headers := PackedStringArray(["Content-Type: application/json", "apikey: " + KRALA_PUBLIC])
	var got := {"code": 0, "data": null, "text": ""}
	var old := Phone.secret("krala_refresh")
	if not old.is_empty():
		got = await _http(KRALA + "/auth/v1/token?grant_type=refresh_token", headers, {"refresh_token": old}, 20.0)
	if old.is_empty() or got.code in [400, 401, 403, 404]:
		got = await _http(KRALA + "/auth/v1/signup", headers, {"data": {}}, 20.0)
	if got.code != 200 or not got.data is Dictionary or not got.data.get("access_token") is String:
		return ""
	Phone.set_secret("krala_refresh", str(got.data.get("refresh_token", "")))
	_guest = {"token": got.data.access_token, "until": Time.get_unix_time_from_system() + float(got.data.get("expires_in", 3600))}
	return _guest.token


func _http(url: String, headers: PackedStringArray, body: Variant, timeout := 90.0) -> Dictionary:
	var h := HTTPRequest.new()
	h.timeout = timeout
	h.use_threads = true
	add_child(h)
	var method := HTTPClient.METHOD_GET if body == null else HTTPClient.METHOD_POST
	var err := h.request(url, headers, method, "" if body == null else JSON.stringify(body))
	if err != OK:
		h.queue_free()
		return {"code": 0, "data": null, "text": "that address does not work"}
	var r: Array = await h.request_completed
	h.queue_free()
	var text: String = r[3].get_string_from_utf8()
	if r[0] != HTTPRequest.RESULT_SUCCESS:
		return {"code": 0, "data": null, "text": "no answer (%s)" % ("too slow" if r[0] == HTTPRequest.RESULT_TIMEOUT else "no connection")}
	var json := JSON.new()
	return {"code": r[1], "data": json.data if json.parse(text) == OK else null, "text": text}


static func _is_place_error(got: Dictionary) -> bool:
	var t: String = got.text.to_lower()
	return got.code in [400, 403] and ("location is not supported" in t or "not available in your country" in t or "unsupported_country" in t)


static func _explain(got: Dictionary) -> String:
	if got.code == 0:
		return got.text
	var text := ""
	var d: Variant = got.data
	if d is Array and d.size() > 0:
		d = d[0]
	if d is Dictionary:
		var e: Variant = d.get("error", d.get("message", ""))
		text = str(e.get("message", "")) if e is Dictionary else str(e)
	return "error %d. %s" % [got.code, text.left(180)]
