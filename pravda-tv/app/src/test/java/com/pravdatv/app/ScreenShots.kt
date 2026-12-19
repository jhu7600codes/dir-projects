package com.pravdatv.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import org.robolectric.RuntimeEnvironment
import com.pravdatv.core.Lineup
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** draws every ad from schedule.json to build/screens/ad_*.png, 6 seconds into the break */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class ScreenShots {
    @Test fun ads() {
        val ctx = RuntimeEnvironment.getApplication()
        val lineup = Lineup.parse(File("src/main/assets/schedule.json").readText())
        val out = File("build/screens").apply { mkdirs() }
        lineup.ads.products.forEachIndexed { i, pr ->
            val v = AdView(ctx)
            v.product = pr
            v.startMs = 0
            v.clock = { 6_000L }
            val w = 1920; val h = 1080
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(out, "ad_%02d_%s.png".format(i + 1, pr.name.replace(Regex("[^a-zA-Z0-9]+"), "_"))).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
