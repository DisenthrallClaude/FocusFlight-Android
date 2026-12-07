package com.focusflight.club.ui

import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LiquidPress
import com.focusflight.core.designsystem.LiquidPreview.pressedSurface
import com.focusflight.core.designsystem.Starfield
import com.focusflight.core.designsystem.components.ChipToggle
import com.focusflight.core.designsystem.components.FFSwitch
import com.focusflight.core.designsystem.components.FlightNavBar
import com.focusflight.core.designsystem.components.FlightTab
import com.focusflight.core.designsystem.components.GlassButton
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.components.TakeoffButton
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
        "moon" -> MoonGate(onEnter = onExit, freeze = when (parts.getOrNull(1)) { "vortex" -> -1f; null -> 0f; else -> parts[1].toFloatOrNull() ?: 0f })
        "seat" -> com.focusflight.feature.flight.CabinScreen(booking.copy(cabin = runCatching { com.focusflight.core.data.Cabin.valueOf(parts.getOrElse(1) { "Economy" }) }.getOrDefault(com.focusflight.core.data.Cabin.Economy),
            seat = parts.getOrElse(2) { "19D" }), onBack = onExit, onBoard = {})
        "member" -> com.focusflight.feature.archive.MembershipPage(onBack = onExit)
        "letter" -> Box(Modifier.fillMaxSize().background(Color(0xFF0E0E10)).padding(top = 160.dp, start = 16.dp, end = 16.dp)) {
            com.focusflight.feature.archive.MembershipLetter(com.focusflight.core.network.MemberState(), Modifier.fillMaxWidth().height(230.dp), onOpen = {}, freeze = parts.getOrNull(1)?.toFloatOrNull() ?: 0f)
        }
        "settings" -> com.focusflight.feature.archive.SettingsPreview(onBack = onExit)
        "home" -> FocusFlightRoot(skipGate = true)
        "glass" -> GlassShowcase()
        "quota" -> Box(Modifier.fillMaxSize().background(Color.Black)) { QuotaSheet(com.focusflight.core.network.MemberState(used = 1), onDismiss = onExit, onMembership = {}) }
        "archive" -> com.focusflight.feature.archive.ArchiveScreen()
        // round 4: P5 auto framing, e.g. route:KWE:CAN (short) / route:PEK:LHR (intercontinental)
        "route" -> {
            val o = graph.airports.search(parts.getOrElse(1) { "PEK" }).firstOrNull() ?: booking.from
            val d = graph.airports.search(parts.getOrElse(2) { "LHR" }).firstOrNull()
            com.focusflight.feature.flight.RoutePlannerScreen(o, onBack = onExit, onStart = {}, initialMinutes = 30, initialDest = d)
        }
        "log" -> FlightLogShot(parts.getOrElse(1) { "card" }, parts.getOrElse(2) { "zh" }, onExit)
        "globe" -> {
            val st = rememberGlobeStateCompat()
            LaunchedEffect(Unit) { parts.getOrNull(2)?.toFloatOrNull()?.let { st.snapZoom(it) } }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                Starfield(Modifier.fillMaxSize())
                com.focusflight.feature.focus.globe.GlobeStage(st, style = parts.getOrNull(1)?.toIntOrNull() ?: 0, interactive = false)
            }
        }
        "map" -> {
            remember(spec) { FlightSession.start(booking); 0 }
            FlightJourneyScreen(intro = false, onExit = onExit, freezeAt = Take.END, freezeProgress = 0.3f,
                lookOverride = runCatching { com.focusflight.feature.flight.map.MapLook.valueOf(parts.getOrElse(1) { "Graphite" }) }.getOrNull())
        }
        "tear" -> BoardingScreen(booking, onBack = onExit, onTorn = {}, startCheckedIn = true, freezeTear = parts.getOrNull(1)?.toFloatOrNull() ?: 0.55f)
        "fall" -> BoardingScreen(booking, onBack = onExit, onTorn = {}, startCheckedIn = true, freezeTear = 1f, freezeFall = parts.getOrNull(1)?.toFloatOrNull() ?: 0.4f)
        else -> BoardingScreen(booking, onBack = onExit, onTorn = {})
    }
}

