class_name Game
extends Node3D
# one play session: your character, everyone else, tools and rounds
signal quit(why: String)
const SPEED := 16.0
const JUMP := 50.0
var place := {}
var info := {}
var world := World.new()
var body := CharacterBody3D.new()
var av := Avatar.new()
var cam := Camera3D.new()
var sun := DirectionalLight3D.new()
var hud: Hud
var ray := RayCast3D.new()
var yaw := 0.0
var pitch := -.3
var dist := 14.0
var face := 0.0
var hp := 100.0
var score := 0
var stage := 0
var dance := ""
var tools: Array = []
var tool := ""
var out := 0.0 # seconds until you respawn
var safe := 0.0
var cool := 0.0
var hurt := 0.0
var folk := {} # id -> {name, outfit, av, pos, yaw, anim, score, hp, seen, label, bubble}
var dummies: Array = []
var shots: Array = []
var muted := {}
var _send := 0.0
var _last := ""
var _still := 0.0
var _beat := 25.0
var _asking := false
var _bubble: Label3D
var _hits := {}
var _said := {}
var _won := 0.0
var _done := false
var _spd := 0.0
var _yv := 0.0

func setup(p: Dictionary, i: Dictionary) -> void:
	place = p; info = i

func _ready() -> void:
	world.clock = fposmod(float(info.now) - float(info.epoch), 100000.0)
	add_child(world); world.build(place.id)
	var e := WorldEnvironment.new(); e.environment = Environment.new()
	var sky := ProceduralSkyMaterial.new()
	sky.sky_top_color = Color("#3f8bd8"); sky.sky_horizon_color = Color("#cfe8fb"); sky.ground_horizon_color = Color("#cfe8fb"); sky.ground_bottom_color = Color("#8fc0ea"); sky.sun_angle_max = 0; sky.sky_curve = .25
	var s := Sky.new(); s.sky_material = sky; s.radiance_size = Sky.RADIANCE_SIZE_32
	var n := e.environment
	n.background_mode = Environment.BG_SKY; n.sky = s
	n.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR; n.ambient_light_color = Color("#d6e2f2"); n.ambient_light_energy = .42
	n.reflected_light_source = Environment.REFLECTION_SOURCE_DISABLED
	n.fog_enabled = true; n.fog_mode = Environment.FOG_MODE_DEPTH; n.fog_light_color = Color("#cfe8fb"); n.fog_depth_begin = 90; n.fog_depth_end = 320; n.fog_density = .7; n.fog_sky_affect = 0
	add_child(e)
	sun.rotation = Vector3(-.95, .55, 0); sun.light_energy = .46; sun.shadow_bias = .06; sun.shadow_normal_bias = 1.5; sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL; sun.directional_shadow_max_distance = 75; add_child(sun)
	var sh := CollisionShape3D.new(); var b := BoxShape3D.new(); b.size = Vector3(1.6, 4.9, 1.6); sh.shape = b; sh.position.y = 2.45
	body.add_child(sh); body.collision_layer = 2; body.collision_mask = 1; body.floor_snap_length = .6; body.floor_max_angle = .9
	body.platform_on_leave = CharacterBody3D.PLATFORM_ON_LEAVE_DO_NOTHING
	add_child(body)
	add_child(av); av.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF; av.build(Api.me.outfit)
	cam.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF; cam.fov = 60; cam.far = 600; add_child(cam); cam.make_current()
	_bubble = _tag(av, "", 7.4)
	match place.id:
		"battle": tools = ["Slingshot", "Sword"]
		"town":
			if Api.owns("tool_balloon"): tools.append("Balloon")
			if Api.owns("tool_spring"): tools.append("Spring")
		"obby": stage = clampi(int(Cfg.d.stage.get(Api.me.name, 0)), 0, world.checks.size() - 1)
	for k in Api.blocked: muted[k] = true
	hud = Hud.new(); hud.game = self; add_child(hud)
	if place.id == "battle":
		for q in [Vector3(4, .2, 44), Vector3(-5, .2, 38), Vector3(0, .2, -44)]: _dummy(q)
	respawn()
	Net.message.connect(_on_msg); Net.left.connect(_on_left); Net.joined.connect(_on_joined); Net.online.connect(hud.set_online)
	Net.start(info.channel, int(Api.me.id))
	Cfg.changed.connect(quality); quality()
	hud.sys("Type /help for a list of commands.")
	_roster()

