class_name RoomBase
extends Node3D
## one room chunk from the pool. subclasses override build() and use the helpers below.
##
## local space: the entry doorway is at the origin (center of the gap, on the floor),
## the room extends toward +z. the exit gets a Door; the next room attaches at exit_local.
## left/right: when walking in (facing +z), +x is on your left and -x on your right.

const DOOR_W := 1.3
const DOOR_H := 2.3
const WALL_T := 0.2

## tags read by the generator and the entity manager
var room_type := "room"
var has_lockers := false
var entity_spawn_ok := false  # a-60 / a-120 may come when the player opens the door into this room
var is_special := false

var number := 0
var darkness := 0.0
var turn := 0                    # -1, 0, 1: set by the generator for rooms that can turn
var exit_local := Transform3D.IDENTITY
var path_local: Array[Vector3] = []  # line through the room that entities follow
var exit_door: Door = null
var tables: Array = []
var lockers: Array = []
var rng := RandomNumberGenerator.new()

var _body: StaticBody3D
var _flicker: Array[Light3D] = []
var _flicker_t := 0.0
var _merged := false
var _merged_mi := {}   # material -> the merged MeshInstance3D
var _merge_src := {}   # material -> [[mesh, transform]], what went into it (to take a wall back out)
var theme := "office"
## filled by shell(): the room's box and where the door gaps are, so the dressing pass
## knows which wall spots are free. {x0, x1, length, height, gaps: {back/front: [x], left/right: [z]}}
var shell_info := {}
var side_room := {}          # the sightings: {"side": "left"/"right", "z": along the wall}
var fake_doors: Array = []   # a-20 wearing doors
var decor_block: Array[AABB] = []  # extra spots the dressing pass must leave alone  # "wires": concrete walls, cage lamps (set before calling shell)
var _burst := 0.0
var _lights_out := false
var _burst_lights: Array = []
var _fixture_i := 0  # low quality: only every other ceiling panel gets a real light
var _back_seal: CollisionShape3D
var _path_global: Array[Vector3] = []
var _height := 3.0  # ceiling height of the current shell, for the wall trim


func setup(num: int, seed_value: int) -> void:
	number = num
	rng.seed = seed_value
	darkness = Game.darkness(num)
	# some deep rooms got lucky and most of their lights still work
	if darkness > 0.4 and rng.randf() < 0.3:
		darkness *= 0.4
	name = "room_%04d" % num
	_body = StaticBody3D.new()
	_body.collision_layer = 1
	_body.collision_mask = 0
	add_child(_body)
	build()
	_clear_doorways()
	_add_back_seal()
	# a-70: from a-035 one locker in a room can be a fake
	if Game.floor == "offices" and not Game.fixed_office and num >= 35 and lockers.size() >= 2 and rng.randf() < 0.1:
		var lk: Locker = lockers[rng.randi() % lockers.size()]
		lk.mimic = true
		lockers.erase(lk)
	if not side_room.is_empty():
		_build_side_room()
	if Sightings.has_extras() and theme == "office" and not is_special and not shell_info.is_empty() and num >= 20 and rng.randf() < 0.2:
		_add_fake_doors()
	_unclip_from_walls()  # before the dressing, so it knows where things really are
	if theme == "office" and not is_special and not shell_info.is_empty():
		Dressing.dress(self, not Game.fixed_office)
		_unclip_from_walls()  # and the plants / coolers it added
	if Game.office_powered():
		_populate()
	# the car (0.00000000000001% per room) or the bike (about one in 300)
	if theme == "office" and not is_special and path_local.size() >= 2:
		var roll := rng.randf()
		if roll < Car.CHANCE:
			park_car()
		elif roll < Car.BIKE_CHANCE:
			park_car(true)


## the car (or the bike), parked on the path through the room, facing the way out
func park_car(bike := false) -> Car:
	var a: Vector3 = path_local[path_local.size() / 2]
	var b: Vector3 = path_local[mini(path_local.size() / 2 + 1, path_local.size() - 1)]
	var c := Car.new()
	c.bike = bike
	c.position = Vector3(a.x, 0.05, a.z)
	var d := b - a
	if Vector2(d.x, d.z).length() > 0.1:
		c.rotation.y = atan2(-d.x, -d.z)
	add_child(c)
	return c


