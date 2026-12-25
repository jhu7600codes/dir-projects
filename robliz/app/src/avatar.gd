class_name Avatar
extends Node3D
# one character: blocky or smooth, with its own simple animations
const DANCES := ["Wave", "Spin", "Robot", "Hop", "Worm", "Point", "Laugh", "Sit"]
static var _head: ArrayMesh
static var _cap: ArrayMesh
static var _face: Texture2D
static var _mats := {}
var parts := {} # name -> pivot
var tool := ""
var hand: Node3D
var _t := 0.0
var _swing := 0.0
var _key := ""

const PARTS := ["head", "torso", "arm_l", "arm_r", "leg_l", "leg_r"]
const COLORS := ["#f3e3d3", "#f2c14a", "#d89a66", "#8d5a38", "#5b3a26", "#e8a0a0", "#e0463c", "#f08a2c", "#3f86dc", "#7fa9d6", "#4f9a3e", "#6db35c", "#a06bff", "#5e19b0", "#c9ccd4", "#eceef1", "#6b7076", "#2b2d36"]
const SKIN := ["#f3e3d3", "#d89a66", "#8d5a38", "#5b3a26", "#e8a0a0"] # these always count as skin

static func _near(a: String, b: String) -> bool:
	var x := Color(a); var y := Color(b)
	return Vector3(x.r - y.r, x.g - y.g, x.b - y.b).length() < .22

# cleans an outfit and decides about the automatic clothes. everything that draws a character
# goes through here, so nobody ever shows up looking bare, whatever their app sends.
static func outfit_of(o) -> Dictionary:
	var r := {"hair": "", "shirt": "shirt_blue", "pants": "pants_green", "body": "body_blocky", "head": "#f2c14a", "torso": "#3f86dc", "arm_l": "#f2c14a", "arm_r": "#f2c14a", "leg_l": "#4f9a3e", "leg_r": "#4f9a3e"}
	if o is Dictionary:
		for k in r:
			if not o.get(k) is String: continue
			if k in PARTS: r[k] = o[k] if o[k] in COLORS else r[k]
			else: r[k] = o[k] if Api.items.get(o[k], {}).get("kind") == k else r[k] if k == "body" else ""
	r["tee"] = r.shirt == "" and (r.torso in SKIN or _near(r.torso, r.head))
	r["shorts"] = r.pants == "" and (r.leg_l in SKIN or r.leg_r in SKIN or _near(r.leg_l, r.head) or _near(r.leg_r, r.head))
	return r

static func mat(c: Color) -> StandardMaterial3D:
	if not _mats.has(c):
		var m := StandardMaterial3D.new()
		m.albedo_color = c; m.roughness = 1.0; m.specular_mode = BaseMaterial3D.SPECULAR_DISABLED
		_mats[c] = m
	return _mats[c]

static func item_color(id: String, def: String) -> Color:
	return Color.from_string(Api.items.get(id, {}).get("color", def), Color(def))

# a box with rounded corners, seen from above
static func rounded(w: float, h: float, d: float, r: float) -> ArrayMesh:
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
	var ring := func(inset: float) -> Array:
		var a := []
		for q in 4:
			for i in 7:
				var an := PI / 2 * (q + i / 6.0)
				var cx := (w / 2 - r) * (1 if q in [0, 3] else -1); var cz := (d / 2 - r) * (1 if q in [0, 1] else -1)
				a.append(Vector3(cx + cos(an) * (r - inset), 0, cz + sin(an) * (r - inset)))
		return a
	var b := .06
	var lv := [[ring.call(b), 0.0], [ring.call(0.0), b], [ring.call(0.0), h - b], [ring.call(b), h]]
	var n: int = lv[0][0].size()
	for l in 3:
		for i in n:
			var j := (i + 1) % n
			var p := [lv[l][0][i] + Vector3.UP * lv[l][1], lv[l][0][j] + Vector3.UP * lv[l][1], lv[l + 1][0][j] + Vector3.UP * lv[l + 1][1], lv[l + 1][0][i] + Vector3.UP * lv[l + 1][1]]
			for k in [0, 1, 2, 0, 2, 3]:
				var an := PI / 2 * ((i if k in [0, 3] else j) / 7 + ((i if k in [0, 3] else j) % 7) / 6.0)
				st.set_normal(Vector3(cos(an), [-.7, 0.0, .7][l], sin(an)).normalized()); st.add_vertex(p[k])
	for top in [0, 3]:
		var y := Vector3.UP * float(lv[top][1])
		for i in n:
			var j := (i + 1) % n
			st.set_normal(Vector3.UP if top else Vector3.DOWN)
			var tri := [Vector3.ZERO, lv[top][0][i], lv[top][0][j]] if top else [Vector3.ZERO, lv[top][0][j], lv[top][0][i]]
			for q in tri: st.add_vertex(q + y)
	return st.commit()