/** CI capture of the round-3 liquid-glass controls, including a surface frozen mid-press. */
@Composable
fun GlassShowcase() {
    val pressed = remember { LiquidPress() }
    LaunchedEffect(Unit) {
        pressed.at = Offset(260f, 70f)
        pressed.depth.snapTo(1f); pressed.squash.snapTo(0.6f); pressed.ripple.snapTo(0.45f)
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1022), Color(0xFF000000))))) {
        Starfield(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 70.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("Liquid glass · round 3", color = Color.White, style = FFType.display(22.sp))
            MetalButton("Start Focus Flight", {}, height = 56.dp)
            GlassButton("Continue", {}, height = 48.dp)
            Box(Modifier.fillMaxWidth().height(56.dp).pressedSurface(pressed)) {
                Text("Pressed (frozen)", color = Color(0xFF121214), modifier = Modifier.align(Alignment.Center))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassIconButton(FFIcons.Back, {})
                GlassIconButton(FFIcons.Plus, {}, selected = true)
                TakeoffButton({})
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipToggle("阅读", true, {})
                ChipToggle("工作", false, {})
                FFSwitch(true, {})
                FFSwitch(false, {})
            }
            FlightNavBar(selected = FlightTab.Stats, onSelect = {})
        }
    }
}

@Composable
private fun rememberGlobeStateCompat() = com.focusflight.feature.focus.globe.rememberGlobeState(31.2304, 121.4737)

/**
 * Round 4 · FLIGHT LOG layout checks (`--es shot log:<card|folder|fan|detail>:<zh|en>`): seeds three flights with
 * long city / airport names, switches the language, then shows the cards, the folder, the open fan or a detail.
 */
@Composable
private fun FlightLogShot(what: String, lang: String, onExit: () -> Unit) {
    val graph = LocalAppGraph.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var ids by remember { mutableStateOf<List<Long>>(emptyList()) }
    LaunchedEffect(Unit) {
        com.focusflight.core.data.I18n.set(ctx, if (lang == "en") com.focusflight.core.data.AppLanguage.En else com.focusflight.core.data.AppLanguage.Zh)
        graph.flights.clearAll()
        val now = System.currentTimeMillis()
        ids = listOf("PKC" to "URC", "LLF" to "HCZ", "JHG" to "ZUH").mapIndexed { i, (a, b) ->
            val A = graph.airports.search(a).firstOrNull() ?: graph.airports.nearest(53.0, 158.6)
            val B = graph.airports.search(b).firstOrNull() ?: graph.airports.nearest(43.9, 87.5)
            val km = com.focusflight.core.data.Geo.distanceKm(A.lat, A.lon, B.lat, B.lon).toInt()
            graph.flights.record(com.focusflight.core.data.Flight(from = A, to = B, seat = listOf("12K", "3A", "27D")[i], cabin = listOf("Business", "First", "Economy")[i],
                plannedMinutes = 90 + i * 45, focusedSeconds = (90 + i * 45) * 60, distanceKm = km, startedAt = now - i * 86_400_000L, endedAt = now - i * 86_400_000L + 5_400_000L,
                status = if (i == 1) com.focusflight.core.data.FlightStatus.CANCELED else com.focusflight.core.data.FlightStatus.COMPLETED, scenario = listOf("阅读", "Deep work", "创作")[i]))
        }
    }
    val flights by graph.flights.flights().collectAsState(initial = emptyList())
    if (ids.isEmpty() || flights.isEmpty()) { Box(Modifier.fillMaxSize().background(Color.Black)); return }
    when (what) {
        "card" -> Column(Modifier.fillMaxSize().background(Color(0xFF111113)).padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            flights.forEach { com.focusflight.feature.archive.TicketCard(it) }
        }
        "folder" -> com.focusflight.feature.archive.ArchiveScreen()
        "fan" -> Box(Modifier.fillMaxSize().background(Color(0xFF111113))) { com.focusflight.feature.archive.FlightLogFan(flights, open = true, onClose = onExit, onOpenFlight = {}) }
        else -> com.focusflight.feature.archive.FlightDetailPage(ids.first(), onBack = onExit)
    }
}
