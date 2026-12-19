package app.rmc.engine

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** where detection frames come from: the 60 fps projection hub, or root screencap as a fallback */
interface FrameSource {
    /** next frame, waiting up to [timeoutMs]; null on timeout or when closed */
    fun next(timeoutMs: Long): RawFrame?
    /** rough time between frames, to scale "still for x ms" checks */
    val frameIntervalMs: Long
    fun close()
}

/**
 * the screen at display rate from one mediaprojection virtual display (android 14+ allows only one).
 * gl copies every frame to a small rgba image for detection (exact capture timestamps) and, while
 * recording, to the video encoder's surface.
 */
class CaptureHub(ctx: Context, private val projection: MediaProjection) : FrameSource {
    val fullW: Int
    val fullH: Int
    private val dpi: Int
    private val sc: Int
    private val smallW: Int
    private val smallH: Int

    private val glThread = HandlerThread("rmc-gl").apply { start() }
    private val gl = Handler(glThread.looper)
    private val imgThread = HandlerThread("rmc-frames").apply { start() }
    private val queue = ArrayBlockingQueue<RawFrame>(3)

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var smallSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encW = 0
    private var encH = 0
    private var tex = 0
    private var program = 0
    private var st: SurfaceTexture? = null
    private var stSurface: Surface? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private val mtx = FloatArray(16)
    @Volatile private var closed = false
    @Volatile private var lastTs = 0L

    override val frameIntervalMs = 17L

    init {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") ctx.getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(m)
        // landscape, since gd is landscape; anything else just gets letterboxed
        var w = maxOf(m.widthPixels, m.heightPixels)
        var h = minOf(m.widthPixels, m.heightPixels)
        w -= w % 16; h -= h % 16
        fullW = w; fullH = h; dpi = m.densityDpi
        sc = maxOf(2, (w + 479) / 480)
        smallW = (w + sc - 1) / sc
        smallH = (h + sc - 1) / sc
    }

    /** sets everything up on the gl thread. returns an error text or null */
    fun start(): String? {
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { close() }
        }, Handler(Looper.getMainLooper()))
        var err: String? = null
        val done = CountDownLatch(1)
        gl.post {
            try { setup() } catch (t: Throwable) { err = "screen capture failed: ${t.message}" }
            done.countDown()
        }
        done.await(5, TimeUnit.SECONDS)
        return err
    }

    private fun setup() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        EGL14.eglInitialize(eglDisplay, v, 0, v, 1)
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE,
        )
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, attrs, 0, cfgs, 0, 1, n, 0)
        eglConfig = cfgs[0] ?: error("no egl config")
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)

        val r = ImageReader.newInstance(smallW, smallH, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ onImage(it) }, Handler(imgThread.looper))
        reader = r
        smallSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, r.surface, intArrayOf(EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(eglDisplay, smallSurface, smallSurface, eglContext)

        program = buildProgram()
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        val s = SurfaceTexture(tex)
        s.setDefaultBufferSize(fullW, fullH)
        s.setOnFrameAvailableListener({ onFrame() }, gl)
        st = s
        stSurface = Surface(s)
        display = projection.createVirtualDisplay(
            "rmc", fullW, fullH, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, stSurface, null, null,
        )
    }

    /** gives (or with null takes away) the encoder's input surface; frames go to it from then on */
    fun setEncoderSurface(surface: Surface?, w: Int, h: Int) {
        val done = CountDownLatch(1)
        gl.post {
            if (encSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, smallSurface, smallSurface, eglContext)
                EGL14.eglDestroySurface(eglDisplay, encSurface)
                encSurface = EGL14.EGL_NO_SURFACE
            }
            if (surface != null && !closed) {
                encSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, intArrayOf(EGL14.EGL_NONE), 0)
                encW = w; encH = h
            }
            done.countDown()
        }
        done.await(3, TimeUnit.SECONDS)
    }

    private fun onFrame() {
        val s = st ?: return
        if (closed) return
        EGL14.eglMakeCurrent(eglDisplay, smallSurface, smallSurface, eglContext)
        s.updateTexImage()
        s.getTransformMatrix(mtx)
        val ts = s.timestamp
        draw(smallW, smallH)
        EGLExt.eglPresentationTimeANDROID(eglDisplay, smallSurface, ts)
        EGL14.eglSwapBuffers(eglDisplay, smallSurface)
        if (encSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, encSurface, encSurface, eglContext)
            draw(encW, encH)
            EGLExt.eglPresentationTimeANDROID(eglDisplay, encSurface, ts)
            EGL14.eglSwapBuffers(eglDisplay, encSurface)
        }
    }

    private fun onImage(r: ImageReader) {
        val img = try { r.acquireLatestImage() } catch (_: Throwable) { null } ?: return
        try {
            if (img.timestamp == lastTs) return
            lastTs = img.timestamp
            val p = img.planes[0]
            val buf = p.buffer
            val f = RawFrame(fullW, fullH, img.timestamp, sc)
            val cols = minOf(f.cols, img.width)
            for (y in 0 until minOf(f.rows, img.height)) {
                // gl's origin is bottom-left; the matrix already flips, rows come out top-down
                var i = y * p.rowStride
                val base = y * f.cols
                for (x in 0 until cols) {
                    f.lumBuf[base + x] = RawFrame.lumOf(buf.get(i).toInt() and 0xff, buf.get(i + 1).toInt() and 0xff, buf.get(i + 2).toInt() and 0xff).toByte()
                    i += p.pixelStride
                }
            }
            if (!queue.offer(f)) { queue.poll(); queue.offer(f) }
        } finally {
            img.close()
        }
    }

    override fun next(timeoutMs: Long): RawFrame? {
        if (closed) return null
        return queue.poll(timeoutMs, TimeUnit.MILLISECONDS)
    }

    /** drops queued frames, so the next one is fresh */
    fun flush() = queue.clear()

    override fun close() {
        if (closed) return
        closed = true
        val done = CountDownLatch(1)
        gl.post {
            runCatching { display?.release() }
            runCatching { stSurface?.release(); st?.release() }
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (encSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, encSurface)
                if (smallSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, smallSurface)
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                EGL14.eglTerminate(eglDisplay)
            }
            runCatching { reader?.close() }
            done.countDown()
        }
        done.await(3, TimeUnit.SECONDS)
        glThread.quitSafely()
        imgThread.quitSafely()
        runCatching { projection.stop() }
    }

    // ---- gl bits ----

    private val quad: FloatBuffer = ByteBuffer.allocateDirect(4 * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        // x, y, u, v
        put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f)); position(0)
    }

    private fun draw(w: Int, h: Int) {
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(program)
        val aPos = GLES20.glGetAttribLocation(program, "aPos")
        val aUv = GLES20.glGetAttribLocation(program, "aUv")
        quad.position(0)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(aPos)
        quad.position(2)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTex"), 1, false, mtx, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun buildProgram(): Int {
        val vs = """
            attribute vec4 aPos; attribute vec4 aUv; uniform mat4 uTex; varying vec2 vUv;
            void main() { gl_Position = aPos; vUv = (uTex * aUv).xy; }
        """.trimIndent()
        val fs = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float; varying vec2 vUv; uniform samplerExternalOES sTex;
            void main() { gl_FragColor = texture2D(sTex, vUv); }
        """.trimIndent()
        fun sh(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, sh(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, sh(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        return p
    }
}
