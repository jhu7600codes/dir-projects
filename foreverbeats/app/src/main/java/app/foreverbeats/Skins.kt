package app.foreverbeats

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * optional textures. drop pngs into
 *   Android/data/app.foreverbeats/files/skins/
 * named hop, stomp, glide, roll, bounce, zig, snap, swing, block, spike, orb, pad (.png)
 * and the game draws them instead of the built-in shapes. anything missing keeps the default look.
 */
class Skins(ctx: Context) {
    val dir: File? = ctx.getExternalFilesDir("skins")
    private val map = HashMap<String, Bitmap>()

    init { reload() }

    fun reload() {
        map.clear()
        val d = dir ?: return
        d.mkdirs()
        d.listFiles()?.forEach { f ->
            if (f.isFile && f.name.endsWith(".png", true)) {
                BitmapFactory.decodeFile(f.path)?.let { map[f.name.dropLast(4).lowercase()] = it }
            }
        }
    }

    operator fun get(name: String): Bitmap? = map[name]
    val count get() = map.size
}