## the powered office: someone at every desk, typing, the odd person standing around, and
## sometimes an entity worker you'd better not look at
func _populate() -> void:
	var desks := get_children().filter(func(c): return c is Drawer)
	for d in desks:
		var w := Worker.new()
		w.position = d.position + d.basis * Vector3(0, 0, 0.78)
		w.rotation.y = d.rotation.y
		add_child(w)
		Props.chair(self, w.position + d.basis * Vector3(0, 0, 0.1), d.rotation.y)
	if not desks.is_empty():
		var t := AudioStreamPlayer3D.new()
		t.stream = Assets.sound("typing")
		t.bus = "Ambience"
		t.unit_size = 5.0
		t.max_distance = 30.0
		t.position = desks[0].position + Vector3(0, 1.0, 0)
		t.autoplay = true
		add_child(t)
	if path_local.size() >= 2:
		for i in rng.randi_range(0, 2):
			var p: Vector3 = path_local[rng.randi() % path_local.size()]
			var s := Worker.new()
			s.seated = false
			s.position = Vector3(p.x + rng.randf_range(-0.8, 0.8), 0, p.z + rng.randf_range(-0.8, 0.8))
			s.rotation.y = rng.randf() * TAU
			add_child(s)
		if number > 2 and rng.randf() < 0.18:
			var e := EntityWorker.new()
			e.entity_id = EntityWorker.NAMES.keys()[rng.randi() % EntityWorker.NAMES.size()]
			e.room = self
			var p2: Vector3 = path_local[path_local.size() - 1]
			e.position = Vector3(p2.x, 0, p2.z)
			add_child(e)


## put an atm against a wall (only in the powered office)
## an OUTLET DODGE arcade cabinet (break room, cafeteria). not in minigames
func add_arcade(pos: Vector3, yaw: float) -> void:
	if Game.minigame != "":
		return
	var a := ArcadeMachine.new()
	a.position = pos
	a.rotation.y = yaw
	add_child(a)


func add_atm(pos: Vector3, yaw: float) -> void:
	if not Game.office_powered():
		return
	var a := Atm.new()
	a.position = pos
	a.rotation.y = yaw
	add_child(a)


## the mesh merge runs one frame after the room is added, so building a room and merging
## it don't both land in the frame you open a door (that made big rooms hitch). the new
## room is behind a closed door at that point anyway.
func _ready() -> void:
	if not _merged:
		get_tree().process_frame.connect(_merge_static, CONNECT_ONE_SHOT)


## safety net against softlocks: any locker standing in front of the entry or the exit
## door gets removed
func _clear_doorways() -> void:
	for lk in lockers.duplicate():
		var p: Vector3 = lk.position
		var q: Vector3 = exit_local.affine_inverse() * p
		var blocks_entry := absf(p.x) < 1.3 and p.z < 1.4
		var blocks_exit := exit_door != null and absf(q.x) < 1.3 and q.z > -1.6 and q.z < 0.4
		if blocks_entry or blocks_exit:
			lockers.erase(lk)
			lk.free()
	# nowhere to hide modifier: keep a single locker
	if Game.mod("no_hiding"):
		while lockers.size() > 1:
			var lk = lockers[rng.randi() % lockers.size()]
			lockers.erase(lk)
			lk.free()
	has_lockers = not lockers.is_empty()
	if not has_lockers:
		entity_spawn_ok = false  # nothing to hide in, so a-60 / a-120 can't come here


## furniture placed a bit too close to a wall gets pushed out of it, so nothing sinks into
## the walls: lockers, dressers, arcade cabinets, atms and the props (plants, couches,
## shelves, chairs...). footprints are in the thing's own space, before it's rotated.
const _FOOTPRINT := {
	"locker": [Vector3(-0.47, 0, -0.38), Vector3(0.47, 2.14, 0.36)],
	"cabinet": [Vector3(-0.85, 0, -0.26), Vector3(0.85, 0.95, 0.3)],
	"arcade": [Vector3(-0.35, 0, -0.31), Vector3(0.35, 1.75, 0.57)],
	"atm": [Vector3(-0.38, 0, -0.26), Vector3(0.38, 1.6, 0.33)],
}


func _unclip_from_walls() -> void:
	var walls: Array[AABB] = []
	for cs in _body.get_children():
		if cs is CollisionShape3D and cs.shape is BoxShape3D and not cs.disabled:
			var sz: Vector3 = (cs.shape as BoxShape3D).size
			if absf(sz.x - WALL_T) < 0.01 or absf(sz.z - WALL_T) < 0.01:
				walls.append(cs.transform * AABB(-sz / 2.0, sz))
	if walls.is_empty():
		return
	for c in get_children():
		var local := AABB()
		if c is Locker:
			if c.style == "table":
				continue
			local = AABB(_FOOTPRINT.locker[0], _FOOTPRINT.locker[1] - _FOOTPRINT.locker[0])
		elif c is LootCabinet:
			local = AABB(_FOOTPRINT.cabinet[0], _FOOTPRINT.cabinet[1] - _FOOTPRINT.cabinet[0])
		elif c is ArcadeMachine:
			local = AABB(_FOOTPRINT.arcade[0], _FOOTPRINT.arcade[1] - _FOOTPRINT.arcade[0])
		elif c is Atm:
			local = AABB(_FOOTPRINT.atm[0], _FOOTPRINT.atm[1] - _FOOTPRINT.atm[0])
		elif c is Node3D and c.has_meta("unclip"):
			local = _model_aabb(c, Transform3D.IDENTITY)
			if local.size == Vector3.ZERO:
				continue
		else:
			continue
		var n3 := c as Node3D
		for pass_i in 3:
			var bb: AABB = n3.transform * local
			var moved := false
			for w in walls:
				var i := bb.intersection(w)
				if i.size.x <= 0.005 or i.size.z <= 0.005 or i.size.y <= 0.05:
					continue
				# out along whichever floor axis needs the smaller push, away from the wall
				var wc := w.get_center()
				var bc := bb.get_center()
				# (by as much as it takes to clear the wall's face: plant leaves can reach right through)
				var px := (w.end.x - bb.position.x) if bc.x > wc.x else -(bb.end.x - w.position.x)
				var pz := (w.end.z - bb.position.z) if bc.z > wc.z else -(bb.end.z - w.position.z)
				if absf(px) < absf(pz):
					n3.position.x += px + signf(px) * 0.01
				else:
					n3.position.z += pz + signf(pz) * 0.01
				moved = true
				break
			if not moved:
				break


