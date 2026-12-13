package com.dirprojects.dynablocks

import android.content.Context

data class Settings(
    val dynamic: Boolean = true,
    /** render scale when [dynamic] is off, ceiling when it's on. 0.5..1.0 */
    val manualScale: Float = 1f,
    val fpsCounter: Boolean = false,
) {
    companion object {
        private const val FILE = "settings"

        fun load(ctx: Context): Settings {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return Settings(
                dynamic = p.getBoolean("dynamic", true),
                manualScale = p.getFloat("manualScale", 1f).coerceIn(0.5f, 1f),
                fpsCounter = p.getBoolean("fpsCounter", false),
            )
        }
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("dynamic", dynamic)
            .putFloat("manualScale", manualScale)
            .putBoolean("fpsCounter", fpsCounter)
            .apply()
    }
}
