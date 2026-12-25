class_name World
extends Node3D
# builds the three maps out of bricks, merged into one mesh so phones stay fast
const RAINBOW := ["#e0463c", "#f08a2c", "#f2c832", "#58b34c", "#3f86dc", "#8a55cc"]
var spawn_points: Array[Transform3D] = []
var checks: Array = [] # {box: AABB, at: Vector3}
var kill: Array = [] # AABB that never moves
var movers: Array = [] # {node, a, b, period, phase, kill, size}
var blinkers: Array = [] # {node, shape, period, phase}
var tiles: Array = []
var finish := AABB()
var jumps: Array = [] # for the test: [gap, rise]
var path: Array = [] # {at, half, node}: the way through the obby, for the test
var bottom := -30.0
var clock := 0.0
var _st := SurfaceTool.new()
var _body := StaticBody3D.new()
static var _mat: ShaderMaterial

const LOOK := """shader_type spatial;
varying flat float kind;
float h(vec2 p) { return fract(sin(dot(floor(p), vec2(12.99, 78.23))) * 4375.85); }
float n(vec2 p) { vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f); return mix(mix(h(p), h(p + vec2(1, 0)), f.x), mix(h(p + vec2(0, 1)), h(p + vec2(1, 1)), f.x), f.y); }
void vertex() { kind = floor((1.0 - COLOR.a) * 10.0 + .5); }
void fragment() {
	vec3 c = COLOR.rgb; float px = max(length(dFdx(UV)), length(dFdy(UV))); float near = clamp(1.4 - px * 5.0, 0.0, 1.0); float rough = .5;
	if (kind == 1.0) { // studs: soft square bumps
		vec2 q = fract(UV) - .5; vec2 d = abs(q) - .17; float s = length(max(d, 0.0)) - .09; float e = (1.0 - smoothstep(.0, .055, abs(s))) * near;
		c *= 1.0 + e * (dot(normalize(q + .0001), vec2(-.7, -.7)) * .42 - .06) + near * .05 * step(s, 0.0);
	} else if (kind == 2.0) { // bricks
		vec2 q = UV / vec2(2.0, 1.0); q.x += .5 * mod(floor(q.y), 2.0); vec2 e = min(fract(q), 1.0 - fract(q)) * vec2(2.0, 1.0); c *= mix(1.0, .72, (1.0 - smoothstep(.04, .09 + px, min(e.x, e.y))) * near) * (.95 + .08 * h(q));
		rough = .9;
	} else if (kind == 3.0) { // wood
		vec2 q = UV2.x > UV2.y ? UV.yx : UV; float g = n(vec2(q.x * 9.0 + n(q * .7) * 2.0, q.y * .55)); c *= mix(1.0, .82 + .28 * g, near * .9); rough = .8;
	} else if (kind == 4.0) { // grass
		c *= .95 + .07 * n(UV * .23) + (.09 * n(UV * 5.0) - .045) * near + .04 * (n(UV * 13.0) - .5) * near; rough = 1.0;
	}
	if (UV2.x > 0.0) { // the thin line where bricks meet
		vec2 e = min(UV, UV2 - UV); float l = 1.0 - smoothstep(0.0, .035 + px * 1.1, min(e.x, e.y)); c *= 1.0 - .42 * l * clamp(.12 / (px + .03), .15, 1.0);
	}
	ALBEDO = c; ROUGHNESS = rough; SPECULAR = rough < .6 ? .4 : .1;
}"""
const KIND := {"studs": 1, "brick": 2, "wood": 3, "grass": 4}

static func look() -> ShaderMaterial:
	if _mat == null: var s := Shader.new(); s.code = LOOK; _mat = ShaderMaterial.new(); _mat.shader = s
	return _mat

