package com.focusflight.feature.focus

import com.focusflight.core.data.tx
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.util.Calendar

/** 05–12 morning · 12–18 afternoon · 18–05 evening (local time). */
fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> tx("Good morning!")
    in 12..17 -> tx("Good afternoon!")
    else -> tx("Good evening!")
}

@Composable
fun rememberGreeting(): String {
    var hour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    LaunchedEffect(Unit) {
        while (true) {
            val c = Calendar.getInstance()
            delay(((60 - c.get(Calendar.SECOND)) * 1000L).coerceAtLeast(1000L))
            hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        }
    }
    return greetingFor(hour)
}

/** Current weather at the user's city (Open-Meteo), refreshed every 15 minutes while on screen. */
@Composable
fun rememberHomeWeather(lat: Double, lon: Double): com.focusflight.core.data.Weather? {
    var w by remember { androidx.compose.runtime.mutableStateOf<com.focusflight.core.data.Weather?>(null) }
    LaunchedEffect(lat, lon) {
        while (true) {
            w = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.focusflight.core.data.WeatherClient.current(lat, lon) } ?: w
            delay(15 * 60_000L)
        }
    }
    return w
}
