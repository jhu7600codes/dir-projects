package com.deragade.game

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.deragade.game.logic.Fx

class Haptics(ctx: Context) {
    private val vib: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile var enabled = true

    fun on(e: Fx) {
        if (!enabled) return
        val v = vib ?: return
        if (!v.hasVibrator()) return
        val effect = when (e) {
            Fx.PERFECT -> tick()
            Fx.KILL, Fx.PICKUP, Fx.THAW -> VibrationEffect.createOneShot(12, 120)
            Fx.HIT, Fx.SHIELD_POP -> VibrationEffect.createWaveform(longArrayOf(0, 40, 50, 40), intArrayOf(0, 255, 0, 200), -1)
            Fx.FREEZE -> VibrationEffect.createOneShot(90, 160)
            Fx.SLASH -> VibrationEffect.createOneShot(220, 255)
            Fx.DEATH -> VibrationEffect.createWaveform(longArrayOf(0, 300, 80, 400), intArrayOf(0, 255, 0, 255), -1)
            Fx.MODE -> VibrationEffect.createOneShot(30, 180)
            Fx.NEAR -> VibrationEffect.createOneShot(6, 60)
            Fx.BOSS -> VibrationEffect.createOneShot(160, 255)
            else -> return
        }
        try { v.vibrate(effect) } catch (_: Exception) {}
    }

    private fun tick(): VibrationEffect =
        if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        else VibrationEffect.createOneShot(8, 100)
}
