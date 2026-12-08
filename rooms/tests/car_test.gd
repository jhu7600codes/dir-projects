extends Node
## the car: godot --headless --path . res://tests/car_test.tscn
## parks one in a hallway, gets in, drives forward: the door opens and you get through.

var failures := 0


func _ready() -> void:
	get_tree().current_scene = null
	await _frames(2)
	Game.start_run(true, false, "offices", {"sightings": "office"})
	await _frames(30)
	Game.admin_flags.god = true
	Game.entities.natural_spawns = false
	var gen: RoomGenerator = Game.generator
	gen.pool = [{"script": gen.HALLWAY, "weight": 1, "min": 1}]
	gen.jump_to(10)
	await _frames(10)
	await _drive(false)
	for c in gen.get_parent().get_children():
		if c is Car:
			c.queue_free()  # (it'd be parked right where the bike starts)
	# the bike: rides the same, then falls apart when its rooms run out (3 here, 500 in game)
	gen.jump_to(30)
	await _frames(10)
	await _drive(true)
	await _smash_test()
	print("car test %s (%d failures)" % ["passed" if failures == 0 else "FAILED", failures])
	get_tree().quit()


## honk, then floor it into the side wall: the car goes through, the bike wouldn't
func _smash_test() -> void:
	var gen: RoomGenerator = Game.generator
	for c in gen.get_parent().get_children():
		if c is Car:
			c.queue_free()
	gen.jump_to(50)
	await _frames(20)
	var r: RoomBase = gen.room(50)
	var c := r.park_car(false)
	c.position = Vector3(0, 0.1, r.shell_info.length * 0.5)
	c.rotation.y = -PI / 2  # facing the +x wall
	await _frames(5)
	var p: Player = Game.player
	c.enter(p)
	await _frames(5)
	Input.action_press("jump")
	await get_tree().physics_frame
	await get_tree().physics_frame
	Input.action_release("jump")
	var walls_before := _solid_walls(r)
	c.speed = 12.0
	for i in 90:
		Game.touch_move = Vector2(0, -1)
		await get_tree().physics_frame
	Game.touch_move = Vector2.ZERO
	var x1: float = r.shell_info.x1
	var local := r.global_transform.affine_inverse() * c.global_position
	print("  smash: car at x %.2f (wall at %.2f), solid walls %d -> %d" % [local.x, x1, walls_before, _solid_walls(r)])
	_check(_solid_walls(r) < walls_before, "the car broke a wall")
	_check(local.x > x1 - 0.2 or c.global_position.y < -1.0, "and went through it")
	if p.car:
		p._on_interact()
	await _frames(10)


func _solid_walls(r: RoomBase) -> int:
	var n := 0
	for cs in r._body.get_children():
		if cs is CollisionShape3D and not cs.disabled and cs.shape is BoxShape3D and absf(cs.shape.size.x - RoomBase.WALL_T) < 0.01:
			n += 1
	return n


func _drive(bike: bool) -> void:
	var gen: RoomGenerator = Game.generator
	var r: RoomBase = gen.room(Game.door)
	var c := r.park_car(bike)
	if bike:
		c.rooms_left = 3
	c.position = Vector3(0, 0.1, 1.6)  # middle of the hallway, clear of the bins by the walls
	c.rotation.y = 0.0
	c.rotation.y = PI  # facing the exit (+z)
	await _frames(10)
	var p: Player = Game.player
	c.enter(p)
	await _frames(5)
	_check(p.car == c, "got in")
	_check(c.get_parent() == gen.get_parent(), "the car left its room (won't be freed with it)")
	var start := Game.door
	Game.touch_move = Vector2(0, -1)
	for i in 600:
		await get_tree().physics_frame
		Game.touch_move = Vector2(0, -1)
		# keep it pointed down the hallway
		# aim at the first door the car hasn't gone through yet (a bit past it, to go straight in)
		var aim := Vector3.INF
		for rr in gen.rooms:
			var d: Door = rr.exit_door
			if d == null:
				continue
			var local := d.global_transform.affine_inverse() * c.global_position
			if local.z < 0.3:
				var front: Vector3 = d.global_transform * Vector3(0, 0, -1.2 if local.z < -1.4 else 1.5)
				if aim == Vector3.INF or c.global_position.distance_to(front) < c.global_position.distance_to(aim):
					aim = front
		if aim != Vector3.INF:
			var to: Vector3 = aim - c.global_position
			var want := atan2(-to.x, -to.z)
			c.rotation.y = lerp_angle(c.rotation.y, want, 0.15)
		if i > 60 and absf(c.speed) < 2.0:
			for k in c.get_slide_collision_count():
				var col := c.get_slide_collision(k)
				if absf(col.get_normal().y) > 0.5:
					continue
				var o = col.get_collider()
				var what := ""
				if o is StaticBody3D:
					for cs in o.get_children():
						if cs is CollisionShape3D and cs.shape is BoxShape3D:
							var bb: AABB = (o.global_transform * cs.transform) * AABB(-cs.shape.size / 2, cs.shape.size)
							if bb.grow(0.05).has_point(col.get_position()):
								what += " box %s at %s" % [cs.shape.size, bb.get_center()]
				print("  stuck on ", o.get_parent().name if o else "?", "/", o.name if o else "?", what, " at ", col.get_position(), " n ", col.get_normal())
		if i % 60 == 0:
			print("  t%d pos %s speed %.1f door %d" % [i, c.global_position, c.speed, Game.door])
		if Game.door >= start + 3 or c.broken:
			break
	Game.touch_move = Vector2.ZERO
	print("%s: from A-%03d to A-%03d, speed %.1f" % ["bike" if bike else "car", start, Game.door, c.speed])
	_check(Game.door >= start + 2, "drove through doors")
	await _frames(30)
	if bike:
		_check(c.broken and p.car == null, "the bike broke after its last room")
		await _frames(10)
		_check(not p._shape.disabled, "standing again after the bike broke")
		return
	p._on_interact()
	await _frames(10)
	_check(p.car == null and not p._shape.disabled, "got out")


func _check(ok: bool, what: String) -> void:
	print(("ok   " if ok else "FAIL ") + what)
	if not ok:
		failures += 1


func _frames(k: int) -> void:
	for i in k:
		await get_tree().process_frame
