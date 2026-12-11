package app.thewind.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.time.LocalDate

/** one place for everything that survives a restart. compose reads [rev] to notice changes. */
object Save {
    private lateinit var p: SharedPreferences
    private lateinit var filesDir: File
    var rev by mutableIntStateOf(0)
        private set

    fun init(ctx: Context) {
        p = ctx.getSharedPreferences("thewind", Context.MODE_PRIVATE)
        filesDir = ctx.filesDir
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        p.edit().apply(block).apply()
        rev++
    }

    // ---------------- settings ----------------
    var sensitivity: Float
        get() = p.getFloat("sensitivity", 1f)
        set(v) = edit { putFloat("sensitivity", v) }
    /** 0 low, 1 medium, 2 high */
    var quality: Int
        get() = p.getInt("quality", 2)
        set(v) = edit { putInt("quality", v) }
    var musicVolume: Float
        get() = p.getFloat("music", 0.55f)
        set(v) = edit { putFloat("music", v) }
    var sfxVolume: Float
        get() = p.getFloat("sfx", 0.8f)
        set(v) = edit { putFloat("sfx", v) }
    var haptics: Boolean
        get() = p.getBoolean("haptics", true)
        set(v) = edit { putBoolean("haptics", v) }
    var randomWeather: Boolean
        get() = p.getBoolean("random_weather", false)
        set(v) = edit { putBoolean("random_weather", v) }
    var askedLocation: Boolean
        get() = p.getBoolean("asked_location", false)
        set(v) = edit { putBoolean("asked_location", v) }
    var alwaysTutorial: Boolean
        get() = p.getBoolean("always_tutorial", false)
        set(v) = edit { putBoolean("always_tutorial", v) }

    fun tutorialSeen(mode: String) = p.getBoolean("tut_$mode", false)
    fun markTutorialSeen(mode: String) = edit { putBoolean("tut_$mode", true) }
    fun resetTutorials() = edit {
        p.all.keys.filter { it.startsWith("tut_") }.forEach { remove(it) }
    }

    // ---------------- world state ----------------
    var trianUnlocked: Boolean
        get() = p.getBoolean("trian", false)
        set(v) = edit { putBoolean("trian", v) }
    var clockHours: Float
        get() = p.getFloat("clock", 9f)
        set(v) { p.edit().putFloat("clock", v).apply() } // saved a lot, no recompose needed

    // ---------------- cosmetics ----------------
    var bagSkin: String
        get() = p.getString("skin_bag", "plastic")!!
        set(v) = edit { putString("skin_bag", v) }
    var birdSkin: String
        get() = p.getString("skin_bird", "sparrow")!!
        set(v) = edit { putString("skin_bird", v) }
    var humanSkin: String
        get() = p.getString("skin_human", "hoodie")!!
        set(v) = edit { putString("skin_human", v) }
    var trail: String
        get() = p.getString("skin_trail", "none")!!
        set(v) = edit { putString("skin_trail", v) }

    // ---------------- achievements ----------------
    fun hasAchievement(id: String) = p.getBoolean("ach_$id", false)
    /** normal (endless) mode opens up once the first boss in The Story is beaten */
    val normalUnlocked get() = hasAchievement("boss1")
    /** chapter select in The Story, once every boss is beaten */
    val chaptersUnlocked get() = (1..4).all { hasAchievement("boss$it") }
    /** @return true if it was new */
    fun grantAchievement(id: String): Boolean {
        if (hasAchievement(id)) return false
        edit { putBoolean("ach_$id", true) }
        return true
    }

    // ---------------- lifetime stats ----------------
    fun stat(name: String) = p.getFloat("stat_$name", 0f)
    fun addStat(name: String, v: Float) {
        if (v == 0f) return
        p.edit().putFloat("stat_$name", stat(name) + v).apply()
    }

    // ---------------- scores ----------------
    fun best(mode: String) = p.getInt("best_$mode", 0)

    data class Entry(val score: Int, val day: Long, val trian: Boolean)

    fun leaderboard(mode: String): List<Entry> =
        (p.getString("lb_$mode", "") ?: "").split(";").filter { it.isNotBlank() }.mapNotNull {
            val parts = it.split("|")
            runCatching { Entry(parts[0].toInt(), parts[1].toLong(), parts.getOrNull(2) == "t") }.getOrNull()
        }

    /** records a finished run. @return true if it beat the best */
    fun submit(mode: String, score: Int, trian: Boolean): Boolean {
        val isBest = score > best(mode)
        val list = (leaderboard(mode) + Entry(score, LocalDate.now().toEpochDay(), trian))
            .sortedByDescending { it.score }.take(10)
        edit {
            if (isBest) putInt("best_$mode", score)
            putString("lb_$mode", list.joinToString(";") { "${it.score}|${it.day}|${if (it.trian) "t" else "n"}" })
        }
        return isBest
    }

    // ---------------- daily ----------------
    fun dailyBest(day: Long) = p.getInt("daily_$day", 0)
    fun submitDaily(day: Long, score: Int) {
        if (score > dailyBest(day)) edit { putInt("daily_$day", score) }
    }
    fun dailyStreak(): Int = p.getInt("daily_streak", 0)
    fun markDailyDone(day: Long) {
        val last = p.getLong("daily_last", -10)
        if (last == day) return
        val streak = if (last == day - 1) dailyStreak() + 1 else 1
        edit { putLong("daily_last", day); putInt("daily_streak", streak) }
    }

    // ---------------- weather cache ----------------
    fun cachedWeather(): Pair<String, Long>? {
        val w = p.getString("wx_code", null) ?: return null
        return w to p.getLong("wx_time", 0)
    }
    var cachedWindKmh: Float
        get() = p.getFloat("wx_wind", 0f)
        set(v) { p.edit().putFloat("wx_wind", v).apply() }
    /** last place we got weather for, so a missing gps fix doesn't mean no weather */
    var lastLat: Float
        get() = p.getFloat("wx_lat", Float.NaN)
        set(v) { p.edit().putFloat("wx_lat", v).apply() }
    var lastLon: Float
        get() = p.getFloat("wx_lon", Float.NaN)
        set(v) { p.edit().putFloat("wx_lon", v).apply() }
    fun cacheWeather(code: String) = edit { putString("wx_code", code); putLong("wx_time", System.currentTimeMillis()) }

    // ---------------- ghosts ----------------
    private fun ghostFile(mode: String) = File(filesDir, "ghost_$mode.bin")
    fun saveGhost(mode: String, data: FloatArray) {
        runCatching {
            val bytes = java.nio.ByteBuffer.allocate(data.size * 4)
            data.forEach { bytes.putFloat(it) }
            ghostFile(mode).writeBytes(bytes.array())
        }
    }
    fun loadGhost(mode: String): FloatArray? = runCatching {
        val f = ghostFile(mode)
        if (!f.exists()) return null
        val buf = java.nio.ByteBuffer.wrap(f.readBytes())
        FloatArray(buf.remaining() / 4) { buf.getFloat() }
    }.getOrNull()

    fun bump() { rev++ }
}
