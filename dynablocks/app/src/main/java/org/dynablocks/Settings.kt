package org.dynablocks

import android.content.Context

data class Settings(
    /** auto resolution: scales 35..100% to hold the target fps, learns where your phone settles */
    val dynamic: Boolean = true,
    /** fixed render scale when [dynamic] is off. 0.35..1.0 */
    val manualScale: Float = 1f,
    /** where auto resolution settled last time; next game starts there */
    val learnedScale: Float = 0f,
    val fpsCounter: Boolean = false,
    /** show how fast the game runs vs real time (the game slows down under 20 fps) */
    val gameSpeed: Boolean = false,
    /** 0 = unlocked, otherwise page frames are capped to this */
    val fpsLock: Int = 30,
    /** game shadows (the shadow map pass is the most expensive thing in the game) */
    val shadows: Boolean = false,
    /** max devicePixelRatio the page sees. 0 = native (game then uses min(dpr, 2)) */
    val dprCap: Float = 1f,
    val antialias: Boolean = false,
    val blockAds: Boolean = true,
    /** experimental native front end (1.14.12-EXP): site pages as native screens, game in the webview */
    val nativeUi: Boolean = false,
) {
    companion object {
        private const val FILE = "settings"
        val DPR_CHOICES = floatArrayOf(1f, 1.5f, 0f)
        const val MIN_SCALE = 0.35f

        fun load(ctx: Context): Settings {
            val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val d = Settings()
            return Settings(
                dynamic = p.getBoolean("dynamic", d.dynamic),
                manualScale = p.getFloat("manualScale", d.manualScale).coerceIn(MIN_SCALE, 1f),
                learnedScale = p.getFloat("learnedScale", 0f),
                fpsCounter = p.getBoolean("fpsCounter", d.fpsCounter),
                gameSpeed = p.getBoolean("gameSpeed", d.gameSpeed),
                fpsLock = p.getInt("fpsLock", d.fpsLock),
                shadows = p.getBoolean("shadows", d.shadows),
                dprCap = p.getFloat("dprCap", d.dprCap).takeIf { v -> DPR_CHOICES.any { it == v } } ?: d.dprCap,
                antialias = p.getBoolean("antialias", d.antialias),
                blockAds = p.getBoolean("blockAds", d.blockAds),
                nativeUi = p.getBoolean("nativeUi", d.nativeUi),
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
            .putFloat("learnedScale", learnedScale)
            .putBoolean("fpsCounter", fpsCounter)
            .putBoolean("gameSpeed", gameSpeed)
            .putInt("fpsLock", fpsLock)
            .putBoolean("shadows", shadows)
            .putFloat("dprCap", dprCap)
            .putBoolean("antialias", antialias)
            .putBoolean("blockAds", blockAds)
            .putBoolean("nativeUi", nativeUi)
            .apply()
    }
}