static func face_tex() -> Texture2D:
	if _face == null:
		var im := Image.new()
		im.load_svg_from_string('<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128"><g fill="#1b1b1b"><rect x="34" y="38" width="14" height="24"/><rect x="80" y="38" width="14" height="24"/></g><path d="M38 84l14 10h24l14-10" fill="none" stroke="#1b1b1b" stroke-width="8" stroke-linecap="round"/></svg>', 2.0)
		im.generate_mipmaps(); _face = ImageTexture.create_from_image(im)
	return _face

func _piv(n: String, p: Vector3, parent: Node3D = self) -> Node3D:
	var x := Node3D.new(); x.position = p; parent.add_child(x); parts[n] = x; x.set_meta("rest", p); return x

func _mesh(m: Mesh, c: Color, p: Vector3, parent: Node3D) -> MeshInstance3D:
	var i := MeshInstance3D.new(); i.mesh = m; i.material_override = mat(c); i.position = p; parent.add_child(i); return i

func _box(s: Vector3, c: Color, p: Vector3, parent: Node3D) -> MeshInstance3D:
	var b := BoxMesh.new(); b.size = s; return _mesh(b, c, p, parent)

func _capsule(r: float, l: float, c: Color, p: Vector3, parent: Node3D) -> MeshInstance3D:
	var b := CapsuleMesh.new(); b.radius = r; b.height = l + r * 2; b.radial_segments = 16; b.rings = 4; return _mesh(b, c, p, parent)

