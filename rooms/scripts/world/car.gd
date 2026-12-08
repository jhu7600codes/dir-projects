class_name Car
extends CharacterBody3D
## the car. a tiny red hatchback, parked in a room for no reason. the chance of finding one
## is 0.00000000000001% per room (so: never. the admin panel can put one down). get in and
## drive: the doors open in front of you, you can go through every room. entities still
## get you in it. local space: the front is at -z, like the player looking forward.
## with `bike` on it's a bicycle instead: much more common, slower, leans into turns, and
## it falls apart after 500 rooms. the car never breaks.

const CHANCE := 0.0000000000000001
const BIKE_CHANCE := 0.003      # about one in every 300 rooms
const BIKE_ROOMS := 500         # rooms a bike lasts
const SMASH_SPEED := 7.0        # the car breaks walls from this fast

var bike := false
var rooms_left := BIKE_ROOMS
var broken := false
var _last_door := -1
var _body: Node3D               # everything you see (the bike leans it)
var W := 1.0         # narrow enough for a doorway (1.3)
var L := 2.3
var MAX_SPEED := 13.0
var REVERSE := 5.0
var ACCEL := 9.0
var BRAKE := 18.0
var DRAG := 3.0
var TURN := 2.1
var SEAT := Vector3(0, 0.32, 0.15)
var EYES := 0.78     # head height above the seat

var driver: Player = null
var speed := 0.0
var _steer := 0.0
var _wheels: Array[Node3D] = []
var _front: Array[Node3D] = []
var _it: Interactable
var _hum: AudioStreamPlayer3D
var _gen: AudioStreamGeneratorPlayback
var _phase := 0.0
var _bump_cd := 0.0


func _ready() -> void:
	if bike:
		W = 0.5
		L = 1.75
		MAX_SPEED = 9.0
		REVERSE = 2.0
		ACCEL = 6.5
		BRAKE = 14.0
		DRAG = 2.5
		TURN = 2.8
		SEAT = Vector3(0, 0.7, 0.25)
		EYES = 1.0
	collision_layer = 1
	collision_mask = 1
	floor_max_angle = deg_to_rad(40.0)
	floor_snap_length = 0.4
	var cs := CollisionShape3D.new()
	var sh := BoxShape3D.new()
	sh.size = Vector3(W, 1.1, L)
	cs.shape = sh
	cs.position = Vector3(0, 0.55, 0)  # from the bottom of the tyres up
	add_child(cs)
	_body = Node3D.new()
	add_child(_body)
	if bike:
		_bike_model()
	else:
		_model()
	_it = Interactable.make(Vector3(W + 0.6, 1.3, L), "ride" if bike else "drive")
	_it.position = Vector3(0, 0.8, 0)
	_it.used.connect(enter)
	add_child(_it)
	# a little engine: a low rumble made on the fly, higher the faster you go
	_hum = AudioStreamPlayer3D.new()
	var g := AudioStreamGenerator.new()
	g.mix_rate = 22050.0
	g.buffer_length = 0.15
	_hum.stream = g
	_hum.bus = "SFX"
	_hum.unit_size = 6.0
	_hum.volume_db = -8.0
	_hum.position = Vector3(0, 0.5, -0.8)
	add_child(_hum)


