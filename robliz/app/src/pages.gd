class_name Pages
extends ScrollContainer
# every page of the app. each one fills "col" and may refresh itself every few seconds
const NAMES := {"home": "Home", "games": "Games", "friends": "Friends", "chat": "Chat", "more": "More", "catalog": "Catalog", "character": "Character", "inventory": "Inventory", "blizbux": "Blizbux", "settings": "Settings", "help": "Help", "blocked": "Blocked players"}
const KIND := {"hair": "Hair", "shirt": "Shirts", "pants": "Pants", "body": "Bodies", "tool": "Tools"}
var app
var kind := ""
var args := []
var col := UI.v(10)
var side := MarginContainer.new()
var _again := 0.0
var _t := 0.0
var _last := ""

func _ready() -> void:
	horizontal_scroll_mode = SCROLL_MODE_DISABLED; add_child(side); side.size_flags_horizontal = SIZE_EXPAND_FILL; side.size_flags_vertical = SIZE_EXPAND_FILL; side.mouse_filter = MOUSE_FILTER_PASS; side.add_child(col)
	resized.connect(_fit); _fit(); app.set_title(NAMES.get(kind, "")); call("_" + kind)

func _wide() -> bool: return kind in ["game", "item", "character", "talk"]
func _fit() -> void:
	var m := maxf(0 if _wide() else 18, (size.x - 760) / 2)
	for s in ["left", "right"]: side.add_theme_constant_override("margin_" + s, int(m))
	for s in ["top", "bottom"]: side.add_theme_constant_override("margin_" + s, 0 if _wide() else 14)

func _process(dt: float) -> void:
	if _again > 0 and is_visible_in_tree():
		_t += dt; if _t > _again: _t = 0; call("_" + kind)

func ok(r: Dictionary) -> bool: # false when the page is gone or the call failed
	if not is_inside_tree() or is_queued_for_deletion(): return false
	if not r.ok and _last == "": UI.clear(col); col.add_child(UI.para(r.error, 16, UI.GREY)); col.add_child(UI.button("Try again", func(): call("_" + kind), UI.BAR))
	return r.ok

func same(d) -> bool: # skip redrawing when nothing changed
	var s := str(d); if s == _last: return true
	_last = s; return false

func pad_box(c: Control, x := 18) -> MarginContainer:
	var m := MarginContainer.new(); m.mouse_filter = MOUSE_FILTER_PASS; for s in ["left", "right"]: m.add_theme_constant_override("margin_" + s, x)
	m.add_child(c); return m

func grey(t: String) -> Label: return UI.para(t, 15, UI.GREY)

func person(p: Dictionary, sub: String, right: Control = null, cb := Callable()) -> Control:
	var x := UI.panel(); var h := UI.h(12); x.add_child(h); var r := UI.round_pic(46); h.add_child(r); Thumbs.put(r.get_child(0), p.outfit)
	var v := UI.v(0); v.size_flags_horizontal = SIZE_EXPAND_FILL; v.alignment = BoxContainer.ALIGNMENT_CENTER; h.add_child(v); v.add_child(UI.clip(UI.label(p.name, 17)))
	var s := UI.h(5); v.add_child(s)
	if p.get("online") and sub in ["Online", Api.place(str(p.get("place", ""))).get("name", "-")]: var d := Panel.new(); d.add_theme_stylebox_override("panel", UI.box(Color("#02b757"), 5)); d.custom_minimum_size = Vector2(10, 10); d.size_flags_vertical = SIZE_SHRINK_CENTER; d.mouse_filter = MOUSE_FILTER_IGNORE; s.add_child(d)
	s.add_child(UI.clip(UI.label(sub, 14, UI.GREY))); if right: right.size_flags_vertical = SIZE_SHRINK_CENTER; h.add_child(right)
	return UI.tap(x, cb if cb.is_valid() else app.go.bind("profile", [p.name]))

func pill(t: String, cb: Callable, c := UI.BAR) -> Button: return UI.button(t, cb, c, Color.WHITE, 15, 36)

func status(p: Dictionary) -> String:
	if not p.online: return "Offline"
	return Api.place(str(p.place)).get("name", "Playing") if p.place else "Online"

func place_card(p: Dictionary) -> Control:
	var c := UI.panel(Color.WHITE, Vector2(7, 7)); c.custom_minimum_size.x = 158; var v := UI.v(1); c.add_child(v); var im := UI.pic(load("res://assets/%s.jpg" % p.id), Vector2(144, 144), true); im.clip_contents = true; v.add_child(im)
	v.add_child(UI.gap(10)); v.add_child(UI.label(p.name, 17, UI.INK, 300)); v.add_child(UI.label("%d Playing" % int(p.playing), 13, UI.GREY)); v.add_child(UI.gap(3)); v.add_child(vote_bar(p)); return UI.tap(c, app.go.bind("game", [p.id]))

