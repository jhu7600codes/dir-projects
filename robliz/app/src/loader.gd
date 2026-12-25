class_name Loader
extends Control
signal cancel
var ring := Control.new()
var a := UI.label("", 38, Color.WHITE, 300)
var b := UI.label("", 25, Color.WHITE, 300)
var c := UI.label("", 17, Color.WHITE, 600)
var t := 0.0
func _ready() -> void:
	theme = UI.theme(); z_index = 30; mouse_filter = MOUSE_FILTER_STOP; add_child(UI.full(Tris.new(Color("#2b2b2b"), .38, 52)))
	var v := UI.v(0); v.add_child(a); v.add_child(b); add_child(v); v.set_anchors_and_offsets_preset(PRESET_BOTTOM_LEFT); v.offset_left = 28; v.offset_top = -108; v.grow_vertical = GROW_DIRECTION_END
	add_child(c); c.set_anchors_and_offsets_preset(PRESET_CENTER_BOTTOM); c.grow_horizontal = GROW_DIRECTION_BOTH; c.offset_top = -110; c.offset_bottom = -86
	var x := UI.icon_button("x", func(): cancel.emit(), 30, Color.WHITE, 14); add_child(x); x.set_anchors_and_offsets_preset(PRESET_TOP_RIGHT); x.grow_horizontal = GROW_DIRECTION_BEGIN; x.offset_right = -2
	add_child(ring); ring.set_anchors_and_offsets_preset(PRESET_BOTTOM_RIGHT); ring.offset_left = -50; ring.offset_top = -50; ring.mouse_filter = MOUSE_FILTER_IGNORE
	ring.draw.connect(func(): for i in 48: var k := i / 48.0; ring.draw_arc(Vector2.ZERO, 37, t * 4 + k * TAU, t * 4 + (k + 1.3 / 48) * TAU, 3, UI.BAR.lerp(UI.ACC, k) * Color(1, 1, 1, k), 9, true))
	var l := UI.label("Loading..", 12, Color.WHITE); ring.add_child(l); l.position = Vector2(-24, -8)
func show_place(n: String) -> void: a.text = n; b.text = "By Robliz"; c.text = "Joining server"
func _process(dt: float) -> void: t += dt; ring.queue_redraw()
