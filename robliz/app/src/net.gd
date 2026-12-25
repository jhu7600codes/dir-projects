extends Node
# online play. players talk straight to each other (webrtc). the supabase channel is used to
# find each other, and as a slower backup when a direct line can't be made.
signal message(from: int, m: Dictionary)
signal joined(id: int)
signal left(id: int)
signal online(ok: bool)
const ICE := {"iceServers": [{"urls": ["stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478", "stun:stun.sipnet.ru:3478"]}]}
var me := 0
var topic := ""
var peers := {} # id -> {pc, fast, sure, up, seen, ice, set}
var _ws: WebSocketPeer
var _on := false
var _ref := 0
var _beat := 0.0
var _slow := 0.0
var _retry := 0.0
var _heard := 0.0
var _hello := 0.0
var allowed := {} # ids the server says are here
var force_relay := false

func start(channel: String, id: int) -> void:
	stop()
	me = id; topic = "realtime:rbz-" + channel
	_open()

func stop() -> void:
	if _ws:
		if _ws.get_ready_state() == WebSocketPeer.STATE_OPEN: _cast({"k": "bye"}); _ws.poll()
		_ws.close(); _ws = null
	for i in peers.keys(): _drop(i, false)
	peers.clear(); allowed.clear(); topic = ""; _on = false

func _open() -> void:
	_ws = WebSocketPeer.new(); _on = false; _heard = 0; _beat = 0
	_ws.inbound_buffer_size = 1 << 18
	_ws.connect_to_url(Api.base().replace("http", "ws") + "/realtime/v1/websocket?apikey=" + Api.KEY + "&vsn=1.0.0")

func _push(t: String, ev: String, p: Dictionary) -> void:
	_ref += 1
	_ws.send_text(JSON.stringify({"topic": t, "event": ev, "payload": p, "ref": str(_ref), "join_ref": "1"}))

func _cast(m: Dictionary, to := []) -> void:
	if not _on or _ws == null: return
	m = m.duplicate(); m["f"] = me
	if to: m["to"] = to
	_push(topic, "broadcast", {"type": "broadcast", "event": "m", "payload": m})

# sure=false is for movement: it may get lost
func send(m: Dictionary, sure := true, only := 0) -> void:
	var rest := []
	var s := JSON.stringify(m).to_utf8_buffer()
	for i in peers:
		if only and i != only: continue
		var p: Dictionary = peers[i]
		var ch: WebRTCDataChannel = p.sure if sure else p.fast
		if p.up and ch and ch.get_ready_state() == WebRTCDataChannel.STATE_OPEN: ch.put_packet(s)
		else: rest.append(i)
	if rest.is_empty(): return
	if sure: _cast(m, rest)
	elif _slow <= 0: _slow = .28 if peers.size() < 5 else .5; _cast(m, rest)

func _process(dt: float) -> void:
	if topic == "": return
	_slow -= dt; _heard += dt
	if _ws:
		_ws.poll()
		match _ws.get_ready_state():
			WebSocketPeer.STATE_OPEN:
				if _beat == 0.0: _push(topic, "phx_join", {"config": {"broadcast": {"ack": false, "self": false}, "presence": {"key": ""}, "postgres_changes": [], "private": false}})
				_beat += dt
				if int(_beat / 12) != int((_beat - dt) / 12): _push("phoenix", "heartbeat", {})
				_hello -= dt
				if _on and _hello <= 0: _hello = 10.0; _cast({"k": "hi"})
				while _ws and _ws.get_available_packet_count() > 0: _heard = 0; _got(_ws.get_packet().get_string_from_utf8())
				if _heard > 20: _fail() # some networks freeze long connections without closing them
			WebSocketPeer.STATE_CLOSED: _fail()
			_: if _heard > 15: _fail()
	else:
		_retry -= dt
		if _retry <= 0: _open()
	for i in peers.keys():
		var p: Dictionary = peers[i]
		p.seen += dt
		if p.seen > 25: _drop(i); continue
		if p.pc == null: continue
		p.pc.poll()
		var st: int = p.pc.get_connection_state()
		p.up = st == WebRTCPeerConnection.STATE_CONNECTED
		if st in [WebRTCPeerConnection.STATE_FAILED, WebRTCPeerConnection.STATE_CLOSED]: p.pc.close(); p.pc = null; p.up = false; p.fast = null; p.sure = null; continue
		for ch in [p.fast, p.sure]:
			while ch and ch.get_ready_state() == WebRTCDataChannel.STATE_OPEN and ch.get_available_packet_count() > 0:
				var m = JSON.parse_string(ch.get_packet().get_string_from_utf8())
				if m is Dictionary and peers.has(i): p.seen = 0; _in(i, m)