## the box around every mesh under a model, in the model's parent space
func _model_aabb(n: Node, xf: Transform3D) -> AABB:
	var out := AABB()
	var first := true
	for c in n.get_children():
		if not c is Node3D:
			continue
		var cxf: Transform3D = xf * (c as Node3D).transform
		if c is MeshInstance3D and c.mesh:
			var bb: AABB = cxf * (c as MeshInstance3D).mesh.get_aabb()
			out = bb if first else out.merge(bb)
			first = false
		var sub_bb := _model_aabb(c, cxf)
		if sub_bb.size != Vector3.ZERO:
			out = sub_bb if first else out.merge(sub_bb)
			first = false
	return out


## performance: after building, every static mesh in the room (walls, floor, ceiling,
## furniture, plants) is merged into one mesh per material, so a room costs a handful
## of draw calls instead of a hundred. moving / interactive things are left alone.
func _merge_static() -> void:
	if _merged:
		return
	_merged = true
	var groups := {}  # material -> SurfaceTool
	var to_free: Array[Node] = []
	_collect_static(self, Transform3D.IDENTITY, groups, to_free)
	for n in to_free:
		n.get_parent().remove_child(n)
		n.free()
	for mat in groups:
		var mi := MeshInstance3D.new()
		mi.mesh = (groups[mat] as SurfaceTool).commit()
		mi.material_override = mat
		add_child(mi)
		_merged_mi[mat] = mi


func _collect_static(node: Node, xf: Transform3D, groups: Dictionary, to_free: Array[Node]) -> void:
	for c in node.get_children():
		# desks: only the parts that never move get merged
		if c is Drawer:
			var s: Node = c.get_node_or_null("Static")
			if s:
				_collect_static(s, xf * (c as Node3D).transform * (s as Node3D).transform, groups, to_free)
			continue
		# these move, get picked up or are interactive: keep them as they are
		if c.has_meta("no_merge"):
			continue
		if c is Door or c is Locker or c is Drawer or c is Pickup or c is ExitDoor or c is ShopStand or c is Dispenser or c is LootCabinet or c is Label3D or c is Light3D or c is StaticBody3D or c is Area3D:
			continue
		if not c is Node3D:
			continue
		var cxf: Transform3D = xf * (c as Node3D).transform
		if c is MeshInstance3D:
			var mi := c as MeshInstance3D
			if mi.get_child_count() == 0 and mi.mesh != null:
				if mi.visible and mi.material_override != null:
					var mat := mi.material_override
					if not groups.has(mat):
						var st := SurfaceTool.new()
						st.begin(Mesh.PRIMITIVE_TRIANGLES)
						groups[mat] = st
					(groups[mat] as SurfaceTool).append_from(mi.mesh, 0, cxf)
					if not _merge_src.has(mat):
						_merge_src[mat] = []
					_merge_src[mat].append([mi.mesh, cxf])
					to_free.append(mi)
				elif not mi.visible:
					to_free.append(mi)  # invisible collision helpers don't need a mesh
				continue
		_collect_static(c, cxf, groups, to_free)


