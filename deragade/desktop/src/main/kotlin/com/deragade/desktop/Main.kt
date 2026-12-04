package com.deragade.desktop

import com.deragade.game.GameHost
import com.deragade.game.Key
import com.deragade.game.Platform
import com.deragade.game.logic.Files
import com.deragade.game.logic.Store
import java.awt.Canvas
import java.awt.Color
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFrame
import kotlin.system.exitProcess

fun loadDisplayFont(): java.awt.Font? = try {
    Thread.currentThread().contextClassLoader.getResourceAsStream("fonts/display.ttf")?.use {
        java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, it)
    }
} catch (_: Exception) { null }

class DesktopPlatform(root: File) : Platform {
    override val audio = JavaSoundOut()
    override val store: Store = PropsStore(File(root, "settings.properties"))
    override val files: Files = DirFiles(root)
    override val density = 1f
    override var hapticsOn = false
}

/**
 * the game fills the window. wide windows (the default) get the landscape layout.
 */
class Viewport {
    var x = 0f; var y = 0f; var w = 540f; var h = 960f
    fun fit(winW: Int, winH: Int) {
        // the whole window: landscape lays the arena on its side, the menus sit in a centered column
        w = winW.toFloat(); h = winH.toFloat(); x = 0f; y = 0f
    }
    fun mx(px: Int) = px - x
    fun my(py: Int) = py - y
}

fun main(args: Array<String>) {
    val shots = args.indexOf("--shots").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
    if (shots != null) { Screenshots.run(File(shots)); exitProcess(0) }
    if (GraphicsEnvironment.isHeadless()) { System.err.println("deragade needs a display"); exitProcess(1) }
    System.setProperty("sun.java2d.opengl", "true")
    Window().start()
}

class Window {
    private val platform = DesktopPlatform(dataDir)
    private val host = GameHost(platform).also { it.mouseMode = true }
    private val gfx = Java2DGfx(loadDisplayFont())
    private val view = Viewport()
    private val frame = JFrame("deragade")
    private val canvas = Canvas()
    @Volatile private var running = true
    private val held = HashSet<Int>()
    private var fullscreen = false

