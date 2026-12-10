package app.thewind.sky

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.thewind.data.Save
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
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

    private var busy = false

    /** @param force skip the 30 minute cache (the refresh button in settings) */
    suspend fun refresh(ctx: Context, force: Boolean = false) {
        if (busy) return
        busy = true
        if (source == "default") source = "checking..."
        try {
            // never hang on "checking": location 15 s + the weather sources, 45 s tops
            if (withTimeoutOrNull(45_000) { doRefresh(ctx, force) } == null && source == "checking...")
                source = if (Save.cachedWeather() != null) "cached, timed out" else "timed out"
        } catch (e: Exception) {
            if (source == "checking...") source = "error"
        } finally { busy = false }
    }

    private suspend fun doRefresh(ctx: Context, force: Boolean) {
        // cached copy first, so the menu has something right away
        Save.cachedWeather()?.let { (code, time) ->
            runCatching { Weather.valueOf(code) }.getOrNull()?.let {
                current = it; windKmh = Save.cachedWindKmh; source = "cached"
            }
            if (!force && System.currentTimeMillis() - time < CACHE_MS) return
        }
        if (force && source != "checking...") source = "checking..."
        val fresh = if (hasPermission(ctx)) findLocation(ctx) else null
        if (fresh != null) { Save.lastLat = fresh.first.toFloat(); Save.lastLon = fresh.second.toFloat() }
        // no fix right now? the last place we knew is still close enough for weather
        val loc = fresh ?: Save.lastLat.takeIf { !it.isNaN() }?.let { it.toDouble() to Save.lastLon.toDouble() }
        if (loc == null) {
            val approx = withContext(Dispatchers.IO) { wttr(null) }
            if (approx != null) {
                current = approx.first; windKmh = approx.second; source = "live, rough area"
                Save.cacheWeather(approx.first.name); Save.cachedWindKmh = approx.second
                return
            }
            source = when {
                !hasPermission(ctx) -> "no location permission"
                !locationOn(ctx) -> "location is off"
                else -> "no location fix"
            }
            return
        }
        val fetched = withContext(Dispatchers.IO) { openMeteo(loc) ?: wttr(loc) }
        if (fetched != null) {
            current = fetched.first; windKmh = fetched.second; source = "live"
            Save.cacheWeather(fetched.first.name); Save.cachedWindKmh = fetched.second
        } else source = if (Save.cachedWeather() != null) "cached, offline" else "offline"
    }

    private fun locationOn(ctx: Context) = runCatching {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)

    /**
     * a recent saved fix if the phone has one. otherwise listen on every enabled location source at
     * once (network, fused, gps...) and take whichever answers first, 15 s max. an old saved fix
     * (up to a month) is still fine for weather if nothing answers.
     */
    @SuppressLint("MissingPermission")
    private suspend fun findLocation(ctx: Context): Pair<Double, Double>? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
            .filter { it != LocationManager.PASSIVE_PROVIDER }
        val all = runCatching { lm.allProviders }.getOrDefault(emptyList())
        val known = all.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (known != null && System.currentTimeMillis() - known.time < 6 * 3600_000L) return known.latitude to known.longitude
        val fresh = if (providers.isEmpty()) null else withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<Location?> { cont ->
                val listeners = ArrayList<LocationListener>()
                fun done(l: Location?) {
                    if (!cont.isActive) return
                    listeners.forEach { runCatching { lm.removeUpdates(it) } }
                    cont.resume(l)
                }
                for (p in providers) {
                    val listener = object : LocationListener {
                        override fun onLocationChanged(l: Location) = done(l)
                        @Deprecated("old api") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                        override fun onProviderEnabled(p: String) {}
                        override fun onProviderDisabled(p: String) {}
                    }
                    runCatching {
                        lm.requestLocationUpdates(p, 1000L, 0f, listener, Looper.getMainLooper())
                        listeners += listener
                    }
                }
                if (listeners.isEmpty()) done(null)
                cont.invokeOnCancellation { listeners.forEach { runCatching { lm.removeUpdates(it) } } }
            }
        }
        val old = known?.takeIf { System.currentTimeMillis() - it.time < 30 * 24 * 3600_000L }
        return (fresh ?: old)?.let { it.latitude to it.longitude }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "theWIND-android")
        try {
            if (c.responseCode !in 200..299) error("http ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** main source: open-meteo, no key */
    private fun openMeteo(loc: Pair<Double, Double>) = runCatching {
        val body = get("https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=weather_code,wind_speed_10m"
            .format(java.util.Locale.US, loc.first, loc.second))
        val cur = JSONObject(body).getJSONObject("current")
        fromWmo(cur.getInt("weather_code")) to cur.optDouble("wind_speed_10m", 0.0).toFloat()
    }.getOrNull()

    /** backup if open-meteo is down or rate limited: wttr.in, also no key */
    private fun wttr(loc: Pair<Double, Double>?) = runCatching {
        // with no position wttr.in guesses the city from the connection, good enough for a sky
        val body = get(if (loc == null) "https://wttr.in/?format=j1"
            else "https://wttr.in/%.2f,%.2f?format=j1".format(java.util.Locale.US, loc.first, loc.second))
        val cur = JSONObject(body).getJSONArray("current_condition").getJSONObject(0)
        fromWwo(cur.getString("weatherCode").toInt()) to cur.optString("windspeedKmph", "0").toFloat()
    }.getOrNull()

    /** worldweatheronline codes (what wttr.in uses) -> our six skies */
    fun fromWwo(code: Int): Weather = when (code) {
        113 -> Weather.CLEAR
        116, 119, 122 -> Weather.CLOUDY
        143, 248, 260 -> Weather.FOG
        200, 386, 389, 392, 395 -> Weather.STORM
        179, 227, 230, 323, 326, 329, 332, 335, 338, 368, 371, 182, 317, 320, 350, 362, 365, 374, 377 -> Weather.SNOW
        else -> Weather.RAIN
    }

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
