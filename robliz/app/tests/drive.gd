extends Node
# drives the real app for tests and screenshots. debug builds only, never exported.
var app
var out := OS.get_environment("OUT")
func _ready() -> void:
	app = get_parent(); process_mode = PROCESS_MODE_ALWAYS
	var a := OS.get_cmdline_user_args(); call(a[a.find("--drive") + 1])
func wait(t: float) -> void: await get_tree().create_timer(t).timeout
func until(f: Callable, t := 25.0, what := "") -> bool:
	var e := Time.get_ticks_msec() + t * 1000
	while Time.get_ticks_msec() < e:
		if f.call(): return true
		await get_tree().process_frame
	print("FAIL timeout ", what); return false
func shot(n: String) -> void:
	await RenderingServer.frame_post_draw
	get_viewport().get_texture().get_image().save_png("%s/%s.png" % [out, n]); print("shot ", n)
func touch(p: Vector2, down: bool, i := 0) -> void:
	var e := InputEventScreenTouch.new(); e.position = get_viewport().get_final_transform() * p; e.pressed = down; e.index = i; Input.parse_input_event(e)
func drag(p: Vector2, r: Vector2, i := 0) -> void:
	var e := InputEventScreenDrag.new(); e.position = get_viewport().get_final_transform() * p; e.relative = r * get_viewport().get_final_transform().get_scale(); e.index = i; Input.parse_input_event(e)
func tap(p: Vector2) -> void: touch(p, true); await wait(.08); touch(p, false); await wait(.05)
func mid(c: Control) -> Vector2: return c.get_global_rect().get_center()
func find(t: String, root = null) -> Control:
	for c in (root if root else app).find_children("*", "", true, false):
		if (c is Button or c is Label) and c.text == t and c.is_visible_in_tree(): return c
	return null
func press(t: String) -> void:
	if await until(func(): return find(t) != null, 15, "find " + t): await tap(mid(find(t)))
func check(ok: bool, t: String) -> void: print("ok   " if ok else "FAIL ", t)

func login() -> void:
	var u := OS.get_environment("NAME")
	if Cfg.d.token != "": await until(func(): return app.shell.visible and app.welcome == null, 20, "auto login"); print("ok   logged in by itself"); return
	await until(func(): return app.welcome and app.welcome.where == "mid" and app.welcome.choices.visible, 20, "welcome")
	await wait(.7); var made: bool = (await Api.raw("login", {"p_name": u, "p_pass": "testpass-1"})).ok
	await press("Log In" if made else "Sign Up"); await wait(.7); app.welcome.fields.name.text = u; app.welcome.fields.pass.text = "testpass-1"; app.welcome.fields.again.text = "testpass-1"
	await tap(mid(app.welcome.go)); await until(func(): return app.shell.visible, 20, "login"); await until(func(): return app.welcome == null)

func pages() -> void:
	await wait(.3); await shot("01-enter"); await wait(1.6); await shot("02-choices"); await press("Sign Up"); await wait(.12); await shot("03-moving"); await wait(.7); await shot("04-signup")
	app.welcome.fields.name.text = "x"; await tap(mid(app.welcome.go)); await until(func(): return app.welcome.err.text != "", 15, "error text"); await shot("05-error"); check(app.welcome.err.text.begins_with("Names are"), app.welcome.err.text)
	await press("I already have an account"); await wait(.6); await shot("06-login"); app.welcome.close(); await wait(.8)
	await login(); await wait(3); await shot("07-home")
	if Api.me.outfit.hair == "": print(await Api.req("buy", {"p_item": "hair_black"})); print(await Api.req("wear", {"p_kind": "hair", "p_value": "hair_black"})); await Api.req("wear", {"p_kind": "all", "p_value": "#f3e3d3"}); await Api.req("wear", {"p_kind": "pants", "p_value": "pants_dark"}); await Api.load_me()
	for p in [["games", []], ["game", ["battle"]], ["friends", []], ["friends", ["find"]], ["chat", []], ["more", []], ["catalog", []], ["item", ["body_smooth"]], ["item", ["tool_balloon"]], ["character", []], ["character", ["colors"]], ["inventory", []], ["profile", [Api.me.name]], ["blizbux", []], ["settings", []], ["help", []]]:
		app.go(p[0], p[1]); await wait(2.6); await shot("p-%s%s" % [p[0], "-" + str(p[1][0]) if p[1] else ""])
	app.go("home"); await wait(2.5); await shot("p-home2")
	print("DONE"); get_tree().quit()

