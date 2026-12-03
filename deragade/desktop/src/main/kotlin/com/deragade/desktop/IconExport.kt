package com.deragade.desktop

import java.io.File
import javax.imageio.ImageIO

/** writes the app icon png, used by the .deb packaging */
fun main(args: Array<String>) {
    val out = File(args[0]).apply { parentFile.mkdirs() }
    ImageIO.write(Icons.render(args.getOrElse(1) { "256" }.toInt()), "png", out)
}