# a thumb and five little bars, green for how many people like it
func vote_bar(p: Dictionary) -> Control:
	var n := int(p.up) + int(p.down); var h := UI.h(3); h.add_child(UI.icon("up", 15, Color("#757575")))
	for i in 5:
		var b := ColorRect.new(); b.color = Color("#02a551") if n and float(p.up) / n * 5 > i + .4 else Color("#757575"); b.custom_minimum_size.y = 4; b.size_flags_horizontal = SIZE_EXPAND_FILL; b.size_flags_vertical = SIZE_SHRINK_CENTER; b.mouse_filter = MOUSE_FILTER_IGNORE; h.add_child(b)
	return h

# cards with < and > at the ends
func row_of(cards: Array) -> Control:
	var o := UI.h(10); var s := ScrollContainer.new(); s.vertical_scroll_mode = SCROLL_MODE_DISABLED; s.horizontal_scroll_mode = SCROLL_MODE_SHOW_NEVER; s.mouse_filter = MOUSE_FILTER_PASS; s.size_flags_horizontal = SIZE_EXPAND_FILL; var h := UI.h(10); s.add_child(h)
	for c in cards: h.add_child(c)
	var ar := []
	for d in [-1, 1]:
		var p := UI.panel(Color.WHITE, Vector2(4, 4), false); p.custom_minimum_size.x = 38; var i := UI.icon("back" if d < 0 else "next", 20, Color("#555555")); p.add_child(i); ar.append(p)
		UI.tap(p, func(): create_tween().set_trans(Tween.TRANS_CUBIC).tween_property(s, "scroll_horizontal", s.scroll_horizontal + d * 168, .25))
	var b := s.get_h_scroll_bar(); var upd := func(): ar[0].modulate.a = 1.0 if b.value > 1 else .35; ar[1].modulate.a = 1.0 if b.value < b.max_value - b.page - 1 else .35
	b.value_changed.connect(func(_v): upd.call()); b.changed.connect(upd); o.add_child(ar[0]); o.add_child(s); o.add_child(ar[1]); return o

func recent() -> Array:
	var a := []; for id in Cfg.d.recent: if Api.place(id): a.append(Api.place(id))
	return a

func chips(names: Array, on: String, cb: Callable) -> Control:
	var h := HFlowContainer.new(); h.add_theme_constant_override("h_separation", 8); h.add_theme_constant_override("v_separation", 8); h.mouse_filter = MOUSE_FILTER_PASS
	for n in names: h.add_child(UI.button(n[1], cb.bind(n[0]), UI.BAR if n[0] == on else Color.WHITE, Color.WHITE if n[0] == on else UI.INK, 15, 34, 0))
	return h

func item_grid(list: Array, foot: Callable, cb: Callable) -> Control:
	var g := HFlowContainer.new(); g.add_theme_constant_override("h_separation", 12); g.add_theme_constant_override("v_separation", 12); g.mouse_filter = MOUSE_FILTER_PASS
	var w := (minf(size.x, 760) - 36 - 12) / 2 if size.x < 560 else 170.0
	for i in list:
		var c := UI.panel(Color.WHITE, Vector2(7, 7)); c.custom_minimum_size.x = floorf(w); var v := UI.v(1); c.add_child(v); var bg := UI.panel(Color("#eceef1"), Vector2.ZERO, false); v.add_child(bg); var r := UI.pic(null, Vector2(0, 124)); bg.add_child(r); Thumbs.item(r, i)
		v.add_child(UI.gap(3)); v.add_child(UI.clip(UI.label(i.name, 15))); v.add_child(UI.label(foot.call(i), 15, UI.GOLD, 600)); g.add_child(UI.tap(c, cb.bind(i)))
	return g

