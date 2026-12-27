class_name SetBuilder
## builds the places. everything faces +z, the camera stands around z = 9, people stand near 0.

const CITY := 5.0  # the city pack is made for tiny cars, people are 2.4 tall

const LIGHT := {
	"dawn": {"top": Color("7d86a8"), "low": Color("f0b48c"), "sun": Color("ffd2a6"), "power": 0.72, "ambient": Color("8a7f96"), "amount": 0.62, "disc": Color("fff0c8"), "stars": 0.12, "angle": Vector3(-24, -48, 0)},
	"day": {"top": Color("6fa3b5"), "low": Color("d9c795"), "sun": Color("fff1d2"), "power": 0.6, "ambient": Color("a5b0b0"), "amount": 0.52, "disc": Color("fff8dc"), "stars": 0.0, "angle": Vector3(-52, -34, 0)},
	"dusk": {"top": Color("4a3a5e"), "low": Color("e07a48"), "sun": Color("ffa565"), "power": 0.85, "ambient": Color("85688a"), "amount": 0.65, "disc": Color("ffcf85"), "stars": 0.35, "angle": Vector3(-20, 46, 0)},
	"night": {"top": Color("10162c"), "low": Color("34406a"), "sun": Color("a9bfff"), "power": 0.75, "ambient": Color("5a689c"), "amount": 0.8, "disc": Color("f3ecd0"), "stars": 1.0, "angle": Vector3(-44, 38, 0)},
}

var root: Node3D
var _rng := RandomNumberGenerator.new()


func build(location: String, time: String, weather: String) -> Node3D:
	root = Node3D.new()
	_rng.seed = hash(location)
	var light: Dictionary = LIGHT[time]
	_sky(light, weather, location in Catalog.INDOORS)
	call("_" + location)
	if time != "day":
		_glow(location, time)
	if weather != "none" and not location in Catalog.INDOORS:
		root.add_child(_weather(weather))
	return root


func _sky(l: Dictionary, weather: String, inside: bool) -> void:
	var env := Environment.new()
	env.background_mode = Environment.BG_COLOR
	env.background_color = l.low
	env.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	env.ambient_light_color = l.ambient.lerp(Color("c9a27c"), 0.45) if inside else l.ambient
	env.ambient_light_energy = l.amount * (1.15 if inside else 1.0)
	env.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	if not inside:
		env.fog_enabled = true
		env.fog_mode = Environment.FOG_MODE_DEPTH
		env.fog_light_color = l.low
		env.fog_sun_scatter = 0.0
		env.fog_depth_begin = 7.0 if weather == "fog" else 16.0
		env.fog_depth_end = 24.0 if weather == "fog" else 52.0
		env.fog_density = 0.93
		env.fog_sky_affect = 0.0
	var world := WorldEnvironment.new()
	world.environment = env
	root.add_child(world)
	var sun := DirectionalLight3D.new()
	sun.light_color = l.sun
	sun.light_energy = l.power * (0.75 if weather in ["rain", "fog", "snow"] else 1.0) * (0.7 if inside else 1.0)
	sun.rotation_degrees = Vector3(-50, -20, 0) if inside else l.angle
	sun.shadow_enabled = Store.settings.picture != "simple"
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL
	sun.directional_shadow_max_distance = 24.0
	sun.shadow_blur = 1.5
	root.add_child(sun)
	var dome := MeshInstance3D.new()
	var ball := SphereMesh.new()
	ball.radius = 90.0
	ball.height = 180.0
	ball.radial_segments = 24
	ball.rings = 12
	dome.mesh = ball
	var m := ShaderMaterial.new()
	m.shader = preload("res://shaders/sky.gdshader")
	for k in ["top", "low", "disc", "stars"]:
		m.set_shader_parameter(k, l[k])
	dome.material_override = m
	dome.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	root.add_child(dome)


