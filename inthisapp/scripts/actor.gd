class_name Actor
extends Node3D
## one low poly person: a kaykit body, one shared animation file per skeleton type, a costume
## colour, maybe something in the hand, and a little ink bubble for the feeling.
## it only moves in advance(), never by itself, so a video always comes out the same.

const PUPPET := preload("res://shaders/puppet.gdshader")
const BLEND := 0.22

static var _libraries := {}
static var _materials := {}

var data: Dictionary
## outside people can run far away, inside there is a wall
var indoors := false
var height := 2.4
var _anim: AnimationPlayer
var _skeleton: Skeleton3D
var _head := -1
var _bubble: Sprite3D
var _home: Vector3
var _yaw := 0.0
var _size := 1.0
var _steps: Array = []
var _step := -1
var _t := 0.0


static func library(skeleton: bool) -> AnimationLibrary:
	var file := "anims_skeleton" if skeleton else "anims_human"
	if not _libraries.has(file):
		var scene: Node = load("res://assets/characters/%s.glb" % file).instantiate()
		var player: AnimationPlayer = scene.find_child("AnimationPlayer", true, false)
		var lib: AnimationLibrary = player.get_animation_library("").duplicate(true)
		for n in lib.get_animation_list():
			var still := n in ["Death_A", "Lie_Down", "Sit_Floor_Down"]
			lib.get_animation(n).loop_mode = Animation.LOOP_NONE if still else Animation.LOOP_LINEAR
		scene.free()
		_libraries[file] = lib
	return _libraries[file]


static func _texture(model: String) -> Texture2D:
	var file := "skeleton" if model.begins_with("skeleton") else model.trim_suffix("_hooded")
	return load("res://assets/characters/%s_texture.png" % file)


static func _material(id: String, look: Dictionary, costume: bool) -> ShaderMaterial:
	var key := "%s/%s" % [id, costume]
	if not _materials.has(key):
		var m := ShaderMaterial.new()
		m.shader = PUPPET
		m.set_shader_parameter("skin", _texture(look.model if costume else look.get("head", look.model)))
		if costume:
			m.set_shader_parameter("hue", look.get("hue", 0.0))
			m.set_shader_parameter("sat", look.get("sat", 1.0))
			m.set_shader_parameter("val", look.get("val", 1.0))
		elif look.has("hair"):
			m.set_shader_parameter("hair", look.hair)
			m.set_shader_parameter("dyed", 1.0)
			if look.get("head", "") == "knight":
				m.set_shader_parameter("hair_column", Vector2(0.125, 0.25))
		_materials[key] = m
	return _materials[key]


func setup(character: Dictionary, has_company: bool) -> void:
	data = character
	var look: Dictionary = Catalog.CHARACTERS[data.model]
	var is_bones: bool = look.model.begins_with("skeleton")
	var body: Node3D = load("res://assets/characters/%s.glb" % look.model).instantiate()
	add_child(body)
	_skeleton = body.find_child("Skeleton3D", true, false)
	_head = _skeleton.find_bone("head")
	for mesh: MeshInstance3D in body.find_children("*", "MeshInstance3D", true, false):
		var part := String(mesh.name)
		if look.has("head") and part.ends_with("_Head"):
			mesh.visible = false
			continue
		for hidden: String in look.get("hide", []):
			if part.ends_with(hidden):
				mesh.visible = false
		var costume := not (part.ends_with("_Head") or part.ends_with("Eyes") or part.ends_with("Jaw") or part.ends_with("Skull"))
		mesh.material_override = _material(data.model, look, costume)
	if look.has("head"):
		_swap_head(look)
	_anim = AnimationPlayer.new()
	body.add_child(_anim)
	_anim.root_node = _anim.get_path_to(body)
	_anim.add_animation_library("", library(is_bones))
	_anim.callback_mode_process = AnimationMixer.ANIMATION_CALLBACK_MODE_PROCESS_MANUAL
	_size = look.get("scale", 1.0)
	scale = Vector3.ONE * _size
	height = 2.45 * _size
	_home = Catalog.PLACES[data.position]
	position = _home
	if has_company:
		_yaw = -signf(_home.x) * 0.55
	_hold(data.prop)
	_feel(data.emotion)
	_steps = _script(data.action, is_bones)
	_enter(0)
	_anim.advance(0)


## all human models have the same skeleton, so a head fits on every body
func _swap_head(look: Dictionary) -> void:
	var other: Node = load("res://assets/characters/%s.glb" % look.head).instantiate()
	var head: MeshInstance3D = other.find_children("*_Head", "MeshInstance3D", true, false)[0]
	head.owner = null
	head.get_parent().remove_child(head)
	_skeleton.add_child(head)
	head.skeleton = NodePath("..")
	head.material_override = _material(data.model, look, false)
	other.free()


func _hold(prop: String) -> void:
	if prop == "none":
		return
	var hand := BoneAttachment3D.new()
	hand.bone_name = "handslot.r"
	_skeleton.add_child(hand)
	if prop == "phone":
		hand.add_child(_phone())
		return
	var p: Array = Catalog.PROP_FILES[prop]
	var thing: Node3D = load("res://assets/props/%s.gltf" % p[0]).instantiate()
	hand.add_child(thing)
	thing.position = p[1]
	thing.rotation_degrees = p[2]
	thing.scale = Vector3.ONE * p[3]


