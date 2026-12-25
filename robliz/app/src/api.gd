extends Node
# talks to the robliz_* functions in supabase
signal me_changed
const URL := "https://kicqdpzodcwiuzrdriie.supabase.co"
const KEY := "sb_publishable_hwEmdxrj1_TsoUAzkeqxMA_K_nh5qBa" # public key, safe to ship
var me := {}
var items := {} # id -> item
var places: Array = []
var blocked := {}
var bonus_day := ""

func base() -> String:
	if OS.is_debug_build() and OS.has_environment("ROBLIZ_URL"): return OS.get_environment("ROBLIZ_URL")
	return URL

func raw(fn: String, args: Dictionary) -> Dictionary:
	var h := HTTPRequest.new()
	h.timeout = 20.0
	add_child(h)
	var e := h.request(base() + "/rest/v1/rpc/robliz_" + fn, ["apikey: " + KEY, "content-type: application/json"], HTTPClient.METHOD_POST, JSON.stringify(args))
	if e != OK:
		h.queue_free()
		return {"ok": false, "net": true, "error": "No connection."}
	var r: Array = await h.request_completed
	h.queue_free()
	if r[0] != HTTPRequest.RESULT_SUCCESS or r[1] >= 500 or r[1] == 0:
		return {"ok": false, "net": true, "error": "Can't reach Robliz. Check your internet."}
	var j = JSON.parse_string(r[3].get_string_from_utf8())
	if r[1] >= 400:
		return {"ok": false, "net": false, "error": j.get("message", "Something went wrong.") if j is Dictionary else "Something went wrong."}
	if j is Dictionary and j.has("error"): return {"ok": false, "net": false, "error": str(j.error)}
	return {"ok": true, "data": j}

func req(fn: String, args := {}) -> Dictionary:
	args = args.duplicate()
	args["p_token"] = Cfg.d.token
	var r := await raw(fn, args)
	if not r.ok and r.error == "Please log in again." and Cfg.d.token != "" and args.p_token == Cfg.d.token:
		Cfg.put("token", "")
		get_tree().call_group("shell", "logged_out")
	return r

func load_me() -> Dictionary:
	var r := await req("me")
	if r.ok:
		me = r.data
		if me.bonus: bonus_day = Time.get_date_string_from_system(); Cfg.sfx("coin")
		if items.is_empty():
			var c := await raw("catalog", {})
			if not c.ok: return c
			for i in c.data: items[i.id] = i
		me_changed.emit()
	return r

func load_places() -> Dictionary:
	var r := await req("place_list")
	if r.ok: places = r.data
	return r

func place(id: String) -> Dictionary:
	for p in places: if p.id == id: return p
	return {}

func owns(id: String) -> bool: return id in me.get("owned", [])
