package app.foreverbeats

import android.content.Context
import app.foreverbeats.core.Endless
import java.util.Calendar

/** everything saved on the phone: best runs, beats (currency), unlocks, daily/hourly state */
class Progress(ctx: Context) {
    private val p = ctx.getSharedPreferences("fb", Context.MODE_PRIVATE)

    var beats: Int
        get() = p.getInt("beats", 0)
        set(v) = p.edit().putInt("beats", v).apply()

    fun best(id: String) = p.getInt("best_$id", 0)
    fun practiceBest(id: String) = p.getInt("pbest_$id", 0)
    fun attempts(id: String) = p.getInt("att_$id", 0)
    fun addAttempt(id: String) = p.edit().putInt("att_$id", attempts(id) + 1).apply()

    /** saves a run, returns true the first time a level is beaten */
    fun record(id: String, percent: Int, practice: Boolean): Boolean {
        val key = if (practice) "pbest_$id" else "best_$id"
        val old = p.getInt(key, 0)
        if (percent > old) p.edit().putInt(key, percent).apply()
        return !practice && percent >= 100 && old < 100
    }

    // ---------- skins ----------
    val colors = listOf(
        0xFFFFFFFF.toInt() to 0, 0xFFFFE27A.toInt() to 0, 0xFF7AC8FF.toInt() to 30,
        0xFF8CF0C8.toInt() to 30, 0xFFFF7AD9.toInt() to 60, 0xFFFFA57A.toInt() to 60,
        0xFFC6A0FF.toInt() to 100, 0xFFFF4D5E.toInt() to 150, 0xFF4DFFB8.toInt() to 200,
        0xFF000000.toInt() to 400,
    )

    fun owns(i: Int) = colors[i].second == 0 || p.getBoolean("own_$i", false)
    fun buy(i: Int): Boolean {
        if (owns(i)) return true
        val cost = colors[i].second
        if (beats < cost) return false
        beats -= cost
        p.edit().putBoolean("own_$i", true).apply()
        return true
    }
    var colorIndex: Int
        get() = p.getInt("color", 0)
        set(v) = p.edit().putInt("color", v).apply()
    var trail: Boolean
        get() = p.getBoolean("trail", true)
        set(v) = p.edit().putBoolean("trail", v).apply()

    // ---------- daily / hourly ----------
    fun dailyKey(): Long { val c = Calendar.getInstance()
        return Endless.dailyKey(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)) }
    fun hourlyKey(): Long { val c = Calendar.getInstance()
        return Endless.hourlyKey(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY)) }

    fun endlessDone(kind: String, key: Long, i: Int) = p.getBoolean("${kind}_${key}_$i", false)
    fun endlessBest(kind: String, key: Long, i: Int) = p.getInt("${kind}b_${key}_$i", 0)

    /** returns a short reward message, or null if nothing new */
    fun endlessResult(kind: String, key: Long, i: Int, percent: Int): String? {
        val bk = "${kind}b_${key}_$i"
        if (percent > p.getInt(bk, 0)) p.edit().putInt(bk, percent).apply()
        if (percent < 100 || endlessDone(kind, key, i)) return null
        p.edit().putBoolean("${kind}_${key}_$i", true).apply()
        val daily = kind == "daily"
        var gain = if (daily) 10 + i * 5 else 8 + i * 4
        val count = if (daily) Endless.DAILY else Endless.HOURLY
        val all = (0 until count).all { endlessDone(kind, key, it) }
        var msg = "+$gain beats"
        if (all) {
            val bonus = if (daily) 100 else 40
            gain += bonus
            msg = "all ${kind} levels done!  +$gain beats"
            if (daily) {
                val yesterday = p.getLong("streak_last", 0)
                val streak = if (isDayBefore(yesterday, key)) p.getInt("streak", 0) + 1 else 1
                p.edit().putInt("streak", streak).putLong("streak_last", key).apply()
                if (streak > 1) { gain += streak * 10; msg = "all daily levels done!  streak $streak  +$gain beats" }
            }
        }
        beats += gain
        return msg
    }

    val streak: Int get() {
        val last = p.getLong("streak_last", 0)
        return if (last == dailyKey() || isDayBefore(last, dailyKey())) p.getInt("streak", 0) else 0
    }

    private fun isDayBefore(a: Long, b: Long): Boolean {
        if (a == 0L) return false
        val c = Calendar.getInstance()
        c.set((b / 10000).toInt(), ((b / 100) % 100).toInt() - 1, (b % 100).toInt())
        c.add(Calendar.DAY_OF_MONTH, -1)
        return Endless.dailyKey(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)) == a
    }
}