func quality() -> void:
	var q := Cfg.quality()
	sun.shadow_enabled = q > 0
	RenderingServer.directional_shadow_atlas_set_size(4096 if q == 2 else 2048, true)
	get_viewport().scaling_3d_scale = [.65, .85, 1.0][q]
	get_viewport().msaa_3d = Viewport.MSAA_DISABLED if q == 0 else Viewport.MSAA_2X if q == 1 else Viewport.MSAA_4X

func close() -> void:
	Net.stop()
	for c in [[Net.message, _on_msg], [Net.left, _on_left], [Net.joined, _on_joined]]:
		if c[0].is_connected(c[1]): c[0].disconnect(c[1])
	Input.mouse_mode = Input.MOUSE_MODE_VISIBLE
	get_viewport().scaling_3d_scale = 1.0
	Api.req("leave")

func _tag(to: Node3D, t: String, y: float) -> Label3D:
	var l := Label3D.new(); l.text = t; l.font = UI.font(600); l.font_size = 48; l.pixel_size = .014; l.outline_size = 14; l.billboard = BaseMaterial3D.BILLBOARD_ENABLED
	l.position.y = y; l.width = 700; l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART; to.add_child(l); return l

func respawn() -> void:
	hp = 100; out = 0; safe = 3.0; dance = ""; body.velocity = Vector3.ZERO
	var t: Transform3D = world.spawn_points[randi() % world.spawn_points.size()]
	if place.id == "obby": t = Transform3D(Basis(), world.checks[stage].at)
	body.position = t.origin; body.reset_physics_interpolation()
	face = t.basis.get_euler().y; yaw = face; av.visible = true; av.position = body.position
	hud.refresh(); hud.health()

# ---- you
var stick := Vector2.ZERO
var want_jump := false
func _physics_process(dt: float) -> void:
	if out > 0:
		out -= dt
		if out <= 0: respawn()
		return
	var typing := hud.typing()
	var i := stick
	if not typing:
		if Input.is_physical_key_pressed(KEY_W) or Input.is_key_pressed(KEY_UP): i.y -= 1
		if Input.is_physical_key_pressed(KEY_S) or Input.is_key_pressed(KEY_DOWN): i.y += 1
		if Input.is_physical_key_pressed(KEY_A): i.x -= 1
		if Input.is_physical_key_pressed(KEY_D): i.x += 1
	i = i.limit_length(1)
	var dir := Vector3(i.x, 0, i.y).rotated(Vector3.UP, yaw)
	var v := body.velocity
	v.x = dir.x * SPEED; v.z = dir.z * SPEED
	var grounded := body.is_on_floor()
	v.y = maxf(v.y - 196.2 * dt, -14.0 if tool == "Balloon" else -130.0)
	if grounded and (want_jump or (not typing and Input.is_physical_key_pressed(KEY_SPACE))):
		v.y = 78.0 if tool == "Spring" else JUMP; Cfg.sfx("jump", .5); dance = ""
	body.velocity = v
	if grounded and dir.length() > .1 and v.y <= 0: _step(dir, dt)
	body.move_and_slide()
	if dir.length() > .1:
		dance = ""; face = lerp_angle(face, atan2(-dir.x, -dir.z), 1 - exp(-dt * 16))
		if Cfg.d.camera == "Follow": yaw = lerp_angle(yaw, face, dt * 1.6 * absf(i.x))
	_spd = Vector2(dir.x, dir.z).length(); _yv = body.velocity.y
	hurt -= dt; safe -= dt
	if hurt <= 0 and hp < 100: hp = minf(100, hp + 4 * dt); hud.health()
	if world.deadly(body.position): knocked(0)
	elif place.id == "obby": _obby()