## the car smashed through this wall piece: it stops being solid, and it (with its trim
## and whatever hung on it) is taken out of the merged room mesh. the bits fly off
func break_wall(cs: CollisionShape3D) -> void:
	if cs.disabled or not cs.shape is BoxShape3D:
		return
	var sz: Vector3 = (cs.shape as BoxShape3D).size
	var bb: AABB = cs.transform * AABB(-sz / 2.0, sz)
	cs.set_deferred("disabled", true)
	var region := bb.grow(0.2)
	if _merged:
		for mat in _merge_src:
			var src: Array = _merge_src[mat]
			var keep := src.filter(func(e): return not region.encloses((e[1] as Transform3D) * (e[0] as Mesh).get_aabb()))
			if keep.size() == src.size():
				continue
			_merge_src[mat] = keep
			var mi: MeshInstance3D = _merged_mi[mat]
			if keep.is_empty():
				mi.queue_free()
				continue
			var st := SurfaceTool.new()
			st.begin(Mesh.PRIMITIVE_TRIANGLES)
			for e in keep:
				st.append_from(e[0], 0, e[1])
			mi.mesh = st.commit()
	else:
		for c in get_children():
			if c is MeshInstance3D and c.mesh and region.encloses(c.transform * c.mesh.get_aabb()):
				c.queue_free()
	# chunks of wall flying off and landing on the floor
	var mat := Mats.get_mat("concrete" if theme == "wires" else "wall")
	for i in 14:
		var chunk := MeshInstance3D.new()
		chunk.mesh = box_mesh(Vector3(rng.randf_range(0.12, 0.35), rng.randf_range(0.1, 0.3), rng.randf_range(0.08, 0.2)))
		chunk.material_override = mat
		chunk.set_meta("no_merge", true)
		chunk.position = Vector3(rng.randf_range(bb.position.x, bb.end.x), rng.randf_range(0.3, 2.2), rng.randf_range(bb.position.z, bb.end.z))
		chunk.rotation = Vector3(rng.randf() * TAU, rng.randf() * TAU, rng.randf() * TAU)
		add_child(chunk)
		var land := chunk.position + Vector3(rng.randf_range(-1.5, 1.5), 0, rng.randf_range(-1.5, 1.5))
		land.y = 0.06
		var tw := chunk.create_tween().set_parallel()
		tw.tween_property(chunk, "position", land, rng.randf_range(0.4, 0.8)).set_trans(Tween.TRANS_BOUNCE).set_ease(Tween.EASE_OUT)
		tw.tween_property(chunk, "rotation", chunk.rotation + Vector3(rng.randf_range(-3, 3), 0, rng.randf_range(-3, 3)), 0.6)


## override: build geometry, call set_exit(), fill path_local
func build() -> void:
	pass


func global_exit() -> Transform3D:
	return global_transform * exit_local


func path_global() -> Array[Vector3]:
	if _path_global.is_empty():
		for p in path_local:
			_path_global.append(global_transform * p)
	return _path_global


## when this is the oldest loaded room, its entry is sealed so you can't walk into the void
func set_back_sealed(on: bool) -> void:
	if _back_seal:
		_back_seal.set_deferred("disabled", not on)


func _add_back_seal() -> void:
	_back_seal = CollisionShape3D.new()
	var sh := BoxShape3D.new()
	sh.size = Vector3(DOOR_W + 0.2, DOOR_H, 0.3)
	_back_seal.shape = sh
	_back_seal.position = Vector3(0, DOOR_H / 2, -0.4)
	_back_seal.disabled = true
	_body.add_child(_back_seal)


## entity warnings: every light in the room flashes a color for a moment, then goes back
func light_pulse(color: Color, seconds: float) -> void:
	for l in find_children("*", "Light3D", true, false):
		if not l.has_meta("base_color"):
			l.set_meta("base_color", l.light_color)
		l.light_color = color
	flicker_burst(seconds)
	get_tree().create_timer(seconds, false).timeout.connect(func():
		if not is_instance_valid(self):
			return
		for l in find_children("*", "Light3D", true, false):
			if l.has_meta("base_color"):
				l.light_color = l.get_meta("base_color"))


## a-120: the room goes dark until it's gone
func set_lights_out(on: bool) -> void:
	for l in find_children("*", "Light3D", true, false):
		l.visible = not on
	_lights_out = on


## a-120's warning: a few bulbs fall out of the ceiling and smash on the floor
func drop_bulbs(n: int) -> void:
	var ls := find_children("*", "Light3D", true, false)
	ls.shuffle()
	for i in mini(n, ls.size()):
		var l: Light3D = ls[i]
		var bulb := MeshInstance3D.new()
		var cm := CapsuleMesh.new()
		cm.radius = 0.06
		cm.height = 0.6
		bulb.mesh = cm
		bulb.material_override = Mats.get_mat("light_panel")
		bulb.rotation.z = PI / 2
		add_child(bulb)
		bulb.global_position = l.global_position
		var floor_y := global_position.y + 0.06
		var tw := bulb.create_tween()
		tw.tween_interval(randf_range(0.0, 0.8))
		tw.tween_property(bulb, "global_position:y", floor_y, 0.45).set_ease(Tween.EASE_IN).set_trans(Tween.TRANS_QUAD)
		tw.tween_callback(func():
			bulb.material_override = Mats.get_mat("light_off")
			bulb.rotation.y = randf() * TAU
			var a := AudioStreamPlayer3D.new()
			a.stream = Assets.sound("locker")
			a.pitch_scale = 2.4
			a.volume_db = -4.0
			bulb.add_child(a)
			a.play())


## rush / ambush warning: every light in the room flickers for a few seconds
func flicker_burst(seconds: float) -> void:
	_burst = seconds
	_burst_lights.clear()
	for l in find_children("*", "Light3D", true, false):
		_burst_lights.append(l)


