package app.thewind.modes

import androidx.compose.ui.graphics.Color
import app.thewind.audio.Haptics
import app.thewind.audio.Music
import app.thewind.audio.Sfx
import app.thewind.audio.SoundEngine
import app.thewind.data.Catalog
import app.thewind.game.Input
import app.thewind.game.Physics
import app.thewind.game.Session
import app.thewind.game.View
import app.thewind.game.World
import app.thewind.game.WorldCfg
import app.thewind.sky.Weather
import kotlin.random.Random

/**
 * endless fight: the boss fights without a boss. the level keeps going through every shape at random
 * and slowly speeds up. a knockout sends you back to the last mode line, like in the story.
 * score: how far you got, plus a bonus for every orb of light.
 */
class FightSession(weather: Weather) : Session("fight", weather) {
    override val world = World(WorldCfg(buildings = false, poles = false, humans = false, planes = false), 1L).also { it.frozen = true }
    private val fight = BossFight(0, Random.nextLong())
    private val skin = Catalog.bag()
    private var far = 0f

    init {
        Music.stop()
        Music.boss(0)  // no song file for 0: the synth fight theme
        showBanner("endless fight", "${fight.rider.mode.label}: ${fight.rider.mode.how}", 3.5f)
    }

    override val score get() = (far * Physics.SCORE_PER_UNIT).toInt() + fight.orbsTaken * Physics.ENDLESS_ORB_BONUS
    override val scoreText get() = "$score m"
    override val hudExtra get() = "${fight.orbsTaken} orbs"
    override val meter get() = "hearts" to fight.hearts.toFloat() / Physics.FIGHT_HEARTS
    override val cityVolume get() = 0.1f
    override val gustsOn get() = false

    override fun update(dt: Float, strokes: List<Input.Stroke>) {
        fight.viewW = viewW
        fight.update(dt, strokes)
        camX = fight.camX
        if (fight.rider.x > far) {
            stats.distance += (fight.rider.x - far) * Physics.SCORE_PER_UNIT
            far = fight.rider.x
        }
        SoundEngine.wind = 0.25f
        val r = fight.rider
        fight.portalEvent?.let {
            SoundEngine.play(Sfx.CHECKPOINT); Haptics.tick()
            showBanner(it.label, it.how, 2.2f)
            world.burst(r.x, r.y, 16, it.color, speed = 320f, life = 0.6f, size = 5f, gravity = 0f)
        }
        if (fight.gravEvent) { SoundEngine.play(Sfx.TICK); Haptics.tick() }
        if (fight.orbEvent) {
            SoundEngine.play(Sfx.CATCH); Haptics.catch()
            world.burst(r.x, r.y, 14, Color(0xFFFFF3B0), speed = 300f, life = 0.6f, size = 5f, gravity = 0f)
        }
        if (fight.hurtEvent) {
            SoundEngine.play(Sfx.OVER); Haptics.fail()
            world.burst(r.x, r.y, 12, skin.body, speed = 260f, life = 0.6f, size = 5f)
        }
        if (fight.knockoutEvent) showBanner("knocked out", "back to the last line", 2f)
    }

    override fun onFinish() { Music.stop() }

    override fun drawWorld(v: View) = FightArt.draw(v, fight, skin, time)
    override fun drawActors(v: View) {}
}
