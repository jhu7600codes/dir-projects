package app.thewind.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.thewind.data.Save

object Haptics {
    private var vib: Vibrator? = null

    fun init(ctx: Context) {
        vib = if (Build.VERSION.SDK_INT >= 31)
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    }

    private fun shot(ms: Long, amp: Int) {
        if (!Save.haptics) return
        val v = vib ?: return
        if (!v.hasVibrator()) return
        runCatching { v.vibrate(VibrationEffect.createOneShot(ms, amp.coerceIn(1, 255))) }
    }

    private fun wave(timings: LongArray, amps: IntArray) {
        if (!Save.haptics) return
        val v = vib ?: return
        runCatching { v.vibrate(VibrationEffect.createWaveform(timings, amps, -1)) }
    }

    fun tick() = shot(12, 60)
    fun hook() = shot(25, 120)
    fun sling() = wave(longArrayOf(0, 20, 30, 60), intArrayOf(0, 120, 0, 255))
    fun catch() = shot(35, 160)
    fun fail() = wave(longArrayOf(0, 80, 60, 160), intArrayOf(0, 255, 0, 180))
    fun trian() = wave(longArrayOf(0, 30, 40, 30, 40, 90), intArrayOf(0, 120, 0, 160, 0, 255))
}