# origin is at the feet, it looks towards -z
func build(of) -> void:
	var o := outfit_of(of)
	if str(o) == _key: return
	_key = str(o)
	for c in get_children(): remove_child(c); c.queue_free()
	parts.clear(); hand = null
	var tee := Color("#f4f4f6"); var short := Color("#2b3040"); var smooth: bool = o.body == "body_smooth"
	var shirt := item_color(o.shirt, "#7fa9d6") if o.shirt else tee if o.tee else Color(o.torso)
	var root := _piv("root", Vector3.ZERO)
	var body := _piv("body", Vector3(0, 2, 0), root)
	for s in [-1, 1]:
		var n := "l" if s < 0 else "r"
		var ac := Color(o["arm_" + n]); var lc := Color(o["leg_" + n])
		var sleeve := shirt if o.shirt or o.tee else ac
		var top := item_color(o.pants, "#4f9a3e") if o.pants else short if o.shorts else lc
		var low := lc if o.pants == "" else top
		var leg := _piv("leg_" + n, Vector3(s * (.47 if smooth else .5), 2, 0), root)
		var arm := _piv("arm_" + n, Vector3(s * (1.27 if smooth else 1.5), 1.9 if not smooth else 1.75, 0), body)
		if smooth:
			_capsule(.42, 1.1, low, Vector3(0, -.95, 0), leg)
			if o.shorts: _capsule(.46, .25, top, Vector3(0, -.45, 0), leg)
			var f := _capsule(.33, .35, low.darkened(.35), Vector3(0, -1.68, -.18), leg); f.rotation.x = PI / 2
			_capsule(.34, .55 if o.shirt or not o.tee else .3, sleeve, Vector3(0, -.35 if o.shirt or not o.tee else -.22, 0), arm); _capsule(.29, .8, ac, Vector3(s * .05, -1.05, 0), arm)
			var sp := SphereMesh.new(); sp.radius = .34; sp.height = .68; sp.radial_segments = 16; sp.rings = 8
			_mesh(sp, ac, Vector3(s * .08, -1.75, 0), arm)
		else:
			_box(Vector3(.98, 2, .98), low, Vector3(0, -1, 0), leg)
			if o.shorts: _box(Vector3(1, 1.05, 1.02), top, Vector3(0, -.5, 0), leg)
			_box(Vector3(.97, 2, .97), ac, Vector3(0, -.9, 0), arm)
			if o.shirt or o.tee:
				var l := 1.0 if o.shirt else .75
				_box(Vector3(1, l, 1), sleeve, Vector3(0, .11 - l / 2, 0), arm); _box(Vector3(1.03, .1, 1.03), sleeve.darkened(.2), Vector3(0, .13 - l, 0), arm)
		if s > 0:
			hand = Node3D.new(); hand.position = Vector3(0, -1.75, -.2); arm.add_child(hand)
	if smooth:
		var t := CylinderMesh.new(); t.top_radius = 1.02; t.bottom_radius = .8; t.height = 1.8; t.radial_segments = 24
		_mesh(t, shirt, Vector3(0, .95, 0), body).scale.z = .6
		var d := SphereMesh.new(); d.radius = 1.02; d.height = 2.04; d.radial_segments = 24; d.rings = 10
		_mesh(d, shirt, Vector3(0, 1.84, 0), body).scale = Vector3(1, .28, .6)
		if o.shirt or o.tee:
			var h := CylinderMesh.new(); h.top_radius = .85; h.bottom_radius = .84; h.height = .12; h.radial_segments = 24
			_mesh(h, shirt.darkened(.2), Vector3(0, .1, 0), body).scale.z = .62
	else:
		_box(Vector3(2, 2, 1), shirt, Vector3(0, 1, 0), body)
		if o.shirt or o.tee: _box(Vector3(2.03, .14, 1.05), shirt.darkened(.2), Vector3(0, .09, 0), body)
	if o.tee: # the r from the logo on the chest
		if not _mats.has("logo"):
			var m := StandardMaterial3D.new(); m.albedo_texture = load("res://assets/icon_fg.png"); m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.roughness = 1; _mats["logo"] = m
		var c := QuadMesh.new(); c.size = Vector2(1.7, 1.7); var i := MeshInstance3D.new(); i.mesh = c; i.material_override = _mats["logo"]; i.position = Vector3(0, 1.1, -.64 if smooth else -.515); i.rotation.y = PI; body.add_child(i)
	var head := _piv("head", Vector3(0, 2.12 if smooth else 2.02, 0), body)
	if _head == null: _head = rounded(1.25, 1.2, 1.2, .25); _cap = rounded(1.42, .42, 1.4, .25)
	_mesh(_head, Color(o.head), Vector3.ZERO, head)
	var q := QuadMesh.new(); q.size = Vector2(1.15, 1.15)
	var f := MeshInstance3D.new(); f.mesh = q
	if not _mats.has("face"):
		var m := StandardMaterial3D.new(); m.albedo_texture = face_tex(); m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.cull_mode = BaseMaterial3D.CULL_DISABLED
		_mats["face"] = m
	f.material_override = _mats["face"]; f.position = Vector3(0, .58, -.612); f.rotation.y = PI; head.add_child(f)
	if o.hair != "":
		var hc := item_color(o.hair, "#1c1c22")
		_mesh(_cap, hc, Vector3(0, .98, .03), head)
		_box(Vector3(1.4, .85, .4), hc, Vector3(0, .62, .5), head)
		for i in 5:
			var co := CylinderMesh.new(); co.top_radius = 0; co.bottom_radius = .3; co.height = .62; co.radial_segments = 4; co.rings = 1
			var x: float = [-.48, -.2, .1, .34, .5][i]
			var m := _mesh(co, hc, Vector3(x, 1.6, [-.25, .2, -.2, .25, -.05][i]), head); m.rotation.z = -x * .8
	set_tool(tool)

func set_tool(t: String) -> void:
	tool = t
	if hand == null: return
	for c in hand.get_children(): c.queue_free()
	match t:
		"Sword":
			_box(Vector3(.14, .14, 3.2), Color("#c9d2dc"), Vector3(0, 0, -2.0), hand); _box(Vector3(.9, .2, .2), Color("#e0b23a"), Vector3(0, 0, -.4), hand); _box(Vector3(.18, .18, .7), Color("#6b4226"), Vector3.ZERO, hand)
		"Slingshot":
			_box(Vector3(.2, .9, .2), Color("#7a5230"), Vector3(0, .1, 0), hand)
			for s in [-1, 1]:
				_box(Vector3(.16, .7, .16), Color("#7a5230"), Vector3(s * .3, .8, 0), hand)
			_box(Vector3(.75, .1, .1), Color("#d8453b"), Vector3(0, 1.05, .05), hand)
		"Balloon":
			var s := SphereMesh.new(); s.radius = .9; s.height = 2.1
			_mesh(s, Color("#d8453b"), Vector3(0, 3.6, 0), hand); _box(Vector3(.05, 2.7, .05), Color.WHITE, Vector3(0, 1.3, 0), hand)
		"Spring":
			for i in 5: _box(Vector3(.8, .12, .8), Color("#e0b23a").darkened(.1 * (i % 2)), Vector3(0, .3 * i - .3, -.3), hand)