func solo() -> void:
	await login()
	for m in OS.get_environment("MAPS").split(","):
		app.play(m); await wait(.45); await shot(m + "-0load"); await until(func(): return app.game != null, 25, "game"); await wait(1.5)
		var g = app.game; g.safe = 0; g.hud.touch = true; g.hud.stick.visible = true; g.hud.jump.visible = true
		await shot(m + "-1"); var p0: Vector3 = g.body.position
		var s := mid(g.hud.stick); touch(s, true, 1); drag(s + Vector2(0, -40), Vector2(0, -40), 1); await wait(.5); var j := mid(g.hud.jump); touch(j, true, 2); await wait(.12); touch(j, false, 2); await wait(.1); check(g.body.position.y > p0.y + 1, "jump while walking"); await wait(.3); touch(s, false, 1); await wait(.6)
		check(p0.distance_to(g.body.position) > 4, "stick moves you " + str(p0.distance_to(g.body.position)))
		var y0: float = g.yaw; touch(Vector2(500, 200), true); for i in 8: drag(Vector2(500 + i * 10, 200), Vector2(10, 0)); await wait(.02)
		touch(Vector2(580, 200), false); await wait(.2); check(absf(g.yaw - y0) > .2, "drag turns the camera")
		if m == "battle":
			await tap(mid(g.hud.hot.get_child(0))); check(g.tool == "Slingshot", "pick slingshot"); await wait(.3)
			var x = g.dummies[0]; g.body.position = x.av.position + Vector3(0, .3, 14); g.body.reset_physics_interpolation(); g.yaw = 0; g.pitch = -.25; await wait(.6); await shot("battle-2aim")
			for i in 5: if x.hp > 0 and x.wait <= 0: await tap(g.cam.unproject_position(x.av.position + Vector3(0, 3, 0))); await wait(.55)
			check(x.wait > 0, "slingshot knocks out the dummy"); await shot("battle-3ko")
			g.pick("Sword"); x = g.dummies[1]; g.body.position = x.av.position + Vector3(0, .3, 5); g.yaw = 0; g.face = 0; await wait(.5); await tap(Vector2(500, 150)); await wait(.2); check(x.hp < 100, "sword hits"); await shot("battle-4sword"); g.safe = 0; g.damage(200, 0); await wait(.4); await shot("battle-5out"); await wait(3.2); check(g.hp == 100 and g.out <= 0, "respawn")
			g.body.position = Vector3(0, .3, 60); g.body.reset_physics_interpolation(); g.face = 0; g.yaw = -.25; g.pitch = -.16; await wait(.4); g.hud.root.visible = false; await wait(.2); await shot("thumb-battle"); g.hud.root.visible = true
		if m == "town":
			g.body.position = Vector3(3, .3, -4 + 22); g.yaw = .1; g.pitch = -.18; g.body.reset_physics_interpolation(); await wait(.4); g.hud.root.visible = false; await wait(.2); await shot("thumb-town"); g.hud.root.visible = true
			await tap(mid(g.hud.hot.get_child(g.hud.hot.get_child_count() - 1))); await wait(.3); await shot("town-dances"); await tap(mid(find("Robot"))); await wait(1); check(g.dance == "Robot", "dance"); await shot("town-robot")
			await tap(mid(g.hud.icons.chat)); g.chat("hello [b]everyone[/b]"); await wait(.4); await shot("town-chat"); await tap(mid(g.hud.icons.chat))
			await tap(mid(g.hud.icons.menu)); await wait(1); await shot("menu-players")
			for t in ["Settings", "Report", "Help"]: await tap(mid(find(t))); await wait(.4); await shot("menu-" + t.to_lower())
			await tap(mid(g.hud.icons.menu)); await wait(.2); g.body.position = Vector3(32, 1, 40); g.yaw = .4; await wait(.6); await shot("town-floor"); g.body.position = Vector3(-24, 1, -26); g.yaw = 1.2; await wait(.6); await shot("town-house")
		if m == "obby":
			g.body.position = g.world.checks[0].at; g.yaw = -.12; g.pitch = -.12; await wait(.5); g.hud.root.visible = false; await wait(.2); await shot("thumb-obby"); g.hud.root.visible = true
			for k in [3, 5, 8, 9]: g.stage = k; g.respawn(); await wait(1); await shot("obby-%d" % k)
		app.leave_game(); await wait(1.2); await shot(m + "-9back")
	print("DONE"); get_tree().quit()