# ---- home and games
func _home() -> void:
	_again = 25; var f := await Api.req("friend_list"); if not ok(f): return
	var p := await Api.load_places(); if not ok(p): return
	await Api.load_me()
	if not is_inside_tree() or same([f.data, p.data, Api.me]): return
	UI.clear(col)
	if Api.bonus_day == Time.get_date_string_from_system(): var b := UI.panel(Color("#c96a00"), Vector2(8, 7), false); var l := UI.label("Daily bonus: +25 blizbux. Come back tomorrow!", 15, Color.WHITE, 600); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; b.add_child(l); col.add_child(b)
	var h := UI.h(18); col.add_child(h); var r := UI.round_pic(136, Color.WHITE); h.add_child(r); Thumbs.put(r.get_child(0), Api.me.outfit, false); UI.tap(r, app.go.bind("character")); r.mouse_filter = MOUSE_FILTER_PASS
	var hi := UI.para("Hello,\n%s!" % Api.me.name, 25); hi.add_theme_font_override("font", UI.font(600)); hi.add_theme_constant_override("line_spacing", -7); hi.size_flags_horizontal = SIZE_EXPAND_FILL; hi.autowrap_mode = TextServer.AUTOWRAP_ARBITRARY if Api.me.name.length() > 12 else TextServer.AUTOWRAP_WORD; h.add_child(hi)
	if Api.me.guest: col.add_child(UI.button("Sign up to keep blizbux and friends", _out, UI.GREEN))
	else:
		col.add_child(UI.h2("Friends (%d)" % f.data.friends.size())); var x := UI.panel(); col.add_child(x)
		if f.data.friends.is_empty(): var e := UI.v(8); x.add_child(e); e.add_child(grey("No friends yet.")); var q := pill("Find players", app.go.bind("friends", ["find"])); q.size_flags_horizontal = SIZE_SHRINK_BEGIN; e.add_child(q)
		else:
			var a := []
			for o in f.data.friends:
				var v := UI.v(2); v.custom_minimum_size.x = 76; var i := UI.round_pic(64); i.size_flags_horizontal = SIZE_SHRINK_CENTER; v.add_child(i); Thumbs.put(i.get_child(0), o.outfit); var l := UI.clip(UI.label(o.name, 14, UI.INK if o.online else UI.GREY, 600 if o.online else 400)); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(l); a.append(UI.tap(v, app.go.bind("profile", [o.name])))
			x.add_child(row_of(a))
	var rec := recent(); col.add_child(UI.h2("Recently Played" if rec else "Games")); col.add_child(row_of((rec if rec else Api.places).map(place_card)))

func _games() -> void:
	_again = 20; var p := await Api.load_places(); if not ok(p): return
	var f := await Api.req("friend_list"); if not ok(f) or same([p.data, f.data]): return
	UI.clear(col); var pop := Api.places.duplicate(); pop.sort_custom(func(a, b): return a.playing > b.playing if a.playing != b.playing else a.visits > b.visits)
	col.add_child(UI.h2("Popular")); col.add_child(row_of(pop.map(place_card))); if recent(): col.add_child(UI.h2("Recently Played")); col.add_child(row_of(recent().map(place_card)))
	var on: Array = f.data.friends.filter(func(x): return x.place)
	if on: col.add_child(UI.h2("Friends playing")); for x in on: col.add_child(person(x, status(x), pill("Join", app.play.bind("", null, x.name))))

func _game() -> void:
	_again = 15; var r := await Api.load_places(); if not ok(r): return
	var p := Api.place(args[0]); app.set_title(p.name); if same(p): return
	UI.clear(col); var im := UI.pic(load("res://assets/%s.jpg" % p.id), Vector2(0, 220), true); im.clip_contents = true; col.add_child(im)
	var v := UI.v(10); col.add_child(pad_box(v)); v.add_child(UI.label(p.name, 24, UI.INK, 600)); v.add_child(UI.label("By Robliz", 16, UI.GREY)); v.add_child(UI.button("Play", app.play.bind(p.id), UI.GREEN, Color.WHITE, 22, 58)); v.add_child(UI.para(p.about))
	var s := UI.panel(); v.add_child(s); var h := UI.h(0); s.add_child(h); var n := int(p.up) + int(p.down)
	for x in [[int(p.playing), "Playing"], [int(p.visits), "Visits"], [12, "Max players"], ["%d%%" % roundi(100.0 * p.up / n) if n else "-", "Likes"]]: h.add_child(stat(str(x[0]), x[1]))
	var l := UI.h(10); v.add_child(l); l.add_child(UI.clip(UI.label("Do you like it?", 16)))
	for q in [["up", true, UI.GREEN], ["down", false, Color("#c22f28")]]: var b := UI.panel(q[2] if p.mine is bool and p.mine == q[1] else Color.WHITE, Vector2(14, 7)); b.add_child(UI.icon(q[0], 24, Color.WHITE if p.mine is bool and p.mine == q[1] else UI.INK)); l.add_child(UI.tap(b, func(): var z := await Api.req("vote", {"p_place": p.id, "p_up": q[1]}); _done(z)))
	v.add_child(UI.h2("Servers")); if p.servers.is_empty(): v.add_child(grey("No servers right now. Press Play to start one."))
	for q in p.servers:
		var b := UI.panel(); var g := UI.h(10); b.add_child(g); var w := UI.v(0); w.size_flags_horizontal = SIZE_EXPAND_FILL; g.add_child(w); w.add_child(UI.clip(UI.label(", ".join(q.players), 16))); w.add_child(UI.label("%d of 12 players" % q.players.size(), 14, UI.GREY)); g.add_child(pill("Join", app.play.bind(p.id, q.id))); v.add_child(b)
	v.add_child(UI.gap(8))

func stat(a: String, b: String) -> Control:
	var v := UI.v(0); v.size_flags_horizontal = SIZE_EXPAND_FILL; for x in [UI.label(a, 18, UI.INK, 600), UI.label(b, 14, UI.GREY)]: x.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(x)
	return v

