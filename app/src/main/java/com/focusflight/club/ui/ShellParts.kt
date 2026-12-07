package com.focusflight.club.ui

import com.focusflight.core.designsystem.tapProbe
import com.focusflight.core.data.tx
import android.content.ComponentName
import com.focusflight.core.data.LocalDistanceUnit
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.focusflight.core.data.ActiveFlight
import com.focusflight.core.data.AppIcon
import com.focusflight.core.data.FlightStatus
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.bottomInset
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.location.Place
import com.focusflight.feature.focus.globe.GlobeRoute
import com.focusflight.feature.focus.globe.GlobeStage
import com.focusflight.feature.focus.globe.rememberGlobeState
import kotlinx.coroutines.delay

/** Pill shown on the home tabs while a flight is in the air; tap to return to the cockpit view. */
@Composable
fun InFlightBanner(a: ActiveFlight, modifier: Modifier, onClick: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val mins = ((a.remainingMs(now) + 59_999) / 60_000).toInt()
    Row(
        modifier.padding(top = topInset(10.du)).glass(corner = 16.du, tint = Color(0xFF2A2A2D), alpha = 0.92f)
            .pressable(onClick = onClick).padding(horizontal = 12.du, vertical = 7.du),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.du).background(if (a.paused) Color(0xFF9A9A9E) else Color(0xFF7CFFA0), CircleShape))
        Spacer(Modifier.width(7.du))
        Icon(FFIcons.PlaneRight, null, tint = Color.White, modifier = Modifier.size(12.du))
        Spacer(Modifier.width(6.du))
        Text("${a.booking.from.iata} → ${a.booking.to.iata} · ${if (a.paused) "Paused" else "$mins min left"}", style = FFType.label(10.dsp, FontWeight.Medium), color = Color.White)
    }
}

/** Full-screen interactive globe with every flown route (Archive "Explore in 3D", Stats globe). */
@Composable
fun GlobeScreen(place: Place, onBack: () -> Unit) {
    val graph = LocalAppGraph.current
    val flights by graph.flights.flights().collectAsState(initial = emptyList())
    val visits by graph.flights.visits().collectAsState(initial = emptyList())
    val state = rememberGlobeState(place.lat, place.lon)
    BackHandler { onBack() }
    Box(Modifier.fillMaxSize().background(FFColors.Space)) {
        com.focusflight.core.designsystem.Starfield(Modifier.fillMaxSize())
        GlobeStage(
            state = state, interactive = true, visible = true, showPin = true,
            routes = flights.map { GlobeRoute(it.from.lat, it.from.lon, it.to.lat, it.to.lon, it.status == FlightStatus.COMPLETED) },
        )
        Box(Modifier.fillMaxWidth().height(180.du).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))))
        Row(Modifier.padding(top = topInset(16.du), start = 18.du, end = 18.du), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(FFIcons.Back, onBack, contentDescription = "Back")
            Spacer(Modifier.width(12.du))
            Column {
                Text(tx("Your Globe"), style = FFType.display(22.dsp), color = Color.White)
                Text(tx("Drag to spin · it returns home by itself"), style = FFType.label(9.5.dsp), color = FFColors.Steel300)
            }
        }
        val completed = flights.filter { it.status == FlightStatus.COMPLETED }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset(26.du), start = 18.du, end = 18.du).fillMaxWidth()
                .glass(corner = 18.du, tint = Color(0xFF222224), alpha = 0.9f).padding(16.du),
        ) {
            GlobeStat(tx("Flights"), "${completed.size}", Modifier.weight(1f))
            GlobeStat(tx("Airports"), "${visits.size}", Modifier.weight(1f))
            GlobeStat(tx("Distance"), com.focusflight.core.data.formatDistance(completed.sumOf { it.distanceKm }, LocalDistanceUnit.current), Modifier.weight(1.3f))
            GlobeStat(tx("Focus"), "${completed.sumOf { it.focusedSeconds } / 3600}h ${(completed.sumOf { it.focusedSeconds } / 60) % 60}m", Modifier.weight(1.2f))
        }
    }
}

@Composable
private fun GlobeStat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = FFType.label(9.dsp), color = FFColors.Steel300)
        Spacer(Modifier.height(3.du))
        Text(value, style = FFType.label(14.dsp, FontWeight.SemiBold), color = Color.White, maxLines = 1)
    }
}

/** Switches the launcher icon by enabling exactly one activity-alias. */
object AppIconSwitcher {
    fun apply(context: Context, icon: AppIcon) {
        val pm = context.packageManager
        AppIcon.entries.forEach { i ->
            val cn = ComponentName(context.packageName, "com.focusflight.club" + i.alias)
            val state = if (i == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching { pm.setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP) }
        }
    }
}