# walk up small steps
func _step(dir: Vector3, dt: float) -> void:
	var m := dir * SPEED * dt
	if not body.test_move(body.global_transform, m): return
	for h in [.6, 1.3]:
		var up := body.global_transform.translated(Vector3.UP * h)
		if not body.test_move(body.global_transform, Vector3.UP * h) and not body.test_move(up, m + dir * .1):
			body.position.y += h; return

func _obby() -> void:
	for k in world.checks.size():
		if k > stage and world.checks[k].box.has_point(body.position):
			stage = k; Cfg.sfx("check"); hud.sys("Checkpoint! Stage %d" % (stage + 1)); hud.refresh()
			var s: Dictionary = Cfg.d.stage.duplicate(); s[Api.me.name] = stage; Cfg.put("stage", s)
	if not _done and world.finish.has_point(body.position):
		_done = true; Cfg.sfx("win"); hud.big("You did it!", "You finished the obby")
		var s: Dictionary = Cfg.d.stage.duplicate(); s[Api.me.name] = 0; Cfg.put("stage", s)
		Net.send({"k": "fin"}); reward("obby")

func reward(what: String) -> void:
	var r := await Api.req("reward", {"p_what": what})
	if r.ok and int(r.data.got) > 0 and is_inside_tree():
		Api.me.bux = int(Api.me.bux) + int(r.data.got); Cfg.sfx("coin"); hud.sys("+%d blizbux" % int(r.data.got))

func anim() -> String:
	if not body.is_on_floor() and absf(_yv) > 6: return "air"
	if _spd > .1: return "run"
	return dance if dance else "idle"

func _process(dt: float) -> void:
	cool -= dt; _won -= dt
	var p := body.get_global_transform_interpolated().origin
	av.position = p; av.rotation.y = face; av.animate(dt, anim(), maxf(.4, _spd))
	var at := p + Vector3(0, 4.4, 0)
	var back := Basis.from_euler(Vector3(pitch, yaw, 0)) * Vector3(0, 0, 1)
	var q := PhysicsRayQueryParameters3D.create(at, at + back * (dist + .5), 1)
	var hit := get_world_3d().direct_space_state.intersect_ray(q)
	var d: float = maxf(.6, at.distance_to(hit.position) - .5) if hit else dist
	cam.transform = Transform3D(Basis.from_euler(Vector3(pitch, yaw, 0)), at + back * d)
	if out <= 0: av.visible = d > 1.6
	for id in folk: _move(folk[id], dt)
	for s in shots.duplicate(): _fly(s, dt)
	for x in dummies:
		x.wait -= dt
		x.av.visible = folk_here() == 0 and x.wait <= 0
		x.av.animate(dt, "idle"); if x.wait <= 0 and x.hp <= 0: x.hp = 100.0
	_bubble_tick(_bubble, dt)
	_beat -= dt
	if _beat <= 0: _roster()
	_send -= dt; _still += dt
	if _send <= 0 and Net.peers.size() > 0:
		_send = .066
		var m := {"k": "s", "p": [snappedf(body.position.x, .01), snappedf(body.position.y, .01), snappedf(body.position.z, .01)], "r": snappedf(wrapf(face, -PI, PI), .01), "a": anim() if out <= 0 else "out", "t": tool, "h": int(hp), "n": stage + 1 if place.id == "obby" else score}
		var s := str(m)
		if s != _last or _still > 2.0: _last = s; _still = 0; Net.send(m, false)
	hud.tick(dt)

# ---- others
func folk_here() -> int:
	var n := 0
	for i in folk: if folk[i].av: n += 1
	return n

