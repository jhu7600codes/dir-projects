package org.dynablocks

import android.content.Context

data class Settings(
    val dynamic: Boolean = true,
    /** render scale when [dynamic] is off, ceiling when it's on. 0.5..1.0 */
    val manualScale: Float = 1f,
    val fpsCounter: Boolean = false,
    /** show how fast the game runs vs real time (the game slows down under 20 fps) */
    val gameSpeed: Boolean = false,
    /** 0 = unlocked, otherwise page frames are capped to this */
    val fpsLock: Int = 30,
    /** max devicePixelRatio the page sees. 0 = native (game then uses min(dpr, 2)) */
    val dprCap: Float = 1f,
    val antialias: Boolean = false,
    val blockAds: Boolean = true,
) {
    companion object {
        private const val FILE = "settings"
        val DPR_CHOICES = floatArrayOf(1f, 1.5f, 0f)

        fun load(ctx: Context): Settings {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val d = Settings()
            return Settings(
                dynamic = p.getBoolean("dynamic", d.dynamic),
                manualScale = p.getFloat("manualScale", d.manualScale).coerceIn(0.5f, 1f),
                fpsCounter = p.getBoolean("fpsCounter", d.fpsCounter),
                gameSpeed = p.getBoolean("gameSpeed", d.gameSpeed),
                fpsLock = p.getInt("fpsLock", d.fpsLock),
                dprCap = p.getFloat("dprCap", d.dprCap).takeIf { v -> DPR_CHOICES.any { it == v } } ?: d.dprCap,
                antialias = p.getBoolean("antialias", d.antialias),
                blockAds = p.getBoolean("blockAds", d.blockAds),
            )
        }
    }

    /** changes the page only picks up when its renderer is created */
    fun needsReload(old: Settings) =
        dprCap != old.dprCap || antialias != old.antialias || blockAds != old.blockAds

    fun save(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("dynamic", dynamic)
            .putFloat("manualScale", manualScale)
            .putBoolean("fpsCounter", fpsCounter)
            .putBoolean("gameSpeed", gameSpeed)
            .putInt("fpsLock", fpsLock)
            .putFloat("dprCap", dprCap)
            .putBoolean("antialias", antialias)
            .putBoolean("blockAds", blockAds)
            .apply()
    }
}
