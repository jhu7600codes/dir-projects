extends Node
# draws avatars into little pictures, one at a time, and keeps them
var _cache := {}
var _queue: Array = []
var _busy := false

func put(r: TextureRect, outfit, close := true) -> void:
	var o := Avatar.outfit_of(outfit)
	var k := str(o) + str(close)
	if _cache.has(k): r.texture = _cache[k]; return
	_queue.append([weakref(r), o, close, k])
	if not _busy: _work()

func item(r: TextureRect, it: Dictionary) -> void:
	var o := Avatar.outfit_of(Api.me.get("outfit"))
	if it.kind == "tool": o["tool"] = it.name
	else: o[it.kind] = it.id
	var close: bool = not it.kind in ["body", "tool", "pants"]
	var k := str(o) + str(close)
	if _cache.has(k): r.texture = _cache[k]; return
	_queue.append([weakref(r), o, close, k])
	if not _busy: _work()

static func light(p: Node) -> void:
	var e := WorldEnvironment.new(); e.environment = Environment.new()
	e.environment.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR; e.environment.ambient_light_color = Color("#dfe3ee"); e.environment.ambient_light_energy = .62
	p.add_child(e)
	var l := DirectionalLight3D.new(); l.rotation = Vector3(-.75, 2.7, 0); l.light_energy = .75; p.add_child(l)

static func aim(c: Camera3D, close: bool) -> void:
	c.fov = 30
	var at := Vector3(0, 4.55, 0) if close else Vector3(0, 2.85, 0)
	c.look_at_from_position(at + Vector3(0, .5 if close else 1.4, -7.4 if close else -14.2), at)

func _work() -> void:
	_busy = true
	var vp := SubViewport.new()
	vp.size = Vector2i(320, 320); vp.transparent_bg = true; vp.own_world_3d = true; vp.msaa_3d = Viewport.MSAA_4X
	vp.render_target_update_mode = SubViewport.UPDATE_DISABLED
	add_child(vp); light(vp)
	var cam := Camera3D.new(); vp.add_child(cam)
	while not _queue.is_empty():
		var j: Array = _queue.pop_front()
		if j[0].get_ref() == null: continue
		if not _cache.has(j[3]):
			var a := Avatar.new(); vp.add_child(a); a.build(j[1]); a.rotation.y = -.45; a.set_tool(j[1].get("tool", "")); a.animate(1.0, "idle")
			aim(cam, j[2])
			vp.render_target_update_mode = SubViewport.UPDATE_ONCE
			await RenderingServer.frame_post_draw
			var im := vp.get_texture().get_image()
			a.queue_free()
			if im == null: continue
			im.generate_mipmaps()
			if _cache.size() > 150: _cache.clear()
			_cache[j[3]] = ImageTexture.create_from_image(im)
		var r = j[0].get_ref()
		if r: r.texture = _cache[j[3]]
	vp.queue_free(); _busy = false