/**
 * Airplane Mode = "Not set" asks at every boarding: Do Not Disturb for this flight or not, optionally
 * remembered (writes the preference, so the next flight goes straight to takeoff).
 */
@Composable
fun AirplaneAskSheet(onChoice: (dnd: Boolean, remember: Boolean) -> Unit, onDismiss: () -> Unit) {
    var rememberIt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val enter = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.spring(0.8f, 220f)) }
    BackHandler { onDismiss() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value * 0.6f }.background(Color.Black).pressable(scaleDown = 1f, onClick = onDismiss))
        Column(
            Modifier.align(Alignment.BottomCenter).padding(start = 14.du, end = 14.du, bottom = bottomInset(18.du)).fillMaxWidth()
                .graphicsLayer { translationY = (1f - enter.value) * 420f * density }
                .glass(corner = 24.du, tint = Color(0xFF222224), alpha = 0.97f, elevation = 30.dp).padding(20.du),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.du).background(Brush.radialGradient(listOf(Color(0xFF8A7E72), Color(0xFF5E554C))), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(FFIcons.Plane, null, tint = Color.White, modifier = Modifier.size(18.du))
                }
                Spacer(Modifier.width(12.du))
                Column {
                    Text(tx("Airplane mode for this flight?"), style = FFType.label(15.dsp, FontWeight.SemiBold), color = Color.White)
                    Text(tx("Do Not Disturb silences notifications until you land."), style = FFType.label(10.5.dsp), color = FFColors.Steel300)
                }
            }
            Spacer(Modifier.height(16.du))
            com.focusflight.core.designsystem.components.MetalButton(tx("Turn on Do Not Disturb"), { onChoice(true, rememberIt) }, height = 46.du)
            Spacer(Modifier.height(9.du))
            com.focusflight.core.designsystem.components.GlassButton(tx("Not this time"), { onChoice(false, rememberIt) }, height = 42.du)
            Spacer(Modifier.height(12.du))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tx("Remember my choice"), style = FFType.label(12.dsp), color = FFColors.Silver100, modifier = Modifier.weight(1f))
                com.focusflight.core.designsystem.components.FFSwitch(rememberIt, { rememberIt = it })
            }
        }
    }
}


/** Free plan: one flight per local day. Shown when Board is tapped with today's flight already flown. */
@Composable
fun QuotaSheet(m: com.focusflight.core.network.MemberState, onDismiss: () -> Unit, onMembership: () -> Unit) {
    val enter = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, androidx.compose.animation.core.spring(0.8f, 220f)) }
    var left by remember { mutableLongStateOf(com.focusflight.core.network.Membership.msUntilReset()) }
    LaunchedEffect(Unit) { while (true) { left = com.focusflight.core.network.Membership.msUntilReset(); delay(1000) } }
    BackHandler { onDismiss() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value * 0.6f }.background(Color.Black).pressable(scaleDown = 1f, onClick = onDismiss))
        Column(
            Modifier.align(Alignment.BottomCenter).padding(start = 14.du, end = 14.du, bottom = bottomInset(18.du)).fillMaxWidth()
                .graphicsLayer { translationY = (1f - enter.value) * 420f * density }
                .glass(corner = 26.du, tint = Color(0xFF15171C), alpha = 0.98f, elevation = 30.dp).padding(22.du),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // a small night-sky medallion with a crescent: "the gate is closed for tonight"
            androidx.compose.foundation.Canvas(Modifier.size(64.du)) {
                drawCircle(Brush.radialGradient(listOf(Color(0xFF1C2B48), Color(0xFF0A0F1C)), center, size.minDimension / 2), size.minDimension / 2)
                drawCircle(FFColors.Brass.copy(alpha = 0.7f), size.minDimension / 2, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * density))
                val r = size.minDimension * 0.24f
                drawCircle(Color(0xFFEDE6D2), r, center)
                drawCircle(Color(0xFF14203A), r * 0.92f, center + androidx.compose.ui.geometry.Offset(r * 0.42f, -r * 0.22f))
                for ((x, y) in listOf(0.22f to 0.3f, 0.78f to 0.7f, 0.7f to 0.24f, 0.3f to 0.76f)) drawCircle(Color.White.copy(alpha = 0.7f), 1.1f * density, androidx.compose.ui.geometry.Offset(size.width * x, size.height * y))
            }
            Spacer(Modifier.height(14.du))
            Text(tx("TODAY'S FLIGHT IS COMPLETE"), style = FFType.label(10.dsp, FontWeight.SemiBold).copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.16f, androidx.compose.ui.unit.TextUnitType.Em)), color = FFColors.Brass)
            Spacer(Modifier.height(8.du))
            Text(tx("Come back tomorrow"), style = FFType.display(24.dsp), color = Color.White, modifier = Modifier.tapProbe("quota-sheet"))
            Spacer(Modifier.height(6.du))
            Text(tx("The free plan flies once a day. Your next flight opens at midnight."), style = FFType.label(11.dsp), color = FFColors.Steel200,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(16.du))
            val h = left / 3_600_000; val mi = (left / 60_000) % 60; val se = (left / 1000) % 60
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf("%02d".format(h) to tx("h"), "%02d".format(mi) to tx("min"), "%02d".format(se) to tx("s")).forEachIndexed { i, (v, u) ->
                    if (i > 0) Text(":", style = FFType.mono(26.dsp), color = FFColors.Steel400, modifier = Modifier.padding(horizontal = 4.du))
                    Column(Modifier.glass(corner = 12.du, tint = Color(0xFF222630), alpha = 0.95f, elevation = 4.dp).padding(horizontal = 12.du, vertical = 8.du), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, style = FFType.mono(26.dsp, FontWeight.Bold), color = Color.White)
                        Text(u, style = FFType.label(8.5.dsp), color = FFColors.Steel300)
                    }
                }
            }
            Spacer(Modifier.height(18.du))
            com.focusflight.core.designsystem.components.MetalButton(tx("OK"), onDismiss, height = 46.du)
            Spacer(Modifier.height(8.du))
            Text(tx("Membership plan coming soon"), style = FFType.label(10.dsp, FontWeight.Medium), color = FFColors.Steel400,
                modifier = Modifier.pressable(scaleDown = 0.97f, onClick = onMembership).padding(6.du))
        }
    }
}

