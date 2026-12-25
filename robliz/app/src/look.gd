class_name GameLook
# sky, light and fog of every map
static func make() -> Array:
	var sun := DirectionalLight3D.new(); var e := WorldEnvironment.new(); e.environment = Environment.new()
	var sky := PanoramaSkyMaterial.new(); sky.panorama = load("res://assets/sky.jpg")
	var s := Sky.new(); s.sky_material = sky; s.radiance_size = Sky.RADIANCE_SIZE_32
	var n := e.environment
	n.background_mode = Environment.BG_SKY; n.sky = s
	n.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR; n.ambient_light_color = Color("#cdd6e4"); n.ambient_light_energy = .46
	n.reflected_light_source = Environment.REFLECTION_SOURCE_DISABLED
	n.fog_enabled = true; n.fog_mode = Environment.FOG_MODE_DEPTH; n.fog_light_color = Color("#c8e2ec"); n.fog_depth_begin = 110; n.fog_depth_end = 320; n.fog_density = .55; n.fog_sky_affect = 0
	sun.rotation = Vector3(-.95, .55, 0); sun.light_color = Color("#fff4e2"); sun.light_energy = .46; sun.shadow_bias = .06; sun.shadow_normal_bias = 1.5; sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL; sun.directional_shadow_max_distance = 75
	return [e, sun]
