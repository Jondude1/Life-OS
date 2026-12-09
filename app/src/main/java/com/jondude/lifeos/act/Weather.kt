package com.jondude.lifeos.act

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import com.jondude.lifeos.brain.Http
import com.jondude.lifeos.core.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** Open-Meteo, from the phone's last known rough location. No key, no account. */
object Weather {
    /** Short readout for the HUD, e.g. "34° OVERCAST". Empty until the first fetch. */
    val now = MutableStateFlow("")
    private var lastFetch = 0L
    private var lastText = ""

    private val codes = mapOf(
        0 to "clear", 1 to "mostly clear", 2 to "partly cloudy", 3 to "overcast", 45 to "fog", 48 to "fog",
        51 to "light drizzle", 53 to "drizzle", 55 to "heavy drizzle", 61 to "light rain", 63 to "rain",
        65 to "heavy rain", 66 to "freezing rain", 67 to "freezing rain", 71 to "light snow", 73 to "snow",
        75 to "heavy snow", 77 to "snow grains", 80 to "showers", 81 to "showers", 82 to "heavy showers",
        85 to "snow showers", 86 to "heavy snow showers", 95 to "thunderstorms", 96 to "thunderstorms", 99 to "thunderstorms",
    )

    private fun locate(ctx: Context): Pair<String, String>? {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) try {
            val lm = ctx.getSystemService(LocationManager::class.java)
            val loc = lm.getProviders(true).mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (_: SecurityException) { null } }
                .maxByOrNull { it.time }
            if (loc != null) {
                val lat = "%.3f".format(java.util.Locale.US, loc.latitude)
                val lon = "%.3f".format(java.util.Locale.US, loc.longitude)
                Prefs.sp.edit().putString("wxLat", lat).putString("wxLon", lon).apply()
                return lat to lon
            }
        } catch (_: Exception) {}
        val lat = Prefs.sp.getString("wxLat", "").orEmpty()
        val lon = Prefs.sp.getString("wxLon", "").orEmpty()
        return if (lat.isBlank() || lon.isBlank()) null else lat to lon
    }

    /** Full sentence for Atlas. Cached for ten minutes. */
    suspend fun brief(ctx: Context): String {
        if (System.currentTimeMillis() - lastFetch < 10 * 60_000L && lastText.isNotBlank()) return lastText
        val (lat, lon) = locate(ctx) ?: return "No location yet (allow location in the Systems tab)."
        return try {
            val o = Http.getJson("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&temperature_unit=fahrenheit&wind_speed_unit=mph&forecast_days=1&timezone=auto", timeoutMs = 10_000)
            val text = parse(o)
            if (text.isNotBlank()) { lastText = text; lastFetch = System.currentTimeMillis() }
            text.ifBlank { "The weather service didn't answer." }
        } catch (e: Exception) { "Couldn't get the weather (${e.message?.take(40)})." }
    }

    fun parse(o: JSONObject): String = try {
        val cur = o.getJSONObject("current")
        val day = o.getJSONObject("daily")
        val sky = codes[cur.optInt("weather_code")] ?: "mixed"
        val temp = cur.optDouble("temperature_2m").toInt()
        now.value = "$temp° ${sky.uppercase()}"
        "$temp degrees and $sky, wind ${cur.optDouble("wind_speed_10m").toInt()} mph. " +
            "High ${day.getJSONArray("temperature_2m_max").optDouble(0).toInt()}, low ${day.getJSONArray("temperature_2m_min").optDouble(0).toInt()}, " +
            "${day.getJSONArray("precipitation_probability_max").optInt(0)} percent chance of precipitation."
    } catch (e: Exception) { "" }
}
