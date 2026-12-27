extends Node
## the music must never read behind its last sample when it starts again


func _ready() -> void:
	var bad := 0
	for mood: String in Catalog.MOODS:
		var song := Store.music(mood)
		var over := _reads_behind(song)
		song.loop_end += 1  # the old mistake, to be sure that this check would notice it
		var old := _reads_behind(song)
		print("%s: %s, one more: %s" % [mood, "reads behind the end" if over else "ok", "reads behind the end" if old else "ok"])
		bad += int(over or not old)
	print("%d songs, %d bad" % [Catalog.MOODS.size(), bad])
	get_tree().quit(1 if bad else 0)


## puts a very loud sample behind the song and listens for it
func _reads_behind(song: AudioStreamWAV) -> bool:
	var test: AudioStreamWAV = song.duplicate()
	var data := song.data
	for i in data.size() / 2:
		data.encode_s16(i * 2, 0)
	data.append_array([0, 0])
	data.encode_s16(data.size() - 2, 32000)
	test.data = data
	var play := test.instantiate_playback()
	play.start((song.loop_end - 2000) / float(song.mix_rate))
	for i in 20:
		for f in play.mix_audio(1.0, 1024):
			if absf(f.x) > 0.05:
				return true
	return false