func _done(r: Dictionary, msg := "") -> void: # after a button did something
	if not r.ok: app.toast(r.error)
	elif msg: app.toast(msg)
	if is_inside_tree(): _last = "" if r.ok else _last; _t = 0; call("_" + kind)

# ---- friends and chat
func act(n: String, what: String, msg := "") -> void: _done(await Api.req("friend", {"p_name": n, "p_do": what}), msg)

func _friends() -> void:
	var tab: String = args[0] if args else "friends"; var r := await Api.req("friend_list"); if not ok(r): return
	if Api.places.is_empty(): await Api.load_places()
	if tab != "find": _again = 15
	if not is_inside_tree() or same(r.data): return
	UI.clear(col); var f: Array = r.data.friends; var q: Array = r.data.requests
	col.add_child(chips([["friends", "Friends (%d)" % f.size()], ["requests", "Requests (%d)" % q.size()], ["find", "Find"]], tab, func(t): app.stack.pop_back(); app.go("friends", [t])))
	if tab == "find":
		var h := UI.h(8); col.add_child(h); var e := UI.input("Username", false, 20); e.size_flags_horizontal = SIZE_EXPAND_FILL; h.add_child(e); var out := UI.v(8); col.add_child(out)
		var find := func():
			var z := await Api.req("search", {"p_text": e.text}); if not is_instance_valid(out): return
			UI.clear(out); if not z.ok: out.add_child(grey(z.error)); return
			for p in z.data: out.add_child(person(p, status(p)))
			if z.data.is_empty(): out.add_child(grey("Nobody found. Type at least 2 letters from the start of the name."))
		e.text_submitted.connect(func(_x): find.call()); h.add_child(UI.button("Find", find, UI.BAR, Color.WHITE, 17, 46)); return
	if tab == "friends":
		for p in f: col.add_child(person(p, status(p), pill("Join", app.play.bind("", null, p.name)) if p.place else null))
		if f.is_empty(): col.add_child(grey("No friends yet. Tap Find and add someone."))
		if q: col.add_child(UI.h2("Requests"))
	for p in q: var h := UI.h(6); h.add_child(pill("Accept", act.bind(p.name, "add"))); h.add_child(pill("No", act.bind(p.name, "remove"), Color("#6f6f6f"))); col.add_child(person(p, "wants to be friends", h))
	if tab == "requests" and q.is_empty(): col.add_child(grey("No requests."))

func _chat() -> void:
	_again = 8; var r := await Api.req("chats"); if not ok(r) or same(r.data): return
	UI.clear(col)
	for c in r.data: col.add_child(person(c, ("You: " if c.mine else "") + c.body, UI.label("NEW" if c.unread else when(c.at), 13, UI.BAR if c.unread else UI.GREY, 600 if c.unread else 400), app.go.bind("talk", [c.name])))
	if r.data.is_empty(): col.add_child(grey("No messages yet. Open a friend's profile to message them."))

func when(t: String) -> String:
	var u := Time.get_unix_time_from_datetime_string(t.left(19)); var off: int = Time.get_time_zone_from_system().bias * 60; var now := Time.get_unix_time_from_system()
	var d := Time.get_datetime_dict_from_unix_time(int(u) + off); if now - u < 86400: return "%02d:%02d" % [d.hour, d.minute]
	return "yesterday" if now - u < 172800 else "%02d.%02d" % [d.day, d.month]

func _talk() -> void:
	_again = 4; app.set_title(args[0]); var r := await Api.req("chat", {"p_name": args[0]}); if not ok(r): return
	if not has_meta("in"):
		UI.clear(col); vertical_scroll_mode = SCROLL_MODE_DISABLED; col.size_flags_vertical = SIZE_EXPAND_FILL; var s := ScrollContainer.new(); s.size_flags_vertical = SIZE_EXPAND_FILL; s.horizontal_scroll_mode = SCROLL_MODE_DISABLED; col.add_child(s)
		var v := UI.v(8); v.size_flags_horizontal = SIZE_EXPAND_FILL; var m := pad_box(v); m.add_theme_constant_override("margin_top", 14); m.size_flags_horizontal = SIZE_EXPAND_FILL; s.add_child(m); set_meta("list", v)
		var h := UI.h(0); var e := UI.input("Message", false, 300); e.custom_minimum_size.y = 52; e.size_flags_horizontal = SIZE_EXPAND_FILL; e.keep_editing_on_text_submit = true; h.add_child(e); set_meta("in", e)
		var send := func():
			var t := e.text.strip_edges(); if t == "": return
			e.clear(); var z := await Api.req("send", {"p_name": args[0], "p_body": t}); if not z.ok: app.toast(z.error); if is_instance_valid(e) and e.text == "": e.text = t
			if is_inside_tree(): _talk()
		e.text_submitted.connect(func(_x): send.call()); var b := UI.panel(Color.WHITE, Vector2(6, 2), false); b.add_child(UI.icon_button("send", send, 28, UI.BAR, 9)); h.add_child(b); col.add_child(h)
	if same(r.data): return
	var v: Control = get_meta("list"); UI.clear(v)
	for m in r.data:
		var p := UI.panel(UI.BAR if m.mine else Color.WHITE, Vector2(13, 8), false); p.size_flags_horizontal = SIZE_SHRINK_END if m.mine else SIZE_SHRINK_BEGIN; var l := UI.label(m.body, 17, Color.WHITE if m.mine else UI.INK); p.add_child(l)
		if l.get_combined_minimum_size().x > minf(size.x, 760) * .72: l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART; l.custom_minimum_size.x = minf(size.x, 760) * .72
		v.add_child(p)
	if r.data.is_empty(): v.add_child(grey("Say hi! Messages are deleted after 90 days."))
	await get_tree().process_frame; await get_tree().process_frame
	if is_inside_tree(): var s: ScrollContainer = v.get_parent().get_parent(); s.scroll_vertical = 999999