# kind: true is studs on top, false is smooth, or the name of a texture for all sides
static func _faces(st: SurfaceTool, p: Vector3, s: Vector3, c: Color, kind) -> void:
	var a := p - s / 2; var b := p + s / 2
	var f := [
		[Vector3.UP, Vector3(a.x, b.y, a.z), Vector3(b.x, b.y, a.z), Vector3(b.x, b.y, b.z), Vector3(a.x, b.y, b.z), s.x, s.z],
		[Vector3.DOWN, Vector3(a.x, a.y, b.z), Vector3(b.x, a.y, b.z), Vector3(b.x, a.y, a.z), Vector3(a.x, a.y, a.z), s.x, s.z],
		[Vector3.BACK, Vector3(a.x, b.y, b.z), Vector3(b.x, b.y, b.z), Vector3(b.x, a.y, b.z), Vector3(a.x, a.y, b.z), s.x, s.y],
		[Vector3.FORWARD, Vector3(b.x, b.y, a.z), Vector3(a.x, b.y, a.z), Vector3(a.x, a.y, a.z), Vector3(b.x, a.y, a.z), s.x, s.y],
		[Vector3.RIGHT, Vector3(b.x, b.y, b.z), Vector3(b.x, b.y, a.z), Vector3(b.x, a.y, a.z), Vector3(b.x, a.y, b.z), s.z, s.y],
		[Vector3.LEFT, Vector3(a.x, b.y, a.z), Vector3(a.x, b.y, b.z), Vector3(a.x, a.y, b.z), Vector3(a.x, a.y, a.z), s.z, s.y]]
	for i in 6:
		var w: float = f[i][5]; var h: float = f[i][6]; var uv := [Vector2.ZERO, Vector2(w, 0), Vector2(w, h), Vector2(0, h)]
		var k: int = KIND[kind] if kind is String else 1 if kind and i == 0 else 0
		if kind is String and kind == "grass" and i > 0: k = 0
		for q in [1, 2, 3, 1, 3, 4]:
			st.set_normal(f[i][0]); st.set_color(Color(c, 1 - k * .1)); st.set_uv(uv[q - 1]); st.set_uv2(Vector2(w, h)); st.add_vertex(f[i][q])

static func brick(s: Vector3, c: Color, studs = true) -> ArrayMesh:
	var t := SurfaceTool.new(); t.begin(Mesh.PRIMITIVE_TRIANGLES); _faces(t, Vector3.ZERO, s, c, studs); t.set_material(look()); return t.commit()

# x,z are the middle, y is the bottom
func add(x: float, y: float, z: float, w: float, h: float, d: float, c, studs = true, solid := true) -> void:
	var p := Vector3(x, y + h / 2, z); var s := Vector3(w, h, d)
	_faces(_st, p, s, Color(c), studs)
	if solid:
		var sh := CollisionShape3D.new(); var b := BoxShape3D.new(); b.size = s; sh.shape = b; sh.position = p; _body.add_child(sh)

# only for looks
func ball(p: Vector3, r: Vector3, c: Color) -> void:
	var at := func(i: int, j: int) -> Vector3: var a := TAU * i / 14; var b := PI * j / 8; return Vector3(cos(a) * sin(b), cos(b), sin(a) * sin(b))
	for i in 14:
		for j in 8:
			for q in [[0, 0], [1, 0], [1, 1], [0, 0], [1, 1], [0, 1]]: var v: Vector3 = at.call(i + q[0], j + q[1]); _st.set_normal((v / r).normalized()); _st.set_color(c); _st.set_uv(Vector2.ZERO); _st.set_uv2(Vector2(-1, -1)); _st.add_vertex(p + v * r)

func mover(a: Vector3, b: Vector3, s: Vector3, c, period: float, phase := 0.0, deadly := false) -> void:
	var n := AnimatableBody3D.new(); n.sync_to_physics = false
	var m := MeshInstance3D.new(); m.mesh = brick(s, Color(c), not deadly); n.add_child(m)
	if not deadly:
		var sh := CollisionShape3D.new(); var x := BoxShape3D.new(); x.size = s; sh.shape = x; n.add_child(sh)
	n.position = a; add_child(n)
	movers.append({"node": n, "a": a, "b": b, "period": period, "phase": phase, "kill": deadly, "size": s})

func lava(x: float, y: float, z: float, w: float, h: float, d: float) -> void:
	add(x, y, z, w, h, d, "#ff3b2f", false, false)
	kill.append(AABB(Vector3(x - w / 2, y, z - d / 2), Vector3(w, h, d)))

func build(kind: String) -> void:
	_st.begin(Mesh.PRIMITIVE_TRIANGLES)
	add_child(_body)
	match kind:
		"battle": _battle()
		"obby": _obby()
		"town": _town()
	_st.set_material(look()); var m := _st.commit()
	var i := MeshInstance3D.new(); i.mesh = m; add_child(i)