func looks() -> void: # every mix of bare parts, and what the automatic clothes do
	await login(); var c := Avatar.COLORS; var bad := 0
	for h in c: for t in c:
		var o := Avatar.outfit_of({"shirt": "", "pants": "", "head": h, "torso": t, "leg_l": t, "leg_r": h})
		if (h == t or t in Avatar.SKIN) and not o.tee: bad += 1
		if not o.shorts: bad += 1
	check(bad == 0, "nobody can look bare"); check(Avatar.outfit_of({"shirt": "made_up", "torso": "#f3e3d4", "head": "#3f86dc", "arm_l": 5}).tee, "made up data is cleaned")
	check(not Avatar.outfit_of({"shirt": "", "pants": "", "head": "#f2c14a", "torso": "#3f86dc", "leg_l": "#4f9a3e", "leg_r": "#4f9a3e"}).tee, "classic colors need no t-shirt")
	var old: Dictionary = Api.me.outfit; app.go("character", ["colors"]); await wait(1.5); app.page._part = "torso"; app.page._recolor(); await wait(.3); app.page.wear("torso", "#e0463c"); await wait(1.5); check(Api.me.outfit.torso == "#e0463c", "torso color saved"); await shot("look-0")
	var n := 1
	for x in [["shirt", "", "pants", ""], ["all", "#f3e3d3"], ["all", "#8d5a38"], ["all", "#a06bff"], ["head", "#f2c14a", "torso", "#3f86dc", "arm_l", "#f2c14a", "arm_r", "#e0463c", "leg_l", "#4f9a3e", "leg_r", "#5e19b0"]]:
		for i in range(0, x.size(), 2): var r := await Api.req("wear", {"p_kind": x[i], "p_value": x[i + 1]}); if r.ok: Api.me.outfit = r.data
		app.go("character", ["colors"]); await wait(1); await shot("look-%d" % n); n += 1
	var s: Dictionary = Api.me.outfit.duplicate(); s.body = "body_smooth"; for k in Avatar.PARTS: s[k] = "#d89a66"
	Api.me.outfit = s; app.go("character", ["shirt"]); await wait(1.5); await shot("look-smooth")
	for k in ["shirt", "pants"]: await Api.req("wear", {"p_kind": k, "p_value": old[k]})
	for k in ["all"]: await Api.req("wear", {"p_kind": k, "p_value": "#f3e3d3"})
	print("DONE"); get_tree().quit()

