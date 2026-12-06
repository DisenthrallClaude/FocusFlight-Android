package com.focusflight.core.data

import android.os.SystemClock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Current conditions from Open-Meteo (free, no key). */
data class Weather(val tempC: Double, val code: Int, val windKmh: Double, val isDay: Boolean = true) {
    val label: String get() = tx(labelEn)
    val labelEn: String get() = when (code) {
        0 -> "Clear"; 1, 2 -> "Partly cloudy"; 3 -> "Overcast"; 45, 48 -> "Fog"
        in 51..57 -> "Drizzle"; in 61..67 -> "Rain"; in 71..77 -> "Snow"; in 80..82 -> "Showers"; in 95..99 -> "Thunderstorm"
        else -> "—"
    }
}

object WeatherClient {
    private val cache = HashMap<String, Pair<Long, Weather>>()

    /** Blocking; call from an IO dispatcher. Cached for 10 minutes per ~10 km cell. */
    fun current(lat: Double, lon: Double): Weather? {
        val key = "%.1f,%.1f".format(lat, lon)
        cache[key]?.let { if (SystemClock.elapsedRealtime() - it.first < 600_000) return it.second }
        return runCatching {
            val u = URL("https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,wind_speed_10m,is_day".format(java.util.Locale.US, lat, lon))
            val c = (u.openConnection() as HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 6000 }
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val cur = JSONObject(body).getJSONObject("current")
            Weather(cur.getDouble("temperature_2m"), cur.getInt("weather_code"), cur.getDouble("wind_speed_10m"), cur.optInt("is_day", 1) == 1)
        }.getOrNull()?.also { cache[key] = SystemClock.elapsedRealtime() to it }
    }
}