func _model() -> void:
	var red := Mats.get_mat("car_red")
	var dark := Mats.get_mat("dark")
	var glass := Mats.get_mat("glass")
	var glow := Mats.get_mat("white_glow")
	var metal := Mats.get_mat("metal")
	# body: a low box, a cabin on top, a slanted windscreen, bumpers
	_box(Vector3(W, 0.5, L), Vector3(0, 0.5, 0), red)
	_box(Vector3(W - 0.06, 0.5, 1.2), Vector3(0, 1.0, 0.3), red)
	_box(Vector3(W - 0.1, 0.42, 0.04), Vector3(0, 1.0, -0.31), glass, -0.5)
	_box(Vector3(W - 0.1, 0.38, 0.04), Vector3(0, 1.0, 0.91), glass)
	for sx in [-1.0, 1.0]:
		_box(Vector3(0.04, 0.36, 1.05), Vector3(sx * (W / 2 - 0.02), 1.02, 0.3), glass)
		_box(Vector3(0.02, 0.6, 0.02), Vector3(sx * (W / 2 - 0.01), 0.55, 0.1), dark)  # door line
		_box(Vector3(0.05, 0.03, 0.12), Vector3(sx * (W / 2 + 0.01), 0.68, 0.0), metal)  # handle
		_box(Vector3(0.18, 0.1, 0.03), Vector3(sx * 0.33, 0.58, -L / 2 - 0.005), glow)  # headlights
		_box(Vector3(0.16, 0.09, 0.03), Vector3(sx * 0.33, 0.6, L / 2 + 0.005), Mats.get_mat("tap_red"))
	_box(Vector3(W + 0.04, 0.12, 0.08), Vector3(0, 0.3, -L / 2 - 0.02), dark)
	_box(Vector3(W + 0.04, 0.12, 0.08), Vector3(0, 0.3, L / 2 + 0.02), dark)
	_box(Vector3(0.3, 0.08, 0.02), Vector3(0, 0.38, L / 2 + 0.07), Mats.get_mat("plastic"))  # plate
	# inside: a seat and a steering wheel
	_box(Vector3(0.5, 0.12, 0.5), Vector3(0, 0.42, 0.2), dark)
	_box(Vector3(0.5, 0.6, 0.1), Vector3(0, 0.72, 0.48), dark)
	var wheel := PropModels._cyl(_body, 0.17, 0.17, 0.03, Vector3(0, 0.95, -0.28), dark)
	wheel.rotation.x = PI / 2 - 0.4
	# wheels
	for sx in [-1.0, 1.0]:
		for sz in [-1.0, 1.0]:
			var hub := Node3D.new()
			hub.position = Vector3(sx * (W / 2 - 0.02), 0.26, sz * 0.75)
			_body.add_child(hub)
			var spin := Node3D.new()
			hub.add_child(spin)
			var t := PropModels._cyl(spin, 0.26, 0.26, 0.18, Vector3.ZERO, dark)
			t.rotation.z = PI / 2
			var cap := PropModels._cyl(spin, 0.12, 0.12, 0.19, Vector3.ZERO, metal)
			cap.rotation.z = PI / 2
			_wheels.append(spin)
			if sz < 0:
				_front.append(hub)
	# headlight beams
	for sx in [-1.0, 1.0]:
		var s := SpotLight3D.new()
		s.position = Vector3(sx * 0.33, 0.6, -L / 2 - 0.05)
		s.spot_range = 14.0
		s.spot_angle = 30.0
		s.light_energy = 1.6
		s.light_color = Color(1.0, 0.95, 0.8)
		_body.add_child(s)


