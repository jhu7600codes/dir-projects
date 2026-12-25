extends Node
# offline pictures of characters and maps, no account needed. OUT is the folder
func _ready() -> void:
	Api.items = {"hair_black": {"kind": "hair", "color": "#17171b"}, "shirt_blue": {"kind": "shirt", "color": "#7fa9d6"}, "pants_dark": {"kind": "pants", "color": "#2b3040"}, "pants_green": {"kind": "pants", "color": "#4f9a3e"}, "body_smooth": {"kind": "body"}, "body_blocky": {"kind": "body"}, "shirt_red": {"kind": "shirt", "color": "#c4372e"}}
	var white := {"head": "#eceef1", "arm_l": "#eceef1", "arm_r": "#eceef1", "leg_l": "#eceef1", "leg_r": "#eceef1", "torso": "#eceef1"}
	var fit := white.duplicate(); fit.merge({"hair": "hair_black", "shirt": "shirt_blue", "pants": "pants_dark", "body": "body_smooth"})
	var fit2 := fit.duplicate(); fit2.body = "body_blocky"
	var bare := white.duplicate(); bare.merge({"hair": "hair_black", "shirt": "", "pants": "", "body": "body_smooth"}); var bare2 := bare.duplicate(); bare2.body = "body_blocky"
	var noob := {"shirt": "", "pants": "", "hair": ""}
	var vp := SubViewport.new(); vp.size = Vector2i(1800, 760); vp.msaa_3d = Viewport.MSAA_4X; vp.own_world_3d = true; add_child(vp); Thumbs.light(vp)
	vp.render_target_update_mode = SubViewport.UPDATE_ALWAYS; var i := 0
	for o in [fit, fit2, noob, bare, bare2, fit]:
		var a := Avatar.new(); vp.add_child(a); a.build(o); a.position.x = 11.5 - i * 4.6; a.rotation.y = -.45 if i < 5 else 2.6; i += 1
	var c := Camera3D.new(); vp.add_child(c); c.fov = 30; c.look_at_from_position(Vector3(0, 4.2, -21), Vector3(0, 2.9, 0))
	await get_tree().create_timer(.6).timeout; vp.get_texture().get_image().save_png(OS.get_environment("OUT") + "/lk-people.png"); vp.queue_free()
	var shots := {"battle": [[Vector3(34, 20.2, 34), .0, .75, -.12, 13.0], [Vector3(0, .2, 60), .25, .25, -.16, 13.0], [Vector3(14, .2, -10), 2.2, -.9, -.1, 13.0]], "town": [[Vector3(3, .3, 18), 2.9, .1, -.18, 13.0], [Vector3(-10, .3, -30), 0.0, .9, -.1, 13.0]], "obby": [[Vector3(0, .3, 0), .0, .2, -.2, 13.0]]}
	for k in shots:
		var g := Node3D.new(); add_child(g); var w := World.new(); g.add_child(w); w.build(k); var e := GameLook.make(); g.add_child(e[0]); g.add_child(e[1]); e[1].shadow_enabled = true
		RenderingServer.directional_shadow_atlas_set_size(4096, true); get_viewport().msaa_3d = Viewport.MSAA_4X
		var a := Avatar.new(); g.add_child(a); a.build(fit); var cam := Camera3D.new(); cam.fov = 70; g.add_child(cam); cam.make_current(); var n := 0
		for s in shots[k]:
			a.position = s[0]; a.rotation.y = s[1]; var b := Basis.from_euler(Vector3(s[3], s[2], 0)); cam.transform = Transform3D(b, s[0] + Vector3(0, 4.4, 0) + b.z * s[4])
			await get_tree().create_timer(.5).timeout; get_viewport().get_texture().get_image().save_png(OS.get_environment("OUT") + "/lk-%s%d.png" % [k, n]); n += 1
		g.queue_free(); await get_tree().process_frame
	print("DONE"); get_tree().quit()