/** In-app update card: offer → download with progress → verify → system installer. */
@Composable
fun androidx.compose.foundation.layout.BoxScope.UpdateCard() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st by com.focusflight.core.network.Updater.state.collectAsState()
    val info = when (val s = st) {
        is com.focusflight.core.network.UpdateState.Available -> s.info
        is com.focusflight.core.network.UpdateState.Downloading -> s.info
        is com.focusflight.core.network.UpdateState.Ready -> s.info
        is com.focusflight.core.network.UpdateState.Failed -> s.info
        else -> null
    } ?: return
    val zh = com.focusflight.core.data.I18n.zh
    Column(
        Modifier.align(Alignment.BottomCenter).padding(start = 12.du, end = 12.du, bottom = bottomInset(112.du)).fillMaxWidth()
            .glass(corner = 22.du, tint = Color(0xFF1B1D20), alpha = 0.97f, elevation = 26.dp).padding(18.du),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.du).background(FFColors.Cyan, CircleShape))
            Spacer(Modifier.width(8.du))
            Text(tx("Update available") + " · ${info.versionName}", style = FFType.label(13.dsp, FontWeight.SemiBold), color = Color.White, modifier = Modifier.weight(1f))
            if (st !is com.focusflight.core.network.UpdateState.Downloading) GlassIconButton(FFIcons.Close, { com.focusflight.core.network.Updater.dismiss(ctx) }, size = 26.du, iconSize = 12.du, contentDescription = "Later")
        }
        val notes = (if (zh) info.notesZh else null) ?: info.notes
        if (notes.isNotBlank()) { Spacer(Modifier.height(8.du)); Text(notes.take(400), style = FFType.label(10.5.dsp), color = FFColors.Steel200) }
        Spacer(Modifier.height(12.du))
        when (val s = st) {
            is com.focusflight.core.network.UpdateState.Downloading -> {
                Box(Modifier.fillMaxWidth().height(6.du).background(Color.White.copy(alpha = 0.08f), CircleShape)) {
                    Box(Modifier.fillMaxWidth(s.progress.coerceIn(0.02f, 1f)).height(6.du).background(Brush.horizontalGradient(listOf(FFColors.CyanDeep, FFColors.Cyan)), CircleShape))
                }
                Spacer(Modifier.height(6.du))
                Text("${(s.progress * 100).toInt()}%  ·  ${s.bytes / 1_048_576} MB", style = FFType.label(9.5.dsp), color = FFColors.Steel300)
            }
            is com.focusflight.core.network.UpdateState.Ready ->
                com.focusflight.core.designsystem.components.MetalButton(tx("Install"), { com.focusflight.core.network.Updater.install(ctx, s.file) }, height = 42.du)
            is com.focusflight.core.network.UpdateState.Failed -> {
                Text(tx("Download failed") + ": ${s.message}", style = FFType.label(10.dsp), color = FFColors.Amber)
                Spacer(Modifier.height(8.du))
                com.focusflight.core.designsystem.components.GlassButton(tx("Retry"), { com.focusflight.core.network.Updater.download(ctx, info) }, height = 40.du)
            }
            else -> com.focusflight.core.designsystem.components.MetalButton(tx("Download update"), { com.focusflight.core.network.Updater.download(ctx, info) }, height = 42.du)
        }
    }
}