# can every jump be made?
func obby() -> void:
	await login(); app.play("obby"); await until(func(): return app.game != null, 25, "game"); await wait(1); var g = app.game
	for j in g.world.jumps:
		var t: float = (50 + sqrt(maxf(0, 2500 - 2 * 196.2 * maxf(0, j[1])))) / 196.2
		if j[1] > 6 or j[0] > t * 16 - .3: print("FAIL jump too far ", j)
	print("jumps ", g.world.jumps.size()); var w = g.world; var i := 1; var falls := 0; var e := Time.get_ticks_msec() + (22000 if OS.has_environment("FROM") else 90000); var t0 := Time.get_ticks_msec(); var top := 0; var trail := []
	var from := int(OS.get_environment("FROM")); g.stage = from; g.respawn(); var one := OS.has_environment("FROM")
	for k in w.path.size(): if absf(w.path[k].at.z - w.checks[from].at.z) < .5: i = k + 1
	while Time.get_ticks_msec() < e and not g._done and not (one and g.stage > from):
		await get_tree().physics_frame
		g.stick = Vector2.ZERO; g.want_jump = false; g.yaw = 0
		if g.out > 0:
			falls += 1; print("fell at ", i, " stage ", g.stage + 1, " ", g.body.position, " platform ", w.path[i - 1].at, " trail ", trail.slice(-14)); await until(func(): return g.out <= 0); var c: Vector3 = w.checks[g.stage].at
			for k in w.path.size(): if absf(w.path[k].at.z - c.z) < .5: i = k + 1
			continue
		var b: Vector3 = g.body.position; trail.append("%.1f,%.1f%s" % [b.y, b.z, "g" if g.body.is_on_floor() else ""])
		if i >= w.path.size(): g.stick = Vector2(clampf(w.path[-1].at.x - b.x, -1, 1), -1); continue
		var cur: Dictionary = w.path[i - 1]; var n: Dictionary = w.path[i]; var ground: bool = g.body.is_on_floor()
		if ground and b.z < n.at.z + n.half + .3 and b.y > n.at.y - .3: i += 1; top = maxi(top, i); continue
		var x: float = n.node.position.x if n.node else n.at.x; var edge: float = cur.at.z - cur.half
		if ground:
			var go := true
			if b.z < edge + 1.6: # at the edge, wait for the right moment
				if n.node: go = absf(n.node.position.x - b.x) < 2.0
				if n.has("blink"): var t := fposmod(w.clock / 4.4 + n.blink.phase, 1.0); go = t > .92 or t < .3
			if b.z > edge + 2.5: x = cur.at.x
			var ax := clampf((x - b.x) * .6, -1, 1); if n.node or cur.node: ax = clampf(((n.at.x if n.node else x) - b.x) * .3, -1, 1)
			g.stick = Vector2(ax, -1.0 if go else 0.0)
			if go and b.z < edge + .5: g.want_jump = true
			for k in w.kill: if k.position.y < b.y + 2 and b.y < k.end.y + 1 and b.z > k.end.z and b.z - k.end.z < 1.7: g.want_jump = true
			if b.z < edge + 1.6 and b.z > edge - .5: # is the next platform's bar out of the way for the whole crossing?
				for m in w.movers: if m.kill and absf(m.a.z - n.at.z) < 1:
					for t in range(1, 11): if absf(m.a.lerp(m.b, .5 - .5 * cos(TAU * ((w.clock + t * .1) / m.period + m.phase))).x - b.x) < 2.0: g.stick = Vector2.ZERO; g.want_jump = false
		else: g.stick = Vector2(clampf((x - b.x) * .5, -1, 1), -1.0 if b.z > n.at.z else 0.0)
	if one: check(g.stage > from or g._done, "stage %d passed in %d s, falls %d" % [from + 1, (Time.get_ticks_msec() - t0) / 1000, falls]); get_tree().quit(); return
	check(g._done, "bot finished the obby in %d s with %d falls, reached %d of %d" % [(Time.get_ticks_msec() - t0) / 1000, falls, top, w.path.size()]); await wait(2); await shot("obby-end")
	print(await Api.req("history")); print("DONE"); get_tree().quit()

# two copies of the app in one server. ROLE a hunts, ROLE b stands still
func duo() -> void:
	var a := OS.get_environment("ROLE") == "a"; Net.force_relay = OS.get_environment("RELAY") == "1"; await login()
	var other := OS.get_environment("OTHER")
	for i in 25: # wait until both exist and are friends
		await Api.req("friend", {"p_name": other, "p_do": "add"}); var p := await Api.req("profile", {"p_name": other})
		if p.ok and p.data.friend == "yes" and (a or p.data.place == "battle"): break
		await wait(1)
	if a: app.play("battle")
	else: app.play("", null, other)
	if not await until(func(): return app.game != null, 20, "game"): get_tree().quit(1); return
	var g = app.game
	if not await until(func(): return g.folk_here() == 1, 25, "see each other"): print(Net._on, Net.peers, g.folk); get_tree().quit(1); return
	print("ok   see each other"); var id: int = g.folk.keys()[0]; var f = g.folk[id]
	if not Net.force_relay: check(await until(func(): return Net.direct(id), 20, "direct"), "direct line")
	if not a:
		g.body.position = Vector3(6, .3, 50); await wait(3); g.chat("get off my tower"); g.dance = "Robot"
		var kos := 0
		var e := Time.get_ticks_msec() + 75000
		while Time.get_ticks_msec() < e and is_instance_valid(app.game) and Net.peers.size() > 0:
			g.safe = 0; if g.out > 0: kos += 1; print("b knocked out ", kos); g.out = .5; await until(func(): return g.out <= 0); g.body.position = Vector3(6, .3, 50)
			await wait(.1)
		print("b kos ", kos)
	else:
		await wait(4); g.body.position = Vector3(6, .3, 60); g.yaw = 0; g.pitch = -.2; await wait(2); check(f.pos.distance_to(Vector3(6, .2, 50)) < 1.5, "position synced " + str(f.pos)); await shot("duo-" + ("relay" if Net.force_relay else "p2p"))
		g.pick("Slingshot"); var won := [false]; var e := Time.get_ticks_msec() + 60000; var best := 0
		while Time.get_ticks_msec() < e and not won[0]:
			g.body.position = Vector3(6, .3, 60); g.yaw = 0; if f.av and f.anim != "out": await tap(g.cam.unproject_position(f.av.position + Vector3(0, 3, 0)))
			await wait(.42); best = maxi(best, g.score); if best >= 3 and g.score == 0: won[0] = true
			if Net.force_relay and best >= 2: break
		print("best ", best, " won ", won[0]); if not Net.force_relay: check(won[0], "round won"); await wait(3); check(int(Api.me.bux) > 0, "bux " + str(Api.me.bux)); print(await Api.req("history")); await shot("duo-end")
	app.leave_game(); await wait(1.5); print("DONE"); get_tree().quit()