## one warm lamp per place. more lights would cost the phone too much
func _glow(location: String, time: String) -> void:
	var at: Vector3 = {
		"town_square": Vector3(-2.9, 2.6, -2.2), "main_street": Vector3(3.0, 4.4, -1.5), "back_alley": Vector3(-1.6, 4.2, -3.5),
		"graveyard": Vector3(-2.6, 2.4, -1.8), "old_crypt": Vector3(0, 2.2, -2.4), "pine_forest": Vector3(2.6, 2.2, -1.6),
		"pumpkin_field": Vector3(2.0, 1.2, -1.4), "hilltop": Vector3(1.6, 3.2, -2.0), "lake_shore": Vector3(-2.4, 2.4, -1.2),
		"living_room": Vector3(2.9, 2.9, -2.4), "bedroom": Vector3(-2.7, 2.4, -2.6), "kitchen": Vector3(0, 3.6, -1.6),
		"diner": Vector3(0, 3.6, -1.6), "rooftop": Vector3(2.4, 2.4, -1.5), "classroom": Vector3(0, 4.0, -1.8),
	}[location]
	var lamp := OmniLight3D.new()
	lamp.position = at
	lamp.light_color = Color("ffb35c")
	lamp.light_energy = {"dawn": 0.4, "dusk": 1.0, "night": 2.2}[time]
	lamp.omni_range = 8.5
	lamp.omni_attenuation = 1.1
	root.add_child(lamp)


func _put(file: String, at: Vector3, turn := 0.0, size := 1.0) -> Node3D:
	var n: Node3D = load("res://assets/props/%s.gltf" % file).instantiate()
	n.position = at
	n.rotation_degrees.y = turn
	n.scale = Vector3.ONE * size
	root.add_child(n)
	return n


func _slab(at: Vector3, size: Vector3, color: Color) -> void:
	var mesh := MeshInstance3D.new()
	var box := BoxMesh.new()
	box.size = size
	mesh.mesh = box
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = 1.0
	m.specular_mode = BaseMaterial3D.SPECULAR_DISABLED
	mesh.material_override = m
	mesh.position = at
	root.add_child(mesh)


func _ground(color: Color) -> void:
	_slab(Vector3(0, -0.5, -20), Vector3(90, 1, 70), color)


func _scatter(files: Array, count: int, x: Vector2, z: Vector2, size: Vector2, gap := 0.0) -> void:
	for i in count:
		var at := Vector3(_rng.randf_range(x.x, x.y), 0, _rng.randf_range(z.x, z.y))
		if absf(at.x) < gap:
			at.x = signf(at.x + 0.01) * (gap + _rng.randf() * 2.0)
		_put(files[_rng.randi() % files.size()], at, _rng.randf() * 360.0, _rng.randf_range(size.x, size.y))


func _houses(z: float, files: String, step := 8.6) -> void:
	var n := files.length()
	for i in n:
		_put("building_%s_withoutBase" % files[i], Vector3((i - (n - 1) / 2.0) * step, 0, z), 0, CITY)


# --- places -----------------------------------------------------------------------------------

func _town_square() -> void:
	_ground(Color("8d8468"))
	_houses(-9.5, "DAEBF")
	_houses(-19.0, "GHCH", 10.0)
	for i in 5:
		_put("path_A" if i % 2 else "path_B", Vector3(0.2 * (i % 2), 0.01, 3.2 - i * 1.9), i * 90.0, 1.1)
		_put("path_B", Vector3(-3.8 + i * 1.9, 0.01, -2.4), 90.0 * i, 1.0)
	_put("shrine_candles", Vector3(0, 0, -4.6), 0, 1.3)
	_put("post_lantern", Vector3(-3.2, 0, -2.4), 90)
	_put("post_lantern", Vector3(3.2, 0, -2.4), -90)
	_put("city_bench", Vector3(3.0, 0, -4.4), -20, CITY)
	_put("bush", Vector3(-3.3, 0, -4.8), 0, CITY)
	_put("bush", Vector3(4.6, 0, -4.8), 0, CITY)
	_put("pumpkin_orange_jackolantern", Vector3(-2.6, 0, -4.2), 20, 0.7)


