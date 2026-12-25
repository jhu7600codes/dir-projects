class_name Avatar
extends Node3D
# one character: blocky or smooth, with its own simple animations
const DANCES := ["Wave", "Spin", "Robot", "Hop", "Worm", "Point", "Laugh", "Sit"]
static var _head: ArrayMesh
static var _facem: ArrayMesh
static var _hair: ArrayMesh
static var _meshes := {}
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
		m.albedo_color = c; m.roughness = .42; m.metallic_specular = .45
		_mats[c] = m
	return _mats[c]

static func item_color(id: String, def: String) -> Color:
	return Color.from_string(Api.items.get(id, {}).get("color", def), Color(def))

const CLOTH := """shader_type spatial;
uniform vec4 color : source_color; uniform sampler2D tex : source_color, filter_linear_mipmap_anisotropic, repeat_enable;
void fragment() { vec4 t = texture(tex, UV); ALBEDO = t.rgb * mix(vec3(1.0), color.rgb, t.a); ROUGHNESS = .8; SPECULAR = .2; }"""

static func cloth(n: String, c: Color) -> Material:
	var k := n + str(c)
	if not _mats.has("shader"): var sh := Shader.new(); sh.code = CLOTH; _mats["shader"] = sh
	if not _mats.has(n): var im: Image = load("res://assets/%s.png" % n).get_image(); im.decompress(); im.generate_mipmaps(); _mats[n] = ImageTexture.create_from_image(im)
	if not _mats.has(k): var m := ShaderMaterial.new(); m.shader = _mats["shader"]; m.set_shader_parameter("color", c); m.set_shader_parameter("tex", _mats[n]); _mats[k] = m
	return _mats[k]

# a round shape out of slices from top to bottom. slice: [y, half width, half depth, x, z]
static func loft(key: String, sl: Array, sq := 2.4, seg := 20) -> ArrayMesh:
	if _meshes.has(key): return _meshes[key]
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); st.set_smooth_group(0); var top: float = sl[0][0]; var hh: float = top - sl[-1][0]
	var at := func(r: Array, i: int) -> Vector3:
		var an := TAU * i / seg + PI / 2; var c := cos(an); var s := sin(an)
		return Vector3((r[3] if r.size() > 3 else 0.0) + signf(c) * pow(absf(c), 2 / sq) * r[1], r[0], (r[4] if r.size() > 4 else 0.0) + signf(s) * pow(absf(s), 2 / sq) * r[2])
	for q in sl.size() - 1:
		for i in seg:
			var p := [at.call(sl[q], i), at.call(sl[q], i + 1), at.call(sl[q + 1], i + 1), at.call(sl[q + 1], i)]
			var uv := [Vector2(i, sl[q][0]), Vector2(i + 1, sl[q][0]), Vector2(i + 1, sl[q + 1][0]), Vector2(i, sl[q + 1][0])]
			for k in [0, 2, 1, 0, 3, 2]: st.set_uv(Vector2(uv[k].x / seg, (top - uv[k].y) / hh)); st.add_vertex(p[k])
	for e in [0, -1]:
		for i in seg:
			for k in ([0, i, i + 1] if e == 0 else [0, i + 1, i]): st.set_uv(Vector2(.05, .5)); st.add_vertex(at.call(sl[e], k))
	st.generate_normals(); _meshes[key] = st.commit(); return _meshes[key]

