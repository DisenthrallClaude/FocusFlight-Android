package com.focusflight.club.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.focusflight.core.data.Booking
import com.focusflight.core.data.FlightSession
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.PortholeView
import com.focusflight.feature.flight.BoardingScreen
import com.focusflight.feature.flight.FlightJourneyScreen
import com.focusflight.feature.flight.Take

/**
 * Deterministic single-screen captures for CI (`--es shot …`):
 *   city:<harbor|isles|delta|bay>[:t]   P10 takeoff over that city, timeline frozen at t (s)
 *   tear:<0…1>                           P7 tear in progress
 *   fall:<0…1>                           P7 stub falling
 *   window:<Clouds|Rainbow|City>[:scene] P11 with the cabin window open
 */
@Composable
fun DebugShot(spec: String, onExit: () -> Unit) {
    val graph = LocalAppGraph.current
    val parts = spec.split(':')
    val booking = remember(spec) {
        val from = graph.airports.nearest(25.8292, 114.9336)
        val to = graph.airports.search("HCZ").firstOrNull() ?: graph.airports.within(from, 400.0).first().first
        val scene = when (parts[0]) { "city" -> parts.getOrElse(1) { "harbor" }; "window" -> parts.getOrElse(2) { "harbor" }; else -> "harbor" }
        Booking(from, to, 30, 322, seat = "19D", scenario = "阅读", scene = scene)
    }
    when (parts[0]) {
        "city" -> {
            remember(spec) { FlightSession.start(booking); 0 }
            FlightJourneyScreen(intro = true, onExit = onExit, freezeAt = parts.getOrNull(2)?.toFloatOrNull() ?: 7.6f)
        }
        "window" -> {
            remember(spec) { FlightSession.start(booking); 0 }
            FlightJourneyScreen(intro = false, onExit = onExit, freezeAt = Take.END, freezeProgress = 0.3f,
                openWindow = runCatching { PortholeView.valueOf(parts.getOrElse(1) { "Clouds" }) }.getOrDefault(PortholeView.Clouds))
        }
        "tear" -> BoardingScreen(booking, onBack = onExit, onTorn = {}, startCheckedIn = true, freezeTear = parts.getOrNull(1)?.toFloatOrNull() ?: 0.55f)
        "fall" -> BoardingScreen(booking, onBack = onExit, onTorn = {}, startCheckedIn = true, freezeTear = 1f, freezeFall = parts.getOrNull(1)?.toFloatOrNull() ?: 0.4f)
        else -> BoardingScreen(booking, onBack = onExit, onTorn = {})
    }
}