func _spawn(x: float, y: float, z: float, yaw := 0.0) -> void:
	spawn_points.append(Transform3D(Basis(Vector3.UP, yaw), Vector3(x, y, z)))

func tree(x: float, z: float, y := 0.0, k := 1.0) -> void:
	add(x, y, z, .8 * k, 3.4 * k, .8 * k, "#7b4f36", false); var c := Color("#3d7f45") if int(absf(x * 3 + z)) % 3 else Color("#a3a63a")
	var sh := CollisionShape3D.new(); var b := BoxShape3D.new(); b.size = Vector3(2.6, 2, 2.6) * k; sh.shape = b; sh.position = Vector3(x, y + 4.1 * k, z); _body.add_child(sh)
	ball(sh.position, Vector3(1.55, 1.3, 1.55) * k, c)

# ---- brick battle
func _battle() -> void:
	add(0, -2, 0, 150, 2, 150, "#38864a", "grass"); add(0, 0, 0, 8, .2, 150, "#cfcdc6", false); add(0, 0, 0, 150, .19, 8, "#cfcdc6", false)
	for t in [[-34, -34, "#c4281c", "#4a1f1c", 1], [34, 34, "#0d69ac", "#1b2a35", -1]]: _tower(t[0], t[1], t[2], t[3], t[4])
	for i in 6: add(44, i * 2.5, -44, 40 - i * 6, 2.5, 40 - i * 6, ["#2f6f3c", "#38864a", "#4b974b", "#7c7f84", "#a3a2a5", "#e8e8ea"][i], i > 2)
	for i in 5:
		for j in 2: # steps up the hill
			add(22.8 + i * 3 + j * 1.2 - 1.6, i * 2.5, -44, 1.5, .85 * (j + 1), 8, "#c9c2ad")
	add(-44, 0, 44, 26, .3, 26, "#d7c59a", false) # sand fort
	for s in [-1, 1]:
		add(-44 + s * 12, 0, 44, 2, 6, 26, "#d7c59a", "brick"); add(-44, 0, 44 + s * 12, 8, 6, 2, "#d7c59a", "brick")
		add(-44 + s * 8.5, 0, 44 + s * 12, 5, 3, 2, "#d7c59a", "brick")
	add(-44, 0, 44, 6, 3, 6, "#a0522d", "brick"); add(-44, 3, 44, 3, 2, 3, "#a0522d", "brick")
	# sand cliffs with trees on top
	for q in [[60, 0, -14, 22, 5, 24], [64, 5, -12, 13, 4, 16], [50, 0, -8, 6, 2.5, 14], [-62, 0, -44, 16, 4, 30], [-65, 4, -48, 10, 4, 18], [-54, 0, 12, 14, 3, 10], [18, 0, 60, 14, 4, 12], [21, 4, 62, 8, 3, 8]]: add(q[0], q[1], q[2], q[3], q[4], q[5], "#d7c59a" if q[1] == 0 else "#957977", false)
	for q in [[56, 5, -22], [66, 9, -10], [-59, 4, -34], [-66, 8, -50], [-56, 3, 13], [21, 7, 62], [56, 5, -54], [36, 5, -56], [52, 5, -36]]: tree(q[0], q[2], q[1], 1.2)
	add(-20, 0, -58, 26, 1, 5, "#694028", "wood"); add(-20, 1, -60, 26, 2, .6, "#694028", "wood")
	for w in [[8, -14, 8, 3, 1.5], [-10, 12, 8, 3, 1.5], [16, 6, 1.5, 4, 8], [-18, -6, 1.5, 4, 8], [0, 26, 10, 2.5, 1.5], [0, -30, 10, 2.5, 1.5]]:
		add(w[0], 0, w[1], w[2], w[3], w[4], "#d7c59a", "brick"); add(w[0], w[3], w[1], w[2] * .5, 1.2, w[4] * .8, "#694028", "wood")
	for p in [[-8, -52], [10, 52], [-60, -8], [62, 34], [-26, 22], [24, -18], [-66, 28], [30, 62], [-16, -64]]: tree(p[0], p[1], 0, 1.4)
	for s in [-1, 1]: # low walls so nobody walks off by accident
		add(s * 74, 0, 0, 2, 2.2, 150, "#8a8f94"); add(0, 0, s * 74, 146, 2.2, 2, "#8a8f94")
	for q in [[0, 60, 0], [0, -60, PI], [60, 24, PI / 2], [-60, -24, -PI / 2], [-30, 4, -PI / 2], [30, -4, PI / 2], [-14, 40, 0], [14, -40, PI]]: _spawn(q[0], .4, q[1], q[2])