# ---- more
func _more() -> void:
	var g := GridContainer.new(); g.columns = 3; for s in ["h", "v"]: g.add_theme_constant_override(s + "_separation", 14)
	g.mouse_filter = MOUSE_FILTER_PASS; col.add_child(g)
	for x in [["cart", "Catalog", "catalog", []], ["user", "Profile", "profile", [Api.me.name]], ["pen", "Character", "character", []], ["bag", "Inventory", "inventory", []], ["mail", "Messages", "chat", []], ["coin", "Blizbux", "blizbux", []], ["gear", "Settings", "settings", []], ["help", "Help", "help", []], ["out", "Log Out", "", []]]:
		var p := UI.panel(); p.custom_minimum_size.y = 108; p.size_flags_horizontal = SIZE_EXPAND_FILL; var v := UI.v(5); v.alignment = BoxContainer.ALIGNMENT_CENTER; p.add_child(v); var i := UI.icon(x[0], 30, UI.INK); i.size_flags_horizontal = SIZE_SHRINK_CENTER; v.add_child(i)
		var l := UI.label(x[1], 15); l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(l); g.add_child(UI.tap(p, _tile.bind(x)))

func _tile(x: Array) -> void:
	if x[2]: app.go(x[2], x[3])
	else: app.ask("Log out?", "Guests lose their name when they log out." if Api.me.guest else "", "Log Out", func(_o): _out())

func _out() -> void: Api.req("logout"); app.logged_out()

func _cats(all := true) -> Array:
	var a := [["", "All"]] if all else []; for k in KIND: a.append([k, KIND[k]])
	return a

func _list(k: String, mine := false) -> Array:
	var a := Api.items.values().filter(func(i): return (k == "" or i.kind == k) and (Api.owns(i.id) if mine else i.price > 0)); a.sort_custom(func(x, y): return x.sort < y.sort); return a

func price(i: Dictionary) -> String:
	if Api.me.outfit.get(i.kind) == i.id: return "Wearing"
	return "Owned" if Api.owns(i.id) else "%d blizbux" % int(i.price)

func _catalog() -> void:
	UI.clear(col); var k: String = args[0] if args else ""; col.add_child(chips(_cats(), k, func(t): app.stack.pop_back(); app.go(kind, [t]))); col.add_child(item_grid(_list(k), price, func(i): app.go("item", [i.id])))
func _inventory() -> void:
	UI.clear(col); var k: String = args[0] if args else ""; col.add_child(chips(_cats(), k, func(t): app.stack.pop_back(); app.go(kind, [t]))); var l := _list(k, true); col.add_child(item_grid(l, price, func(i): app.go("item", [i.id]))); if l.is_empty(): col.add_child(grey("Nothing here yet. The catalog has some."))

func preview(o: Dictionary, h: int, tool := "") -> Control:
	var p := UI.panel(Color.WHITE, Vector2.ZERO, false); var v := Viewer.new(o, tool); v.custom_minimum_size.y = h; p.add_child(v); return p

func _item() -> void:
	UI.clear(col); var i: Dictionary = Api.items[args[0]]; app.set_title(i.name); var o := Avatar.outfit_of(Api.me.outfit); if i.kind != "tool": o[i.kind] = i.id
	col.add_child(preview(o, 320, i.name if i.kind == "tool" else "")); var v := UI.v(10); col.add_child(pad_box(v)); v.add_child(UI.label(i.name, 24, UI.INK, 600)); v.add_child(UI.label(KIND[i.kind].trim_suffix("s") if i.kind != "body" and i.kind != "pants" else "Body" if i.kind == "body" else "Pants", 16, UI.GREY))
	var own := Api.owns(i.id); var need := int(i.price) - int(Api.me.bux); v.add_child(UI.label(price(i), 20, UI.GOLD, 600))
	var b: Button
	if own and i.kind == "tool": v.add_child(grey("It's in your hotbar in Stud Town."))
	elif own: b = UI.button("Wearing" if Api.me.outfit.get(i.kind) == i.id else "Wear", func(): wear(i.kind, i.id), UI.BAR); b.disabled = Api.me.outfit.get(i.kind) == i.id
	elif Api.me.guest: b = UI.button("Sign up to buy", _out, UI.GREEN)
	elif need > 0: b = UI.button("You need %d more" % need, func(): pass); b.disabled = true
	else: b = UI.button("Buy", func(): app.ask("Buy %s?" % i.name, "It costs %d blizbux. You'll have %d left." % [int(i.price), -need], "Buy", func(_o): buy(i), [], UI.GREEN), UI.GREEN)
	if b: v.add_child(b)
	v.add_child(UI.para(i.about))