## the bike: two thin wheels, a red frame, a seat, handlebars and a little front lamp
func _bike_model() -> void:
	var red := Mats.get_mat("car_red")
	var dark := Mats.get_mat("dark")
	var metal := Mats.get_mat("metal")
	for z in [-0.62, 0.62]:
		var hub := Node3D.new()
		hub.position = Vector3(0, 0.33, z)
		_body.add_child(hub)
		var spin := Node3D.new()
		hub.add_child(spin)
		# a tyre and a rim as rings, so you can see the spokes through them
		_ring(spin, 0.27, 0.33, dark)
		_ring(spin, 0.25, 0.275, metal)
		var hubc := PropModels._cyl(spin, 0.05, 0.05, 0.08, Vector3.ZERO, dark)
		hubc.rotation.z = PI / 2
		for k in 6:
			var sp := MeshInstance3D.new()
			sp.mesh = RoomBase.box_mesh(Vector3(0.01, 0.5, 0.01))
			sp.material_override = metal
			sp.rotation.x = k * PI / 6
			spin.add_child(sp)
		_wheels.append(spin)
		if z < 0:
			_front.append(hub)
	# the frame: tubes from the back wheel to the seat, to the pedals, to the handlebars
	_tube(Vector3(0, 0.33, 0.62), Vector3(0, 0.85, 0.2), red)
	_tube(Vector3(0, 0.33, 0.62), Vector3(0, 0.33, 0.05), red)
	_tube(Vector3(0, 0.33, 0.05), Vector3(0, 0.85, 0.2), red)
	_tube(Vector3(0, 0.33, 0.05), Vector3(0, 0.92, -0.5), red)
	_tube(Vector3(0, 0.85, 0.2), Vector3(0, 0.9, -0.5), red)
	_tube(Vector3(0, 0.33, -0.62), Vector3(0, 1.05, -0.52), metal)
	_box(Vector3(0.56, 0.03, 0.03), Vector3(0, 1.06, -0.5), dark)  # handlebars
	for sx in [-1.0, 1.0]:
		_box(Vector3(0.1, 0.04, 0.04), Vector3(sx * 0.3, 1.06, -0.5), dark)  # grips
		_box(Vector3(0.1, 0.02, 0.05), Vector3(sx * 0.12, 0.33, 0.05), dark)  # pedals
	_box(Vector3(0.16, 0.05, 0.26), Vector3(0, 0.9, 0.22), dark)  # seat
	_box(Vector3(0.08, 0.06, 0.05), Vector3(0, 0.98, -0.57), Mats.get_mat("white_glow"))
	var s := SpotLight3D.new()
	s.position = Vector3(0, 0.98, -0.6)
	s.spot_range = 10.0
	s.spot_angle = 25.0
	s.light_energy = 1.0
	s.light_color = Color(1.0, 0.95, 0.85)
	_body.add_child(s)


func _ring(parent: Node3D, inner: float, outer: float, mat: Material) -> void:
	var mi := MeshInstance3D.new()
	var tm := TorusMesh.new()
	tm.inner_radius = inner
	tm.outer_radius = outer
	tm.rings = 20
	tm.ring_segments = 6
	mi.mesh = tm
	mi.material_override = mat
	mi.rotation.z = PI / 2  # stand it up, axle along x
	parent.add_child(mi)


## a thin round-ish tube from a to b
func _tube(a: Vector3, b: Vector3, mat: Material) -> void:
	var mi := MeshInstance3D.new()
	mi.mesh = RoomBase.box_mesh(Vector3(0.04, 0.04, a.distance_to(b)))
	mi.material_override = mat
	mi.position = (a + b) / 2.0
	mi.basis = Basis.looking_at((b - a).normalized(), Vector3.UP if absf((b - a).normalized().y) < 0.99 else Vector3.BACK, true)
	_body.add_child(mi)


func _box(size: Vector3, pos: Vector3, mat: Material, tilt := 0.0) -> void:
	var mi := MeshInstance3D.new()
	mi.mesh = RoomBase.box_mesh(size)
	mi.material_override = mat
	mi.position = pos
	mi.rotation.x = tilt
	_body.add_child(mi)


func enter(p: Player) -> void:
	if driver or broken or p.hidden or p.dead or p.car:
		return
	# it leaves its room behind: rooms get freed as you drive on, the car must not go with them
	var world := Game.generator.get_parent() if Game.generator else null
	if world and get_parent() != world:
		reparent(world)
	driver = p
	p.car = self
	add_collision_exception_with(p)  # you're sitting inside it
	p.velocity = Vector3.ZERO
	p._shape.set_deferred("disabled", true)
	p.rotation.y = rotation.y
	p.head.rotation = Vector3.ZERO
	var tw := p.create_tween()
	tw.tween_property(p.head, "position:y", EYES, 0.3)
	_it.prompt = "get out"
	_it.enabled = false
	if not bike:
		_hum.play()
		_gen = _hum.get_stream_playback()
	_last_door = Game.door
	Game.play_ui("pickup")
	if bike:
		p.notify(Loc.t("you're riding. interact to get off. it won't last forever."))
	else:
		p.notify(Loc.t("you're driving. interact to get out."))