func _tower(x: float, z: float, c1: String, c2: String, s: int) -> void:
	for f in 2:
		for a in [-5, 5]:
			for b in [-5, 5]: add(x + a, f * 10, z + b, 1.8, 9, 1.8, c2, false)
		add(x, f * 10 + 9, z, 14, 1, 14, c1)
	for i in range(-6, 7, 3):
		for e in [-1, 1]: add(x + i, 20, z + e * 6.5, 1, 1.2, .9, "#f5cd30", false)
		add(x - s * 6.5, 20, z + i, .9, 1.2, 1, "#f5cd30", false)
	for e in [-1, 1]: add(x, 21.2, z + e * 6.5, 14, .5, 1, "#fdea8d", false)
	add(x - s * 6.5, 21.2, z, 1, .5, 12, "#fdea8d", false)
	for i in 10: add(x + s * 8.6, 0, z - 9 + i * 1.8, 3.2, i + 1, 1.9, "#a3a8ad")
	for i in 10: add(x + s * 11.8, 0, z + 9 - i * 1.8, 3.2, 10 + i + 1 if i else 10, 1.9, "#b5babf")
	add(x + s * 10.2, 0, z + 10.3, 6.4, 10, 3, "#a3a8ad"); add(x + s * 9.4, 19, z - 8.6, 8, 1, 3.4, c1)
	add(x + s * 6, 19, z - 8.6, 4, 1, 4.4, c1)

# ---- rainbow obby
var _c := Vector3.ZERO # top of the last platform
var _l := 0.0 # half its length
var _n := 0
func _plat(g: float, rise := 0.0, w := 5.0, d := 5.0, dx := 0.0, c := "") -> Vector3:
	var old := _c; var lw := _lw
	_c = Vector3(_c.x + dx, _c.y + rise, _c.z - _l - g - d / 2)
	if _n > 0:
		var side := maxf(0, absf(dx) - w / 2 - lw / 2)
		jumps.append([Vector2(g, side).length(), rise])
	_l = d / 2; _lw = w
	add(_c.x, _c.y - 1, _c.z, w, 1, d, c if c else RAINBOW[_n % 6]); _n += 1; path.append({"at": _c, "half": _l, "node": null})
	return _c
var _lw := 5.0
func _check(first := false) -> void:
	var p := _plat(0 if first else 3.5, 0 if first else 1, 9, 8, 0, "#f4f4f4")
	add(p.x, p.y, p.z, 4, .15, 4, "#8a55cc", false, false)
	checks.append({"box": AABB(p - Vector3(4.5, 0, 4), Vector3(9, 5, 8)), "at": p + Vector3(0, .3, 0)})

