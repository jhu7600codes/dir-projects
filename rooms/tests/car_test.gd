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
	var r: RoomBase = gen.room(10)
	var c := r.park_car()
	c.position = Vector3(r.exit_local.origin.x, 0.1, 1.6)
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
		if i % 60 == 0:
			print("  t%d pos %s speed %.1f door %d" % [i, c.global_position, c.speed, Game.door])
		if Game.door >= start + 3:
			break
	Game.touch_move = Vector2.ZERO
	print("drove from A-%03d to A-%03d, speed %.1f" % [start, Game.door, c.speed])
	_check(Game.door >= start + 2, "drove through doors")
	await _frames(30)
	p._on_interact()
	await _frames(10)
	_check(p.car == null and not p._shape.disabled, "got out")
	print("car test %s (%d failures)" % ["passed" if failures == 0 else "FAILED", failures])
	get_tree().quit()


func _check(ok: bool, what: String) -> void:
	print(("ok   " if ok else "FAIL ") + what)
	if not ok:
		failures += 1


func _frames(k: int) -> void:
	for i in k:
		await get_tree().process_frame