func exit() -> void:
	var p := driver
	if p == null:
		return
	driver = null
	p.car = null
	remove_collision_exception_with(p)
	speed = 0.0
	velocity = Vector3.ZERO
	_hum.stop()
	_gen = null
	_it.enabled = true
	# out of the driver's side, or the other side, or behind, whichever has room
	var spots := [Vector3(-W / 2 - 0.6, 0, 0), Vector3(W / 2 + 0.6, 0, 0), Vector3(0, 0, L / 2 + 0.7), Vector3(0, 0, -L / 2 - 0.7)]
	var space := get_world_3d().direct_space_state
	var out: Vector3 = global_transform * spots[0]
	for s in spots:
		var at: Vector3 = global_transform * s
		var q := PhysicsShapeQueryParameters3D.new()
		var cap := CapsuleShape3D.new()
		cap.radius = 0.35
		cap.height = 1.7
		q.shape = cap
		q.transform = Transform3D(Basis(), at + Vector3(0, 0.95, 0))
		q.exclude = [get_rid(), p.get_rid()]
		if space.intersect_shape(q, 1).is_empty():
			out = at
			break
	p.global_position = out + Vector3(0, 0.05, 0)
	p._shape.set_deferred("disabled", false)
	p.create_tween().tween_property(p.head, "position:y", Player.HEAD_STAND, 0.25)


func _physics_process(delta: float) -> void:
	if global_position.y < -60.0:
		if driver:
			exit()
		queue_free()  # its rooms are long gone
		return
	if driver and (driver.dead or not is_instance_valid(driver)):
		exit()
	var inp := driver.move_input() if driver else Vector2.ZERO
	var throttle := -inp.y
	_steer = move_toward(_steer, -inp.x, delta * 4.0)
	if throttle > 0.05:
		speed += (ACCEL if speed >= 0.0 else BRAKE) * throttle * delta
	elif throttle < -0.05:
		speed += (-BRAKE if speed > 0.0 else -ACCEL * 0.6) * -throttle * delta
	else:
		speed = move_toward(speed, 0.0, DRAG * delta)
	speed = clampf(speed, -REVERSE, MAX_SPEED)
	# turning needs the car to be rolling, and flips when you back up
	var grip := clampf(absf(speed) / 3.0, 0.0, 1.0) * signf(speed)
	rotate_y(_steer * TURN * grip * delta)
	var fwd := -global_basis.z
	var vy := velocity.y
	velocity = fwd * speed
	velocity.y = vy - 18.0 * delta if not is_on_floor() else -0.5
	var before := speed
	move_and_slide()
	# crashing into something takes the speed out of it
	_bump_cd -= delta
	if get_slide_collision_count() > 0:
		var hard := false
		var smashed := false
		for i in get_slide_collision_count():
			var col := get_slide_collision(i)
			var n := col.get_normal()
			if absf(n.y) < 0.5 and n.dot(fwd * signf(before)) < -0.7:
				hard = true
				# the car (not the bike) goes straight through a wall when it's going fast
				if not bike and absf(before) >= SMASH_SPEED and _smash(col):
					smashed = true
		if smashed:
			speed = before * 0.7
			_crash(absf(before) + 4.0)
			if driver and driver.hud:
				driver.hud.flash(Color(1, 1, 1, 0.4), 0.35)
		elif hard:
			if absf(before) > 5.0 and _bump_cd <= 0.0:
				_bump_cd = 0.5
				_crash(absf(before))
			speed = -before * 0.15
	if driver and not Game.ui_open and Input.is_action_just_pressed("jump"):
		honk()
	_open_doors()
	_count_rooms()
	_animate(delta)
	if bike:
		# lean into the turns
		_body.rotation.z = lerpf(_body.rotation.z, _steer * clampf(speed / MAX_SPEED, 0.0, 1.0) * 0.35, delta * 6.0)
	if driver:
		driver.global_position = global_transform * SEAT
		driver.rotation.y = rotation.y
		driver.velocity = velocity


## jump: the horn (the bike has a bell)
func honk() -> void:
	var a := AudioStreamPlayer3D.new()
	a.stream = Assets.sound("bike_bell" if bike else "honk")
	a.bus = "SFX"
	a.unit_size = 12.0
	a.volume_db = 2.0
	a.position = Vector3(0, 0.8, -L / 2)
	add_child(a)
	a.play()
	a.finished.connect(a.queue_free)