func swing() -> void: _swing = 1.0

# anim: idle, run, air, or the name of a dance
func animate(dt: float, anim: String, speed := 1.0) -> void:
	if parts.is_empty(): return
	_t += dt
	_swing = maxf(0, _swing - dt * 4)
	var r := {}; var up := 0.0; var yaw := 0.0; var tilt := 0.0; var t := _t
	var al := 0.0; var ar := 0.0; var ll := 0.0; var lr := 0.0; var az := 0.0; var bz := 0.0; var hy := 0.0; var bx := 0.0; var ax := 0.0
	match anim:
		"idle": al = sin(t * 2) * .05; ar = -al; az = .03
		"run":
			var s := sin(t * 10 * speed) * .95; al = s; ar = -s; ll = -s; lr = s
		"air": al = 2.7; ar = 2.7; ll = -.15; lr = .15
		"Wave": ar = 2.8; ax = sin(t * 9) * .4; al = 0
		"Spin": yaw = t * 7; al = 1.57; ar = 1.57
		"Robot":
			var s := floorf(fmod(t * 2.5, 4)); al = [1.57, 0.0, 1.57, 2.6][s]; ar = [0.0, 1.57, 2.6, 1.57][s]; hy = [.5, -.5, 0.0, .5][s]; bz = [.08, -.08, .08, -.08][s]
		"Hop": up = absf(sin(t * 6)) * 1.2; al = 2.9; ar = 2.9; bz = sin(t * 6) * .12
		"Worm": tilt = -1.45; up = .45 + sin(t * 6) * .25; bx = sin(t * 6) * .35; al = 2.9; ar = 2.9; ll = sin(t * 6 + 2) * .4; lr = ll
		"Point": ar = 1.57 + sin(t * 5) * .1; bz = sin(t * 5) * .06; hy = -.2
		"Laugh": bx = -.25 + sin(t * 12) * .1; al = .9; ar = .9; hy = 0
		"Sit": up = -1.5; ll = 1.55; lr = 1.55; al = .3; ar = .3
	if tool != "" and anim in ["idle", "run", "air"]:
		ar = 1.45
		if tool == "Balloon": ar = 2.6
		if _swing > 0: ar += sin(_swing * PI) * 1.3
	var k := 1.0 - exp(-dt * 18)
	var set_rot := func(n: String, v: Vector3): parts[n].rotation = Vector3(lerp_angle(parts[n].rotation.x, v.x, k), lerpf(parts[n].rotation.y, v.y, k), lerpf(parts[n].rotation.z, v.z, k))
	set_rot.call("arm_l", Vector3(al, 0, -az)); set_rot.call("arm_r", Vector3(ar, 0, az + ax)); set_rot.call("leg_l", Vector3(ll, 0, 0)); set_rot.call("leg_r", Vector3(lr, 0, 0))
	hand.rotation.x = -parts.arm_r.rotation.x if tool in ["Balloon", "Slingshot", "Spring"] else 0.0
	set_rot.call("body", Vector3(bx, 0, bz)); set_rot.call("head", Vector3(0, hy, 0))
	parts.root.position.y = lerpf(parts.root.position.y, up, k)
	parts.root.rotation = Vector3(lerpf(parts.root.rotation.x, tilt, k), yaw, 0)

# classic: the body falls apart when knocked out
func fall_apart(world: Node3D) -> void:
	for m in find_children("*", "MeshInstance3D", true, false):
		if m.mesh is QuadMesh: continue
		var g := GPULessPiece.new()
		g.mesh = m.mesh; g.material_override = m.material_override
		world.add_child(g); g.global_transform = m.global_transform
		g.vel = Vector3(randf_range(-9, 9), randf_range(12, 30), randf_range(-9, 9))
		g.floor_y = global_position.y + .3

class GPULessPiece extends MeshInstance3D:
	var vel := Vector3.ZERO
	var floor_y := 0.0
	var life := 2.6
	func _init() -> void: physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF
	func _process(dt: float) -> void:
		vel.y -= 110 * dt; position += vel * dt; rotate_x(vel.z * dt * .4); rotate_z(-vel.x * dt * .4)
		if position.y < floor_y and vel.y < 0: position.y = floor_y; vel = Vector3(vel.x * .5, -vel.y * .3, vel.z * .5)
		life -= dt
		if life <= 0: queue_free()