func buy(i: Dictionary) -> void:
	var r := await Api.req("buy", {"p_item": i.id}); if r.ok: Cfg.sfx("coin"); await Api.load_me()
	_done(r, "It's yours!")
func wear(k: String, v: String) -> void:
	if Api.me.guest: app.toast("Guests can't change their look. Sign up first."); return
	var r := await Api.req("wear", {"p_kind": k, "p_value": v}); if r.ok: Api.me.outfit = r.data
	if kind == "character" and r.ok and is_inside_tree(): _recolor()
	else: _done(r)

var _view: Viewer
func _character() -> void:
	var at := scroll_vertical; UI.clear(col); var k: String = args[0] if args else "hair"; var p := preview(Avatar.outfit_of(Api.me.outfit), 290); _view = p.get_child(0); col.add_child(p); var v := UI.v(12); col.add_child(pad_box(v))
	v.add_child(chips([["hair", "Hair"], ["shirt", "Shirt"], ["pants", "Pants"], ["body", "Body"], ["colors", "Colors"]], k, func(t): args = [t]; app.stack[-1][1] = args; _character()))
	if k == "colors": _colors(v)
	else:
		var l := _list(k, true); if k != "body": l.append({"id": "", "kind": k, "name": {"hair": "No Hair", "shirt": "No Shirt", "pants": "No Pants"}[k]})
		v.add_child(item_grid(l, func(i): return "Wearing" if Api.me.outfit[k] == i.id else "Wear", func(i): wear(k, i.id))); var b := UI.button("Get more in the catalog", app.go.bind("catalog", [k]), Color.TRANSPARENT, UI.BAR, 16, 44); v.add_child(b)
		if k in ["shirt", "pants"]: v.add_child(grey("With nothing on, a t-shirt and shorts go on by themselves if your body would look bare."))
	await get_tree().process_frame; if is_inside_tree(): scroll_vertical = at

# a little figure: tap a part, then a color
var _part := "all"
func _colors(v: Control) -> void:
	var o: Dictionary = Avatar.outfit_of(Api.me.outfit); var h := UI.h(18); h.alignment = BoxContainer.ALIGNMENT_CENTER; v.add_child(h)
	var fig := Control.new(); fig.custom_minimum_size = Vector2(136, 176); fig.mouse_filter = MOUSE_FILTER_PASS; h.add_child(fig)
	for p in [["head", 47, 0, 42, 40], ["torso", 36, 44, 64, 64], ["arm_r", 0, 44, 32, 64], ["arm_l", 104, 44, 32, 64], ["leg_r", 36, 112, 31, 64], ["leg_l", 69, 112, 31, 64]]:
		var x := Panel.new(); var on: bool = _part in [p[0], "all"]; var s := UI.box(Color(o[p[0]]), 3); s.set_border_width_all(4 if on else 1); s.border_color = UI.ACC if on else Color("#999999"); x.add_theme_stylebox_override("panel", s)
		x.position = Vector2(p[1], p[2]); x.size = Vector2(p[3], p[4]); fig.add_child(UI.tap(x, func(): _part = p[0]; _recolor()))
	var r := UI.v(8); r.size_flags_horizontal = SIZE_EXPAND_FILL; h.add_child(r); r.add_child(UI.label({"all": "Whole body", "head": "Head", "torso": "Torso", "arm_l": "Left arm", "arm_r": "Right arm", "leg_l": "Left leg", "leg_r": "Right leg"}[_part], 18, UI.INK, 600))
	r.add_child(grey({"torso": "You see this with no shirt.", "leg_l": "You see this with no pants.", "leg_r": "You see this with no pants."}.get(_part, "Tap a part, then a color."))); var b := pill("Whole body", func(): _part = "all"; _recolor(), UI.BAR if _part == "all" else Color("#6f6f6f")); b.size_flags_horizontal = SIZE_SHRINK_BEGIN; r.add_child(b)
	var f := HFlowContainer.new(); f.mouse_filter = MOUSE_FILTER_PASS; for q in ["h", "v"]: f.add_theme_constant_override(q + "_separation", 10)
	for c in Avatar.COLORS:
		var x := Panel.new(); var on: bool = o[_part if _part != "all" else "head"] == c and (_part != "all" or Avatar.PARTS.all(func(z): return o[z] == c)); var s := UI.box(Color(c)); s.set_border_width_all(4 if on else 1); s.border_color = UI.BAR if on else Color("#bbbbbb"); x.add_theme_stylebox_override("panel", s); x.custom_minimum_size = Vector2(46, 46); f.add_child(UI.tap(x, func(): wear(_part, c)))
	v.add_child(f)
	if o.tee or o.shorts: v.add_child(grey("A %s went on by itself, so you don't look bare." % ("t-shirt and shorts" if o.tee and o.shorts else "t-shirt" if o.tee else "pair of shorts")))

