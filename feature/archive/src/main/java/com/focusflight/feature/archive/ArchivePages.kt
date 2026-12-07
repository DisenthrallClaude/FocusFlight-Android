package com.focusflight.feature.archive

import com.focusflight.core.data.tx
import android.content.Intent
import com.focusflight.core.data.formatDistance
import com.focusflight.core.data.LocalDistanceUnit
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.focusflight.core.data.AirplaneMode
import com.focusflight.core.data.AppIcon
import com.focusflight.core.data.DayMath
import com.focusflight.core.data.DistanceUnit
import com.focusflight.core.data.Flight
import com.focusflight.core.data.FlightStatus
import com.focusflight.core.data.HomeMapStyle
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.Preferences
import com.focusflight.core.data.PortholeView
import com.focusflight.core.data.TakeoffCity
import com.focusflight.core.designsystem.tapProbe
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.WorldMap
import com.focusflight.core.designsystem.components.ChipToggle
import com.focusflight.core.designsystem.components.DetailPage
import com.focusflight.core.designsystem.components.FFSwitch
import com.focusflight.core.designsystem.components.GlassCard
import com.focusflight.core.designsystem.components.GlassGroup
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.GroupDivider
import com.focusflight.core.designsystem.components.GroupRow
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberAsset
import com.focusflight.feature.focus.globe.SoftwareGlobe
import com.focusflight.feature.focus.three.FilamentSupport
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ flight detail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlightDetailPage(id: Long, onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val scope = rememberCoroutineScope()
    val flight by graph.flights.flight(id).collectAsState(initial = null)
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    var confirmDelete by remember { mutableStateOf(false) }
    val f = flight
    DetailPage(title = f?.let { "${it.from.iata} → ${it.to.iata}" } ?: "Flight", subtitle = f?.let { "${it.from.city} → ${it.to.city}" }, onBack = onBack) {
        if (f == null) { Text(tx("This flight was removed."), style = FFType.label(12.dsp), color = FFColors.Steel300); return@DetailPage }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TicketCard(f, Modifier) }
        Spacer(Modifier.height(18.du))
        RouteMapCard(listOf(f), Modifier.fillMaxWidth().height(190.du))
        Spacer(Modifier.height(14.du))
        GlassGroup {
            GroupRow(tx("Status"), value = tx(f.status.name.lowercase().replaceFirstChar { it.uppercase() }))
            GroupDivider(); GroupRow(tx("Date"), value = DayMath.fmt("EEE, MMM d, yyyy · HH:mm", f.startedAt))
            GroupDivider(); GroupRow(tx("Focus time"), value = "${f.focusedSeconds / 60} / ${com.focusflight.core.data.Geo.fmtDuration(f.plannedMinutes)}")
            GroupDivider(); GroupRow(tx("Distance"), value = formatDistance(f.distanceKm, prefs.settings.unit))
            GroupDivider(); GroupRow(tx("Seat"), value = "${f.seat} · ${tx(f.cabin)}")
            GroupDivider(); GroupRow(tx("Scenario"), value = f.scenario ?: "—")
        }
        Spacer(Modifier.height(16.du))
        Text(tx("SCENARIO"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.du), verticalArrangement = Arrangement.spacedBy(8.du)) {
            prefs.scenarios.forEach { s -> ChipToggle(s, s == f.scenario, { scope.launch { graph.flights.update(f.copy(scenario = s)) } }, icon = FFIcons.scenarioIcon(s)) }
        }
        Spacer(Modifier.height(20.du))
        GlassGroup {
            val next = if (f.status == FlightStatus.COMPLETED) FlightStatus.CANCELED else FlightStatus.COMPLETED
            GroupRow("Mark as ${next.name.lowercase()}", icon = FFIcons.Check, onClick = { scope.launch { graph.flights.update(f.copy(status = next)) } })
            GroupDivider()
            GroupRow(if (confirmDelete) tx("Tap again to delete") else tx("Delete flight"), icon = FFIcons.Trash, destructive = true, onClick = {
                if (confirmDelete) scope.launch { graph.flights.delete(f.id); onBack() } else confirmDelete = true
            })
        }
    }
}