static func _phone() -> Node3D:
	var phone := MeshInstance3D.new()
	var box := BoxMesh.new()
	box.size = Vector3(0.24, 0.42, 0.05)
	phone.mesh = box
	var dark := StandardMaterial3D.new()
	dark.albedo_color = Color("22222a")
	phone.material_override = dark
	phone.position = Vector3(0, 0.12, 0)
	var glass := MeshInstance3D.new()
	var screen := BoxMesh.new()
	screen.size = Vector3(0.2, 0.36, 0.06)
	glass.mesh = screen
	var light := StandardMaterial3D.new()
	light.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	light.albedo_color = Color("bfe3ea")
	glass.material_override = light
	phone.add_child(glass)
	return phone


func _feel(emotion: String) -> void:
	if emotion == "neutral":
		return
	_bubble = Sprite3D.new()
	_bubble.texture = load("res://assets/art/feel_%s.png" % emotion)
	_bubble.billboard = BaseMaterial3D.BILLBOARD_ENABLED
	_bubble.pixel_size = 0.0072 / _size
	_bubble.shaded = false
	_bubble.no_depth_test = true
	_bubble.render_priority = 5
	add_child(_bubble)


## an action is a list of steps: animation, seconds (0 = until the scene ends), where to go, speed
func _script(action: String, is_bones: bool) -> Array:
	var side := -1.0 if _home.x <= 0.1 else 1.0
	var off := Vector3(side * 4.2, 0, _home.z)
	var rest := {"a": "Idle"}
	match action:
		"walk_in":
			return [{"a": "Walking_A", "s": 2.4, "from": off, "to": _home}, rest]
		"run_in":
			return [{"a": "Running_A", "s": 1.1, "from": off, "to": _home}, rest]
		"walk_away":
			return [{"a": "Idle", "s": 0.9}, {"a": "Walking_A", "s": 3.4, "from": _home, "to": _home + Vector3(side * 0.6, 0, -6.0)}, {"a": "Idle", "gone": true}]
		"run_away":
			return [{"a": "Idle", "s": 0.7}, {"a": "Running_A", "s": 1.5, "from": _home, "to": off + Vector3(side, 0, 0)} if indoors else {"a": "Running_A", "s": 4.5, "from": _home, "to": _home + Vector3(side * 2.6, 0, -15.0)}, {"a": "Idle", "gone": true}]
		"sneak":
			return [{"a": "Walking_C", "s": 4.5, "speed": 0.6, "from": _home + Vector3(side * 2.2, 0, 0), "to": _home}, rest]
		"step_back":
			return [{"a": "Idle", "s": 0.8}, {"a": "Walking_Backwards", "s": 1.4, "from": _home, "to": _home + Vector3(0, 0, -1.3), "ahead": true}, {"a": "Idle", "from": _home + Vector3(0, 0, -1.3)}]
		"talk":
			return [{"a": "Interact", "s": 1.1, "speed": 0.8}, {"a": "Idle", "s": 0.8}, {"a": "Use_Item", "s": 1.2, "speed": 0.8}, {"a": "Idle", "s": 0.9, "again": true}]
		"argue":
			return [{"a": "Unarmed_Melee_Attack_Punch_A", "s": 0.9, "speed": 0.8}, {"a": "Interact", "s": 0.8}, {"a": "Unarmed_Idle", "s": 0.5, "again": true}]
		"cheer":
			return [{"a": "Cheer"}]
		"dance":
			return [{"a": "Cheer", "s": 1.0}, {"a": "Dodge_Backward", "s": 0.4}, {"a": "Jump_Full_Short", "s": 0.8}, {"a": "Cheer", "s": 0.7, "spin": 1.0, "again": true}]
		"jump":
			return [{"a": "Jump_Full_Short", "s": 1.2}, {"a": "Idle", "s": 0.7, "again": true}]
		"sit", "hide":
			var down := {"a": "Sit_Floor_Down", "s": 1.0}
			return [{"a": "Idle", "s": 0.5}, down, {"a": "Sit_Floor_Idle"}]
		"sleep":
			return [{"a": "Lie_Idle"}]
		"wake_up":
			return [{"a": "Lie_Idle", "s": 1.4}, {"a": "Lie_StandUp", "s": 1.9}, rest]
		"rise":
			if is_bones:
				return [{"a": "Skeletons_Awaken_Floor", "s": 2.4}, rest]
			return [{"a": "Lie_StandUp", "s": 2.2, "from": _home + Vector3(0, -1.6, 0), "to": _home, "ahead": true}, rest]
		"fall":
			return [{"a": "Idle", "s": 1.0}, {"a": "Death_A"}]
		"shake":
			return [{"a": "Block", "s": 0.3}, {"a": "Blocking", "shake": 0.03}]
		"pick_up":
			return [{"a": "Idle", "s": 0.6}, {"a": "PickUp", "s": 1.3}, {"a": "Idle", "s": 2.2, "again": true}]
		"throw":
			return [{"a": "Idle", "s": 0.7}, {"a": "Throw", "s": 1.3}, {"a": "Idle", "s": 1.8, "again": true}]
		"use_item":
			return [{"a": "Use_Item", "s": 1.6, "speed": 0.8}, {"a": "Interact", "s": 1.3}, {"a": "Idle", "s": 1.0, "again": true}]
		"cast":
			return [{"a": "Spellcast_Raise", "s": 1.6}, {"a": "Spellcasting"}]
		"vanish":
			return [{"a": "Idle", "s": 1.6}, {"a": "Hit_A", "s": 0.5, "size": [1.0, 0.0], "spin": 6.0}, {"a": "Idle", "gone": true}]
		"appear":
			return [{"a": "Idle", "s": 0.7, "gone": true}, {"a": "Idle", "s": 0.45, "size": [0.0, 1.0], "spin": 6.0}, rest]
		"grow":
			return [{"a": "Idle", "s": 0.9}, {"a": "Cheer", "s": 2.6, "size": [1.0, 2.1]}, {"a": "Idle", "size": [2.1, 2.1]}]
		"shrink":
			return [{"a": "Idle", "s": 0.9}, {"a": "Hit_B", "s": 1.8, "speed": 0.6, "size": [1.0, 0.35]}, {"a": "Idle", "size": [0.35, 0.35]}]
		"float":
			return [{"a": "Idle", "s": 0.6}, {"a": "Jump_Full_Long", "float": 1.7, "speed": 0.25}]
		"spin":
			return [{"a": "Cheer", "spin": 5.0}]
	if is_bones and data.emotion in ["proud", "angry"]:
		return [{"a": "Taunt", "s": 2.0}, {"a": "Idle", "s": 1.5, "again": true}]
	return [rest]


