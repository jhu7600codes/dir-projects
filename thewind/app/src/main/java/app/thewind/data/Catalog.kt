package app.thewind.data

import androidx.compose.ui.graphics.Color

data class Achievement(
    val id: String,
    val name: String,
    val desc: String,
    val trian: Boolean = false,
)

enum class SkinKind { BAG, BIRD, HUMAN, TRAIL }

/** look of a skin. bags use [body]/[accent]/[print], birds [body]/[accent] (wing), humans [body] (shirt)/[accent] (pants). */
data class Skin(
    val id: String,
    val kind: SkinKind,
    val name: String,
    val body: Color,
    val accent: Color,
    val print: Int = 0,            // bag decoration style, see BagArt
    val alpha: Float = 1f,
    val unlockedBy: String? = null, // achievement id, null = always yours
    val trian: Boolean = false,
)

object Catalog {
    val achievements = listOf(
        Achievement("first_flight", "first breeze", "finish a run in normal mode"),
        Achievement("hook", "snagged", "hook onto a light pole"),
        Achievement("sling", "slingshot", "slingshot off a pole"),
        Achievement("m100", "100 meters", "fly 100 m in one normal run"),
        Achievement("m500", "half a k", "fly 500 m in one normal run"),
        Achievement("m1500", "long haul", "fly 1500 m in one normal run"),
        Achievement("chain3", "chain reaction", "3 slingshots in one run"),
        Achievement("sling25", "rubber band", "25 slingshots total"),
        Achievement("calm", "chill wind", "stay up for 2 minutes in one normal run"),
        Achievement("storm", "storm rider", "survive 45 s in rain or a storm"),
        Achievement("snow", "snow globe", "survive 45 s in snow"),
        Achievement("night", "night owl", "fly 200 m at night"),
        Achievement("freeroam", "no rush", "spend 3 minutes in free roam"),
        Achievement("bird5", "snack time", "catch 5 bags in one bird run"),
        Achievement("bird20", "bag hoarder", "catch 20 bags in one bird run"),
        Achievement("photo5", "influencer", "post 5 bag photos in one human run"),
        Achievement("likes1k", "viral", "get 1000 likes in one human run"),
        Achievement("story", "the bag's tale", "finish The Story"),
        Achievement("boss1", "time's up", "beat chronophage. unlocks normal mode"),
        Achievement("boss2", "something from nothing", "beat the null"),
        Achievement("boss3", "check", "beat stalemate"),
        Achievement("boss4", "signal lost", "beat society"),
        Achievement("story_start", "the wind picks up", "start The Story"),
        Achievement("flawless", "no second tries", "beat a boss without getting knocked out"),
        Achievement("untouched", "not a scratch", "beat a boss without losing a single heart"),
        Achievement("all_bosses", "the devil's whole crew", "beat all four bosses. unlocks chapter select"),
        Achievement("party", "party time", "play multiplayer or bag party"),
        Achievement("daily", "daily wind", "beat a daily challenge target"),
        Achievement("total10k", "frequent flyer", "fly 10 km total"),
        // trian. invisible before trian is found, ??? after until earned
        Achievement("trian_found", "triantime!", "catch the sun of trian", trian = true),
        Achievement("trian_fly", "green mile", "fly 300 m during triantime", trian = true),
        Achievement("trian_sling", "green rubber", "slingshot during triantime", trian = true),
        Achievement("trian_bird", "green feathers", "catch 3 bags during triantime as a bird", trian = true),
        Achievement("trian_photo", "green filter", "post 2 photos during triantime", trian = true),
        Achievement("trian_leaf", "photosynthesis", "survive 90 s during triantime", trian = true),
    )

    private val trianGreen = Color(0xFF3FBF4A)
    private val trianDeep = Color(0xFF1F7A2B)