func _obby() -> void:
	_check(true)
	for i in 5: _plat(3.5, .6, 5, 5, [2, -3, 3, -2, 0][i]) # 1 easy
	_check()
	for i in 6: _plat(4, 2, 4, 4, [3, 3, -3, -3, 2, -2][i]) # 2 up
	_check()
	for i in 3: # 3 lava strips
		var p := _plat(3, 0, 7, 26); lava(p.x, p.y, p.z + 5, 7, .8, 1.2); lava(p.x, p.y, p.z - 5, 7, .8, 1.2)
	_check()
	_plat(3, 0, 1.4, 18); _plat(3, 0, 1.4, 16, 2) # 4 thin beams
	_check()
	for i in 2: # 5 moving bricks
		var a := _c + Vector3(0, -.5, -_l - 5.5)
		mover(a + Vector3(-7, 0, 0), a + Vector3(7, 0, 0), Vector3(6, 1, 5), RAINBOW[i + 3], 5.0, i * .3)
		_c = Vector3(_c.x, _c.y, a.z); _l = 2.5; path.append({"at": _c, "half": _l, "node": movers[-1].node})
		_n = 0; _plat(3.5, 0, 6, 4); _n = i + 1
	_check()
	for i in 5: _plat(1.5, 4.5, 6, 4, [0, 2, -2, 2, -2][i]) # 6 tall steps
	_check()
	for i in 8: _plat(4.2, .5, 2, 2, [1.5, -1.5, 2, -2, 0, 2, -2, 0][i]) # 7 tiny pillars
	_check()
	for i in 6: # 8 bricks that come and go
		var p := _c + Vector3([2, -2, 2, -2, 2, -2][i], 0, -_l - 3 - 2.5); _c = p; _l = 2.5
		var n := StaticBody3D.new(); var m := MeshInstance3D.new(); m.mesh = brick(Vector3(5, 1, 5), Color(RAINBOW[i])); n.add_child(m)
		var sh := CollisionShape3D.new(); var x := BoxShape3D.new(); x.size = Vector3(5, 1, 5); sh.shape = x; n.add_child(sh)
		n.position = p - Vector3(0, .5, 0); add_child(n)
		blinkers.append({"node": n, "shape": sh, "mesh": m, "phase": (i % 2) * .5}); path.append({"at": p, "half": 2.5, "node": null, "blink": blinkers[-1]})
	_check()
	for i in 3: # 9 sweeping lava bars
		var p := _plat(3, 0, 10, 12)
		mover(p + Vector3(-6, 1, 0), p + Vector3(6, 1, 0), Vector3(2, 2, 11), "#ff3b2f", 4.0, i * .33, true)
	_check()
	for i in 6: _plat(4.5, 2.5, 3.5, 3.5, [3, -3, 3, -3, 3, -3][i]) # 10 the last climb
	var e := _plat(4, 1, 16, 16, 0, "#ffd34a")
	for s in [-1, 1]:
		add(e.x + s * 5, e.y, e.z - 5, 1.5, 9, 1.5, "#ffffff")
	for i in 6: add(e.x, e.y + 9 + i * .7, e.z - 5, 11.5, .7, 1.5, RAINBOW[5 - i], false)
	add(e.x, e.y, e.z - 5, 6, .2, 4, "#02b757", false)
	finish = AABB(e + Vector3(-4, 0, -8), Vector3(8, 8, 6))
	_spawn(0, .3, checks[0].at.z)
	bottom = -25.0

# ---- stud town
func _town() -> void:
	add(0, -2, 0, 190, 2, 190, "#38864a", "grass"); add(0, 0, 0, 12, .15, 190, "#5f6266", false); add(0, 0, 0, 190, .14, 12, "#5f6266", false)
	for i in range(-90, 91, 9):
		if absi(i) > 8: add(0, .15, i, .6, .04, 4, "#f2f4f7", false, false); add(i, .15, 0, 4, .04, .6, "#f2f4f7", false, false)
	add(0, 0, 0, 22, .3, 22, "#c9c2ad") # fountain
	for s in [-1, 1]: add(s * 4.5, .3, 0, 1, 1.4, 10, "#a3a8ad"); add(0, .3, s * 4.5, 8, 1.4, 1, "#a3a8ad")
	add(0, .3, 0, 8, .8, 8, "#57b6ec", false); add(0, .3, 0, 2, 4, 2, "#a3a8ad"); add(0, 4.3, 0, 4, .6, 4, "#57b6ec", false)
	var hs := [[-24, -26, "#f0dfb4", "#c94b41"], [24, -26, "#bcd8ee", "#3f6fae"], [-24, -56, "#e7b8a0", "#6e8c3e"], [24, -56, "#d9c8f0", "#5e19b0"], [-24, 30, "#f3efe2", "#e0a93a"], [-24, 60, "#c8e6c0", "#8f5b34"]]
	for h in hs: _house(h[0], h[1], h[2], h[3])
	add(32, 0, 40, 34, .3, 34, "#2b2d36", false) # dance floor
	for x in 6:
		for z in 6:
			var m := MeshInstance3D.new(); var b := BoxMesh.new(); b.size = Vector3(4.8, .3, 4.8); m.mesh = b
			var k := StandardMaterial3D.new(); k.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED; m.material_override = k
			m.position = Vector3(32 + (x - 2.5) * 5, .42, 40 + (z - 2.5) * 5); add_child(m); tiles.append(k)
	add(32, 0, 40, 30, .5, 30, "#2b2d36", false)
	add(32, 0, 60, 24, 3, 6, "#3a3d48"); add(23, 3, 60, 4, 6, 3, "#1c1e26", false); add(41, 3, 60, 4, 6, 3, "#1c1e26", false); add(32, 3, 60, 8, 3, 2.5, "#8a55cc", false)
	for i in 3: add(18, 0, 60 - 1.8 + i * 1.8, 4, i + 1, 1.8, "#6b7076")
	# playground: climb the steps, slide down the other side
	for i in 6: add(66, 0, -30 + i * 1.8, 5, i + 1, 1.8, "#f2c832")
	add(66, 0, -17, 7, 6, 6, "#e0463c")
	for i in 12: add(66, 0, -13.5 + i, 4, 5.5 - i * .45, 1, "#3f86dc", false)
	for q in [[-66, -20], [-60, -8.5], [-70, 20], [-50, 14], [60, 14], [74, 24], [62, -50], [74, -60], [-66, 50], [-56, 76], [50, 80], [10, 80], [-10, -80], [12, -78], [54, -10], [-44, -40], [-44, -72], [44, -42]]: tree(q[0], q[1], 0, 1.6)
	for z in [-70, -40, 24, 54]:
		for s in [-1, 1]: add(s * 7.5, 0, z, .5, 9, .5, "#3a3d48", false); add(s * 7.5, 9, z, 1.6, 1, 1.6, "#fff3c0", false)
	for z in [-18, 18]:
		for s in [-1, 1]: add(s * 9.5, .8, z, 2, .5, 6, "#8a5a33", "wood"); add(s * 9.5, 0, z - 2, 1.5, .8, .6, "#3a3d48", false); add(s * 9.5, 0, z + 2, 1.5, .8, .6, "#3a3d48", false)
	for i in 5: _spawn(-8 + i * 4, .5, 14, 0)

