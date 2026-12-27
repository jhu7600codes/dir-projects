class_name Catalog
## every id a story may use. the validator, the editor, the offline teller and the llm prompt all
## read these lists, so adding something here adds it everywhere.

## "head" puts the head of another model on the body: the mage has long hair in a ponytail, the knight
## has short hair. "hair" dyes it
const CHARACTERS := {
	"boy": {"label": "boy", "model": "mage", "head": "knight", "hue": 0.62, "hide": ["Hat", "Cape"], "scale": 0.86, "hair": Color("3a2a22")},
	"girl": {"label": "girl", "model": "rogue", "hue": 0.55, "hide": ["Cape"], "scale": 0.86, "hair": Color("4a2c22")},
	"girl_b": {"label": "other girl", "model": "rogue", "hue": 0.1, "hide": ["Cape"], "scale": 0.86, "hair": Color("d9a857")},
	"friend": {"label": "friend", "model": "rogue", "head": "knight", "hue": 0.3, "hide": ["Cape"], "scale": 0.84},
	"mom": {"label": "mom", "model": "rogue", "hue": 0.72, "hide": ["Cape"], "scale": 1.02, "hair": Color("2b2426")},
	"dad": {"label": "dad", "model": "mage", "head": "knight", "hue": 0.12, "hide": ["Hat", "Cape"], "scale": 1.08, "hair": Color("2a2220")},
	"aunt": {"label": "somebody's mom", "model": "rogue", "hue": 0.3, "hide": ["Cape"], "scale": 1.0, "hair": Color("6b3a2a")},
	"uncle": {"label": "somebody's dad", "model": "barbarian", "hue": 0.2, "hide": ["Hat", "Cape"], "scale": 1.04},
	"teacher": {"label": "teacher", "model": "rogue", "hue": 0.85, "hide": ["Cape"], "scale": 1.04, "hair": Color("8d8a88")},
	"wizard": {"label": "old wizard", "model": "mage"},
	"witch": {"label": "green witch", "model": "mage", "hue": 0.55, "scale": 0.95},
	"professor": {"label": "professor", "model": "mage", "head": "knight", "hair": Color("9a9894"), "hue": 0.3, "hide": ["Hat", "Cape"], "scale": 0.97},
	"knight": {"label": "tin knight", "model": "knight"},
	"captain": {"label": "captain", "model": "knight", "hue": 0.45, "hide": ["Helmet"]},
	"mayor": {"label": "the mayor", "model": "knight", "hue": 0.78, "hide": ["Helmet"], "scale": 1.05},
	"woodcutter": {"label": "woodcutter", "model": "barbarian"},
	"baker": {"label": "baker", "model": "barbarian", "hue": 0.5, "hide": ["Hat", "Cape"], "scale": 0.96},
	"traveller": {"label": "traveller", "model": "rogue"},
	"neighbour": {"label": "neighbour", "model": "rogue", "hue": 0.62, "hide": ["Cape"]},
	"child": {"label": "small child", "model": "rogue", "hue": 0.85, "hide": ["Cape"], "scale": 0.68},
	"thief": {"label": "hooded thief", "model": "rogue_hooded"},
	"stranger": {"label": "the stranger", "model": "rogue_hooded", "hue": 0.5, "sat": 0.35, "val": 0.55, "scale": 1.1},
	"skeleton": {"label": "skeleton", "model": "skeleton_minion"},
	"skeleton_wizard": {"label": "skeleton wizard", "model": "skeleton_mage"},
	"skeleton_thief": {"label": "hooded skeleton", "model": "skeleton_rogue"},
	"skeleton_king": {"label": "skeleton warrior", "model": "skeleton_warrior", "scale": 1.1},
}

const LOCATIONS := {
	"town_square": "town square", "main_street": "main street", "back_alley": "back alley",
	"graveyard": "graveyard", "old_crypt": "old crypt", "pine_forest": "pine forest",
	"pumpkin_field": "pumpkin field", "hilltop": "hilltop", "lake_shore": "lake shore",
	"living_room": "living room", "bedroom": "bedroom", "kitchen": "kitchen", "diner": "diner",
	"rooftop": "rooftop", "classroom": "classroom",
}
const INDOORS := ["living_room", "bedroom", "kitchen", "diner", "classroom"]

const TIMES := {"dawn": "dawn", "day": "day", "dusk": "dusk", "night": "night"}
const WEATHERS := {
	"none": "clear", "rain": "rain", "snow": "snow", "leaves": "falling leaves",
	"fog": "fog", "fireflies": "fireflies",
}