func _recolor() -> void: var y: float = _view.av.rotation.y; _character(); _view.av.rotation.y = y

func _profile() -> void:
	app.set_title("Profile"); var r := await Api.req("profile", {"p_name": args[0]})
	if not r.ok and Api.me.guest and args[0] == Api.me.name: r = {"ok": true, "data": {"name": Api.me.name, "outfit": Api.me.outfit, "online": true, "place": null, "about": "Just a guest.", "kos": 0, "visits": Api.me.visits, "friends": 0, "friend": "no", "blocked": false}}
	if not ok(r) or same(r.data): return
	if Api.places.is_empty(): await Api.load_places()
	if not is_inside_tree(): return
	var p: Dictionary = r.data; var me: bool = p.name == Api.me.name; UI.clear(col); var c := UI.panel(); col.add_child(c); var v := UI.v(4); c.add_child(v); var im := UI.pic(null, Vector2(0, 220)); v.add_child(im); Thumbs.put(im, p.outfit, false)
	for l in [UI.label(p.name, 26, UI.INK, 600), UI.label(status(p), 16, UI.GREEN.darkened(.2) if p.online else UI.GREY, 600 if p.online else 400)]: l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(l)
	if not me:
		var h := UI.h(8); v.add_child(h); var bs := []
		match p.friend:
			"yes": bs = [pill("Message", app.go.bind("talk", [p.name])), pill("Unfriend", func(): app.ask("Unfriend %s?" % p.name, "", "Unfriend", func(_o): act(p.name, "remove")), Color("#6f6f6f"))]; if p.place: bs.push_front(pill("Join", app.play.bind("", null, p.name), UI.GREEN))
			"sent": bs = [pill("Request sent", func(): pass)]; bs[0].disabled = true
			"asked": bs = [pill("Accept", act.bind(p.name, "add"), UI.GREEN)]
			_: if not p.blocked: bs = [pill("Add Friend", act.bind(p.name, "add", "Request sent!"), UI.GREEN)]
		bs.append(pill("Unblock", act.bind(p.name, "unblock"), Color("#6f6f6f")) if p.blocked else pill("Block", func(): app.ask("Block %s?" % p.name, "They can't message or friend you, and you won't see their chat in games.", "Block", func(_o): Api.blocked[p.name] = true; act(p.name, "block"), [], Color("#c22f28")), Color("#c22f28")))
		for b in bs: b.size_flags_horizontal = SIZE_EXPAND_FILL; h.add_child(b)
	var s := UI.panel(); col.add_child(s); var g := UI.h(0); s.add_child(g); for x in [[p.friends, "Friends"], [p.kos, "KOs"], [p.visits, "Visits"]]: g.add_child(stat(str(int(x[0])), x[1]))
	col.add_child(UI.h2("About")); var a := UI.panel(); a.add_child(UI.para(p.about if p.about else "Nothing here yet.", 16, UI.INK if p.about else UI.GREY)); col.add_child(a)
	if me and not Api.me.guest: col.add_child(UI.button("Edit about", func(): app.ask("About you", "Everyone can see this, so no real name, school or address.", "Save", func(o): _done(await Api.req("settings", {"p_about": o[0], "p_dm": null})), [["Write something", false]]), UI.BAR, Color.WHITE, 16, 44))
	if not me: col.add_child(UI.button("Report", func(): app.ask("Report %s?" % p.name, "Tell us what's wrong.", "Send", func(o): _done(await Api.req("report", {"p_target": p.name, "p_kind": "Profile", "p_body": o[0]}), "Thanks, sent!"), [["What happened?", false]]), Color.TRANSPARENT, Color("#b3261e"), 16, 44))
	col.add_child(UI.h2("Wearing")); var w := []; for k in ["hair", "shirt", "pants", "body"]: if Api.items.has(p.outfit.get(k, "")): w.append(Api.items[p.outfit[k]])
	col.add_child(item_grid(w, price, func(i): app.go("item", [i.id])))

func line(t: String, r := "", c := UI.INK, sub := "", rc := UI.GREY) -> Control:
	var p := UI.panel(Color.WHITE, Vector2(13, 10)); p.custom_minimum_size.y = 50; var h := UI.h(); p.add_child(h); var v := UI.v(0); v.size_flags_horizontal = SIZE_EXPAND_FILL; v.alignment = BoxContainer.ALIGNMENT_CENTER; h.add_child(v); v.add_child(UI.label(t, 17, c)); if sub: v.add_child(UI.label(sub, 14, UI.GREY))
	h.add_child(UI.label(r, 17, rc, 400 if rc == UI.GREY else 600)); return p