# a box whose texture goes around it, the front is the middle third for a body
static func wrapbox(s: Vector3) -> ArrayMesh:
	var key := str(s)
	if _meshes.has(key): return _meshes[key]
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); var x := s.x / 2; var y := s.y / 2; var z := s.z / 2; var all := 2 * (s.x + s.z); var u := .5 - s.x / 2 / all
	var c := [Vector3(x, 0, -z), Vector3(-x, 0, -z), Vector3(-x, 0, z), Vector3(x, 0, z)]; var nn := [Vector3.FORWARD, Vector3.LEFT, Vector3.BACK, Vector3.RIGHT]
	for i in 4:
		var w: float = (s.x if i % 2 == 0 else s.z) / all; var a: Vector3 = c[i]; var b: Vector3 = c[(i + 1) % 4]; var p := [a + Vector3.UP * y, b + Vector3.UP * y, b - Vector3.UP * y, a - Vector3.UP * y]; var t := [Vector2(u, 0), Vector2(u + w, 0), Vector2(u + w, 1), Vector2(u, 1)]
		for k in [0, 1, 2, 0, 2, 3]: st.set_normal(nn[i]); st.set_uv(t[k]); st.add_vertex(p[k])
		u += w
	for e in [1, -1]:
		for k in ([0, 2, 1, 0, 3, 2] if e > 0 else [0, 1, 2, 0, 2, 3]): st.set_normal(Vector3.UP * e); st.set_uv(Vector2(.05, .4)); st.add_vertex(c[k] + Vector3.UP * y * e)
	_meshes[key] = st.commit(); return _meshes[key]

static func face_tex() -> Texture2D:
	if _face == null:
		var im := Image.new()
		im.load_svg_from_string('<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128"><g fill="#17171a"><ellipse cx="47" cy="47" rx="5.500" ry="12"/><ellipse cx="81" cy="47" rx="5.500" ry="12"/></g><path d="M34 78c8 21 52 21 60 0" fill="none" stroke="#17171a" stroke-width="5.500" stroke-linecap="round"/></svg>', 3.0)
		im.generate_mipmaps(); _face = ImageTexture.create_from_image(im)
	return _face

# the face bends around the head
static func face_mesh() -> ArrayMesh:
	if _facem == null:
		var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES)
		for i in 12:
			for k in [[0, 1], [1, 1], [1, 0], [0, 1], [1, 0], [0, 0]]:
				var u: float = (i + k[0]) / 12.0; var a := (u - .5) * 1.9; st.set_uv(Vector2(u, 1 - k[1])); st.set_normal(Vector3(-sin(a), 0, -cos(a))); st.add_vertex(Vector3(-sin(a) * .612, .06 + k[1] * 1.08, -cos(a) * .612))
		_facem = st.commit()
	return _facem

# messy hair: many bent spikes, all swept a bit to one side
static func hair_mesh() -> ArrayMesh:
	if _hair: return _hair
	var st := SurfaceTool.new(); st.begin(Mesh.PRIMITIVE_TRIANGLES); st.set_smooth_group(-1); var r := RandomNumberGenerator.new(); r.seed = 11
	var tuft := func(p: Vector3, d: Vector3, bend: Vector3, w: float, l: float):
		var side := d.cross(Vector3.UP if absf(d.y) < .9 else Vector3.RIGHT).normalized(); var o := d.cross(side).normalized(); var rings := []
		for q in 4:
			var t := q / 3.0; var c := p + d * l * t + bend * l * t * t; var k := w * (1 - t) * (1.0 + .5 * t); rings.append([c + side * k, c + o * k * .55, c - side * k, c - o * k * .55])
		for q in 3:
			for i in 4:
				var j := (i + 1) % 4
				for v in [rings[q][i], rings[q + 1][j], rings[q][j], rings[q][i], rings[q + 1][i], rings[q + 1][j]]: st.add_vertex(v)
	for lay in [[14, .72, .62, .62], [12, .98, .55, .7], [9, 1.2, .36, .75], [5, 1.28, .12, .7]]:
		for i in lay[0]:
			var a: float = TAU * (i + r.randf() * .6) / lay[0]; var out := Vector3(cos(a), 0, sin(a))
			if out.z < -.35 and lay[1] < .9: continue # keep the face free
			var dir := (out * (.55 + r.randf() * .3) + Vector3(.35, (lay[1] - .75) * 1.7 + r.randf() * .25, .1)).normalized(); if out.z < -.35 and lay[1] < 1.1: dir = (out * .5 + Vector3(.55, .12, 0)).normalized()
			tuft.call(Vector3(out.x * lay[2], lay[1], out.z * lay[2]), dir, Vector3(.28, -.3 + r.randf() * .25, .05), .24 + r.randf() * .06, lay[3] * (.75 + r.randf() * .45))
	st.generate_normals(); _hair = st.commit(); return _hair