func _fail() -> void:
	if _ws: _ws.close()
	_ws = null; _on = false; _retry = 2.5; online.emit(false)

func _got(t: String) -> void:
	var m = JSON.parse_string(t)
	if not m is Dictionary or m.get("topic") != topic: return
	var p = m.get("payload")
	if not p is Dictionary: return
	match m.get("event"):
		"phx_reply":
			if p.get("status") == "ok" and not _on: _on = true; _hello = 10.0; online.emit(true); _cast({"k": "hi", "new": true})
			elif p.get("status") == "error": _fail()
		"phx_error", "phx_close": _fail()
		"broadcast":
			var b = p.get("payload")
			if not b is Dictionary or not (b.get("f") is float or b.get("f") is int): return
			var f := int(b.f)
			if f == me or f <= 0: return
			if b.get("to") is Array and not me in b.to.map(func(x): return int(x) if x is float or x is int else 0): return
			_signal(f, b)

func _signal(f: int, b: Dictionary) -> void:
	match b.get("k"):
		"hi":
			if peers.has(f) and b.get("new"): _drop(f)
			if not peers.has(f):
				if peers.size() >= 14: return
				_add(f); _cast({"k": "hey"}, [f])
			peers[f].seen = 0
			if b.get("new") and me < f: _offer(f)
		"hey":
			if not peers.has(f): _add(f)
			peers[f].seen = 0
			if me < f and peers[f].pc == null: _offer(f)
		"bye": _drop(f)
		"sdp":
			if not peers.has(f): _add(f)
			if not (b.get("t") in ["offer", "answer"] and b.get("s") is String) or force_relay: return
			if b.t == "offer":
				_line(f)
			var p: Dictionary = peers[f]
			if p.pc == null: return
			p.pc.set_remote_description(b.t, b.s); p.set = true
			for c in p.ice: p.pc.add_ice_candidate(c[0], c[1], c[2])
			p.ice.clear()
		"ice":
			if not peers.has(f) or not b.get("c") is Array: return
			for c in b.c:
				if c is Array and c.size() == 3 and c[0] is String and c[2] is String:
					if peers[f].pc and peers[f].set: peers[f].pc.add_ice_candidate(c[0], int(c[1]), c[2])
					elif peers[f].ice.size() < 60: peers[f].ice.append([c[0], int(c[1]), c[2]])
		_:
			if peers.has(f): peers[f].seen = 0; _in(f, b)

func _in(f: int, m: Dictionary) -> void:
	if m.get("k") is String: message.emit(f, m)

func _add(i: int) -> void:
	peers[i] = {"pc": null, "fast": null, "sure": null, "up": false, "seen": 0.0, "ice": [], "set": false}
	joined.emit(i)

func _drop(i: int, tell := true) -> void:
	if not peers.has(i): return
	if peers[i].pc: peers[i].pc.close()
	peers.erase(i)
	if tell: left.emit(i)

func _line(i: int) -> void:
	var p: Dictionary = peers[i]
	if p.pc: p.pc.close()
	var pc := WebRTCPeerConnection.new()
	p.pc = null; p.set = false
	if pc.initialize(ICE) != OK: return
	p.pc = pc
	p.fast = pc.create_data_channel("fast", {"negotiated": true, "id": 1, "ordered": false, "maxRetransmits": 0})
	p.sure = pc.create_data_channel("sure", {"negotiated": true, "id": 2})
	var out := []
	pc.session_description_created.connect(func(t: String, s: String): pc.set_local_description(t, s); _cast({"k": "sdp", "t": t, "s": s}, [i]))
	pc.ice_candidate_created.connect(func(a: String, n: int, c: String):
		out.append([a, n, c])
		if out.size() == 1:
			await get_tree().create_timer(.25).timeout # send them in groups to save messages
			_cast({"k": "ice", "c": out.duplicate()}, [i]); out.clear())

func _offer(i: int) -> void:
	if force_relay: return
	_line(i)
	if peers[i].pc: peers[i].pc.create_offer()

func direct(i: int) -> bool: return peers.has(i) and peers[i].up
