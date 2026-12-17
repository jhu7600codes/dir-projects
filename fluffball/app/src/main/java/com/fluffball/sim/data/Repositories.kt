package com.fluffball.sim.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fluffball.sim.pet.PetStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.petStore: DataStore<Preferences> by preferencesDataStore(name = "pet")
private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

private fun DataStore<Preferences>.safeData(): Flow<Preferences> =
    data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

class PetRepository(private val context: Context) {
    private object K {
        val happiness = floatPreferencesKey("happiness")
        val energy = floatPreferencesKey("energy")
        val social = floatPreferencesKey("social")
        val fear = floatPreferencesKey("fear")
        val grump = floatPreferencesKey("grump")
        val curiosity = floatPreferencesKey("curiosity")
        val bornAt = longPreferencesKey("born_at")
        val lastUpdated = longPreferencesKey("last_updated")
        val interactions = longPreferencesKey("interactions")
    }

    /** null when the pet was never saved (first launch). */
    suspend fun load(): PetStats? {
        val p = context.petStore.safeData().first()
        val last = p[K.lastUpdated] ?: return null
        val d = PetStats()
        return PetStats(
            happiness = p[K.happiness] ?: d.happiness,
            energy = p[K.energy] ?: d.energy,
            social = p[K.social] ?: d.social,
            fear = p[K.fear] ?: 0f,
            grump = p[K.grump] ?: 0f,
            curiosity = p[K.curiosity] ?: d.curiosity,
            bornAt = p[K.bornAt] ?: last,
            lastUpdated = last,
            interactions = p[K.interactions] ?: 0L,
        )
    }

    suspend fun save(s: PetStats) {
        try {
            context.petStore.edit { p ->
                p[K.happiness] = s.happiness
                p[K.energy] = s.energy
                p[K.social] = s.social
                p[K.fear] = s.fear
                p[K.grump] = s.grump
                p[K.curiosity] = s.curiosity
                p[K.bornAt] = s.bornAt
                p[K.lastUpdated] = s.lastUpdated
                p[K.interactions] = s.interactions
            }
        } catch (_: IOException) {
            // disk full or similar: the pet keeps living in memory and the next save retries
        }
    }
}

data class AppSettings(
    val apiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val baseUrl: String = DEFAULT_BASE_URL,
    val timerSeconds: Int = 30,
    val autoLook: Boolean = false,
    val eyesOn: Boolean = false,
    val earsOn: Boolean = false,
    val useFrontCamera: Boolean = false,
    val loudThresholdDb: Float = -14f,
    val furColor: Int = 0,
) {
    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }
}

class SettingsRepository(private val context: Context) {
    private object K {
        val apiKey = stringPreferencesKey("api_key")
        val model = stringPreferencesKey("model")
        val baseUrl = stringPreferencesKey("base_url")
        val timer = intPreferencesKey("timer_seconds")
        val autoLook = booleanPreferencesKey("auto_look")
        val eyes = booleanPreferencesKey("eyes_on")
        val ears = booleanPreferencesKey("ears_on")
        val front = booleanPreferencesKey("front_camera")
        val loud = floatPreferencesKey("loud_db")
        val fur = intPreferencesKey("fur_color")
    }

    val settings: Flow<AppSettings> = context.settingsStore.safeData().map { p ->
        val d = AppSettings()
        AppSettings(
            apiKey = p[K.apiKey] ?: d.apiKey,
            model = p[K.model] ?: d.model,
            baseUrl = p[K.baseUrl] ?: d.baseUrl,
            timerSeconds = p[K.timer] ?: d.timerSeconds,
            autoLook = p[K.autoLook] ?: d.autoLook,
            eyesOn = p[K.eyes] ?: d.eyesOn,
            earsOn = p[K.ears] ?: d.earsOn,
            useFrontCamera = p[K.front] ?: d.useFrontCamera,
            loudThresholdDb = p[K.loud] ?: d.loudThresholdDb,
            furColor = p[K.fur] ?: d.furColor,
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        try {
            context.settingsStore.edit { p ->
                val cur = AppSettings(
                    apiKey = p[K.apiKey] ?: "",
                    model = p[K.model] ?: AppSettings.DEFAULT_MODEL,
                    baseUrl = p[K.baseUrl] ?: AppSettings.DEFAULT_BASE_URL,
                    timerSeconds = p[K.timer] ?: 30,
                    autoLook = p[K.autoLook] ?: false,
                    eyesOn = p[K.eyes] ?: false,
                    earsOn = p[K.ears] ?: false,
                    useFrontCamera = p[K.front] ?: false,
                    loudThresholdDb = p[K.loud] ?: -14f,
                    furColor = p[K.fur] ?: 0,
                )
                val n = transform(cur)
                p[K.apiKey] = n.apiKey
                p[K.model] = n.model
                p[K.baseUrl] = n.baseUrl
                p[K.timer] = n.timerSeconds
                p[K.autoLook] = n.autoLook
                p[K.eyes] = n.eyesOn
                p[K.ears] = n.earsOn
                p[K.front] = n.useFrontCamera
                p[K.loud] = n.loudThresholdDb
                p[K.fur] = n.furColor
            }
        } catch (_: IOException) {
        }
    }
}