func _main_street() -> void:
	_ground(Color("6b6a60"))
	for i in 7:
		_put("road_straight_crossing" if i == 3 else "road_straight", Vector3((i - 3) * 10.0, -0.330, 1.2), 90, CITY)
	_houses(-8.5, "BGCAE")
	_houses(-18.0, "HFHDH", 10.0)
	_put("streetlight", Vector3(3.2, 0, -4.2), 0, CITY)
	_put("streetlight", Vector3(-6.2, 0, -4.2), 0, CITY)
	_put("firehydrant", Vector3(-2.7, 0, -4.4), 0, CITY)
	_put("trash_A", Vector3(1.9, 0, -4.6), 40, CITY)
	_put("car_taxi", Vector3(-4.8, 0.02, -1.9), 90, CITY)
	_put("car_hatchback", Vector3(6.4, 0.02, -1.9), 90, CITY)
	_put("trafficlight_A", Vector3(4.6, 0, -4.2), 0, CITY)


func _back_alley() -> void:
	_ground(Color("57544f"))
	_put("building_C_withoutBase", Vector3(-7.4, 0, -4.0), 90, CITY)
	_put("building_F_withoutBase", Vector3(7.4, 0, -4.0), -90, CITY)
	_put("building_H_withoutBase", Vector3(0, 0, -13.0), 0, CITY)
	_put("dumpster", Vector3(-2.7, 0, -3.2), 80, CITY)
	_put("trash_A", Vector3(-1.6, 0, -4.4), 20, CITY)
	_put("trash_B", Vector3(-1.3, 0, -3.6), 100, CITY)
	_put("trash_B", Vector3(2.6, 0, -4.9), 10, CITY)
	_put("box_A", Vector3(2.7, 0, -3.0), 25, CITY)
	_put("box_B", Vector3(3.2, 0, -4.2), -15, CITY)
	_put("box_A", Vector3(2.8, 1.1, -3.1), 60, CITY * 0.7)
	_put("streetlight", Vector3(-2.4, 0, -5.4), 0, CITY)


func _graveyard() -> void:
	_ground(Color("5c6244"))
	for i in 5:
		_put("fence_broken" if i == 1 else ("fence_gate" if i == 2 else "fence"), Vector3((i - 2) * 4.0, 0, -9.0))
	var stones := ["grave_A", "grave_B", "gravestone", "gravemarker_A", "grave_B", "gravestone", "grave_A", "gravemarker_A"]
	for i in stones.size():
		_put(stones[i], Vector3(-5.2 + (i % 4) * 3.5 + 0.5 * (i / 4), 0, -6.6 + 3.0 * (i / 4) * (1 if i % 4 in [0, 3] else 0.35)), _rng.randf_range(-9, 9))
	_put("tree_dead_large", Vector3(-4.6, 0, -7.4), 30, 1.3)
	_put("tree_dead_medium", Vector3(4.9, 0, -5.6), 200, 1.2)
	_put("post_lantern", Vector3(-3.0, 0, -2.0), 90)
	_put("skull_candle", Vector3(2.7, 0, -1.6), -20, 0.7)
	_put("crypt", Vector3(7.0, 0, -16.0), -20)
	_scatter(["tree_dead_medium", "tree_pine_yellow_large"], 12, Vector2(-20, 20), Vector2(-26, -14), Vector2(1, 1.5))


func _old_crypt() -> void:
	_ground(Color("4d5140"))
	_put("crypt", Vector3(0, 0, -9.2))
	for i in 4:
		_put("path_A", Vector3(0, 0.01, 2.6 - i * 2.0), i * 90.0, 1.1)
	for s in [-1, 1]:
		_put("pillar", Vector3(s * 3.1, 0, -3.8))
		_put("shrine_candles", Vector3(s * 3.4, 0, -1.6), 0, 0.9)
		_put("candle_triple", Vector3(s * 1.9, 0, -3.4), 40 * s)
		_put("fence", Vector3(s * 6.6, 0, -5.4))
		_put("tree_dead_large", Vector3(s * 5.8, 0, -8.6), 80 * s, 1.4)
	_put("coffin_decorated", Vector3(-3.0, 0, -5.8), 24)
	_put("skull", Vector3(1.6, 0, -2.6), -30, 0.5)
	_scatter(["tree_dead_medium", "tree_dead_small"], 12, Vector2(-20, 20), Vector2(-26, -14), Vector2(1.2, 1.8), 6.0)