func bye() -> void:
	await login(); print(Api.me.name, " ", await Api.req("delete", {"p_pass": "testpass-1"})); get_tree().quit()

func social() -> void:
	await login(); var o := OS.get_environment("OTHER"); await wait(1)
	check((await Api.req("send", {"p_name": o, "p_body": "yo привет"})).ok, "message sent"); check((await Api.req("vote", {"p_place": "obby", "p_up": true})).ok, "vote")
	for p in [["home", []], ["games", []], ["game", ["obby"]], ["friends", []], ["chat", []], ["talk", [o]], ["profile", [o]], ["item", ["body_smooth"]]]:
		app.go(p[0], p[1]); await wait(2.2); await shot("s-" + p[0])
	app.go("talk", [o]); await wait(1.5); app.page.get_meta("in").text = "a much longer message that has to go on more than one line to fit"; app.page.get_meta("in").text_submitted.emit(""); await wait(2); await shot("s-talk2")
	app.go("item", ["shirt_red"]); await wait(1); await press("Buy"); await wait(.4); await shot("s-buy"); var b: int = Api.me.bux; await tap(mid(find("Buy", app.get_node("Ask")))); await until(func(): return int(Api.me.bux) == b - 15, 10, "bought"); check(Api.owns("shirt_red"), "bought a shirt")
	app._notification(NOTIFICATION_WM_GO_BACK_REQUEST); await wait(.4); check(app.stack[-1][0] == "talk", "back button")
	app._tab("more"); await wait(.5); await press("Log Out"); await wait(.3); await tap(mid(find("Log Out", app.get_node("Ask")))); await until(func(): return app.welcome and app.welcome.choices.visible and app.welcome.where == "mid", 15, "logged out"); await wait(.8); check(Cfg.d.token == "", "logged out")
	await press("Play as Guest"); await until(func(): return app.shell.visible and app.welcome == null, 15, "guest in"); await wait(2.5); await shot("s-guest"); app.go("profile", [Api.me.name]); await wait(1.5); await shot("s-guest2"); app.go("character", []); await wait(1); await press("No Hair"); await wait(.3); app.play("town"); check(await until(func(): return app.game != null, 20), "guest plays"); await wait(1); app.leave_game(); await wait(1); await Api.req("logout"); print("DONE"); get_tree().quit()

func back() -> void:
	await login(); await wait(1); app.go("catalog"); await wait(.5); app.go("item", ["shirt_purple"]); await wait(1); var names := func(): return app.stack.map(func(x): return x[0])
	print(names.call()); await press("Buy"); await wait(.4); print(names.call(), app.get_node_or_null("Ask")); app._notification(NOTIFICATION_WM_GO_BACK_REQUEST); await wait(.3); check(app.get_node_or_null("Ask") == null and app.stack[-1][0] == "item", "back closes the window first")
	await press("Buy"); await wait(.4); await tap(mid(find("Buy", app.get_node("Ask")))); await until(func(): return Api.owns("shirt_purple"), 10); print(names.call(), app.get_node_or_null("Ask"), app.welcome, app.loader); await wait(1)
	app._notification(NOTIFICATION_WM_GO_BACK_REQUEST); await wait(.4); print(names.call()); check(app.stack[-1][0] == "catalog", "back button"); print("DONE"); get_tree().quit()

func home() -> void:
	await login(); await Api.req("buy", {"p_item": "hair_black"}); await Api.req("wear", {"p_kind": "hair", "p_value": "hair_black"}); await Api.req("wear", {"p_kind": "all", "p_value": "#eceef1"}); await Api.req("wear", {"p_kind": "pants", "p_value": "pants_dark"}); await Api.load_me(); app.go("home"); await wait(3); await shot("new-home"); app.go("games"); await wait(2); await shot("new-games"); print("DONE"); get_tree().quit()
