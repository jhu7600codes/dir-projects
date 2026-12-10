package app.thewind.modes

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.ui.graphics.vector.ImageVector
import app.thewind.game.ModeOptions
import app.thewind.game.Session
import app.thewind.game.WorldCfg
import app.thewind.sky.WeatherRepo

/**
 * every mode in the hub. to add a mode: write a Session subclass, add one entry here, done.
 * the hub, tutorials, best scores and leaderboards all pick it up from this list.
 */
data class ModeInfo(
    val id: String,
    val title: String,
    val desc: String,
    val icon: ImageVector,
    val unit: String,
    val tutorial: List<String>,
    val playerPicker: IntRange? = null,
    val create: (ModeOptions) -> Session,
)

object Modes {
    private val windTutorial = listOf(
        "you are the wind. swipe anywhere: up, down, left, right. the bag goes where you blow.",
        "the wind keeps blowing softly after you let go, then fades out. small swipes, smooth flight.",
        "drift into a light pole to hook on. while hooked, swipe forward for a giant slingshot.",
    )

    val all = mutableListOf(
        ModeInfo(
            "normal", "normal", "endless survival through the city", Icons.Rounded.Air, "m",
            windTutorial + listOf(
                "don't touch the ground. don't hit buildings or hotels.",
                "don't fly too wild, the jitter meter fills up and the humans get disturbed.",
                "don't fly too high, the planes up there will suck you into an engine.",
            ),
        ) { NormalSession("normal", WeatherRepo.forRun()) },
        ModeInfo(
            "free", "free roam", "no buildings, no people, no planes. just fly", Icons.Rounded.Air, "m",
            windTutorial + listOf("nothing can end your run here. bounce off the street, chill, fly forever."),
        ) {
            NormalSession("free", WeatherRepo.forRun(), cfg = WorldCfg(buildings = false, humans = false, planes = false),
                freeRoam = true, ghostKey = null)
        },
    )

    /** the daily challenge isn't in the grid, it has its own card on top */
    val daily = ModeInfo(
        "daily", "daily challenge", "one city a day, with a twist", Icons.Rounded.Air, "m",
        windTutorial + listOf("same rules as normal, plus today's twist. reach the target to keep your streak."),
    ) { Daily.create() }

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: daily.takeIf { it.id == id }
}
