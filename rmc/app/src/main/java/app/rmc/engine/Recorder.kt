package app.rmc.engine

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * records the screen to Movies/RMC as mp4 (h.264 + aac).
 * audio is its own mix: the game (every app but rmc) at [gameVol] and rmc's clicks at [clickVol],
 * captured as two separate playback captures, so the clicks can sit way above the game in the video
 * without touching what you hear.
 */
class Recorder(private val ctx: Context, private val projection: MediaProjection, private val gameVol: Float, private val clickVol: Float) {
    private var display: VirtualDisplay? = null
    private var video: MediaCodec? = null
    private var audio: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var file: File? = null
    @Volatile private var running = false
    private val lock = Object()
    private var videoTrack = -1
    private var audioTrack = -1
    private var muxStarted = false
    private var threads = ArrayList<Thread>()
    var outputName = ""
        private set

    @SuppressLint("MissingPermission")
    fun start(): String? {
        // landscape, since gd is landscape. the virtual display just letterboxes anything else
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") ctx.getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(m)
        var w = maxOf(m.widthPixels, m.heightPixels)
        var h = minOf(m.widthPixels, m.heightPixels)
        w -= w % 16; h -= h % 16

        // mediaprojection on 14+ wants a callback before the display exists
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stop() }
        }, Handler(Looper.getMainLooper()))

        try {
            openOutput()
            val vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 16_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 60)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val vc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            vc.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = vc.createInputSurface()
            vc.start()
            video = vc
            display = projection.createVirtualDisplay(
                "rmc-rec", w, h, m.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null,
            )

            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 256_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK * 4 * 2)
            }
            val ac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            ac.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            ac.start()
            audio = ac

            val me = Process.myUid()
            val game = capture(AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
                .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(android.media.AudioAttributes.USAGE_UNKNOWN)
                .excludeUid(me).build())
            val clicks = capture(AudioPlaybackCaptureConfiguration.Builder(projection).addMatchingUid(me).build())

            running = true
            threads += thread(name = "rmc-rec-video") { drain(vc, true) }
            threads += thread(name = "rmc-rec-mix") { mix(game, clicks, ac) }
            threads += thread(name = "rmc-rec-audio") { drain(ac, false) }
        } catch (t: Throwable) {
            stop()
            return "recording failed: ${t.message}"
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private fun capture(cfg: AudioPlaybackCaptureConfiguration): AudioRecord {
        val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val r = AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(maxOf(min, CHUNK * 4 * 4))
            .setAudioPlaybackCaptureConfig(cfg).build()
        r.startRecording()
        return r
    }

    /** reads both captures in lockstep (same mixer clock) and feeds the aac encoder */
    private fun mix(game: AudioRecord, clicks: AudioRecord, enc: MediaCodec) {
        val a = ShortArray(CHUNK * 2)
        val b = ShortArray(CHUNK * 2)
        val startUs = System.nanoTime() / 1000
        var frames = 0L
        try {
            while (running) {
                val na = readAll(game, a)
                val nb = readAll(clicks, b)
                if (na < 0 && nb < 0) break
                val n = maxOf(na, nb, 0)
                if (n == 0) continue
                val i = enc.dequeueInputBuffer(20_000)
                if (i < 0) continue
                val buf = enc.getInputBuffer(i)!!.order(java.nio.ByteOrder.LITTLE_ENDIAN)
                buf.clear()
                for (k in 0 until n) {
                    val ga = if (k < na) a[k] * gameVol else 0f
                    val cb = if (k < nb) b[k] * clickVol else 0f
                    buf.putShort((ga + cb).toInt().coerceIn(-32768, 32767).toShort())
                }
                val pts = startUs + frames * 1_000_000L / RATE
                frames += n / 2
                enc.queueInputBuffer(i, 0, n * 2, pts, 0)
            }
            val i = enc.dequeueInputBuffer(100_000)
            if (i >= 0) enc.queueInputBuffer(i, 0, 0, startUs + frames * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        } catch (_: Throwable) {
        } finally {
            runCatching { game.stop(); game.release() }
            runCatching { clicks.stop(); clicks.release() }
        }
    }

    private fun readAll(r: AudioRecord, out: ShortArray): Int {
        var off = 0
        while (off < out.size && running) {
            val n = r.read(out, off, out.size - off)
            if (n < 0) return if (off == 0) -1 else off
            off += n
        }
        return off
    }

    private fun drain(codec: MediaCodec, isVideo: Boolean) {
        val info = MediaCodec.BufferInfo()
        var eosSent = false
        var idleSince = 0L
        try {
            while (true) {
                if (!running && isVideo && !eosSent) {
                    runCatching { codec.signalEndOfInputStream() }
                    eosSent = true
                }
                val o = codec.dequeueOutputBuffer(info, 20_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(lock) {
                        val t = muxer!!.addTrack(codec.outputFormat)
                        if (isVideo) videoTrack = t else audioTrack = t
                        if (videoTrack >= 0 && audioTrack >= 0 && !muxStarted) { muxer!!.start(); muxStarted = true; lock.notifyAll() }
                    }
                } else if (o >= 0) {
                    val buf = codec.getOutputBuffer(o)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0) {
                        synchronized(lock) {
                            while (!muxStarted && running) lock.wait(50)
                            if (muxStarted) muxer!!.writeSampleData(if (isVideo) videoTrack else audioTrack, buf, info)
                        }
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER && !running) {
                    // eos should come right after stop; don't hang if it never does
                    if (idleSince == 0L) idleSince = System.nanoTime()
                    else if (System.nanoTime() - idleSince > 1_500_000_000L) break
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun openOutput() {
        val name = "rmc_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        outputName = name
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/RMC")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val u = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
            uri = u
            val fd = ctx.contentResolver.openFileDescriptor(u, "rw")!!
            pfd = fd
            muxer = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "RMC").apply { mkdirs() }
            val f = File(dir, name)
            file = f
            muxer = MediaMuxer(f.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
    }

    /** finishes the file. safe to call twice */
    private val stopOnce = java.util.concurrent.atomic.AtomicBoolean(false)

    fun stop() {
        if (!stopOnce.compareAndSet(false, true)) return
        running = false
        for (t in threads) t.join(3000)
        threads.clear()
        runCatching { display?.release() }
        runCatching { video?.stop() }; runCatching { video?.release() }
        runCatching { audio?.stop() }; runCatching { audio?.release() }
        synchronized(lock) {
            if (muxStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            muxer = null
        }
        runCatching { pfd?.close() }
        uri?.let { u ->
            val v = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            runCatching { ctx.contentResolver.update(u, v, null, null) }
            if (!muxStarted) runCatching { ctx.contentResolver.delete(u, null, null) }
        }
        runCatching { projection.stop() }
        display = null; video = null; audio = null
    }

    companion object {
        const val RATE = 48000
        const val CHUNK = 1024
    }
}