func _blizbux() -> void:
	await Api.load_me(); var r := {"ok": true, "data": []} if Api.me.get("guest") else await Api.req("history"); if not ok(r): return
	UI.clear(col); var b := UI.panel(UI.BAR, Vector2(10, 22), false); col.add_child(b); var v := UI.v(4); b.add_child(v); var i := UI.icon("coin", 52); i.size_flags_horizontal = SIZE_SHRINK_CENTER; v.add_child(i)
	for l in [UI.label(str(int(Api.me.bux)), 40, Color.WHITE, 600), UI.label("blizbux", 16, Color.WHITE)]: l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER; v.add_child(l)
	col.add_child(UI.h2("How to get more")); for x in [["Daily bonus", "come back every day", "+25"], ["Win a round", "Brick Battle, up to 10 a day", "+10"], ["Finish the obby", "once a day", "+15"]]: col.add_child(line(x[0], x[2], UI.INK, x[1], UI.GREEN.darkened(.2)))
	if r.data: col.add_child(UI.h2("History")); for x in r.data: col.add_child(line(x.why, "%+d" % int(x.amount), UI.INK, "", UI.INK))
	col.add_child(grey("Blizbux can't be bought with real money."))

func _settings() -> void:
	UI.clear(col); var next := func(k: String, o: Array): Cfg.put(k, o[(o.find(Cfg.d[k]) + 1) % o.size()]); _settings()
	col.add_child(UI.tap(line("Volume", "%d%%" % (Cfg.d.volume * 10)), next.bind("volume", range(11)))); col.add_child(UI.tap(line("Graphics", Cfg.d.graphics), next.bind("graphics", ["Auto", "Low", "Medium", "High"]))); col.add_child(UI.tap(line("Show FPS", "On" if Cfg.d.fps else "Off"), next.bind("fps", [false, true])))
	if not Api.me.guest:
		var dm := {"friends": "Friends", "everyone": "Everyone", "nobody": "Nobody"}
		col.add_child(UI.tap(line("Who can message me", dm[Api.me.dm]), _dm))
		col.add_child(UI.tap(line("Change password"), func(): app.ask("Change password", "Other devices get logged out.", "Change", func(o): _done(await Api.req("password", {"p_old": o[0], "p_new": o[1]}), "Password changed."), [["Old password", true], ["New password", true]])))
		col.add_child(UI.tap(line("Blocked players", str(Api.blocked.size())), app.go.bind("blocked")))
		col.add_child(UI.tap(line("Delete account", "", Color("#b3261e")), func(): app.ask("Delete account?", "Your blizbux, items, friends and messages are gone for good.", "Delete", _delete, [["Password", true]], Color("#c22f28"))))
	col.add_child(line("Version", ProjectSettings.get_setting("application/config/version")))

func _delete(o: Array) -> void:
	var r := await Api.req("delete", {"p_pass": o[0]})
	if r.ok: app.logged_out()
	else: app.toast(r.error)

func _dm() -> void:
	var n: String = {"friends": "everyone", "everyone": "nobody", "nobody": "friends"}[Api.me.dm]
	var r := await Api.req("settings", {"p_about": null, "p_dm": n})
	if r.ok: Api.me.dm = n
	_done(r)

func _blocked() -> void:
	var r := await Api.req("block_list"); if not ok(r): return
	UI.clear(col); Api.blocked.clear(); for p in r.data: Api.blocked[p.name] = true; col.add_child(person(p, "Blocked", pill("Unblock", act.bind(p.name, "unblock"))))
	if r.data.is_empty(): col.add_child(grey("You haven't blocked anyone."))

func _help() -> void:
	for x in [["How do I move?", "Use the thumbstick, or W A S D on a computer. Drag the screen to look around, pinch to zoom."], ["How do I fight?", "In Brick Battle, tap Slingshot or Sword at the bottom, then tap where you want to hit. First to 10 KOs wins the round."], ["How do I dance?", "Tap Dances in a game, or type /e wave in the chat."], ["How do I play with friends?", "Add them in Friends. When they're in a game, tap Join."], ["Someone is being mean", "Open the menu in the game, then Report or Block. You can also do it on their profile."], ["Can players see my IP?", "Games connect players straight to each other so it's fast. That means someone in your server could find your IP address with special tools."], ["I forgot my password", "There's no email on your account, so it can't be reset. Write it down somewhere safe."]]:
		var p := UI.panel(Color.WHITE, Vector2(14, 12)); var v := UI.v(4); p.add_child(v); v.add_child(UI.label(x[0], 17, UI.INK, 600)); v.add_child(UI.para(x[1], 16)); col.add_child(p)