func _house(x: float, z: float, w: String, r: String) -> void:
	var s := 1.0 if x < 0 else -1.0 # the door faces the road
	add(x, 0, z, 18, .4, 18, "#a5713f", "wood")
	add(x - s * 8.5, .4, z, 1, 9, 18, w, "brick")
	for e in [-1, 1]:
		add(x, .4, z + e * 8.5, 16, 3, 1, w, "brick"); add(x, 6.4, z + e * 8.5, 16, 3, 1, w, "brick") # window gap
		add(x - 6, 3.4, z + e * 8.5, 4, 3, 1, w, "brick"); add(x + 6, 3.4, z + e * 8.5, 4, 3, 1, w, "brick")
		add(x + s * 8.5, .4, z + e * 5.75, 1, 9, 6.5, w, "brick")
	add(x + s * 8.5, 7.4, z, 1, 2, 5, w, "brick")
	for i in 5: add(x, 9.4 + i * 1.2, z, 20 - i * 4, 1.2, 20 - i * 1.0, r)
	add(x - s * 5, .4, z - 4, 4, 1.6, 7, "#e8e8ef", false); add(x - s * 5, 2, z - 6.5, 3.5, .5, 1.6, Color(r).lightened(.4), false)
	add(x - s * 2, .4, z + 5, 4, 2.4, 3, "#8a5a33", "wood")
	add(x + s * 11, 0, z, 5, .2, 4, "#c9c2ad")

func _physics_process(_dt: float) -> void:
	for m in movers: m.node.position = m.a.lerp(m.b, .5 - .5 * cos(TAU * (clock / m.period + m.phase)))
	for b in blinkers:
		var t := fposmod(clock / 4.4 + b.phase, 1.0)
		var on := t < .62
		b.shape.disabled = not on
		b.mesh.visible = on and (t < .45 or int(t * 60) % 2 == 0)

var _tick := 0
func _process(dt: float) -> void:
	clock += dt
	if tiles and int(clock * 2) != _tick:
		_tick = int(clock * 2)
		for i in tiles.size(): tiles[i].albedo_color = Color(RAINBOW[(i % 6 + i / 6 + _tick) % 6]).lightened(.1)

func deadly(p: Vector3) -> bool:
	if p.y < bottom: return true
	var me := AABB(p + Vector3(-.7, 0.02, -.4), Vector3(1.4, 4.9, .8))
	for k in kill: if k.intersects(me): return true
	for m in movers: if m.kill and AABB(m.node.position - m.size / 2, m.size).intersects(me): return true
	return false