func _roster() -> void:
	_beat = 25.0
	if _asking: return
	_asking = true
	var r := await Api.req("beat")
	_asking = false
	if not is_inside_tree(): return
	if not r.ok:
		if not r.net and Cfg.d.token == "": quit.emit(r.error)
		return
	var ids := {}
	for x in r.data:
		var id := int(x.id)
		if id == int(Api.me.id): continue
		ids[id] = true
		if not folk.has(id):
			folk[id] = {"name": str(x.name), "outfit": x.outfit, "av": null, "pos": Vector3.ZERO, "yaw": 0.0, "anim": "idle", "score": 0, "hp": 100, "tool": "", "bubble": null, "safe": 0.0}
			hud.sys("%s joined the game" % x.name)
	for id in folk.keys(): if not ids.has(id) and not Net.peers.has(id): _gone(id)
	hud.refresh()

func _on_joined(id: int) -> void:
	if not folk.has(id): _beat = minf(_beat, .3)

func _on_left(id: int) -> void:
	if folk.has(id): _gone(id)

func _gone(id: int) -> void:
	hud.sys("%s left the game" % folk[id].name)
	if folk[id].av: folk[id].av.queue_free()
	folk.erase(id); hud.refresh()

static func num(x) -> bool: return (x is float or x is int) and is_finite(x) and absf(x) < 5000

func _on_msg(id: int, m: Dictionary) -> void:
	if not folk.has(id):
		if _beat > 3 and not _asking: _beat = minf(_beat, 3.0)
		return
	var f: Dictionary = folk[id]
	match m.k:
		"s":
			var p = m.get("p")
			if not (p is Array and p.size() == 3 and num(p[0]) and num(p[1]) and num(p[2]) and num(m.get("r")) and num(m.get("n")) and num(m.get("h"))): return
			f.pos = Vector3(p[0], p[1], p[2]); f.yaw = float(m.r)
			f.anim = m.a if m.get("a") is String and (m.a in ["idle", "run", "air", "out"] or m.a in Avatar.DANCES) else "idle"
			f.hp = clampi(int(m.h), 0, 100)
			if f.av == null: _show(f)
			if m.get("t") is String and m.t != f.tool: f.tool = m.t.left(12); f.av.set_tool(f.tool)
			if int(m.n) != f.score: f.score = clampi(int(m.n), 0, 999); hud.refresh()
		"c":
			if not m.get("t") is String or muted.has(f.name): return
			var now := Time.get_ticks_msec()
			if now - int(_said.get(id, -9999)) < 400: return
			_said[id] = now
			var t: String = clean(m.t)
			if t: hud.say(f.name, t); if f.av: _talk(f.bubble, t)
		"shot":
			var a = m.get("a"); var b = m.get("b")
			if place.id != "battle" or not (a is Array and b is Array and a.size() == 3 and b.size() == 3): return
			for x in a + b: if not num(x): return
			_shoot(Vector3(a[0], a[1], a[2]), Vector3(b[0], b[1], b[2]).normalized(), id); if f.av: f.av.swing()
		"swing": if f.av: f.av.swing(); _snd("swing", f.pos)
		"hit":
			var now := Time.get_ticks_msec()
			if place.id != "battle" or not num(m.get("d")) or now - int(_hits.get(id, -9999)) < 300: return
			_hits[id] = now; damage(clampf(m.d, 0, 35), id)
		"ko":
			if f.av: f.av.fall_apart(self); _snd("ko", f.pos)
			if num(m.get("by")):
				var by := int(m.by)
				if by == int(Api.me.id): _scored(f.name)
				elif folk.has(by): hud.sys("%s knocked out %s" % [folk[by].name, f.name])
		"win":
			if place.id == "battle" and _won <= 0:
				_won = 20; score = 0; hud.big("%s won the round!" % f.name, "New round, go!"); Cfg.sfx("win", .6); hud.refresh()
		"fin": if place.id == "obby": hud.sys("%s finished the obby!" % f.name)

static func clean(t: String) -> String:
	var o := ""
	for c in t.left(120): if c.unicode_at(0) >= 32 and not (c.unicode_at(0) >= 0x202a and c.unicode_at(0) <= 0x202e): o += c
	return o.strip_edges()

