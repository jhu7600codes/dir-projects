class_name Tris
extends Control
# the triangle background
var base := UI.BG
var amount := .11
var cell := 90.0
func _init(b := UI.BG, a := .11, c := 90.0) -> void:
	base = b; amount = a; cell = c
func _draw() -> void:
	draw_rect(Rect2(Vector2.ZERO, size), base)
	var r := RandomNumberGenerator.new()
	for y in ceili(size.y / cell):
		for x in ceili(size.x / cell):
			r.seed = hash(Vector2i(x, y))
			var a := Vector2(x, y) * cell
			var p := [a, a + Vector2(cell, 0), a + Vector2(0, cell), a + Vector2(cell, cell)]
			draw_colored_polygon([p[0], p[1], p[2]], Color(0, 0, 0, r.randf() * amount * .5))
			draw_colored_polygon([p[1], p[3], p[2]], Color(0, 0, 0, r.randf() * amount))
func _notification(w: int) -> void:
	if w == NOTIFICATION_RESIZED: queue_redraw()