/**
 * Route map card (flight detail / airports). Round 4: a live MapLibre vector map rendered at the panel's density
 * (crisp at any zoom — the old card stretched a 1365-px world bitmap up to 14×), fitted to the routes, with the
 * great-circle arcs and airports drawn on top from the map's own projection.
 */
@Composable
fun RouteMapCard(flights: List<Flight>, modifier: Modifier) {
    val ds = LocalDesignScale.current
    val controller = com.focusflight.feature.flight.map.rememberMapController()
    val pts = remember(flights) { flights.flatMap { listOf(it.from.lat to it.from.lon, it.to.lat to it.to.lon) } }
    val arcs = remember(flights) { flights.map { f -> (0..48).map { com.focusflight.core.data.Geo.interpolate(f.from.lat, f.from.lon, f.to.lat, f.to.lon, it / 48.0) } } }
    val style = remember { com.focusflight.feature.flight.map.MapStyles.json(com.focusflight.feature.flight.map.MapLook.Graphite, buildings3d = false, labels = true, hillshade = true) }
    val initial = remember(flights) {
        if (pts.isEmpty()) com.focusflight.feature.flight.map.Cam(20.0, 100.0, 0.6)
        else com.focusflight.feature.flight.map.Cam(pts.map { it.first }.average(), pts.map { it.second }.average(), 4.0)
    }
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(controller.ready, flights) {
        if (!controller.ready) return@LaunchedEffect
        if (pts.size >= 2) {
            val all = arcs.flatten()
            val spread = all.maxOf { it.first } - all.minOf { it.first } + all.maxOf { it.second } - all.minOf { it.second }
            if (spread < 0.05) controller.move(initial.copy(zoom = 9.0)) else controller.fit(all, (42 * dens).toInt(), 1)
        }
    }
    GlassCard(modifier.clipToBounds(), padding = 0.du) {
        Box(Modifier.fillMaxSize()) {
            com.focusflight.feature.flight.map.FlightMap(controller, style, initial, Modifier.fillMaxSize(), gestures = false, attributionBottomDp = 4)
            val tick = controller.cameraTick
            Canvas(Modifier.fillMaxSize()) {
                tick.hashCode()
                val u = ds * density
                for (arc in arcs) {
                    val screen = arc.mapNotNull { controller.project(it.first, it.second) }
                    if (screen.size < 2) continue
                    val p = Path().apply { moveTo(screen[0].x, screen[0].y); screen.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(p, Color.Black.copy(alpha = 0.55f), style = Stroke(4f * u, cap = StrokeCap.Round))
                    drawPath(p, FFColors.BrassLight, style = Stroke(1.6f * u, cap = StrokeCap.Round))
                    for (o in listOf(screen.first(), screen.last())) { drawCircle(Color.Black, 4f * u, o); drawCircle(Color.White, 2.6f * u, o) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ airports

@Composable
fun AirportsPage(onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val visits by graph.flights.visits().collectAsState(initial = emptyList())
    val flights by graph.flights.flights().collectAsState(initial = emptyList())
    val plane = rememberAsset("img/airliner_side.png")
    DetailPage(tx("Airports"), onBack, subtitle = "${visits.size} visited · landing at an airport adds it here") {
        if (plane != null) Image(plane, null, Modifier.fillMaxWidth().aspectRatio(plane.width.toFloat() / plane.height), contentScale = ContentScale.Fit)
        Spacer(Modifier.height(10.du))
        RouteMapCard(flights.filter { it.status == FlightStatus.COMPLETED }, Modifier.fillMaxWidth().height(170.du))
        Spacer(Modifier.height(14.du))
        if (visits.isEmpty()) {
            Text(tx("Complete a focus flight to collect your first airport."), style = FFType.label(12.dsp), color = FFColors.Steel300)
        }
        visits.forEach { v ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.du).glass(corner = 14.du, tint = Color(0xFF2A2A2D), alpha = 0.9f, elevation = 6.dp).padding(14.du), verticalAlignment = Alignment.CenterVertically) {
                Text(v.iata, style = FFType.mono(22.dsp, FontWeight.Bold).copy(brush = MetalText))
                Spacer(Modifier.width(14.du))
                Column(Modifier.weight(1f)) {
                    Text(v.city, style = FFType.label(13.dsp, FontWeight.SemiBold), color = FFColors.White)
                    Text(v.name, style = FFType.label(9.5.dsp), color = FFColors.Steel300, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("×${v.visits}", style = FFType.mono(13.dsp, FontWeight.Bold), color = FFColors.Silver100)
                    Text(DayMath.fmt("yyyy/MM/dd", v.lastVisit), style = FFType.label(9.dsp), color = FFColors.Steel400)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ world card

@Composable
fun WorldCardPage(onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val flights by graph.flights.flights().collectAsState(initial = emptyList())
    val visits by graph.flights.visits().collectAsState(initial = emptyList())
    val done = flights.filter { it.status == FlightStatus.COMPLETED }
    val km = done.sumOf { it.distanceKm }
    val minutes = flights.sumOf { it.focusedSeconds } / 60
    DetailPage(tx("World Card"), onBack, subtitle = tx("Your focus, measured in distance")) {
        GlassCard(Modifier.fillMaxWidth().height(200.du).clipToBounds(), padding = 0.du) { WorldCardArt(km, Modifier.fillMaxSize().padding(start = 40.du, top = 10.du), big = true) }
        Spacer(Modifier.height(16.du))
        Row(horizontalArrangement = Arrangement.spacedBy(10.du)) {
            StatTile(tx("Around Earth"), "%.2fx".format(km / 40_075.0), Modifier.weight(1f))
            StatTile(tx("Flown"), formatDistance(km, LocalDistanceUnit.current), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.du))
        Row(horizontalArrangement = Arrangement.spacedBy(10.du)) {
            StatTile(tx("Focus"), "${minutes / 60} h ${minutes % 60} m", Modifier.weight(1f))
            StatTile(tx("Airports"), "${visits.size}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.du))
        Row(horizontalArrangement = Arrangement.spacedBy(10.du)) {
            StatTile(tx("Flights"), "${done.size} / ${flights.size}", Modifier.weight(1f))
            StatTile(tx("Longest"), done.maxByOrNull { it.distanceKm }?.let { formatDistance(it.distanceKm, LocalDistanceUnit.current) } ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.du))
        Text(tx("MILESTONES"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        listOf(tx("Great Wall") to 21_196, tx("Equator") to 40_075, tx("To the Moon") to 384_400).forEach { (name, goal) ->
            val f = (km.toFloat() / goal).coerceIn(0f, 1f)
            Column(Modifier.fillMaxWidth().padding(vertical = 6.du)) {
                Row { Text(name, style = FFType.label(12.dsp), color = FFColors.White, modifier = Modifier.weight(1f)); Text("${(f * 100).toInt()}%", style = FFType.mono(11.dsp), color = FFColors.Steel200) }
                Spacer(Modifier.height(6.du))
                Box(Modifier.fillMaxWidth().height(8.du).clip(CircleShape).background(Color(0xFF2E2E31))) {
                    Box(Modifier.fillMaxWidth(f.coerceAtLeast(0.01f)).height(8.du).background(Brush.horizontalGradient(listOf(Color(0xFFA9A9AE), Color.White)), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    GlassCard(modifier.height(74.du)) {
        Column {
            Text(label, style = FFType.label(10.dsp), color = FFColors.Steel300)
            Spacer(Modifier.height(6.du))
            Text(value, style = FFType.mono(17.dsp, FontWeight.Bold), color = FFColors.White)
        }
    }
}

// ------------------------------------------------------------------ preferences

/**
 * @param onApplyIcon switches the launcher alias (done by the app module, which owns the manifest).
 */
@Composable
fun PreferencePage(page: PrefPage, onBack: () -> Unit, onApplyIcon: (AppIcon) -> Unit = {}, onMembership: () -> Unit = {}) {
    when (page) {
        PrefPage.AirplaneMode -> AirplaneModePage(onBack)
        PrefPage.AppIcon -> AppIconPage(onBack, onApplyIcon)
        PrefPage.HomeMapStyle -> MapStylePage(onBack)
        PrefPage.Scenarios -> ScenariosPage(onBack)
        PrefPage.Settings -> SettingsPage(onBack, onMembership)
    }
}

@Composable
private fun AirplaneModePage(onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
    val granted = runCatching { nm?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)
    DetailPage(tx("Airplane Mode"), onBack, subtitle = tx("Silence notifications while you are in the air")) {
        GlassGroup {
            AirplaneMode.entries.forEachIndexed { i, m ->
                if (i > 0) GroupDivider()
                GroupRow(
                    when (m) { AirplaneMode.NotSet -> tx("Ask me each flight"); AirplaneMode.On -> tx("Do Not Disturb during flights"); AirplaneMode.Off -> tx("Keep notifications on") },
                    onClick = { scope.launch { graph.prefs.update { it.copy(airplaneMode = m) } } },
                    trailing = { if (prefs.airplaneMode == m) Icon(FFIcons.Check, null, tint = FFColors.White, modifier = Modifier.size(16.du)) },
                )
            }
        }
        Spacer(Modifier.height(16.du))
        GlassGroup {
            GroupRow(tx("Do Not Disturb access"), value = if (granted) tx("Granted") else tx("Not granted"), onClick = {
                runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            })
        }
        Spacer(Modifier.height(10.du))
        Text(tx("When on, FocusFlight switches the phone to priority-only Do Not Disturb at takeoff and restores it after landing. Android asks you to grant access once."),
            style = FFType.label(10.5.dsp), color = FFColors.Steel300)
    }
}

@Composable
private fun AppIconPage(onBack: () -> Unit, onApply: (AppIcon) -> Unit) {
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val scope = rememberCoroutineScope()
    DetailPage(tx("App Icon"), onBack, subtitle = tx("Changes the icon on your home screen")) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.du)) {
            AppIcon.entries.forEach { icon ->
                val sel = prefs.appIcon == icon
                Column(Modifier.weight(1f).pressable { scope.launch { graph.prefs.update { it.copy(appIcon = icon) } }; onApply(icon) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    IconPreview(icon, Modifier.fillMaxWidth().aspectRatio(1f), sel)
                    Spacer(Modifier.height(8.du))
                    Text(icon.label, style = FFType.label(12.dsp, if (sel) FontWeight.SemiBold else FontWeight.Normal), color = if (sel) FFColors.White else FFColors.Steel300)
                }
            }
        }
        Spacer(Modifier.height(14.du))
        Text(tx("Your launcher may take a moment to refresh the icon."), style = FFType.label(10.5.dsp), color = FFColors.Steel300)
    }
}

@Composable
fun IconPreview(icon: AppIcon, modifier: Modifier, selected: Boolean) {
    val (a, b, fg) = when (icon) {
        AppIcon.Default -> Triple(Color(0xFF3A3A3D), Color(0xFF111113), Color(0xFFEDEDEF))
        AppIcon.Silver -> Triple(Color(0xFFF2F2F4), Color(0xFF9C9CA1), Color(0xFF1A1A1C))
        AppIcon.Midnight -> Triple(Color(0xFF15151A), Color(0xFF000000), Color(0xFF9A9AA6))
    }
    Box(modifier.clip(RoundedCornerShape(22)).background(Brush.linearGradient(listOf(a, b))).let {
        if (selected) it.background(Color.Transparent) else it
    }, contentAlignment = Alignment.Center) {
        Icon(FFIcons.PlaneDiag, null, tint = fg, modifier = Modifier.fillMaxSize(0.5f))
        if (selected) Canvas(Modifier.fillMaxSize()) { drawRoundRect(Color.White, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.22f), style = Stroke(2.dp.toPx())) }
    }
}

@Composable
private fun MapStylePage(onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val scope = rememberCoroutineScope()
    DetailPage(tx("Home Map Style"), onBack, subtitle = tx("How the globe looks on the Focus screen")) {
        HomeMapStyle.entries.forEach { st ->
            val sel = prefs.homeMapStyle == st
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.du).glass(corner = 16.du, tint = if (sel) Color(0xFF38383B) else Color(0xFF242427), alpha = 0.95f, elevation = 6.dp)
                    .pressable { scope.launch { graph.prefs.update { it.copy(homeMapStyle = st) } } }.padding(12.du),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(64.du)) {
                    SoftwareGlobe(orientation = { 24f to 112f }, framing = { w, h -> Triple(w / 2, h / 2, w / 2 - 1) }, resolution = 1f, brightness = { st.brightness }, animate = false)
                }
                Spacer(Modifier.width(14.du))
                Column(Modifier.weight(1f)) {
                    Text(st.label, style = FFType.label(14.dsp, FontWeight.SemiBold), color = FFColors.White)
                    Text(when (st) { HomeMapStyle.Terra -> tx("Natural monochrome relief"); HomeMapStyle.Graphite -> tx("Darker, low-contrast night look"); HomeMapStyle.Silver -> tx("Bright polished silver"); HomeMapStyle.Satellite -> tx("True-colour Blue Marble with clouds"); HomeMapStyle.City -> tx("City lights on the night side") },
                        style = FFType.label(10.dsp), color = FFColors.Steel300)
                }
                if (sel) Icon(FFIcons.Check, null, tint = FFColors.White, modifier = Modifier.size(18.du))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScenariosPage(onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    fun add() {
        val t = text.trim(); if (t.isEmpty()) return
        scope.launch { graph.prefs.update { if (t in it.scenarios) it else it.copy(scenarios = it.scenarios + t) } }
        text = ""
    }
    DetailPage(tx("Scenarios"), onBack, subtitle = tx("Tags you pick before each flight")) {
        prefs.scenarios.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.du).glass(corner = 14.du, tint = Color(0xFF2A2A2D), alpha = 0.92f, elevation = 4.dp).padding(horizontal = 12.du, vertical = 8.du), verticalAlignment = Alignment.CenterVertically) {
                Icon(FFIcons.scenarioIcon(s), null, tint = FFColors.Silver100, modifier = Modifier.size(18.du))
                Spacer(Modifier.width(10.du))
                Text(s, style = FFType.label(13.dsp), color = FFColors.White, modifier = Modifier.weight(1f))
                if (i > 0) GlassIconButton(FFIcons.ChevronDown, {
                    scope.launch { graph.prefs.update { p -> val l = p.scenarios.toMutableList(); val x = l.removeAt(i); l.add(i - 1, x); p.copy(scenarios = l) } }
                }, size = 30.du, iconSize = 13.du, contentDescription = "Move up", modifier = Modifier.padding(end = 6.du).then(Modifier))
                GlassIconButton(FFIcons.Close, { scope.launch { graph.prefs.update { p -> p.copy(scenarios = p.scenarios - s) } } }, size = 30.du, iconSize = 12.du, contentDescription = "Remove $s")
            }
        }
        Spacer(Modifier.height(12.du))
        Row(Modifier.fillMaxWidth().glass(corner = 22.du, tint = Color(0xFF232326), alpha = 0.95f, elevation = 4.dp).padding(start = 16.du, end = 6.du, top = 6.du, bottom = 6.du), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text(tx("New scenario…"), style = FFType.label(13.dsp), color = FFColors.Steel400)
                BasicTextField(text, { text = it.take(12) }, singleLine = true, textStyle = FFType.label(13.dsp).copy(color = FFColors.White), cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }), modifier = Modifier.fillMaxWidth())
            }
            GlassIconButton(FFIcons.Plus, { add() }, size = 34.du, iconSize = 15.du, contentDescription = "Add scenario", selected = text.isNotBlank())
        }
        Spacer(Modifier.height(14.du))
        GlassGroup { GroupRow(tx("Restore defaults"), onClick = { scope.launch { graph.prefs.update { it.copy(scenarios = Preferences.DEFAULT_SCENARIOS) } } }) }
    }
}

@Composable
private fun SettingsPage(onBack: () -> Unit, onMembership: () -> Unit = {}) {
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableStateOf<String?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    val s = prefs.settings
    fun set(t: (com.focusflight.core.data.Settings) -> com.focusflight.core.data.Settings) { scope.launch { graph.prefs.update { it.copy(settings = t(it.settings)) } } }
    DetailPage(tx("Settings"), onBack) {
        GlassGroup {
            val ctxL = androidx.compose.ui.platform.LocalContext.current
            GroupRow(tx("Language"), icon = FFIcons.Sparkle, value = com.focusflight.core.data.I18n.language.native, onClick = {
                val all = com.focusflight.core.data.AppLanguage.entries
                com.focusflight.core.data.I18n.set(ctxL, all[(com.focusflight.core.data.I18n.language.ordinal + 1) % all.size])
            })
            GroupDivider(); GroupRow(tx("Font"), icon = FFIcons.Sparkle, value = s.font.label + " · " + s.font.sample, onClick = {
                set { it.copy(font = com.focusflight.core.data.FontChoice.entries[(it.font.ordinal + 1) % com.focusflight.core.data.FontChoice.entries.size]) }
            })
            GroupDivider(); GroupRow(tx("Haptics"), icon = FFIcons.Vibrate, trailing = { FFSwitch(s.haptics, { v -> set { it.copy(haptics = v) } }) })
            GroupDivider(); GroupRow(tx("Keep screen on in flight"), icon = FFIcons.Sparkle, trailing = { FFSwitch(s.keepScreenOn, { v -> set { it.copy(keepScreenOn = v) } }) })
            GroupDivider(); GroupRow(tx("Reduce motion"), icon = FFIcons.Clock, trailing = { FFSwitch(s.reduceMotion, { v -> set { it.copy(reduceMotion = v) } }) })
            GroupDivider(); GroupRow(tx("Distance unit"), icon = FFIcons.Route, value = s.unit.label, onClick = { set { it.copy(unit = if (it.unit == DistanceUnit.Km) DistanceUnit.Mi else DistanceUnit.Km) } })
            GroupDivider(); GroupRow(tx("Sounds"), icon = FFIcons.Sparkle, trailing = { FFSwitch(s.sounds, { v -> set { it.copy(sounds = v) }; if (v) { com.focusflight.core.designsystem.FFAudio.enabled = true; com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Chime) } }) })
            GroupDivider(); VolumeRow(s.volume) { v -> com.focusflight.core.designsystem.FFAudio.volume = v; com.focusflight.core.designsystem.FFAudio.applyVolume(); set { it.copy(volume = v) } }
            GroupDivider(); GroupRow(tx("White noise in flight"), icon = FFIcons.Plane, value = s.whiteNoise.label, onClick = {
                val all = com.focusflight.core.data.WhiteNoise.entries
                set { it.copy(whiteNoise = all[(it.whiteNoise.ordinal + 1) % all.size]) }
            })
            GroupDivider(); GroupRow(tx("Weather on Focus"), icon = FFIcons.Weather, trailing = { FFSwitch(s.homeWeather, { v -> set { it.copy(homeWeather = v) } }) })
        }
        Spacer(Modifier.height(16.du))
        Text(tx("GRAPHICS"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        DeviceCheckGroup(s.quality) { q -> set { it.copy(quality = q) } }
        Spacer(Modifier.height(16.du))
        Text(tx("FLIGHT"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        GlassGroup {
            GroupRow(tx("Takeoff city"), icon = FFIcons.Takeoff, value = prefs.takeoffCity.label, onClick = {
                scope.launch { graph.prefs.update { it.copy(takeoffCity = TakeoffCity.entries[(it.takeoffCity.ordinal + 1) % TakeoffCity.entries.size]) } }
            })
            GroupDivider(); GroupRow(tx("In-flight map"), icon = FFIcons.MapLayers, value = tx(prefs.flightMapLook), onClick = {
                val looks = listOf("Graphite", "Satellite", "Streets", "Silver", "Relief")
                scope.launch { graph.prefs.update { it.copy(flightMapLook = looks[(looks.indexOf(it.flightMapLook) + 1).mod(looks.size)]) } }
            })
        }
        Spacer(Modifier.height(16.du))
        Text(tx("PLAN & UPDATES"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        val ctxU = androidx.compose.ui.platform.LocalContext.current
        val member by com.focusflight.core.network.Membership.state.collectAsState()
        var updMsg by remember { mutableStateOf<String?>(null) }
        GlassGroup {
            GroupRow(tx("Member card"), icon = FFIcons.Sparkle, value = if (member.isMember) tx("Member") else tx("Free") + " · " + (if (com.focusflight.core.network.FeatureFlags.DAILY_LIMIT) tx("1 flight a day") else tx("unlimited flights")), onClick = onMembership)
            GroupDivider(); GroupRow(tx("Check for updates automatically"), icon = FFIcons.Clock, trailing = { FFSwitch(s.autoUpdate, { v -> set { it.copy(autoUpdate = v) } }) })
            GroupDivider(); GroupRow(tx("Check for updates"), icon = FFIcons.Takeoff, value = updMsg, onClick = {
                updMsg = tx("Checking…")
                com.focusflight.core.network.Updater.check(ctxU, force = true) { r ->
                    updMsg = when (r) { "available" -> tx("Update available"); "latest" -> tx("You're up to date"); else -> tx("Update server unreachable") }
                }
            })
        }
        Spacer(Modifier.height(16.du))
        Text(tx("DATA"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        GlassGroup {
            GroupRow(tx("Clear sample flights"), icon = FFIcons.Sparkle, onClick = { scope.launch { graph.flights.clearSamples(); cleared = tx("Sample flights removed") } })
            GroupDivider()
            GroupRow(if (confirmAll) tx("Tap again to erase everything") else tx("Erase all flight history"), icon = FFIcons.Trash, destructive = true, onClick = {
                if (confirmAll) scope.launch { graph.flights.clearAll(); confirmAll = false; cleared = tx("All history erased") } else confirmAll = true
            })
        }
        cleared?.let { Spacer(Modifier.height(8.du)); Text(it, style = FFType.label(10.5.dsp), color = FFColors.Steel200) }
        Spacer(Modifier.height(16.du))
        Text(tx("ABOUT"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = SectionLabel)
        Spacer(Modifier.height(8.du))
        GlassGroup {
            GroupRow(tx("3D renderer"), value = if (FilamentSupport.available == true) tx("Filament (GPU)") else tx("CPU fallback"))
            GroupDivider(); GroupRow("GPU", value = FilamentSupport.renderer.take(28).ifBlank { "—" })
            val ctxV = androidx.compose.ui.platform.LocalContext.current
            val ver = remember { runCatching { ctxV.packageManager.getPackageInfo(ctxV.packageName, 0).let { "${it.versionName} (${if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else 0})" } }.getOrDefault("—") }
            GroupDivider(); GroupRow(tx("Version"), value = ver)
        }
        Spacer(Modifier.height(10.du))
        Text("Airports © OurAirports (public domain) · Coastlines © Natural Earth · Airliner model CC0 (tevy.dev) · Map tiles © OpenFreeMap, OpenMapTiles, OpenStreetMap contributors · Weather by Open-Meteo.com · Satellite imagery © EOX IT Services GmbH, Sentinel-2 cloudless (contains modified Copernicus Sentinel data) · Earth textures NASA Visible Earth / Black Marble (public domain) · Fonts: Inter, Space Grotesk, Sora, Manrope, JetBrains Mono, Noto Sans SC, Limelight — SIL Open Font License 1.1 · 阿里妈妈刀隶体 © 淘宝（中国）软件有限公司 (free commercial & embedded use)",
            style = FFType.label(9.dsp), color = FFColors.Steel400)
    }
}


/** CI capture: the Settings page (device check, white noise, font). */
@Composable
fun SettingsPreview(onBack: () -> Unit) = SettingsPage(onBack)

/** Round 4: device check result (tier, GPU, RAM, CPU, Android, AGSL, frame test) + per-effect status + manual tier. */
@Composable
private fun DeviceCheckGroup(quality: com.focusflight.core.data.QualityChoice, onQuality: (com.focusflight.core.data.QualityChoice) -> Unit) {
    val perf = com.focusflight.core.designsystem.FFPerf
    val r = perf.report
    fun tierName(t: com.focusflight.core.designsystem.Tier) = when (t) { com.focusflight.core.designsystem.Tier.High -> tx("High"); com.focusflight.core.designsystem.Tier.Medium -> tx("Medium"); com.focusflight.core.designsystem.Tier.Low -> tx("Low") }
    GlassGroup {
        GroupRow(tx("Graphics quality"), icon = FFIcons.Sparkle, value = quality.label + (if (quality == com.focusflight.core.data.QualityChoice.Auto) " · " + tierName(r.tier) else ""), onClick = {
            val all = com.focusflight.core.data.QualityChoice.entries
            onQuality(all[(quality.ordinal + 1) % all.size])
        }, modifier = Modifier.tapProbe("settings-quality"))
        GroupDivider(); GroupRow(tx("Device check"), value = tx("This device") + ": " + tierName(r.tier) + " · " + tx("score") + " ${r.score}", modifier = Modifier.tapProbe("settings-device-check"))
        GroupDivider(); GroupRow("GPU", value = r.gpu.ifBlank { tx("Checking…") }.take(30))
        GroupDivider(); GroupRow(tx("Memory"), value = if (r.ramMb > 0) ("%.1f GB".format(r.ramMb / 1024f) + (if (r.lowRam) " · low-RAM" else "")) else "—")
        GroupDivider(); GroupRow("CPU", value = "${r.cores} × " + (if (r.maxGhz > 0f) "%.2f GHz".format(r.maxGhz) else "—"))
        GroupDivider(); GroupRow("Android", value = "API ${r.sdk} · AGSL " + (if (r.agsl) tx("supported") else tx("not supported")))
        GroupDivider(); GroupRow(tx("Frame test"), value = if (r.fps > 0f) "%.0f fps · %.0f%% jank".format(r.fps, r.jankPct) else tx("Checking…"))
        perf.effects().forEach { (name, st) ->
            GroupDivider(); GroupRow(tx(name), value = when (st) { "full" -> tx("Supported"); "simplified" -> tx("Simplified"); "static" -> tx("Static"); "off" -> tx("Off"); else -> st })
        }
    }
}

/** Sound-effect volume slider (0…100 %), drag or tap anywhere on the track. */
@Composable
private fun VolumeRow(value: Float, onChange: (Float) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.du, vertical = 10.du), verticalAlignment = Alignment.CenterVertically) {
        Icon(FFIcons.Sparkle, null, tint = FFColors.Steel200, modifier = Modifier.size(17.du))
        Spacer(Modifier.width(10.du))
        Text(tx("Volume"), style = FFType.label(12.5.dsp), color = FFColors.White)
        Spacer(Modifier.width(14.du))
        Box(
            Modifier.weight(1f).height(26.du).pointerInput(Unit) {
                detectTapGestures { o -> v = (o.x / size.width).coerceIn(0f, 1f); onChange(v); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Tick) }
            }.pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { onChange(v); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Tick) }) { ch, _ -> ch.consume(); v = (ch.position.x / size.width).coerceIn(0f, 1f) }
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(4.du).background(Color.White.copy(alpha = 0.1f), CircleShape))
            Box(Modifier.fillMaxWidth(v.coerceIn(0.01f, 1f)).height(4.du).background(Brush.horizontalGradient(listOf(FFColors.BrassDeep, FFColors.Brass)), CircleShape))
            Box(Modifier.fillMaxWidth(v.coerceIn(0.01f, 1f)), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.size(18.du).background(Brush.verticalGradient(listOf(Color.White, Color(0xFFC9C9CE))), CircleShape))
            }
        }
        Spacer(Modifier.width(10.du))
        Text("${(v * 100).toInt()}%", style = FFType.label(10.5.dsp), color = FFColors.Steel300)
    }
}
