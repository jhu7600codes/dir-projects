package app.thewind.modes

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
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
        "you are the wind. touch anywhere and drag: it's an invisible joystick. the wind goes the way you drag, the bag goes with it.",
        "drag further from where you touched for a stronger wind. keep your finger down to keep it going, let go and it slowly fades.",
        "drift into a light pole to hook on. while hooked, drag forward for a giant slingshot.",
    )

    val all = mutableListOf(
        ModeInfo(
            "normal", "normal", "endless survival through the city", Icons.Rounded.Air, "m",
            windTutorial + listOf(
                "don't touch the ground. buildings and hotels are solid, you just bump off them.",
                "don't fly too high, the planes up there will suck you into an engine.",
            ),
        ) { NormalSession("normal", WeatherRepo.forRun()) },
        ModeInfo(
            "free", "free roam", "just the open sky. light poles hang from heaven", Icons.Rounded.Cloud, "m",
            windTutorial + listOf(
                "no city up here. light poles hang from heaven on long chains, hook onto them to rest.",
                "nothing can end your run. the clouds below and the top of the sky just bounce you back. chill, fly forever.",
            ),
        ) {
            NormalSession("free", WeatherRepo.forRun(),
                cfg = WorldCfg(buildings = false, humans = false, planes = false, skyPoles = true, poleSpacing = Physics.SKY_POLE_SPACING),
                freeRoam = true, ghostKey = null, sky = true)
        },
        ModeInfo(
            "fight", "endless fight", "the boss fights without a boss. every shape, forever", Icons.Rounded.Bolt, "m",
            listOf(
                "no boss here, just the shapes from the story fights. the level scrolls on its own and slowly speeds up.",
                "the lines change your shape: dart, bouncy ball, volley, fan, leaf. blue lines put gravity back to normal, yellow ones flip it.",
                "three hearts. lose them all and you go back to the last line. grab the orbs of light for bonus points.",
            ),
        ) { FightSession(WeatherRepo.forRun()) },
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
            "story", "The Story", "god made theBAG to watch the city. the devil wants it gone", Icons.Rounded.AutoStories, "%",
            windTutorial + listOf(
                "the bag has a lot to say. get it through six chapters and four bosses.",
                "crashing sends you back to the last checkpoint, no game over here.",
                "in boss fights the bag changes shape at the lines. fly through god's light to hurt the boss.",
            ),
        ) { StorySession(WeatherRepo.forRun(), it.chapter) },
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
