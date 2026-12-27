class_name Exporter
## turns the stage into an mp4: steps the story by exactly one frame, hands the picture to the
## encoder, repeats. slower or faster phones make the same video.

signal progress(part: float)

const FPS := 30
var cancelled := false


## the sound of the whole video, as a list the android mixer understands
static func clips(stage: Stage, voices: Array, music: float) -> Array:
	var out: Array = []
	if music > 0.0:
		out.append({"path": Store.sound_file("music_" + stage.story.mood), "start_ms": 0, "gain": music * 0.75, "loop": true, "fade_ms": 1800})
	for p: Dictionary in stage.parts:
		var start := int(p.start * 1000.0)
		if p.start > 0.0 and not p.cut:
			out.append({"path": Store.sound_file("page"), "start_ms": maxi(0, start - 130), "gain": 0.3})
		if voices[p.scene].seconds > 0.0:
			out.append({"path": voices[p.scene].path, "start_ms": start + int(Stage.LEAD * 1000.0), "gain": 1.0})
	return out


## "" when the last frame went in; the file is ready when Phone.export_done arrives
func run(stage: Stage, voices: Array) -> String:
	var wide := 1080 if Store.settings.size == "1080" else 720
	var tall := wide * 16 / 9
	var old_size := stage.size
	stage.size = Vector2i(wide, tall)
	stage.scaling_3d_scale = 1.0
	stage.filming = true
	stage.go_to(0)
	var problem := await _film(stage, voices, wide, tall)
	stage.size = old_size
	stage.filming = false
	Diary.doing("video" if problem.is_empty() else "", "sewing the file together")
	return problem


func _film(stage: Stage, voices: Array, wide: int, tall: int) -> String:
	var press := Phone.press
	var sound := JSON.stringify(clips(stage, voices, Store.settings.music))
	var frames := int(stage.total * FPS)
	var problem: String = press.exportBegin(wide, tall, FPS, int(frames * 1000.0 / FPS), sound)
	if not problem.is_empty():
		return problem
	var shares: bool = press.exportTakesTextures() and Store.settings.film_way != "careful"
	var picture := RenderingServer.viewport_get_texture(stage.get_viewport_rid())
	# the first picture after a size change is thrown away, it can still be the old one
	for warm in 2:
		stage.render_target_update_mode = SubViewport.UPDATE_ONCE
		await RenderingServer.frame_post_draw
	for f in frames:
		if cancelled:
			press.exportCancel()
			return "stopped"
		stage.render_target_update_mode = SubViewport.UPDATE_ONCE
		await RenderingServer.frame_post_draw
		if shares:
			problem = press.exportTexture(RenderingServer.texture_get_native_handle(picture), f)
		else:
			var image := stage.get_texture().get_image()
			image.convert(Image.FORMAT_RGBA8)
			problem = press.exportPixels(image.get_data(), f)
		if not problem.is_empty():
			return problem
		stage.advance(1.0 / FPS)
		if f % 6 == 0:
			progress.emit(float(f) / frames)
	press.exportFinish(stage.story.title)
	progress.emit(1.0)
	return ""