const POSITIONS := {
	"left": "left", "center": "middle", "right": "right",
	"back_left": "back left", "back_right": "back right", "far": "far away",
}
const PLACES := {
	"left": Vector3(-1.1, 0, 0.0), "center": Vector3(0, 0, 0.5), "right": Vector3(1.1, 0, 0.0),
	"back_left": Vector3(-0.75, 0, -2.0), "back_right": Vector3(0.75, 0, -2.0), "far": Vector3(0, 0, -2.6),
}

const ACTIONS := {
	"idle": "stand", "talk": "talk", "argue": "argue", "walk_in": "walk in", "walk_away": "walk away",
	"run_in": "run in", "run_away": "run away", "sneak": "sneak", "step_back": "step back",
	"cheer": "cheer", "dance": "dance", "jump": "jump", "sit": "sit down", "sleep": "sleep",
	"wake_up": "wake up", "fall": "fall over", "shake": "tremble", "hide": "duck and hide",
	"pick_up": "pick something up", "throw": "throw", "use_item": "use something", "cast": "do magic",
	"rise": "rise from the ground", "vanish": "vanish", "appear": "appear", "grow": "grow",
	"shrink": "shrink", "float": "float", "spin": "spin",
}

const EMOTIONS := {
	"neutral": "nothing", "happy": "happy", "sad": "sad", "scared": "scared", "angry": "angry",
	"surprised": "surprised", "confused": "confused", "in_love": "in love", "proud": "proud",
	"suspicious": "suspicious", "sleepy": "sleepy",
}

const PROPS := {
	"none": "empty hands", "lantern": "lantern", "book": "book", "open_book": "open book",
	"staff": "staff", "wand": "wand", "sword": "sword", "axe": "axe", "mug": "mug",
	"candle": "candle", "skull": "skull", "bone": "bone", "pumpkin": "pumpkin",
	"carrot": "carrot", "cheese": "cheese", "burger": "burger", "picture": "picture", "phone": "phone",
}
## "phone" is not a file, actor.gd builds it
## file, offset in the hand, rotation in degrees, scale
const PROP_FILES := {
	"lantern": ["lantern_hanging", Vector3(0, -0.9, 0), Vector3.ZERO, 0.65],
	"book": ["spellbook_closed", Vector3(0, 0.1, 0), Vector3.ZERO, 1.0],
	"open_book": ["spellbook_open", Vector3(0, 0.1, 0), Vector3.ZERO, 1.0],
	"staff": ["staff", Vector3.ZERO, Vector3.ZERO, 1.0],
	"wand": ["wand", Vector3.ZERO, Vector3.ZERO, 1.0],
	"sword": ["sword_1handed", Vector3.ZERO, Vector3.ZERO, 1.0],
	"axe": ["axe_1handed", Vector3.ZERO, Vector3.ZERO, 1.0],
	"mug": ["mug_full", Vector3.ZERO, Vector3.ZERO, 1.0],
	"candle": ["candle", Vector3(0, -0.15, 0), Vector3.ZERO, 0.7],
	"skull": ["skull", Vector3(0, 0.1, 0), Vector3.ZERO, 0.5],
	"bone": ["bone_A", Vector3.ZERO, Vector3(0, 0, 90), 1.0],
	"pumpkin": ["pumpkin_orange_small", Vector3(0, 0, 0), Vector3.ZERO, 0.8],
	"carrot": ["food_ingredient_carrot", Vector3(0, -0.2, 0), Vector3.ZERO, 0.6],
	"cheese": ["food_ingredient_cheese", Vector3(0, 0, 0), Vector3.ZERO, 0.6],
	"burger": ["food_burger", Vector3(0, 0, 0), Vector3.ZERO, 0.5],
	"picture": ["pictureframe_standing_A", Vector3(0, 0, 0), Vector3.ZERO, 0.9],
}

const CAMERAS := {
	"wide": "wide", "push_in": "slow push in", "pull_out": "slow pull out",
	"pan_left": "pan left", "pan_right": "pan right", "orbit": "circle around",
	"low_angle": "from below", "high_angle": "from above", "close_up": "close up",
	"handheld": "shaky hands", "crash_zoom": "sudden zoom",
}

const KINDS := {"world": "world", "town": "town"}
const GENRES := ["horror", "comedy", "fairy tale", "mystery", "adventure", "tragedy", "absurd"]
const MOODS := ["eerie", "tense", "sad", "cozy", "silly", "hopeful"]