func _enter(i: int) -> void:
	_step = i
	_t = 0.0
	var s: Dictionary = _steps[i]
	_anim.play(s.a, BLEND if i > 0 else 0.0, s.get("speed", 1.0))
	if i == 0 and s.a in ["Idle", "Cheer", "Walking_A", "Sit_Floor_Idle"]:
		# two people doing the same thing should not move in step
		_anim.seek(fmod(absf(_home.x * 1.37 + _home.z * 0.71), _anim.current_animation_length), true)


func advance(dt: float, now: float) -> void:
	_t += dt
	var s: Dictionary = _steps[_step]
	if s.has("s") and _t >= s.s:
		var spare: float = _t - s.s
		_enter(0 if s.get("again", false) else mini(_step + 1, _steps.size() - 1))
		_t = spare
		s = _steps[_step]
	var part := clampf(_t / s.get("s", 2.0), 0.0, 1.0)
	var at: Vector3 = s.get("from", _home)
	var yaw := _yaw
	if s.has("to"):
		var way: Vector3 = s.to - at
		at = at.lerp(s.to, part)
		if not s.get("ahead", false):
			yaw = atan2(way.x, way.z)
	if s.has("float"):
		at.y += (1.0 - exp(-_t * 0.9)) * s.float + sin(now * 1.7) * 0.12
	if s.has("shake") or data.emotion == "scared" and not s.has("to"):
		at.x += sin(now * 47.0) * s.get("shake", 0.012)
	position = at
	rotation.y = lerp_angle(rotation.y, yaw, 1.0 - exp(-dt * 9.0)) if now > dt else yaw
	if s.has("spin"):
		rotation.y = yaw + _t * s.spin
	var size: float = _size
	if s.has("size"):
		size *= maxf(0.001, lerpf(s.size[0], s.size[1], smoothstep(0.0, 1.0, part)))
	scale = Vector3.ONE * size
	visible = not s.get("gone", false)
	_anim.advance(dt)
	_tilt_head(now)
	if _bubble:
		var pop := clampf((now - 0.5) / 0.25, 0.0, 1.0)
		pop = pop * (1.0 + 0.35 * sin(pop * PI))
		_bubble.scale = Vector3.ONE * maxf(0.001, pop)
		var low := _skeleton.get_bone_global_pose(_head).origin
		_bubble.position = low + Vector3(0.0, 1.55 / _size + sin(now * 2.2) * 0.04, 0.0)


func _tilt_head(now: float) -> void:
	var tilt := Vector3.ZERO
	match data.emotion:
		"sad": tilt.x = 0.42
		"sleepy": tilt = Vector3(0.3 + sin(now * 1.1) * 0.14, 0, 0.12)
		"proud": tilt.x = -0.24
		"confused": tilt.z = 0.3
		"suspicious": tilt = Vector3(0.1, sin(now * 1.3) * 0.5, 0.0)
		"happy", "in_love": tilt.z = sin(now * 2.6) * 0.13
		"angry": tilt.x = 0.16
		"surprised": tilt.x = -0.16
		_: return
	var pose := _skeleton.get_bone_pose_rotation(_head)
	_skeleton.set_bone_pose_rotation(_head, pose * Quaternion.from_euler(tilt))


## where a close up should look
func face() -> Vector3:
	return _home + Vector3(0, height * 0.66, 0)