func _pine_forest() -> void:
	_ground(Color("6a5a36"))
	var pines := ["tree_pine_orange_large", "tree_pine_orange_medium", "tree_pine_yellow_medium", "tree_pine_yellow_large", "tree_pine_orange_small"]
	_scatter(pines, 14, Vector2(-9, 9), Vector2(-11, -4), Vector2(0.8, 1.15), 3.2)
	_scatter(pines, 22, Vector2(-20, 20), Vector2(-28, -11), Vector2(1.0, 1.5), 1.0)
	for i in 5:
		_put("path_B", Vector3(sin(i * 0.9) * 0.8, 0.01, 3.0 - i * 2.1), i * 70.0, 1.0)
	_put("post_lantern", Vector3(3.0, 0, -1.8), -90)
	_put("tree_dead_small", Vector3(-3.2, 0, -1.6), 60)
	_put("pumpkin_yellow", Vector3(-2.7, 0, -2.6), 0, 0.8)


func _pumpkin_field() -> void:
	_ground(Color("74683a"))
	var pumpkins := ["pumpkin_orange", "pumpkin_yellow", "pumpkin_orange_small", "pumpkin_orange", "pumpkin_yellow_jackolantern"]
	for row in 6:
		for i in 7:
			if row < 2 and i in [2, 3, 4]:
				continue
			_put(pumpkins[_rng.randi() % 5], Vector3((i - 3) * 1.9 + _rng.randf() * 0.5, 0, -1.2 - row * 1.9), _rng.randf_range(-60, 60), _rng.randf_range(0.8, 1.4))
	_put("tree_dead_large_decorated", Vector3(-4.4, 0, -8.0), 20, 1.3)
	_put("post_skull", Vector3(3.2, 0, -2.2), -90)
	for i in 7:
		_put("fence" if i != 4 else "fence_broken", Vector3((i - 3) * 4.0, 0, -14.0))
	_scatter(["tree_pine_orange_large", "tree_pine_yellow_large"], 14, Vector2(-24, 24), Vector2(-28, -18), Vector2(1, 1.5))


func _hilltop() -> void:
	_slab(Vector3(0, -3.2, -30), Vector3(120, 1, 60), Color("5d6a46"))
	var hill := MeshInstance3D.new()
	var ball := SphereMesh.new()
	ball.radius = 17.0
	ball.height = 34.0
	ball.radial_segments = 28
	ball.rings = 16
	hill.mesh = ball
	hill.scale = Vector3(1, 0.42, 1)
	hill.position = Vector3(0, -7.18, 0)
	var m := StandardMaterial3D.new()
	m.albedo_color = Color("7b8049")
	m.roughness = 1.0
	m.specular_mode = BaseMaterial3D.SPECULAR_DISABLED
	hill.material_override = m
	root.add_child(hill)
	_put("tree_dead_large", Vector3(2.6, -0.4, -3.4), 160, 1.35)
	_put("city_bench", Vector3(-2.7, -0.35, -2.2), 25, CITY)
	_put("lantern_standing", Vector3(1.5, -0.1, -1.7), 0, 0.7)
	for i in 14:
		_put("tree_pine_orange_large" if i % 3 else "tree_pine_yellow_large", Vector3(_rng.randf_range(-24, 24), -2.7, _rng.randf_range(-34, -20)), _rng.randf() * 360, 1.1)
	for i in 6:
		_put("building_%s_withoutBase" % "ABCDEF"[i], Vector3(-15 + i * 6.0, -2.7, -38 - (i % 2) * 5), 0, 3.6)


