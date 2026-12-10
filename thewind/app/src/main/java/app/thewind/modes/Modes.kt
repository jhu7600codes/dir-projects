package app.thewind.modes

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlutterDash
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Today
import androidx.compose.ui.graphics.vector.ImageVector
import app.thewind.game.ModeOptions
import app.thewind.game.Session
import app.thewind.game.Physics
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
            "normal", "endless", "endless flight through the open sky", Icons.Rounded.Air, "m",
            windTutorial + listOf(
                "no city up here. light poles hang from heaven on long chains, hook onto them to rest.",
                "don't sink into the sea of clouds below, that ends the run. the top of the sky just bounces you back.",
            ),
        ) {
            NormalSession("normal", WeatherRepo.forRun(),
                cfg = WorldCfg(buildings = false, humans = false, planes = false, skyPoles = true, poleSpacing = Physics.SKY_POLE_SPACING),
                sky = true)
        },
        ModeInfo(
            "free", "free roam", "no buildings, no people, no planes. just fly", Icons.Rounded.Cloud, "m",
            windTutorial + listOf("nothing can end your run here. bounce off the street, chill, fly forever."),
        ) {
            NormalSession("free", WeatherRepo.forRun(), cfg = WorldCfg(buildings = false, humans = false, planes = false),
                freeRoam = true, ghostKey = null)
        },
        ModeInfo(
            "bird", "bird mode", "be a bird. snatch plastic bags out of the air", Icons.Rounded.FlutterDash, "bags",
            listOf(
                "you're a bird now. swipe anywhere to fly that way, birds turn way faster than bags.",
                "fly into the plastic bag to snatch it. a new one shows up right away.",
                "if a bag lands on the street or drifts away you lose a life. three lives.",
            ),
        ) { BirdSession(WeatherRepo.forRun()) },
        ModeInfo(
            "human", "human mode", "aim your phone, frame the bag, post it", Icons.Rounded.PhotoCamera, "likes",
            listOf(
                "you're a human with a phone. swipe to move the camera frame around.",
                "keep the bag inside the frame for a moment and the photo snaps and gets posted.",
                "centered shots get more likes. posting charges your battery. dead battery, game over.",
            ),
        ) { HumanSession(WeatherRepo.forRun()) },
        ModeInfo(
            "story", "story mode", "a set path home. the bag talks", Icons.Rounded.AutoStories, "%",
            windTutorial + listOf(
                "the bag has a lot to say. get it through three chapters to the end.",
                "crashing sends you back to the last checkpoint, no game over here.",
            ),
        ) { StorySession(WeatherRepo.forRun()) },
        ModeInfo(
            "multi", "multiplayer", "everyone gets a paper bag, all swipes share one wind", Icons.Rounded.Groups, "m",
            listOf(
                "everyone plays on this phone. the screen is split into strips, one per player.",
                "start your swipe in your strip. it pushes the shared wind AND a little extra on your own bag.",
                "the wind is everyone's, so it gets chaotic. last bag flying wins.",
            ),
            playerPicker = 2..4,
        ) { MultiSession(WeatherRepo.forRun(), it.players) },
        ModeInfo(
            "party", "bag party", "one manager controls the wind, everyone else rides it", Icons.Rounded.Celebration, "stars",
            listOf(
                "one player is the manager: swipe in the top part of the screen to control the big wind.",
                "everyone else steers their own bag by swiping in their strip at the bottom.",
                "when the wind is light, bags drift around on their own. grab the stars, most stars in 90 s wins.",
            ),
            playerPicker = 2..4,
        ) { BagPartySession(WeatherRepo.forRun(), it.players) },
    )

    /** the daily challenge isn't in the grid, it has its own card on top */
    val daily = ModeInfo(
        "daily", "daily challenge", "one city a day, with a twist", Icons.Rounded.Today, "m",
        windTutorial + listOf("same rules as normal, plus today's twist. reach the target to keep your streak."),
    ) { Daily.create() }

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: daily.takeIf { it.id == id }
}