func _process(delta: float) -> void:
	if _burst > 0.0:
		_burst -= delta
		for l in _burst_lights:
			if is_instance_valid(l):
				l.visible = not _lights_out and (_burst <= 0.0 or rng.randf() > 0.5)
	if _flicker.is_empty():
		return
	_flicker_t -= delta
	if _flicker_t <= 0.0:
		_flicker_t = rng.randf_range(0.05, 0.4)
		for l in _flicker:
			l.visible = rng.randf() > 0.35


# ---- geometry helpers -----------------------------------------------------

## box meshes are shared by size: rooms use the same few sizes over and over (trim, light
## louvers, steps...), and making a new mesh for every box was a good part of the build time
static var _box_meshes := {}


static func box_mesh(size: Vector3) -> BoxMesh:
	var bm: BoxMesh = _box_meshes.get(size)
	if bm == null:
		bm = BoxMesh.new()
		bm.size = size
		if _box_meshes.size() < 2048:
			_box_meshes[size] = bm
	return bm


func box(size: Vector3, pos: Vector3, mat: Material, collide := true, yaw := 0.0, parent: Node3D = null) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	mi.mesh = box_mesh(size)
	mi.material_override = mat
	mi.position = pos
	mi.rotation.y = yaw
	(parent if parent else self).add_child(mi)
	if collide:
		var cs := CollisionShape3D.new()
		var sh := BoxShape3D.new()
		sh.size = size
		cs.shape = sh
		cs.transform = (parent.transform if parent else Transform3D.IDENTITY) * mi.transform
		_body.add_child(cs)
	return mi


## wall along the floor line a -> b, with door gaps given as [offset along the wall, width]
func wall(a: Vector3, b: Vector3, height: float, gaps: Array = [], mat: Material = null) -> void:
	if mat == null:
		mat = Mats.get_mat("concrete" if theme == "wires" else "wall")
	var d := (b - a)
	var length := d.length()
	d = d.normalized()
	var yaw := atan2(d.x, d.z)
	gaps.sort_custom(func(x, y): return x[0] < y[0])
	var cursor := 0.0
	for g in gaps:
		var g0: float = g[0] - g[1] / 2.0
		var g1: float = g[0] + g[1] / 2.0
		_wall_piece(a, d, yaw, cursor, g0, 0.0, height, mat, length)
		_wall_piece(a, d, yaw, g0, g1, DOOR_H, height, mat, length)  # lintel
		cursor = g1
	_wall_piece(a, d, yaw, cursor, length, 0.0, height, mat, length)


func _wall_piece(a: Vector3, d: Vector3, yaw: float, s: float, e: float, y0: float, y1: float, mat: Material, length: float) -> void:
	if e - s < 0.01 or y1 - y0 < 0.01:
		return
	# stretch the pieces at the wall ends a bit so corners close up
	if s <= 0.001:
		s -= WALL_T / 2.0
	if e >= length - 0.001:
		e += WALL_T / 2.0
	var center := a + d * ((s + e) / 2.0) + Vector3.UP * ((y0 + y1) / 2.0)
	box(Vector3(WALL_T, y1 - y0, e - s), center, mat, true, yaw)
	if mat == Mats.get_mat("wall"):
		var mid := a + d * ((s + e) / 2.0)
		var trim := Mats.get_mat("trim")
		if y0 <= 0.001:
			# baseboard along the floor
			box(Vector3(WALL_T + 0.05, 0.13, e - s), mid + Vector3.UP * 0.065, trim, false, yaw)
		if y1 >= _height - 0.01:
			# thin trim where the wall meets the ceiling
			box(Vector3(WALL_T + 0.035, 0.05, e - s), mid + Vector3.UP * (y1 - 0.025), trim, false, yaw)


