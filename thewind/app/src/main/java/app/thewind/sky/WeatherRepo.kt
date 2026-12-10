package app.thewind.sky

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.thewind.data.Save
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.random.Random

enum class Weather(val label: String) {
    CLEAR("clear"), CLOUDY("cloudy"), RAIN("rain"), SNOW("snow"), FOG("fog"), STORM("storm")
}

/**
 * real weather from open-meteo (no key). coarse location only, cached for 30 minutes,
 * and if anything goes wrong (offline, denied, no fix) we just fall back quietly.
 */
object WeatherRepo {
    private const val CACHE_MS = 30 * 60 * 1000L

    var current by mutableStateOf(Weather.CLEAR)
        private set
    var source by mutableStateOf("default")
        private set
    var windKmh = 0f
        private set

    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** the weather a new run should use */
    fun forRun(): Weather = if (Save.randomWeather) randomWeather() else current

    fun randomWeather(): Weather {
        val r = Random.nextFloat()
        return when {
            r < 0.34f -> Weather.CLEAR
            r < 0.56f -> Weather.CLOUDY
            r < 0.72f -> Weather.RAIN
            r < 0.83f -> Weather.SNOW
            r < 0.92f -> Weather.FOG
            else -> Weather.STORM
        }
    }

    suspend fun refresh(ctx: Context) {
        // cached copy first, so the menu has something right away
        Save.cachedWeather()?.let { (code, time) ->
            runCatching { Weather.valueOf(code) }.getOrNull()?.let {
                current = it; windKmh = Save.cachedWindKmh; source = "cached"
            }
            if (System.currentTimeMillis() - time < CACHE_MS) return
        }
        if (!hasPermission(ctx)) { if (source == "default") source = "no location"; return }
        val loc = lastLocation(ctx) ?: run { if (source == "default") source = "no location fix"; return }
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val url = URL(
                    "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=weather_code,wind_speed_10m"
                        .format(java.util.Locale.US, loc.first, loc.second)
                )
                val c = url.openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000
                c.setRequestProperty("User-Agent", "theWIND-android")
                val body = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val cur = JSONObject(body).getJSONObject("current")
                fromWmo(cur.getInt("weather_code")) to cur.optDouble("wind_speed_10m", 0.0).toFloat()
            }.getOrNull()
        }
        if (fetched != null) {
            current = fetched.first; windKmh = fetched.second; source = "live"
            Save.cacheWeather(fetched.first.name); Save.cachedWindKmh = fetched.second
        } else if (source == "default") source = "offline"
    }

    @SuppressLint("MissingPermission")
    private fun lastLocation(ctx: Context): Pair<Double, Double>? = runCatching {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.let { it.latitude to it.longitude }
    }.getOrNull()

    /** wmo weather interpretation codes -> our six skies */
    fun fromWmo(code: Int): Weather = when (code) {
        0, 1 -> Weather.CLEAR
        2, 3 -> Weather.CLOUDY
        45, 48 -> Weather.FOG
        in 51..67, in 80..82 -> Weather.RAIN
        in 71..77, 85, 86 -> Weather.SNOW
        in 95..99 -> Weather.STORM
        else -> Weather.CLOUDY
    }
}