func _lake_shore() -> void:
	_slab(Vector3(0, -0.5, 8.0), Vector3(60, 1, 24), Color("a08c5f"))
	var lake := MeshInstance3D.new()
	var plane := PlaneMesh.new()
	plane.size = Vector2(140, 60)
	lake.mesh = plane
	lake.position = Vector3(0, -0.22, -32)
	var m := StandardMaterial3D.new()
	m.albedo_color = Color("3f6670")
	m.roughness = 0.25
	m.metallic_specular = 0.6
	lake.material_override = m
	root.add_child(lake)
	_put("post_lantern", Vector3(-3.0, 0, -1.4), 90)
	_put("city_bench", Vector3(2.9, 0, -2.2), -30, CITY)
	_put("tree_dead_medium", Vector3(4.2, 0, -2.6), 70, 1.3)
	_put("tree_pine_yellow_small", Vector3(-5.0, 0, -2.4), 0, 1.2)
	_put("crate", Vector3(-2.4, 0, -3.0), 15, 0.6)
	_slab(Vector3(1.4, 0.02, -7.5), Vector3(1.8, 0.16, 8.0), Color("6d5138"))
	for i in 4:
		for s in [-0.8, 0.8]:
			_slab(Vector3(1.4 + s, -0.1, -4.6 - i * 2.2), Vector3(0.18, 1.0, 0.18), Color("553d2b"))
	for i in 18:
		_put("tree_pine_orange_large" if i % 2 else "tree_pine_yellow_large", Vector3(-26 + i * 3.1, -0.3, -32 - _rng.randf() * 6), _rng.randf() * 360, 1.3)


func _room(wall: Color, trim: Color, floor_color: Color) -> void:
	_slab(Vector3(0, -0.1, 0), Vector3(12, 0.2, 14), floor_color)
	for i in 12:
		_slab(Vector3(-5.5 + i, 0.004, 0), Vector3(0.05, 0.01, 14), floor_color.darkened(0.25))
	_slab(Vector3(0, 3.5, -4.6), Vector3(12, 7, 0.2), wall)
	_slab(Vector3(-4.6, 3.5, 0), Vector3(0.2, 7, 14), wall.darkened(0.08))
	_slab(Vector3(4.6, 3.5, 0), Vector3(0.2, 7, 14), wall.darkened(0.08))
	_slab(Vector3(0, 0.6, -4.46), Vector3(12, 1.2, 0.1), trim)
	_slab(Vector3(0, 1.25, -4.42), Vector3(12, 0.12, 0.16), trim.darkened(0.2))


func _window(at: Vector3) -> void:
	_slab(at, Vector3(1.9, 2.3, 0.12), Color("6d4630"))
	var glass := MeshInstance3D.new()
	var q := QuadMesh.new()
	q.size = Vector2(1.6, 2.0)
	glass.mesh = q
	var flat := StandardMaterial3D.new()
	flat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	flat.albedo_color = Color("7f8fb5")
	glass.material_override = flat
	glass.position = at + Vector3(0, 0, 0.08)
	root.add_child(glass)
	_slab(at + Vector3(0, 0, 0.1), Vector3(0.08, 2.0, 0.06), Color("6d4630"))
	_slab(at + Vector3(0, 0, 0.1), Vector3(1.6, 0.08, 0.06), Color("6d4630"))


func _living_room() -> void:
	_room(Color("7a4a42"), Color("5b3a2c"), Color("8a6242"))
	_put("rug_oval_A", Vector3(0, 0.01, 0.2), 0, 1.4)
	_put("couch_pillows", Vector3(-1.4, 0, -3.3), 0, 1.0)
	_put("armchair", Vector3(3.3, 0, -1.5), -60)
	_put("lamp_standing", Vector3(3.3, 0, -3.6))
	_put("shelf_B_large_decorated", Vector3(1.7, 3.1, -4.3))
	_put("pictureframe_large_A", Vector3(-1.9, 3.5, -4.4), 0, 1.3)
	_put("pictureframe_medium", Vector3(-0.5, 3.8, -4.4), 0, 1.2)
	_window(Vector3(3.2, 3.6, -4.45))
	_put("cabinet_small_decorated", Vector3(1.3, 0, -3.8))
	_put("cactus_medium_A", Vector3(-3.9, 0, -3.8))