    val skins = listOf(
        // bags
        Skin("plastic", SkinKind.BAG, "plastic bag", Color(0xFFF4F4EE), Color(0xFFD8D8CF)),
        Skin("grocery", SkinKind.BAG, "grocery bag", Color(0xFFF1F1EA), Color(0xFFE0453A), print = 1, unlockedBy = "m100"),
        Skin("trash", SkinKind.BAG, "trash bag", Color(0xFF2A2C30), Color(0xFF4A4E55), unlockedBy = "storm"),
        Skin("gift", SkinKind.BAG, "gift bag", Color(0xFFD9365E), Color(0xFFFFD24A), print = 2, unlockedBy = "m500"),
        Skin("paper", SkinKind.BAG, "paper bag", Color(0xFFC79A63), Color(0xFF9C7444), unlockedBy = "sling25"),
        Skin("ghost", SkinKind.BAG, "ghost bag", Color(0xFFFFFFFF), Color(0xFFBFD8FF), alpha = 0.55f, unlockedBy = "night"),
        Skin("rainbow", SkinKind.BAG, "rainbow bag", Color(0xFFFF6B6B), Color(0xFF6BCBFF), print = 3, unlockedBy = "m1500"),
        Skin("frost", SkinKind.BAG, "frosty bag", Color(0xFFDDF3FF), Color(0xFF8CCBEA), print = 4, unlockedBy = "snow"),
        Skin("chatty", SkinKind.BAG, "chatty bag", Color(0xFFFFF4C2), Color(0xFF333333), print = 5, unlockedBy = "story"),
        Skin("trian_bag", SkinKind.BAG, "trian bag", trianGreen, trianDeep, print = 6, unlockedBy = "trian_fly", trian = true),
        Skin("leaf", SkinKind.BAG, "leaf bag", Color(0xFF7CCF5A), Color(0xFF2F6B23), print = 7, unlockedBy = "trian_leaf", trian = true),
        // birds
        Skin("sparrow", SkinKind.BIRD, "sparrow", Color(0xFF9A7350), Color(0xFF5E4430)),
        Skin("pigeon", SkinKind.BIRD, "pigeon", Color(0xFF8E96A3), Color(0xFF5B6270), unlockedBy = "bird5"),
        Skin("crow", SkinKind.BIRD, "crow", Color(0xFF26272C), Color(0xFF3E4048), unlockedBy = "bird20"),
        Skin("trian_finch", SkinKind.BIRD, "trian finch", trianGreen, trianDeep, unlockedBy = "trian_bird", trian = true),
        // humans
        Skin("hoodie", SkinKind.HUMAN, "hoodie", Color(0xFF4C6FB5), Color(0xFF2B2E3A)),
        Skin("raincoat", SkinKind.HUMAN, "raincoat", Color(0xFFF2C230), Color(0xFF2B2E3A), unlockedBy = "photo5"),
        Skin("trian_hoodie", SkinKind.HUMAN, "trian hoodie", trianGreen, trianDeep, unlockedBy = "trian_photo", trian = true),
        // trails
        Skin("none", SkinKind.TRAIL, "no trail", Color.Transparent, Color.Transparent),
        Skin("streak", SkinKind.TRAIL, "wind streak", Color(0xCCFFFFFF), Color(0x55FFFFFF), unlockedBy = "chain3"),
        Skin("confetti", SkinKind.TRAIL, "confetti", Color(0xFFFF5C8A), Color(0xFF5CC8FF), unlockedBy = "party"),
        Skin("trian_trail", SkinKind.TRAIL, "trian trail", trianGreen, Color(0xFFB8FFB0), unlockedBy = "trian_sling", trian = true),
    )

    fun skin(id: String) = skins.firstOrNull { it.id == id }
    fun bag() = skin(Save.bagSkin)?.takeIf { owns(it) } ?: skins.first()
    fun bird() = skin(Save.birdSkin)?.takeIf { owns(it) } ?: skins.first { it.id == "sparrow" }
    fun human() = skin(Save.humanSkin)?.takeIf { owns(it) } ?: skins.first { it.id == "hoodie" }
    fun trail() = skin(Save.trail)?.takeIf { owns(it) } ?: skins.first { it.id == "none" }

    fun owns(s: Skin) = s.unlockedBy == null || Save.hasAchievement(s.unlockedBy)

    /** trian stuff stays completely out of sight until trian is found */
    fun visible(s: Skin) = !s.trian || Save.trianUnlocked
    fun visible(a: Achievement) = !a.trian || Save.trianUnlocked

    fun achievement(id: String) = achievements.firstOrNull { it.id == id }
    fun unlockedSkinsFor(achId: String) = skins.filter { it.unlockedBy == achId }
}
