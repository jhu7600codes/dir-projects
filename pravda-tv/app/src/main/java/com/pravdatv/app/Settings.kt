package com.pravdatv.app

import android.content.SharedPreferences
import androidx.core.content.edit
import com.pravdatv.core.Parental
import java.time.LocalDate

/** everything the app remembers. only numbers and a hashed code: never the kid's photo. */
class Settings(private val p: SharedPreferences) {
    var lastChannel: String
        get() = p.getString("last_channel", "main")!!
        set(v) = p.edit { putString("last_channel", v) }

    /** 720 or 1080 */
    var maxHeight: Int
        get() = p.getInt("max_height", 1080)
        set(v) = p.edit { putInt("max_height", v) }

    /** breaking news cuts into the other channels */
    var breakingNews: Boolean
        get() = p.getBoolean("breaking", true)
        set(v) = p.edit { putBoolean("breaking", v) }

    // --- дети parental controls ---

    val parentalSetUp get() = p.contains("pin_hash")

    var parentalOn: Boolean
        get() = p.getBoolean("parental_on", false)
        set(v) = p.edit { putBoolean("parental_on", v) }

    /** the parents allow the news (the channel and the cut-ins) */
    var kidNews: Boolean
        get() = p.getBoolean("kid_news", false)
        set(v) = p.edit { putBoolean("kid_news", v) }

    /** the day the lock switches itself off (the kid turns 14) */
    var expiresOn: LocalDate?
        get() = p.getString("expires_on", null)?.let { LocalDate.parse(it) }
        set(v) = p.edit { putString("expires_on", v?.toString()) }

    var effectiveAge: Float
        get() = p.getFloat("effective_age", 0f)
        set(v) = p.edit { putFloat("effective_age", v) }

    var ageWhy: String
        get() = p.getString("age_why", "")!!
        set(v) = p.edit { putString("age_why", v) }

    fun setPin(pin: String) {
        val salt = Parental.newSalt()
        p.edit { putString("pin_salt", salt).putString("pin_hash", Parental.hashPin(pin, salt)) }
    }

    fun checkPin(pin: String): Boolean {
        val salt = p.getString("pin_salt", null) ?: return false
        return Parental.hashPin(pin, salt) == p.getString("pin_hash", null)
    }

    /** the lock is on: a code is set, the parents switched it on, and the kid isn't 14 yet */
    fun locked(today: LocalDate): Boolean {
        if (!parentalSetUp || !parentalOn) return false
        val exp = expiresOn ?: return true
        if (!today.isBefore(exp)) {
            // auto-expire: the kid is 14 now
            parentalOn = false
            return false
        }
        return true
    }

    fun clearParental() = p.edit {
        listOf("pin_salt", "pin_hash", "parental_on", "kid_news", "expires_on", "effective_age", "age_why").forEach { remove(it) }
    }
}
