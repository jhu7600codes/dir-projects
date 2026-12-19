package app.rmc.data

import android.content.Context
import android.os.Build
import app.rmc.engine.RealisticConfig

enum class TriggerMode { MANUAL, TEMPLATE }

data class Settings(
    val macroName: String = "",
    val macroSource: String = "",
    val volume: Float = 1f,
    val humanize: Boolean = true,
    val includeP2: Boolean = true,
    val p2Pan: Float = 0f,
    /** manual mode start offset, used when auto offset is off */
    val manualOffsetMs: Int = 0,
    /** added to every start (manual, auto detect, restarts). the overlay's +/- changes this live */
    val fineTuneMs: Int = 0,
    /** gain baked into the click samples, with a soft limiter, so they sit way above the game */
    val clickBoostDb: Float = 9f,
    /** small overlay for you only (start, countdown, offset nudge), kept out of the recording */
    val overlay: Boolean = true,
    val record: Boolean = false,
    /** 60 fps detection through android's screen capture (asks once per arm) instead of root screencap */
    val fastCapture: Boolean = true,
    /** levels in the recording's own mix */
    val recGameVolume: Float = 0.35f,
    val recClickVolume: Float = 1f,
    val autoOffset: Boolean = true,
    val trigger: TriggerMode = TriggerMode.MANUAL,
    val volumeKeyStart: Boolean = true,
    val playTemplate: String = "",
    val eclipseTemplate: String = "",
    val matchThreshold: Float = 22f,
    val realistic: Boolean = false,
    val chance: Float = 0.5f,
    val randomRange: Boolean = true,
    val fixedPercent: Float = 40f,
    val minPercent: Float = 15f,
    val maxPercent: Float = 70f,
    val maxFakeDeaths: Int = 3,
    val fastTap: Boolean = true,
    val restartTimeoutMs: Int = 2500,
    val extraRoots: String = "",
    val wallpaperColors: Boolean = false,
    /** bundled click pack: synth, mouse, kenney, snap */
    val samplePack: String = "mouse",
) {
    fun realisticConfig() = RealisticConfig(realistic, chance, randomRange, fixedPercent, minPercent, maxPercent, maxFakeDeaths)
    fun extraRootList() = extraRoots.split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }
}

object SettingsStore {
    private const val FILE = "rmc"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(ctx: Context): Settings {
        val p = prefs(ctx)
        val d = Settings()
        return Settings(
            macroName = p.getString("macroName", d.macroName)!!,
            macroSource = p.getString("macroSource", d.macroSource)!!,
            volume = p.getFloat("volume", d.volume),
            humanize = p.getBoolean("humanize", d.humanize),
            includeP2 = p.getBoolean("includeP2", d.includeP2),
            p2Pan = p.getFloat("p2Pan", d.p2Pan),
            manualOffsetMs = p.getInt("manualOffsetMs", d.manualOffsetMs),
            fineTuneMs = p.getInt("fineTuneMs", d.fineTuneMs),
            clickBoostDb = p.getFloat("clickBoostDb", d.clickBoostDb),
            overlay = p.getBoolean("overlay", d.overlay),
            record = p.getBoolean("record", d.record),
            fastCapture = p.getBoolean("fastCapture", d.fastCapture),
            recGameVolume = p.getFloat("recGameVolume", d.recGameVolume),
            recClickVolume = p.getFloat("recClickVolume", d.recClickVolume),
            autoOffset = p.getBoolean("autoOffset", d.autoOffset),
            trigger = runCatching { TriggerMode.valueOf(p.getString("trigger", d.trigger.name)!!) }.getOrDefault(d.trigger),
            volumeKeyStart = p.getBoolean("volumeKeyStart", d.volumeKeyStart),
            playTemplate = p.getString("playTemplate", d.playTemplate)!!,
            eclipseTemplate = p.getString("eclipseTemplate", d.eclipseTemplate)!!,
            matchThreshold = p.getFloat("matchThreshold", d.matchThreshold),
            realistic = p.getBoolean("realistic", d.realistic),
            chance = p.getFloat("chance", d.chance),
            randomRange = p.getBoolean("randomRange", d.randomRange),
            fixedPercent = p.getFloat("fixedPercent", d.fixedPercent),
            minPercent = p.getFloat("minPercent", d.minPercent),
            maxPercent = p.getFloat("maxPercent", d.maxPercent),
            maxFakeDeaths = p.getInt("maxFakeDeaths", d.maxFakeDeaths),
            fastTap = p.getBoolean("fastTap", d.fastTap),
            restartTimeoutMs = p.getInt("restartTimeoutMs", d.restartTimeoutMs),
            extraRoots = p.getString("extraRoots", d.extraRoots)!!,
            wallpaperColors = p.getBoolean("wallpaperColors", d.wallpaperColors),
            samplePack = p.getString("samplePack", d.samplePack)!!,
        )
    }

    fun save(ctx: Context, s: Settings) {
        prefs(ctx).edit()
            .putString("macroName", s.macroName)
            .putString("macroSource", s.macroSource)
            .putFloat("volume", s.volume)
            .putBoolean("humanize", s.humanize)
            .putBoolean("includeP2", s.includeP2)
            .putFloat("p2Pan", s.p2Pan)
            .putInt("manualOffsetMs", s.manualOffsetMs)
            .putInt("fineTuneMs", s.fineTuneMs)
            .putFloat("clickBoostDb", s.clickBoostDb)
            .putBoolean("overlay", s.overlay)
            .putBoolean("record", s.record)
            .putBoolean("fastCapture", s.fastCapture)
            .putFloat("recGameVolume", s.recGameVolume)
            .putFloat("recClickVolume", s.recClickVolume)
            .putBoolean("autoOffset", s.autoOffset)
            .putString("trigger", s.trigger.name)
            .putBoolean("volumeKeyStart", s.volumeKeyStart)
            .putString("playTemplate", s.playTemplate)
            .putString("eclipseTemplate", s.eclipseTemplate)
            .putFloat("matchThreshold", s.matchThreshold)
            .putBoolean("realistic", s.realistic)
            .putFloat("chance", s.chance)
            .putBoolean("randomRange", s.randomRange)
            .putFloat("fixedPercent", s.fixedPercent)
            .putFloat("minPercent", s.minPercent)
            .putFloat("maxPercent", s.maxPercent)
            .putInt("maxFakeDeaths", s.maxFakeDeaths)
            .putBoolean("fastTap", s.fastTap)
            .putInt("restartTimeoutMs", s.restartTimeoutMs)
            .putString("extraRoots", s.extraRoots)
            .putBoolean("wallpaperColors", s.wallpaperColors)
            .putString("samplePack", s.samplePack)
            .apply()
    }

    /** the overlay nudges the fine tune live; keep it for next time */
    fun addFineTune(ctx: Context, deltaMs: Int): Int {
        val p = prefs(ctx)
        val v = p.getInt("fineTuneMs", 0) + deltaMs
        p.edit().putInt("fineTuneMs", v).apply()
        return v
    }

    /** calibrations are stored per device (build fingerprint) and per trigger, since each has its own lag */
    private fun calKey(t: TriggerMode) = "cal_${Build.FINGERPRINT.hashCode()}_${t.name}"

    fun calibration(ctx: Context, t: TriggerMode): Int? {
        val p = prefs(ctx)
        return if (p.contains(calKey(t))) p.getInt(calKey(t), 0) else null
    }

    fun setCalibration(ctx: Context, t: TriggerMode, ms: Int?) {
        val e = prefs(ctx).edit()
        if (ms == null) e.remove(calKey(t)) else e.putInt(calKey(t), ms)
        e.apply()
    }
}
