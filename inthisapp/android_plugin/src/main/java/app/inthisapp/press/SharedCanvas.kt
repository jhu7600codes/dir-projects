package app.inthisapp.press

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer

/**
 * draws godot's picture onto the encoder surface.
 *
 * it owns a second gl context that shares textures with godot's, so a frame is copied inside the
 * gpu and godot's own gl state is never touched. if the driver refuses to share, frames come in
 * as pixels instead: slower, same result. godot's context is always put back.
 */
class SharedCanvas(surface: Surface, private val width: Int, private val height: Int) {
    private val display = EGL14.eglGetCurrentDisplay()
    private val godot = EGL14.eglGetCurrentContext()
    private val context: EGLContext
    private val target: EGLSurface
    private var framebuffer = 0
    private var ownTexture = 0
    private var released = false
    val sharesTextures: Boolean

    init {
        check(godot != EGL14.EGL_NO_CONTEXT) { "not on the drawing thread" }
        val configs = arrayOfNulls<EGLConfig>(1)
        val found = IntArray(1)
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, found, 0) && found[0] > 0) {
            "this phone has no recordable gl format"
        }
        val version = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        var made = EGL14.eglCreateContext(display, configs[0], godot, version, 0)
        sharesTextures = made != null && made != EGL14.EGL_NO_CONTEXT
        if (!sharesTextures) {
            Log.w(StoryPress.TAG, "no shared context (${EGL14.eglGetError()}), sending pixels instead")
            made = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, version, 0)
        }
        check(made != null && made != EGL14.EGL_NO_CONTEXT) { "no gl context for the encoder" }
        context = made
        target = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (target == EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroyContext(display, context)
            error("no gl surface for the encoder")
        }
    }

    private inline fun inside(block: () -> Unit) {
        // asked every time: godot gets a new window surface after the app was in the background
        val draw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
        val read = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
        check(EGL14.eglMakeCurrent(display, target, target, context)) { "gl switch failed" }
        try {
            block()
        } finally {
            EGL14.eglMakeCurrent(display, draw, read, godot)
        }
    }

    fun drawTexture(texture: Int, timeNs: Long) {
        // godot's commands have to reach the gpu before another context reads the texture
        GLES30.glFlush()
        inside { copy(texture, timeNs) }
    }

    fun drawPixels(rgba: ByteArray, timeNs: Long) = inside {
        require(rgba.size >= width * height * 4) { "frame is too small" }
        if (ownTexture == 0) {
            val id = IntArray(1)
            GLES30.glGenTextures(1, id, 0)
            ownTexture = id[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ownTexture)
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, height)
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ownTexture)
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D, 0, 0, 0, width, height,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, ByteBuffer.wrap(rgba)
        )
        copy(ownTexture, timeNs)
    }

    private fun copy(texture: Int, timeNs: Long) {
        if (framebuffer == 0) {
            val id = IntArray(1)
            GLES30.glGenFramebuffers(1, id, 0)
            framebuffer = id[0]
        }
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, framebuffer)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_READ_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0
        )
        check(GLES30.glCheckFramebufferStatus(GLES30.GL_READ_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) {
            "the frame could not be read"
        }
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, 0)
        // godot keeps the top row first, a window wants the bottom row first: flip while copying
        GLES30.glBlitFramebuffer(
            0, 0, width, height, 0, height, width, 0, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST
        )
        val error = GLES30.glGetError()
        check(error == GLES30.GL_NO_ERROR) { "gl error $error while copying a frame" }
        EGLExt.eglPresentationTimeANDROID(display, target, timeNs)
        check(EGL14.eglSwapBuffers(display, target)) { "the encoder did not take a frame" }
    }

    fun release() {
        if (released) return
        released = true
        EGL14.eglDestroySurface(display, target)
        EGL14.eglDestroyContext(display, context)
    }
}