func _bedroom() -> void:
	_room(Color("51617a"), Color("3b4358"), Color("7a5a42"))
	_put("bed_double_A", Vector3(1.5, 0, -2.9), 0, 1.05)
	_put("cabinet_small_decorated", Vector3(-1.2, 0, -3.8))
	_put("lamp_table", Vector3(-2.7, 1.05, -3.8), 0, 0.9)
	_put("cabinet_medium_decorated", Vector3(-3.0, 0, -3.9), 0, 0.9)
	_put("rug_rectangle_stripes_A", Vector3(-0.4, 0.01, 0.4), 0, 1.3)
	_window(Vector3(-2.2, 3.8, -4.45))
	_put("pictureframe_large_A", Vector3(1.4, 3.7, -4.4), 0, 1.3)
	_put("book_set", Vector3(3.6, 0, -0.9), -80)
	_put("chair_A", Vector3(-3.7, 0, -1.2), 60)


func _kitchen() -> void:
	_room(Color("b89a66"), Color("3f7a66"), Color("9a8468"))
	for x in 3:
		for z in 3:
			_put("floor_kitchen", Vector3((x - 1) * 4.0, -0.48, (z - 1) * 4.0 + 0.4), 0, 1.0)
	_put("fridge_A_decorated", Vector3(-3.4, 0, -3.3))
	_put("kitchencounter_sink", Vector3(-1.2, 0, -3.4))
	_put("stove_multi_decorated", Vector3(1.0, 0, -3.4))
	_put("kitchencounter_straight_A_decorated", Vector3(3.2, 0, -3.4))
	_window(Vector3(-1.2, 3.9, -4.45))
	_put("shelf_B_large_decorated", Vector3(2.4, 3.5, -4.3))
	_put("kitchentable_A", Vector3(3.4, 0, -0.6), 90)
	_put("pot_A_stew", Vector3(3.3, 1.0, -0.6), 0, 0.8)
	_put("crate_carrots", Vector3(-3.5, 0, -0.6), 80, 0.7)


func _diner() -> void:
	_room(Color("b0503c"), Color("e0c896"), Color("6d5a50"))
	for x in 3:
		for z in 3:
			_put("floor_kitchen", Vector3((x - 1) * 4.0, -0.48, (z - 1) * 4.0 + 0.4), 0, 1.0)
	_put("wall_orderwindow_decorated", Vector3(0, 0, -4.4))
	_put("table_round_A_decorated", Vector3(-3.0, 0, -2.5), 0, 0.85)
	_put("table_round_A_decorated", Vector3(3.0, 0, -2.5), 70, 0.85)
	_put("chair_B", Vector3(-3.4, 0, -0.6), 180)
	_put("chair_B", Vector3(3.4, 0, -0.6), 180)
	_put("menu", Vector3(-1.5, 0, -3.7), 0, 1.0)
	_put("pictureframe_medium", Vector3(3.2, 3.9, -4.4), 0, 1.4)
	_put("pictureframe_large_A", Vector3(-3.2, 3.8, -4.4), 0, 1.3)


func _classroom() -> void:
	_room(Color("a8a77c"), Color("5f6f5c"), Color("8a6a4a"))
	_slab(Vector3(0, 3.2, -4.45), Vector3(4.6, 2.3, 0.12), Color("6d4630"))
	_slab(Vector3(0, 3.2, -4.4), Vector3(4.3, 2.0, 0.12), Color("2f4a40"))
	for i in 3:
		_slab(Vector3(-1.2 + i * 0.25, 3.7 - i * 0.42, -4.33), Vector3(1.4 + i * 0.5, 0.05, 0.02), Color("d8dccb"))
	_slab(Vector3(0, 2.1, -4.3), Vector3(4.6, 0.1, 0.25), Color("6d4630"))
	for s in [-1, 1]:
		_put("table_medium", Vector3(s * 2.9, 0, -2.5), 0, 0.7)
		_put("chair_A", Vector3(s * 2.9, 0, -3.5), 0, 1.0)
		_put("book_set", Vector3(s * 3.0, 0.72, -2.5), 20 * s, 0.7)
	_window(Vector3(3.6, 3.4, -4.45))
	_put("cabinet_small_decorated", Vector3(-3.7, 0, -4.0))
	_put("cactus_medium_A", Vector3(3.9, 0, -3.9))


