class_name Viewer
extends SubViewportContainer
# a live avatar you can spin with your finger
var av := Avatar.new()
func _init(outfit: Dictionary, tool := "") -> void:
	stretch = true
	var vp := SubViewport.new(); vp.own_world_3d = true; vp.transparent_bg = true; vp.msaa_3d = Viewport.MSAA_4X
	add_child(vp); Thumbs.light(vp)
	var c := Camera3D.new(); vp.add_child(c)
	c.fov = 30; c.transform = Transform3D(Basis.looking_at(Vector3(0, -1.4, 14.2)), Vector3(0, 4.35, -14.2))
	vp.add_child(av); av.physics_interpolation_mode = Node.PHYSICS_INTERPOLATION_MODE_OFF; av.build(outfit); av.set_tool(tool); av.rotation.y = -.45
	mouse_filter = Control.MOUSE_FILTER_STOP
func _gui_input(e: InputEvent) -> void:
	if e is InputEventMouseMotion and e.button_mask & MOUSE_BUTTON_MASK_LEFT: av.rotation.y += e.relative.x * .012
func _process(dt: float) -> void: av.animate(dt, "idle")