## standard rectangular room: x from x0 to x1, z from 0 to length.
## exit: side is "front", "left" (+x wall) or "right" (-x wall); offset is x (front) or z (sides)
## side_holes: extra open gaps without a door, e.g. {"right": [[z, width]]}
func shell(x0: float, x1: float, length: float, height: float, exit_side: String, exit_offset: float, carpet := "carpet_red", side_holes := {}) -> void:
	_height = height
	var w := x1 - x0
	var cx := (x0 + x1) / 2.0
	var gx := {"back": [0.0], "front": [], "left": [], "right": []}
	for g in side_holes.get("front", []):
		gx.front.append(x0 + g[0])
	for g in side_holes.get("left", []):
		gx.left.append(g[0])
	for g in side_holes.get("right", []):
		gx.right.append(g[0])
	match exit_side:
		"front":
			gx.front.append(exit_offset)
		"left":
			gx.left.append(exit_offset)
		"right":
			gx.right.append(exit_offset)
	# the sightings: now and then a small side room off one of the side walls
	side_room = {}
	if Sightings.has_extras() and theme == "office" and not is_special and number > 2 and length >= 6.0 and rng.randf() < 0.3:
		var side: String = "left" if exit_side == "right" else ("right" if exit_side == "left" else ("left" if rng.randf() < 0.5 else "right"))
		var taken: Array = gx[side] + ([exit_offset] if exit_side == side else [])
		for attempt in 6:
			var z := rng.randf_range(2.2, length - 2.2)
			if taken.all(func(g): return absf(float(g) - z) > 2.0):
				side_room = {"side": side, "z": z}
				gx[side].append(z)
				side_holes = side_holes.duplicate(true)
				if not side_holes.has(side):
					side_holes[side] = []
				side_holes[side].append([z, DOOR_W])
				break
	shell_info = {"x0": x0, "x1": x1, "length": length, "height": height, "gaps": gx}
	# floor and ceiling end exactly at the room's edges: the next room starts right there,
	# and any overlap would z-fight under the doorway
	box(Vector3(w, 0.2, length), Vector3(cx, -0.1, length / 2.0), Mats.get_mat(carpet))
	box(Vector3(w, 0.2, length), Vector3(cx, height + 0.1, length / 2.0), Mats.get_mat("concrete" if theme == "wires" else "ceiling"), false)
	# back wall with the entry gap at x = 0
	wall(Vector3(x1, 0, 0), Vector3(x0, 0, 0), height, [[x1 - 0.0, DOOR_W]])
	# front wall
	var front_gaps: Array = side_holes.get("front", []).duplicate()
	if exit_side == "front":
		front_gaps.append([exit_offset - x0, DOOR_W])
	wall(Vector3(x0, 0, length), Vector3(x1, 0, length), height, front_gaps)
	# side walls
	var left_gaps: Array = side_holes.get("left", []).duplicate()
	var right_gaps: Array = side_holes.get("right", []).duplicate()
	if exit_side == "left":
		left_gaps.append([exit_offset, DOOR_W])
	if exit_side == "right":
		right_gaps.append([exit_offset, DOOR_W])
	wall(Vector3(x1, 0, 0), Vector3(x1, 0, length), height, left_gaps)
	wall(Vector3(x0, 0, 0), Vector3(x0, 0, length), height, right_gaps)
	match exit_side:
		"front":
			set_exit(Vector3(exit_offset, 0, length), 0.0)
		"left":
			set_exit(Vector3(x1, 0, exit_offset), PI / 2)
		"right":
			set_exit(Vector3(x0, 0, exit_offset), -PI / 2)
	# a light grid
	var lx := maxi(1, int(w / 5.0))
	var lz := maxi(1, int(length / 5.5))
	for i in lx:
		for j in lz:
			ceiling_light(Vector3(x0 + w * (i + 0.5) / lx, height, length * (j + 0.5) / lz))


## exit transform + door. yaw 0 = straight ahead (+z), PI/2 = +x wall, -PI/2 = -x wall
func set_exit(pos: Vector3, yaw: float) -> void:
	exit_local = Transform3D(Basis(Vector3.UP, yaw), pos)
	exit_door = Door.new()
	exit_door.number = number + 1
	exit_door.transform = exit_local
	add_child(exit_door)


## floor-level line from entry to exit through the given waypoints (entities fly at head height)
func make_path(points: Array) -> void:
	path_local.clear()
	path_local.append(Vector3(0, 1.6, 0.4))
	for p in points:
		path_local.append(Vector3(p.x, 1.6, p.z))
	var ex := exit_local * Vector3(0, 1.6, -0.4)
	path_local.append(ex)


