package com.fluffball.sim.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.sqrt

/** accelerometer shake detection + ambient light. no permissions needed. */
class MotionLightSensors(
    context: Context,
    private val onShake: () -> Unit,
    private val onLux: (Float) -> Unit,
) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager?
    private val accel = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val light = manager?.getDefaultSensor(Sensor.TYPE_LIGHT)

    val hasLight: Boolean get() = light != null
    val hasAccel: Boolean get() = accel != null

    private var running = false
    private val hits = ArrayDeque<Long>()
    private var lastShake = 0L

    fun start() {
        if (running || manager == null) return
        running = true
        accel?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        light?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    fun stop() {
        if (!running || manager == null) return
        running = false
        manager.unregisterListener(this)
        hits.clear()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val g = sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH
                val now = SystemClock.elapsedRealtime()
                if (g > 11f) {
                    if (hits.isEmpty() || now - hits.last() > 80) hits.addLast(now)
                }
                while (hits.isNotEmpty() && now - hits.first() > 900) hits.removeFirst()
                if (hits.size >= 3 && now - lastShake > 1500) {
                    lastShake = now
                    hits.clear()
                    onShake()
                }
            }
            Sensor.TYPE_LIGHT -> onLux(event.values[0])
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** listens to the mic level only. no audio is recorded to disk or sent anywhere. */
class MicMonitor(private val context: Context) {
    private var job: Job? = null

    val running: Boolean get() = job?.isActive == true

    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

    /**
     * [onLevel] gets 0..1 roughly 10 times a second, [onLoud] fires when the level goes over
     * [thresholdDb] (dbfs). [onError] is called once if the mic can't be opened.
     */
    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        thresholdDb: () -> Float,
        onLevel: (Float) -> Unit,
        onLoud: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (running) return
        if (!hasPermission()) {
            onError("microphone permission is not granted")
            return
        }
        job = scope.launch(Dispatchers.IO) {
            val rate = 16_000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) {
                withContext(Dispatchers.Main) { onError("this device can't read the microphone level") }
                return@launch
            }
            val record = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onError("couldn't open the microphone: ${e.message ?: "unknown error"}") }
                return@launch
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                withContext(Dispatchers.Main) { onError("the microphone is busy or unavailable") }
                return@launch
            }
            try {
                record.startRecording()
                val buf = ShortArray(rate / 10)
                var lastLoud = 0L
                var lastLevel = 0L
                while (isActive) {
                    val n = record.read(buf, 0, buf.size)
                    if (n < 0) {
                        withContext(Dispatchers.Main) { onError("the microphone stopped working") }
                        break
                    }
                    if (n == 0) continue
                    var sum = 0.0
                    for (i in 0 until n) {
                        val v = buf[i].toDouble()
                        sum += v * v
                    }
                    val rms = sqrt(sum / n)
                    val db = if (rms < 1.0) -90.0 else 20.0 * log10(rms / 32767.0)
                    val level = ((db + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastLevel > 90) {
                        lastLevel = now
                        withContext(Dispatchers.Main) { onLevel(level) }
                    }
                    if (db > thresholdDb() && now - lastLoud > 3500) {
                        lastLoud = now
                        withContext(Dispatchers.Main) { onLoud() }
                    }
                }
            } catch (e: SecurityException) {
                withContext(Dispatchers.Main) { onError("microphone permission was revoked") }
            } catch (e: IllegalStateException) {
                withContext(Dispatchers.Main) { onError("the microphone is busy or unavailable") }
            } finally {
                try {
                    record.stop()
                } catch (_: IllegalStateException) {
                }
                record.release()
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { onLevel(0f) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