func _show(f: Dictionary) -> void:
	f.av = Avatar.new(); f.av.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF
	add_child(f.av); f.av.build(f.outfit); f.av.position = f.pos
	_tag(f.av, f.name, 6.3); f.bubble = _tag(f.av, "", 7.4); hud.refresh()

func _move(f: Dictionary, dt: float) -> void:
	if f.av == null: return
	var a: Avatar = f.av
	a.visible = f.anim != "out"
	if a.position.distance_to(f.pos) > 25: a.position = f.pos
	a.position = a.position.lerp(f.pos, 1 - exp(-dt * 13)); a.rotation.y = lerp_angle(a.rotation.y, f.yaw, 1 - exp(-dt * 13))
	a.animate(dt, f.anim if f.anim != "out" else "idle"); _bubble_tick(f.bubble, dt)

func _talk(l: Label3D, t: String) -> void: l.text = t; l.set_meta("t", 6.0)
func _bubble_tick(l: Label3D, dt: float) -> void:
	if l and l.text != "":
		l.set_meta("t", l.get_meta("t", 0.0) - dt)
		if l.get_meta("t") <= 0: l.text = ""

func _snd(n: String, p: Vector3) -> void: Cfg.sfx(n, clampf(1.2 - p.distance_to(body.position) / 70, 0, 1))

func chat(t: String) -> void:
	t = clean(t)
	if t == "": return
	if t.begins_with("/"):
		var w := t.substr(1).to_lower().split(" ", false)
		match w[0] if w else "":
			"help": hud.sys("/e wave, spin, robot, hop, worm, point, laugh or sit. /reset to respawn. /leave to leave.")
			"reset": knocked(0)
			"leave": quit.emit("")
			"e":
				for x in Avatar.DANCES: if w.size() > 1 and x.to_lower() == w[1]: dance = x
			_: hud.sys("No command called that.")
		return
	var now := Time.get_ticks_msec()
	if now - int(_said.get(0, -9999)) < 700: hud.sys("Slow down a bit."); return
	_said[0] = now
	hud.say(Api.me.name, t); _talk(_bubble, t); Net.send({"k": "c", "t": t})

# ---- tools and fighting
func pick(t: String) -> void:
	tool = "" if tool == t else t
	av.set_tool(tool); hud.refresh()

func use(at: Vector2) -> void:
	if out > 0 or cool > 0: return
	var from := cam.project_ray_origin(at); var dir := cam.project_ray_normal(at)
	if tool == "Slingshot":
		cool = .4
		var start := body.position + Vector3(0, 3.9, 0)
		var q := PhysicsRayQueryParameters3D.create(from + dir * dist * .6, from + dir * 300, 1)
		var h := get_world_3d().direct_space_state.intersect_ray(q)
		var goal: Vector3 = h.position if h else from + dir * 200
		for t in _targets():
			var c: Vector3 = t.pos + Vector3(0, 2.6, 0); var k := (c - from).dot(dir)
			if k > dist * .8 and (from + dir * k).distance_to(c) < 2.6 and k < from.distance_to(goal): goal = from + dir * k
		var v := (goal - start).normalized()
		_turn(v); start += v * 1.6
		_shoot(start, v, 0); av.swing()
		Net.send({"k": "shot", "a": [snappedf(start.x, .01), snappedf(start.y, .01), snappedf(start.z, .01)], "b": [snappedf(v.x, .001), snappedf(v.y, .001), snappedf(v.z, .001)]})
	elif tool == "Sword":
		cool = .55; av.swing(); Cfg.sfx("swing"); Net.send({"k": "swing"})
		var best = null; var bd := 7.0
		for t in _targets():
			var o: Vector3 = t.pos - body.position
			if o.length() < bd and absf(o.y) < 5: bd = o.length(); best = t
		if best: _turn(best.pos - body.position); _hit(best, 34)
	dance = ""