func ceiling_light(pos: Vector3) -> void:
	if theme == "wires":
		cage_lamp(pos)
		return
	var broken := rng.randf() < darkness * 0.6
	# a recessed troffer: metal frame, the glowing panel, and a louver grid in front of it
	box(Vector3(1.26, 0.03, 0.66), pos - Vector3(0, 0.012, 0), Mats.get_mat("frame"), false)
	box(Vector3(1.18, 0.02, 0.58), pos - Vector3(0, 0.022, 0), Mats.get_mat("light_off" if broken else "light_panel"), false)
	var lv := Mats.get_mat("louver")
	for k in [-1, 1]:
		box(Vector3(1.18, 0.035, 0.015), pos + Vector3(0, -0.035, k * 0.1), lv, false)
	for k in [-2, -1, 0, 1, 2]:
		box(Vector3(0.015, 0.035, 0.58), pos + Vector3(k * 0.2, -0.035, 0), lv, false)
	if broken:
		return
	var energy := lerpf(1.0, 0.45, darkness)
	var q := int(Settings.data.quality)
	if q == 0:
		# low (phones): every light re-shades the whole merged room mesh, so use half
		# as many, a bit stronger and wider so the room looks about the same
		_fixture_i += 1
		if _fixture_i % 2 == 0:
			return
		var o := OmniLight3D.new()
		o.position = pos - Vector3(0, 0.75, 0)
		o.omni_range = 8.0
		o.omni_attenuation = 1.1
		o.light_energy = energy * 1.35
		o.light_specular = 0.0
		o.light_color = Color(1.0, 0.97, 0.9)
		_fade_far(o)
		add_child(o)
		if rng.randf() < 0.06 + darkness * 0.25:
			_flicker.append(o)
		return
	if q < 2:
		# low / medium: one cheap light per fixture, a bit under the panel so the
		# ceiling doesn't blow out
		var o := OmniLight3D.new()
		o.position = pos - Vector3(0, 0.75, 0)
		o.omni_range = 6.5
		o.omni_attenuation = 1.3
		o.light_energy = energy * 1.1
		o.light_specular = 0.2
		o.light_color = Color(1.0, 0.97, 0.9)
		_fade_far(o)
		add_child(o)
		if rng.randf() < 0.06 + darkness * 0.25:
			_flicker.append(o)
		return
	# high: a soft downward spot for the floor + a weak fill for the walls
	var s := SpotLight3D.new()
	s.position = pos - Vector3(0, 0.06, 0)
	s.rotation.x = -PI / 2
	s.spot_angle = 68.0
	s.spot_range = pos.y + 1.0
	s.spot_attenuation = 0.9
	s.light_energy = energy * 2.2
	s.light_specular = 0.25
	s.light_color = Color(1.0, 0.97, 0.9)
	add_child(s)
	var f := OmniLight3D.new()
	f.position = pos - Vector3(0, 0.9, 0)
	f.omni_range = 5.5
	f.omni_attenuation = 1.6
	f.light_energy = energy * 0.35
	f.light_specular = 0.0
	f.light_color = Color(1.0, 0.97, 0.9)
	_fade_far(s)
	_fade_far(f)
	add_child(f)
	if rng.randf() < 0.06 + darkness * 0.25:
		_flicker.append(s)
		_flicker.append(f)



## the wires: a bare bulb in a little cage hanging from the ceiling, warm and dim
func cage_lamp(pos: Vector3) -> void:
	var drop := rng.randf_range(0.25, 0.6)
	box(Vector3(0.02, drop, 0.02), pos - Vector3(0, drop / 2.0, 0), Mats.get_mat("wire"), false)
	var at := pos - Vector3(0, drop + 0.1, 0)
	box(Vector3(0.12, 0.16, 0.12), at, Mats.get_mat("bulb"), false)
	for k in 4:
		var a := k * PI / 2.0
		box(Vector3(0.015, 0.2, 0.015), at + Vector3(cos(a), 0, sin(a)) * 0.085, Mats.get_mat("metal"), false)
	if rng.randf() < 0.25:
		return  # this one's dead
	var o := OmniLight3D.new()
	o.position = at - Vector3(0, 0.1, 0)
	o.omni_range = 7.0
	o.omni_attenuation = 1.4
	o.light_energy = 0.9
	o.light_specular = 0.1
	o.light_color = Color(1.0, 0.72, 0.42)
	_fade_far(o)
	add_child(o)
	if rng.randf() < 0.3:
		_flicker.append(o)


## lights far away from the camera switch off, they're hidden by fog anyway
func _fade_far(l: Light3D) -> void:
	l.distance_fade_enabled = true
	var low := int(Settings.data.quality) == 0
	l.distance_fade_begin = 15.0 if low else 24.0
	l.distance_fade_length = 4.0 if low else 6.0


func add_locker(pos: Vector3, yaw: float, style := "locker") -> Locker:
	var lk := Locker.new()
	lk.style = style
	lk.position = pos
	lk.rotation.y = yaw
	add_child(lk)
	lockers.append(lk)
	has_lockers = true
	return lk


## a spot under a table to hide in. kept out of `lockers` so the locker entities leave it alone
func add_table_hide(pos: Vector3, yaw: float) -> Locker:
	var lk := Locker.new()
	lk.style = "table"
	lk.position = pos
	lk.rotation.y = yaw
	add_child(lk)
	tables.append(lk)
	return lk


