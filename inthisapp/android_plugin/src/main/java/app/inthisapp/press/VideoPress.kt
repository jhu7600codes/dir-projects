package app.inthisapp.press

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * one mp4 file being made. frames come in from godot's gl thread and go into the h264 encoder's
 * surface; the sound is known up front, so it is mixed and encoded on its own thread and woven
 * into the file next to the picture.
 */
class VideoPress(
    private val file: File, width: Int, height: Int, private val fps: Int, totalMs: Int, clips: String,
) {
    private val worker = HandlerThread("storypress-video").apply { start() }
    private val encoder: MediaCodec
    private val surface: Surface
    private val canvas: SharedCanvas
    private val muxer: MediaMuxer
    private var muxerRunning = false
    private var videoTrack = -1
    private var audioTrack = -1
    private var audioAt = 0
    private var sound: SoundPress.Track? = null
    private val soundReady = CountDownLatch(1)
    private val videoDone = CountDownLatch(1)
    @Volatile private var failure: Throwable? = null
    private var closed = false

    val sharesTextures get() = canvas.sharesTextures

    init {
        file.delete()
        muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, if (width >= 1080) 12_000_000 else 6_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var made: Surface? = null
        try {
            encoder.setCallback(Drain(), Handler(worker.looper))
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            made = encoder.createInputSurface()
            encoder.start()
            canvas = SharedCanvas(made, width, height)
        } catch (e: Throwable) {
            made?.release()
            encoder.release()
            runCatching { muxer.release() }
            worker.quitSafely()
            throw e
        }
        surface = made
        Thread({
            try {
                sound = SoundPress.encode(clips, totalMs)
            } catch (e: Throwable) {
                failure = IllegalStateException("the sound could not be made: ${e.message}", e)
            }
            soundReady.countDown()
        }, "storypress-sound").start()
    }

    fun throwIfFailed() { failure?.let { throw it } }

    fun drawTexture(texture: Int, frame: Int) = canvas.drawTexture(texture, time(frame))
    fun drawPixels(rgba: ByteArray, frame: Int) = canvas.drawPixels(rgba, time(frame))
    private fun time(frame: Int) = frame * 1_000_000_000L / fps

    /** call on the gl thread after the last frame */
    fun endOfFrames() {
        canvas.release()
        encoder.signalEndOfInputStream()
    }

    /** blocks until the file is complete */
    fun finish(): File {
        // a stuck encoder must not leave the app waiting forever
        if (!videoDone.await(60, TimeUnit.SECONDS)) error("the video encoder stopped answering")
        throwIfFailed()
        writeSound(Long.MAX_VALUE)
        close()
        return file
    }

    fun cancel() {
        canvas.release()
        if (failure == null) failure = InterruptedException("stopped")
        soundReady.countDown()
        close()
        file.delete()
    }

    @Synchronized
    private fun close() {
        if (closed) return
        closed = true
        runCatching { encoder.stop() }
        encoder.release()
        surface.release()
        // stop() writes the index: if it fails the file is broken, so let that be heard
        val stopped = if (muxerRunning) runCatching { muxer.stop() } else Result.success(Unit)
        runCatching { muxer.release() }
        worker.quitSafely()
        if (failure == null) stopped.getOrThrow()
    }

    private fun writeSound(untilUs: Long) {
        val track = sound ?: return
        while (audioAt < track.packets.size && track.packets[audioAt].timeUs <= untilUs) {
            val p = track.packets[audioAt++]
            val info = MediaCodec.BufferInfo().apply { set(0, p.data.size, p.timeUs, MediaCodec.BUFFER_FLAG_KEY_FRAME) }
            muxer.writeSampleData(audioTrack, ByteBuffer.wrap(p.data), info)
        }
    }

    private inner class Drain : MediaCodec.Callback() {
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {}

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            soundReady.await()
            val track = sound ?: return videoDone.countDown()
            try {
                videoTrack = muxer.addTrack(format)
                audioTrack = muxer.addTrack(track.format)
                muxer.start()
                muxerRunning = true
            } catch (e: Throwable) {
                failure = e
                videoDone.countDown()
            }
        }

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (muxerRunning && !config && info.size > 0) {
                    writeSound(info.presentationTimeUs)
                    muxer.writeSampleData(videoTrack, codec.getOutputBuffer(index)!!, info)
                }
                codec.releaseOutputBuffer(index, false)
            } catch (e: Throwable) {
                if (failure == null) failure = e
                videoDone.countDown()
            }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) videoDone.countDown()
        }

        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            Log.e(StoryPress.TAG, "encoder", e)
            if (failure == null) failure = e
            videoDone.countDown()
        }
    }
}
