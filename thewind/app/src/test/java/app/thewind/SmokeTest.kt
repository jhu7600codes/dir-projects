package app.thewind

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToLog

import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import app.thewind.data.Save
import app.thewind.game.Input
import app.thewind.game.ModeOptions
import app.thewind.game.Session
import app.thewind.game.TrianSun
import app.thewind.game.View
import app.thewind.modes.Modes
import app.thewind.sky.Clock
import app.thewind.sky.Weather
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xhdpi")
class SmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun shoot(s: Session, name: String) {
        val bmp = Bitmap.createBitmap(1600, 740, Bitmap.Config.ARGB_8888)
        val density = Density(2f)
        val tm = TextMeasurer(createFontFamilyResolver(ctx), density, LayoutDirection.Ltr)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bmp.asImageBitmap()), Size(1600f, 740f)) {
            val v = View(this, s.camX, tm)
            s.viewW = v.viewW
            s.render(v)
        }
        File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** fake fingers: a swipe every so often, mostly forward and up, sometimes wild */
    private fun play(s: Session, seconds: Float, input: Input, rnd: Random, calm: Boolean = true) {
        val dt = 1f / 60f
        var t = 0f
        var id = 0L
        var stroke = -1L
        var sx = 0f; var sy = 0f; var left = 0
        var dx = 0f; var dy = 0f
        while (t < seconds && !s.over) {
            if (stroke < 0 && rnd.nextFloat() < 0.04f) {
                stroke = ++id; sx = 400f + rnd.nextFloat() * 800f; sy = 300f + rnd.nextFloat() * 400f
                dx = (if (calm) 6f + rnd.nextFloat() * 10f else rnd.nextFloat() * 40f - 20f)
                dy = (if (calm) -10f + rnd.nextFloat() * 8f else rnd.nextFloat() * 40f - 20f)
                left = 6 + rnd.nextInt(8)
                input.down(stroke, sx, sy, rnd.nextFloat(), rnd.nextFloat())
            } else if (stroke >= 0) {
                sx += dx; sy += dy
                input.move(stroke, sx, sy)
                if (--left <= 0) { input.up(stroke); stroke = -1 }
            }
            s.step(dt, input)
            t += dt
        }
    }

    @Test
    fun everyModeRunsAndRenders() {
        Save.init(ctx)
        val modes = Modes.all + Modes.daily
        for (m in modes) {
            for (wx in listOf(Weather.CLEAR, Weather.STORM)) {
                Save.randomWeather = false
                val s = m.create(ModeOptions(players = 3))
                s.env.weather = wx
                val input = Input()
                val rnd = Random(42)
                play(s, 4f, input, rnd)
                shoot(s, "${m.id}_${wx.name.lowercase()}_a")
                play(s, 40f, input, rnd, calm = false)
                shoot(s, "${m.id}_${wx.name.lowercase()}_b")
                println("mode ${m.id} ${wx}: over=${s.over} score=${s.score} '${s.overTitle}' ${s.overReason}")
            }
        }
    }

    @Test
    fun clockAndTrian() {
        Save.init(ctx)
        Save.trianUnlocked = false
        check(Clock.phase(5f, false).name == "NIGHT")
        check(Clock.phase(33f, false).name == "NIGHT")
        check(Clock.phase(10f, false).name == "DAY")
        check(Clock.phase(33f, true).name == "TRIAN")
        check(Clock.phase(25f, true).name == "NIGHT")
        check(Clock.phase(7.9f, true).name == "TRIAN")
        check(Clock.format(35.99f) == "35:59")

        // the secret: drop trian's sun right onto the bag
        val s = Modes.byId("free")!!.create(ModeOptions())
        val input = Input()
        s.step(1f / 60f, input)
        val (x, y) = s.catcher()!!
        s.env.trianSun = TrianSun(x, y)
        s.step(1f / 60f, input)
        check(Save.trianUnlocked) { "trian should be unlocked" }
        check(s.env.isTrianTime()) { "should be triantime, hour=${s.env.hour}" }
        check(Save.hasAchievement("trian_found"))
        repeat(30) { s.step(1f / 60f, input) }
        shoot(s, "trian_free")

        val n = Modes.byId("normal")!!.create(ModeOptions())
        n.env.hour = 22f
        play(n, 3f, Input(), Random(1))
        shoot(n, "night_normal")
        val h = Modes.byId("human")!!.create(ModeOptions())
        h.env.weather = Weather.SNOW
        play(h, 3f, Input(), Random(2))
        shoot(h, "snow_human")
        val f = Modes.byId("normal")!!.create(ModeOptions())
        f.env.weather = Weather.FOG; f.env.hour = 19.6f
        play(f, 3f, Input(), Random(3))
        shoot(f, "fog_dusk_normal")
    }

    @Test
    fun menus() {
        org.robolectric.shadows.ShadowLog.stream = System.out
        Save.init(ctx)
        compose.mainClock.autoAdvance = false
        settle()
        snap("hub")
        fun visit(desc: String) {
            compose.onNodeWithContentDescription(desc).performClick(); settle(); snap(desc.replace(" ", "_"))
            compose.activityRule.scenario.recreate(); settle()
        }
        visit("skins"); visit("achievements"); visit("high scores"); visit("settings")
        compose.onNodeWithText("bird mode").performClick(); settle(); snap("tutorial")
        compose.onNodeWithText("skip").performClick(); settle(); snap("ingame")
        compose.onNodeWithContentDescription("pause").performClick(); settle(); snap("paused")
        compose.onNodeWithText("back to hub").performClick(); settle(); snap("hub_after_run")
    }

    @Test
    @Config(qualifiers = "+night")
    fun darkMenus() {
        Save.init(ctx)
        compose.mainClock.autoAdvance = false
        settle(); snap("dark_hub")
        compose.onNodeWithContentDescription("achievements").performClick(); settle(); snap("dark_achievements")
        compose.activityRule.scenario.recreate(); settle()
        compose.onNodeWithContentDescription("settings").performClick(); settle(); snap("dark_settings")
    }

    private fun settle() { repeat(5) { compose.mainClock.advanceTimeBy(600) } }

    private fun snap(name: String) {
        compose.mainClock.advanceTimeBy(32)
        val root = compose.activity.window.decorView
        val img = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(img))
        File(out, "ui_$name.png").outputStream().use { img.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