func _piv(n: String, p: Vector3, parent: Node3D = self) -> Node3D:
	var x := Node3D.new(); x.position = p; parent.add_child(x); parts[n] = x; x.set_meta("rest", p); return x

func _mesh(m: Mesh, c: Color, p: Vector3, parent: Node3D) -> MeshInstance3D:
	var i := MeshInstance3D.new(); i.mesh = m; i.material_override = mat(c); i.position = p; parent.add_child(i); return i

func _box(s: Vector3, c: Color, p: Vector3, parent: Node3D) -> MeshInstance3D:
	var b := BoxMesh.new(); b.size = s; return _mesh(b, c, p, parent)

func _put(m: Mesh, k: Material, p: Vector3, parent: Node3D) -> MeshInstance3D:
	var i := MeshInstance3D.new(); i.mesh = m; i.material_override = k; i.position = p; parent.add_child(i); return i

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
	var on: bool = o.shirt != "" or o.tee; var tex := "shirt" if o.shirt else "tee"; var sm: Material = cloth(tex, shirt) if on else mat(shirt)
	for s in [-1, 1]:
		var n := "l" if s < 0 else "r"
		var ac := mat(Color(o["arm_" + n])); var lc := mat(Color(o["leg_" + n]))
		var sl := cloth("sleeve", shirt); var pc: Color = item_color(o.pants, "#4f9a3e") if o.pants else short; var pm := cloth("pants", pc)
		var leg := _piv("leg_" + n, Vector3(s * (.42 if smooth else .5), 2, 0), root)
		var arm := _piv("arm_" + n, Vector3(s * (1.12 if smooth else 1.5), 1.62 if smooth else 1.5, 0), body)
		if smooth:
			var full := [[.1, .36, .4], [-.1, .4, .42], [-.6, .4, .41], [-.95, .35, .37], [-1.3, .37, .39], [-1.62, .4, .42]]
			_put(loft("leg", full), pm if o.pants else lc, Vector3.ZERO, leg)
			if o.shorts: _put(loft("shorts", [[.11, .38, .42], [-.1, .43, .45], [-.85, .45, .46], [-.86, .3, .3]]), pm, Vector3.ZERO, leg)
			_put(loft("shoe", [[-1.55, .3, .32], [-1.64, .36, .42, 0, -.04], [-1.76, .39, .56, 0, -.16], [-1.88, .41, .64, 0, -.22], [-2.0, .4, .62, 0, -.22]], 2.6), mat((Color(o["leg_" + n]) if o.pants == "" else pc).darkened(.45)), Vector3.ZERO, leg)
			var bare := [[.32, .1, .12, -.1 * s], [.24, .28, .3, -.04 * s], [0, .34, .35], [-.45, .3, .31, .06 * s], [-.8, .26, .28, .1 * s], [-1.25, .21, .23, .12 * s, -.04], [-1.36, .2, .22, .12 * s, -.05], [-1.5, .22, .27, .12 * s, -.07], [-1.72, .19, .27, .1 * s, -.1], [-1.92, .1, .17, .06 * s, -.12]]
			_put(loft("arm" + n, bare), ac, Vector3.ZERO, arm)
			var th := _put(loft("thumb", [[.1, .06, .06], [0, .09, .09], [-.2, .08, .08], [-.28, .03, .03]], 2, 8), ac, Vector3(.08 * s, -1.5, -.3), arm); th.rotation.x = .5
			if on: _put(loft(tex + "arm" + n, [[.34, .12, .14, -.1 * s], [.26, .31, .33, -.04 * s], [0, .37, .38], [-.45, .34, .35, .06 * s], [-.5, .345, .355, .065 * s]] + ([[-.8, .31, .33, .1 * s], [-1.22, .28, .3, .12 * s, -.04], [-1.23, .18, .2, .12 * s, -.04]] if o.shirt else [[-.51, .2, .2, .065 * s]])), sl, Vector3.ZERO, arm)
		else:
			_put(wrapbox(Vector3(.98, 2, .98)), pm if o.pants else lc, Vector3(0, -1, 0), leg)
			if o.shorts: _put(wrapbox(Vector3(1, 1.05, 1.02)), pm, Vector3(0, -.5, 0), leg)
			_box(Vector3(.96, 2, .96), Color(o["arm_" + n]), Vector3(0, -.5, 0), arm)
			if on: var l := 1.45 if o.shirt else .8; _put(wrapbox(Vector3(1, l, 1)), sl, Vector3(0, .51 - l / 2, 0), arm)
		if s > 0:
			hand = Node3D.new(); hand.position = Vector3(.1 if smooth else 0.0, -1.65 if smooth else -1.35, -.2); arm.add_child(hand)
	if smooth:
		_put(loft("torso", [[2.06, .24, .22], [2.0, .5, .32], [1.88, .82, .44], [1.65, .98, .52], [1.3, .98, .55], [.8, .87, .5], [.35, .8, .47], [0, .82, .48]], 2.7, 28), sm, Vector3.ZERO, body)
		if on: _put(loft("hips", [[.02, .8, .46], [-.14, .78, .45], [-.24, .5, .34]], 2.7, 28), cloth("pants", item_color(o.pants, "#4f9a3e") if o.pants else short) if o.pants or o.shorts else mat(Color(o.leg_l)), Vector3.ZERO, body)
	else: _put(wrapbox(Vector3(2, 2, 1)), sm, Vector3(0, 1, 0), body)
	if o.tee: # the r from the logo on the chest
		if not _mats.has("logo"):
			var m := StandardMaterial3D.new(); m.albedo_texture = load("res://assets/icon_fg.png"); m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.roughness = 1; _mats["logo"] = m
		var c := QuadMesh.new(); c.size = Vector2(1.7, 1.7); var i := _put(c, _mats["logo"], Vector3(0, 1.1, -.575 if smooth else -.515), body); i.rotation.y = PI; i.set_meta("flat", 1)
	var head := _piv("head", Vector3(0, 2.02, 0), body)
	if _head == null: _head = loft("head", [[1.2, .4, .4], [1.185, .47, .47], [1.13, .545, .545], [1.04, .59, .59], [.94, .605, .605], [.26, .605, .605], [.16, .59, .59], [.07, .545, .545], [.015, .47, .47], [0, .4, .4]], 2, 32)
	_put(_head, mat(Color(o.head)), Vector3.ZERO, head)
	if not _mats.has("face"):
		var m := StandardMaterial3D.new(); m.albedo_texture = face_tex(); m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA; m.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
		_mats["face"] = m
	_put(face_mesh(), _mats["face"], Vector3.ZERO, head).set_meta("flat", 1)
	if o.hair != "":
		var hm := mat(item_color(o.hair, "#1c1c22")); _put(hair_mesh(), hm, Vector3.ZERO, head)
		_put(loft("cap", [[1.33, .2, .2, 0, .02], [1.27, .45, .45, 0, .02], [1.12, .62, .62, 0, .02], [.94, .66, .655, 0, .025], [.93, .5, .5, 0, .02]], 2, 24), hm, Vector3.ZERO, head)
		_put(loft("back", [[1.0, .6, .3, 0, .33], [.6, .62, .34, 0, .33], [.35, .5, .26, 0, .36], [.3, .3, .1, 0, .4]], 2.4, 16), hm, Vector3.ZERO, head)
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
		if m.has_meta("flat"): continue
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