func _turn(v: Vector3) -> void:
	if Vector2(v.x, v.z).length() > .05: face = atan2(-v.x, -v.z)

func _targets() -> Array:
	var a := []
	for id in folk: if folk[id].av and folk[id].anim != "out": a.append({"id": id, "pos": folk[id].av.position})
	for x in dummies: if x.av.visible and x.hp > 0: a.append({"id": 0, "dummy": x, "pos": x.av.position})
	return a

func _hit(t: Dictionary, d: float) -> void:
	_snd("hit", t.pos); hud.mark()
	if t.has("dummy"):
		var x: Dictionary = t.dummy; x.hp -= d; x.label.text = "Practice Dummy  %d" % maxi(0, int(x.hp))
		if x.hp <= 0: x.av.fall_apart(self); x.wait = 4.0; x.av.visible = false; x.label.text = "Practice Dummy"; Cfg.sfx("ko"); hud.sys("Practice KOs don't count.")
	else: Net.send({"k": "hit", "d": d}, true, t.id)

func _dummy(p: Vector3) -> void:
	var a := Avatar.new(); a.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF; add_child(a); a.position = p; a.rotation.y = PI if p.z < 50 and p.z > 0 else 0.0
	a.build({"head": "#c9ccd4", "arm_l": "#c9ccd4", "arm_r": "#c9ccd4", "shirt": "shirt_white", "pants": "pants_dark"}); dummies.append({"av": a, "hp": 100.0, "wait": 0.0, "label": _tag(a, "Practice Dummy", 6.3)})

func _shoot(p: Vector3, v: Vector3, who: int) -> void:
	if shots.size() > 60: return
	var m := MeshInstance3D.new(); var s := SphereMesh.new(); s.radius = .45; s.height = .9; s.radial_segments = 10; s.rings = 5; m.mesh = s
	m.material_override = Avatar.mat(Color("#e8833a")); m.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF
	add_child(m); m.position = p; shots.append({"n": m, "v": v * 120, "who": who, "life": 2.0}); _snd("shot", p)

func _fly(s: Dictionary, dt: float) -> void:
	s.life -= dt; s.v.y -= 12 * dt
	var a: Vector3 = s.n.position; var b: Vector3 = a + s.v * dt
	var hit := get_world_3d().direct_space_state.intersect_ray(PhysicsRayQueryParameters3D.create(a, b, 1))
	var end: bool = s.life <= 0
	if hit: b = hit.position; end = true
	if s.who == 0: # only the shooter decides what it hit
		for t in _targets():
			var lo: Vector3 = t.pos + Vector3(0, .8, 0)
			var c := Geometry3D.get_closest_points_between_segments(a, b, lo, lo + Vector3(0, 3.8, 0))
			if c[0].distance_to(c[1]) < 1.5: _hit(t, 25); end = true; break
	s.n.position = b
	if end: s.n.queue_free(); shots.erase(s)

func damage(d: float, by: int) -> void:
	if out > 0 or safe > 0: return
	hp -= d; hurt = 6; Cfg.sfx("hit"); hud.health(); hud.flash()
	if hp <= 0: knocked(by)

func knocked(by: int) -> void:
	if out > 0: return
	hp = 0; out = 3.0 if place.id == "battle" else 1.2
	av.fall_apart(self); av.visible = false; Cfg.sfx("ko"); tool = ""; av.set_tool("")
	hud.ko(folk[by].name + " knocked you out" if folk.has(by) else "You got knocked out")
	Net.send({"k": "ko", "by": by}); hud.refresh(); hud.health()

func _scored(who: String) -> void:
	score += 1; hud.sys("You knocked out %s" % who); hud.refresh(); Api.req("reward", {"p_what": "ko"})
	if score >= 10 and _won <= 0:
		_won = 20; score = 0; Net.send({"k": "win"}); hud.big("You won the round!", "New round, go!"); Cfg.sfx("win"); hud.refresh(); reward("win")