    fun start() {
        canvas.preferredSize = Dimension(960, 540)
        canvas.background = Color(9, 8, 18)
        canvas.ignoreRepaint = true
        canvas.focusTraversalKeysEnabled = false
        frame.defaultCloseOperation = JFrame.DO_NOTHING_ON_CLOSE
        frame.add(canvas)
        frame.pack()
        frame.setLocationRelativeTo(null)
        frame.iconImage = Icons.render(256)
        frame.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) { running = false }
            override fun windowIconified(e: WindowEvent) = host.appPaused()
            override fun windowDeiconified(e: WindowEvent) = host.appResumed()
        })
        canvas.addComponentListener(object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent) { relayout() }
        })
        val mouse = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) { canvas.requestFocus(); host.mouseDown(view.mx(e.x), view.my(e.y)) }
            override fun mouseReleased(e: MouseEvent) = host.mouseUp(view.mx(e.x), view.my(e.y))
            override fun mouseDragged(e: MouseEvent) = host.mouseMove(view.mx(e.x), view.my(e.y), pressed = true)
            override fun mouseMoved(e: MouseEvent) = host.mouseMove(view.mx(e.x), view.my(e.y), pressed = false)
            override fun mouseWheelMoved(e: MouseWheelEvent) = host.scroll(e.preciseWheelRotation.toFloat())
        }
        canvas.addMouseListener(mouse)
        canvas.addMouseMotionListener(mouse)
        canvas.addMouseWheelListener(mouse)
        canvas.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                // a text box is open: keys type, escape/enter/backspace still work
                if (host.typing) {
                    when (e.keyCode) {
                        KeyEvent.VK_ESCAPE -> host.back()
                        KeyEvent.VK_ENTER -> host.typed('\n')
                        KeyEvent.VK_BACK_SPACE -> host.typed('\b')
                    }
                    return
                }
                if (held.add(e.keyCode)) onKey(e, true)
            }
            override fun keyTyped(e: KeyEvent) {
                val ch = e.keyChar
                if (host.typing && !ch.isISOControl()) host.typed(ch)
            }
            override fun keyReleased(e: KeyEvent) { held.remove(e.keyCode); onKey(e, false) }
        })
        frame.isVisible = true
        canvas.createBufferStrategy(2)
        canvas.requestFocus()
        relayout()
        loop()
    }

    private fun relayout() {
        view.fit(canvas.width.coerceAtLeast(1), canvas.height.coerceAtLeast(1))
        host.layout(view.w.toInt(), view.h.toInt())
    }

    private fun onKey(e: KeyEvent, down: Boolean) {
        val ctrl = e.isControlDown
        if (down) when (e.keyCode) {
            KeyEvent.VK_ESCAPE -> host.back()
            KeyEvent.VK_SPACE, KeyEvent.VK_SHIFT -> { host.dashKey(); host.key(Key.SPACE) }
            KeyEvent.VK_F11 -> toggleFullscreen()
            KeyEvent.VK_DELETE, KeyEvent.VK_BACK_SPACE -> host.key(Key.DELETE)
            KeyEvent.VK_ENTER -> host.key(Key.ENTER)
            KeyEvent.VK_Z -> if (ctrl) host.key(if (e.isShiftDown) Key.REDO else Key.UNDO)
            KeyEvent.VK_Y -> if (ctrl) host.key(Key.REDO)
            KeyEvent.VK_C -> if (ctrl) host.key(Key.COPY)
            KeyEvent.VK_V -> if (ctrl) host.key(Key.PASTE)
            KeyEvent.VK_P -> host.key(Key.PLAY)
            KeyEvent.VK_LEFT -> host.key(Key.LEFT)
            KeyEvent.VK_RIGHT -> host.key(Key.RIGHT)
            KeyEvent.VK_UP -> host.key(Key.UP)
            KeyEvent.VK_DOWN -> host.key(Key.DOWN)
        }
        // wasd / arrows also steer during a run
        fun h(vararg k: Int) = k.any { it in held }
        val dx = (if (h(KeyEvent.VK_D, KeyEvent.VK_RIGHT)) 1.0 else 0.0) - (if (h(KeyEvent.VK_A, KeyEvent.VK_LEFT)) 1.0 else 0.0)
        val dy = (if (h(KeyEvent.VK_S, KeyEvent.VK_DOWN)) 1.0 else 0.0) - (if (h(KeyEvent.VK_W, KeyEvent.VK_UP)) 1.0 else 0.0)
        host.keyDir(dx, dy)
    }

    private fun toggleFullscreen() {
        val dev = frame.graphicsConfiguration.device
        fullscreen = !fullscreen
        dev.fullScreenWindow = if (fullscreen) frame else null
        relayout()
    }

    private fun loop() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = ((now - last) / 1e9).coerceAtMost(0.05)
            last = now
            val bs = canvas.bufferStrategy ?: continue
            val g = bs.drawGraphics as java.awt.Graphics2D
            try {
                g.color = Color(5, 4, 10)
                g.fillRect(0, 0, canvas.width, canvas.height)
                g.translate(view.x.toDouble(), view.y.toDouble())
                g.clipRect(0, 0, view.w.toInt(), view.h.toInt())
                gfx.begin(g, view.w, view.h)
                host.frame(gfx, dt)
            } finally {
                g.dispose()
            }
            bs.show()
            java.awt.Toolkit.getDefaultToolkit().sync()
            // ~120fps cap, the screen's vsync usually holds it lower
            val spent = (System.nanoTime() - now) / 1_000_000
            if (spent < 8) Thread.sleep(8 - spent)
        }
        host.release()
        frame.dispose()
        exitProcess(0)
    }
}

/** draws frames offscreen to png files, for checking the look without a display */
object Screenshots {
    fun run(out: File) {
        out.mkdirs()
        val tmp = File(out, "data").apply { deleteRecursively(); mkdirs() }
        val platform = DesktopPlatform(tmp)
        val host = GameHost(platform).also { it.mouseMode = true }
        val gfx = Java2DGfx(loadDisplayFont())
        val w = 960; val h = 540
        host.layout(w, h)
        fun shot(name: String, seconds: Double, before: () -> Unit = {}) {
            before()
            val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
            var t = 0.0
            while (t < seconds) {
                val g = img.createGraphics()
                gfx.begin(g, w.toFloat(), h.toFloat())
                host.frame(gfx, 1 / 60.0)
                g.dispose()
                Thread.sleep(16)
                t += 1 / 60.0
            }
            ImageIO.write(img, "png", File(out, "$name.png"))
            println("wrote $name.png")
        }
        ScreenshotScript.run(host, ::shot)
        ImageIO.write(Icons.render(512), "png", File(out, "icon.png"))
        host.release()
    }
}