func _rooftop() -> void:
	_slab(Vector3(0, -0.5, -1), Vector3(13, 1, 13), Color("6e655c"))
	_slab(Vector3(0, 0.3, -7.2), Vector3(13, 0.8, 0.5), Color("8a5a44"))
	_slab(Vector3(-6.4, 0.3, -1), Vector3(0.5, 0.8, 13), Color("8a5a44"))
	_slab(Vector3(6.4, 0.3, -1), Vector3(0.5, 0.8, 13), Color("8a5a44"))
	_put("watertower", Vector3(-3.3, 0, -4.8), 20, CITY * 1.1)
	_slab(Vector3(3.6, 1.0, -4.8), Vector3(1.6, 2.0, 1.6), Color("94604a"))
	_slab(Vector3(3.6, 2.1, -4.8), Vector3(1.9, 0.25, 1.9), Color("5d4a42"))
	_put("lantern_standing", Vector3(2.4, 0, -1.9))
	_put("crate", Vector3(3.6, 0, -1.8), 20, 0.7)
	_put("cactus_medium_A", Vector3(-2.7, 0, -2.0))
	for i in 9:
		_put("building_%s_withoutBase" % "HGFEDCBHG"[i], Vector3(-28 + i * 7.0, -9.0 - (i % 3) * 1.5, -19 - (i % 2) * 7), 0, CITY)


# --- weather ----------------------------------------------------------------------------------

func _weather(kind: String) -> Node3D:
	if kind == "fog":
		return Node3D.new()
	var look: Dictionary = {
		"rain": {"n": 420, "size": Vector2(0.018, 0.55), "tint": Color(0.8, 0.88, 1.0, 0.5), "fall": Vector3(-1.0, -15.0, 0.0), "sway": 0.0},
		"snow": {"n": 320, "size": Vector2(0.075, 0.075), "tint": Color(1, 1, 1, 0.95), "fall": Vector3(-0.2, -1.3, 0.0), "sway": 0.35},
		"leaves": {"n": 70, "size": Vector2(0.2, 0.13), "tint": Color("c9682c"), "fall": Vector3(-0.8, -1.1, 0.2), "sway": 0.8},
		"fireflies": {"n": 60, "size": Vector2(0.07, 0.07), "tint": Color("ffe27a"), "fall": Vector3(0.1, 0.12, 0.0), "sway": 0.9},
	}[kind]
	var quad := QuadMesh.new()
	quad.size = look.size
	var many := MultiMesh.new()
	many.transform_format = MultiMesh.TRANSFORM_3D
	many.use_custom_data = true
	many.mesh = quad
	many.instance_count = look.n
	for i in look.n:
		many.set_instance_transform(i, Transform3D.IDENTITY)
		many.set_instance_custom_data(i, Color(_rng.randf(), _rng.randf(), _rng.randf(), _rng.randf()))
	var node := MultiMeshInstance3D.new()
	node.multimesh = many
	node.custom_aabb = AABB(Vector3(-10, -1, -12), Vector3(20, 12, 24))
	node.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	var m := ShaderMaterial.new()
	m.shader = preload("res://shaders/weather.gdshader")
	m.set_shader_parameter("tint", look.tint)
	m.set_shader_parameter("fall", look.fall)
	m.set_shader_parameter("sway", look.sway)
	m.set_shader_parameter("blink", 1.0 if kind == "fireflies" else 0.0)
	node.material_override = m
	node.name = "Weather"
	return node
