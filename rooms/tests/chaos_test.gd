extends Node
## plays like a careless player, god mode off: walks the path, hides at random (and stays
## in too long sometimes), switches and uses items, dies, starts over, quits to the menu
## and continues the saved run. any script error lands in the log.
## godot --headless --path . res://tests/chaos_test.tscn

var rng := RandomNumberGenerator.new()
var deaths := 0


func _ready() -> void:
	get_tree().current_scene = null
	rng.seed = 4242
	await _frames(2)
	var plans := [["offices", ""], ["offices", "office"], ["offices", "endless"], ["wires", ""], ["offices", "office"], ["city", ""], ["complex", ""]]
	for i in plans.size():
		var pl: Array = plans[i]
		var carry := {"sightings": pl[1]} if pl[1] != "" else {}
		Game.start_run(true, false, pl[0], carry)
		await _frames(25)
		if Game.player == null:
			print("CHAOS FAIL: no game for ", pl)
			continue
		Game.admin_flags.god = false
		Game.generator.jump_to(rng.randi_range(5, 60) if pl[0] == "offices" else 1)
		await _frames(10)
		await _play(90.0)
		print("chaos: %s/%s at %s, deaths so far %d" % [pl[0], pl[1], Game.door_label(Game.door), deaths])
		# quit to the menu and continue the saved run (plain office runs only)
		if pl[1] == "" and pl[0] == "offices" and Game.player and not Game.player.dead:
			Game.save_run()
			Game.to_menu()
			await _frames(20)
			if Save.has_run():
				Game.continue_run()
				await _frames(30)
				print("chaos: continued at %s" % Game.door_label(Game.door))
				await _play(20.0)
	print("chaos test done (%d deaths)" % deaths)
	get_tree().quit()


func _play(seconds: float) -> void:
	var t0 := Time.get_ticks_msec()
	while Time.get_ticks_msec() - t0 < seconds * 1000.0:
		var p: Player = Game.player
		if p == null or Game.generator == null:
			await _frames(10)
			continue
		if p.dead:
			deaths += 1
			await _frames(60)
			# start over from where it went wrong
			Game.start_run(true, false, Game.floor, {"sightings": Game.sightings} if Game.sightings != "" else {})
			await _frames(25)
			if Game.player:
				Game.admin_flags.god = false
			continue
		var r = Game.generator.room(Game.door)
		if r == null:
			await _frames(5)
			continue
		var roll := rng.randf()
		if roll < 0.12 and not r.lockers.is_empty() and not p.hidden:
			var lk: Locker = r.lockers[rng.randi() % r.lockers.size()]
			p.global_position = lk.global_position + lk.global_basis.z * 1.0
			p.enter_locker(lk)
			await _secs(rng.randf_range(1.0, 26.0))  # sometimes long enough for a-10
			if p.hidden:
				p.exit_locker()
			await _frames(20)
		elif roll < 0.25:
			p.select_item(Player.ITEMS[rng.randi() % Player.ITEMS.size()])
			p.use_item()
			await _frames(10)
		elif roll < 0.3:
			p.lights.toggle_flashlight()
		else:
			for pt in r.path_global():
				if p.dead or p.hidden:
					break
				p.global_position = pt - Vector3(0, 1.5, 0)
				await _frames(4)
			var d = r.exit_door
			if d and not d.is_open and not p.dead:
				if d.locked or d.lock_handler.is_valid():
					d.unlock()
				d.open()
				await _frames(4)
				p.teleport(r.global_exit() * Transform3D(Basis(Vector3.UP, PI), Vector3(0, 0.1, 1.0)))
			await _frames(rng.randi_range(5, 60))


func _secs(t: float) -> void:
	await get_tree().create_timer(t).timeout


func _frames(k: int) -> void:
	for i in k:
		await get_tree().process_frame