## the sightings side room: a 3x3 closet behind a numberless door, with a desk to rob
## and sometimes a locker
func _build_side_room() -> void:
	var info := shell_info
	var left: bool = side_room.side == "left"
	var sx := 1.0 if left else -1.0
	var wx: float = info.x1 if left else info.x0
	var z: float = side_room.z
	var h := 2.8
	var cx := wx + sx * 1.5
	box(Vector3(3.0, 0.2, 3.0), Vector3(cx, -0.1, z), Mats.get_mat("carpet_blue"))
	box(Vector3(3.0, 0.2, 3.0), Vector3(cx, h + 0.1, z), Mats.get_mat("ceiling"), false)
	wall(Vector3(wx, 0, z - 1.5), Vector3(wx + sx * 3.0, 0, z - 1.5), h)
	wall(Vector3(wx + sx * 3.0, 0, z - 1.5), Vector3(wx + sx * 3.0, 0, z + 1.5), h)
	wall(Vector3(wx + sx * 3.0, 0, z + 1.5), Vector3(wx, 0, z + 1.5), h)
	ceiling_light(Vector3(cx, h, z))
	var d := Door.new()
	d.kind = "side"
	d.number = number
	d.position = Vector3(wx, 0, z)
	d.rotation.y = PI / 2 if left else -PI / 2
	d.name = "side_door"
	add_child(d)
	# desk and locker against the far wall, next to each other (they used to overlap)
	add_drawer_desk(Vector3(wx + sx * 2.5, 0, z - 0.6), -PI / 2 if left else PI / 2)
	if rng.randf() < 0.5:
		add_locker(Vector3(wx + sx * 2.48, 0, z + 0.88), -PI / 2 if left else PI / 2)
	elif rng.randf() < 0.6:
		add_pickup(Vector3(cx, 0.02, z - 0.9), "gold", rng.randi_range(10, 40))
	decor_block.append(AABB(Vector3(wx - (1.2 if left else 0.0), 0, z - 1.0), Vector3(1.2, 2.5, 2.0)))


## a-20: one or two fake doors flat against the side walls, numbered almost right
func _add_fake_doors() -> void:
	var info := shell_info
	var count := 1 if rng.randf() < 0.7 else 2
	var real := number + 1
	var offs := [-1, 1, 2, 3, 10, -10]
	var placed := 0
	for attempt in 10:
		if placed >= count:
			break
		var left := rng.randf() < 0.5
		var side := "left" if left else "right"
		var z := rng.randf_range(1.6, float(info.length) - 1.6)
		var gaps: Array = info.gaps[side]
		if not gaps.all(func(g): return absf(float(g) - z) > 1.8):
			continue
		if fake_doors.any(func(f): return absf(f.position.z - z) < 1.8 and f.get_meta("side") == side):
			continue
		var wx0: float = info.x1 if left else info.x0
		var spot := Vector3(wx0 - (0.5 if left else -0.5), 1.2, z)
		if not Dressing._free(Dressing._occupied(self), spot, Vector3(0.9, 2.3, 1.6), 0.0):
			continue
		var d := Door.new()
		d.kind = "fake"
		d.number = real
		d.label_override = Game.door_label(maxi(1, real + int(offs[rng.randi() % offs.size()])))
		var wx: float = info.x1 if left else info.x0
		d.position = Vector3(wx - (WALL_T / 2 + 0.05) * (1.0 if left else -1.0), 0, z)
		d.rotation.y = PI / 2 if left else -PI / 2
		d.name = "fake_%d" % placed
		d.set_meta("side", side)
		d.on_fake = Sightings.on_fake_door
		add_child(d)
		fake_doors.append(d)
		gaps.append(z)
		decor_block.append(AABB(Vector3(wx - 1.0, 0, z - 0.9), Vector3(2.0, 2.6, 1.8)))
		placed += 1


func add_pickup(pos: Vector3, item: String, amount := 1) -> void:
	var p := Pickup.new()
	p.item = item
	p.amount = amount
	p.position = pos
	add_child(p)


## scatter a little loot: gold piles, batteries, bandages
func scatter_loot(spots: Array) -> void:
	if Game.office_powered():
		return  # nothing lying around in a working office
	for s in spots:
		var r := rng.randf()
		if Game.mod("empty_pockets") and rng.randf() < 0.6:
			continue
		if r < 0.25:
			add_pickup(s, "gold", rng.randi_range(5, 20))
		elif r < 0.33:
			add_pickup(s, "battery")
		elif r < 0.38:
			add_pickup(s, "bandage")
		elif r < 0.40:
			add_pickup(s, "vitamins")


## a long loot dresser against a wall (three drawers, like doors)
func add_cabinet(pos: Vector3, yaw: float) -> LootCabinet:
	var c := LootCabinet.new()
	c.position = pos
	c.rotation.y = yaw
	c.loot_seed = rng.randi()
	add_child(c)
	return c


func add_drawer_desk(pos: Vector3, yaw: float) -> Drawer:
	var d := Drawer.new()
	d.position = pos
	d.rotation.y = yaw
	d.loot_seed = rng.randi()
	d.build()
	add_child(d)
	return d


func label(text: String, pos: Vector3, yaw: float, size := 64, color := Color(0.1, 0.1, 0.1), font_key := "") -> Label3D:
	var l := Label3D.new()
	l.text = text
	# a little off whatever it's written on, so it doesn't flicker with the wall behind it
	l.position = pos + Basis(Vector3.UP, yaw) * Vector3(0, 0, 0.015)
	l.rotation.y = yaw
	l.font_size = size
	l.pixel_size = 0.004
	l.modulate = color
	l.outline_size = 0
	if font_key != "":
		l.font = Assets.font(font_key)
	add_child(l)
	return l