## hit a room wall hard enough: it breaks. only real walls (not doors, lockers, furniture)
func _smash(col: KinematicCollision3D) -> bool:
	var body = col.get_collider()
	var shape = col.get_collider_shape()
	if not (body is StaticBody3D and shape is CollisionShape3D and body.get_parent() is RoomBase):
		return false
	var cs := shape as CollisionShape3D
	if not cs.shape is BoxShape3D:
		return false
	var sz: Vector3 = (cs.shape as BoxShape3D).size
	if absf(sz.x - RoomBase.WALL_T) > 0.01 and absf(sz.z - RoomBase.WALL_T) > 0.01:
		return false
	(body.get_parent() as RoomBase).break_wall(cs)
	return true


## the bike wears out: every new room you ride into counts
func _count_rooms() -> void:
	if not bike or driver == null or broken:
		return
	if Game.door > _last_door:
		rooms_left -= Game.door - _last_door
		_last_door = Game.door
		if rooms_left == 50:
			driver.notify(Loc.t("the bike is creaking."))
		elif rooms_left == 10:
			driver.notify(Loc.t("the chain is about to snap."))
		if rooms_left <= 0:
			_fall_apart()


## after 500 rooms the bike gives up: you land on your feet, it lands in pieces
func _fall_apart() -> void:
	broken = true
	var p := driver
	exit()
	_it.enabled = false
	set_physics_process(false)
	for c in get_children():
		if c is CollisionShape3D:
			c.set_deferred("disabled", true)
	if p:
		p.notify(Loc.t("the bike broke."))
	_crash(8.0)
	var pieces := _body.get_children()
	for c in pieces:
		if not c is Node3D:
			continue
		var n := c as Node3D
		var out := Vector3(randf_range(-0.8, 0.8), 0, randf_range(-0.8, 0.8))
		var tw := n.create_tween().set_parallel()
		tw.tween_property(n, "position", Vector3(n.position.x + out.x, 0.05, n.position.z + out.z), 0.5).set_trans(Tween.TRANS_BOUNCE).set_ease(Tween.EASE_OUT)
		tw.tween_property(n, "rotation", n.rotation + Vector3(randf_range(-1.5, 1.5), randf_range(-3, 3), randf_range(-1.5, 1.5)), 0.5)
		if n is Light3D:
			n.visible = false


## the next door opens by itself as you drive up to it
func _open_doors() -> void:
	if driver == null or Game.generator == null:
		return
	var nose := global_transform * Vector3(0, 0.6, -L / 2)
	for r in Game.generator.rooms:
		if not is_instance_valid(r):
			continue
		var d: Door = r.exit_door
		if d == null or d.is_open or d.locked or d.lock_handler.is_valid():
			continue
		var dp := d.global_position + Vector3(0, 0.6, 0)
		if nose.distance_to(dp) < 2.6 + absf(speed) * 0.25:
			d.open()


func _crash(v: float) -> void:
	var a := AudioStreamPlayer3D.new()
	a.stream = Assets.sound("locker")
	a.bus = "SFX"
	a.pitch_scale = 0.5
	a.volume_db = clampf(v - 4.0, 0.0, 8.0)
	add_child(a)
	a.play()
	a.finished.connect(a.queue_free)
	if driver and driver.hud:
		driver.hud.flash(Color(1, 1, 1, 0.25), 0.25)


func _animate(delta: float) -> void:
	for w in _wheels:
		w.rotation.x -= speed * delta / 0.26
	for h in _front:
		h.rotation.y = _steer * 0.45
	if _gen:
		var k := absf(speed) / MAX_SPEED
		var f := 38.0 + k * 90.0
		var n := _gen.get_frames_available()
		for i in n:
			_phase = fmod(_phase + f / 22050.0, 1.0)
			var s := (_phase * 2.0 - 1.0) * 0.18 + sin(_phase * TAU * 2.0) * 0.12
			_gen.push_frame(Vector2(s, s))
