package app.ruslavsky.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import app.ruslavsky.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** draws the launcher icon the way a phone with round icons does, and the flag */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class IconTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun save(b: Bitmap, name: String) {
        val file = File("build/outputs/roborazzi/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun icon() {
        val size = 432
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(b)
        // launchers show the middle 72 of 108
        canvas.clipPath(Path().apply { addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW) })
        val edge = -size / 4
        for (id in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) {
            context.getDrawable(id)!!.apply { setBounds(edge, edge, size - edge, size - edge) }.draw(canvas)
        }
        save(b, "icon")
        assertEquals(0xFF8C1C24.toInt(), b.getPixel(size / 2, 20))
    }

    @Test
    fun flag() {
        val b = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888)
        context.getDrawable(R.drawable.flag)!!.apply { setBounds(0, 0, 600, 400) }.draw(Canvas(b))
        save(b, "flag")
        assertEquals(0xFF8C1C24.toInt(), b.getPixel(5, 5))
        assertEquals(0xFFF2E8CF.toInt(), b.getPixel(100, 200))
    }
}
