package com.deragade.desktop

import com.deragade.game.Art
import java.awt.image.BufferedImage

object Icons {
    /** the app icon, drawn by the same code as the in-game logo */
    fun render(size: Int): BufferedImage {
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        val gfx = Java2DGfx(loadDisplayFont())
        gfx.begin(g, size.toFloat(), size.toFloat())
        Art.icon(gfx, size.toFloat())
        g.dispose()
        return img
    }
}
