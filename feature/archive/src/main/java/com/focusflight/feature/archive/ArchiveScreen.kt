package com.focusflight.feature.archive

import com.focusflight.core.data.tx
import androidx.compose.animation.core.animateFloat
import com.focusflight.core.data.formatDistance
import com.focusflight.core.data.LocalDistanceUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.Flight
import com.focusflight.core.data.FlightStatus
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.Preferences
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.WorldMap
import com.focusflight.core.designsystem.components.GlassCard
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberAsset
import com.focusflight.feature.focus.globe.SoftwareGlobe
import kotlin.random.Random

enum class PrefPage { AirplaneMode, AppIcon, HomeMapStyle, Scenarios, Settings }

/** Callbacks the shell wires to its destinations. */
class ArchiveActions(
    val onOpenFlight: (Long) -> Unit = {},
    val onAirports: () -> Unit = {},
    val onExplore3D: () -> Unit = {},
    val onWorldCard: () -> Unit = {},
    val onPref: (PrefPage) -> Unit = {},
    val onMembership: () -> Unit = {},
)

internal val SectionLabel = Color(0xFF8E8E93)

/**
 * P3/P4 — Archive (one scrolling page): latest flight, WORLD (3D globe entry + World Card),
 * Airports, PREFERENCES (four live tiles), FLIGHT LOG folder that fans out the ticket stack.
 */
@Composable
fun ArchiveScreen(modifier: Modifier = Modifier, actions: ArchiveActions = ArchiveActions(), initialScroll: Int = 0, folderOpenInitially: Boolean = false) {
    val graph = LocalAppGraph.current
    val flights by graph.flights.flights().collectAsState(initial = emptyList())
    val visits by graph.flights.visits().collectAsState(initial = emptyList())
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val scroll = rememberScrollState(initialScroll)
    var folderOpen by remember { mutableStateOf(folderOpenInitially) }
    Box(modifier.fillMaxSize()) {
        ArchiveBackdrop()
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = topInset(24.2.du)).padding(horizontal = 18.du)) {
            // round 3: the WORLD map row is replaced by a sealed airmail letter that opens into the member card
            val member by com.focusflight.core.network.Membership.state.collectAsState()
            MembershipLetter(member, Modifier.fillMaxWidth().height(206.du), actions.onMembership)
            Spacer(Modifier.height(22.du))
            RecentFlightCard(flights.firstOrNull(), Modifier.fillMaxWidth().height(127.du)) { flights.firstOrNull()?.let { actions.onOpenFlight(it.id) } }
            Spacer(Modifier.height(24.du))
            AirportsCard(visits.size, Modifier.fillMaxWidth().height(148.du), actions.onAirports)
            Spacer(Modifier.height(25.du))
            SectionHeader(tx("PREFERENCES"))
            Spacer(Modifier.height(11.du))
            Row(horizontalArrangement = Arrangement.spacedBy(11.7.du)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.du)) {
                    PrefTile(tx("Airplane Mode"), prefs.airplaneMode.label, Modifier.fillMaxWidth().height(107.5.du), { actions.onPref(PrefPage.AirplaneMode) }) { AirplaneArt() }
                    PrefTile(tx("App Icon"), prefs.appIcon.label, Modifier.fillMaxWidth().height(106.du), { actions.onPref(PrefPage.AppIcon) }) { AppIconArt() }
                }
                PrefTile(tx("Home Map Style"), prefs.homeMapStyle.label, Modifier.weight(1f).height(223.5.du), { actions.onPref(PrefPage.HomeMapStyle) }) { MapStyleArt() }
            }
            Spacer(Modifier.height(10.8.du))
            Row(horizontalArrangement = Arrangement.spacedBy(11.7.du)) {
                PrefTile(tx("Scenarios"), "${prefs.scenarios.size}", Modifier.weight(1f).height(106.du), { actions.onPref(PrefPage.Scenarios) }, chevron = false) { ScenarioChipsArt(prefs.scenarios) }
                PrefTile(tx("Settings"), null, Modifier.weight(1f).height(106.du), { actions.onPref(PrefPage.Settings) }, chevron = true) { GearArt() }
            }
            Spacer(Modifier.height(25.du))
            SectionHeader(tx("FLIGHT LOG"))
            Spacer(Modifier.height(13.du))
            FlightLogFolder(flights, Modifier.fillMaxWidth().height(285.du), open = folderOpen, onOpen = { folderOpen = true })
            Spacer(Modifier.height(130.du))
        }
        FlightLogFan(flights, open = folderOpen, onClose = { folderOpen = false }, onOpenFlight = actions.onOpenFlight)
    }
}

@Composable
private fun ArchiveBackdrop() {
    // soft smoky light pools behind the glass (P3/P4 background)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color.Black)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1E1E20), Color.Transparent), center = Offset(size.width * 0.75f, size.height * 0.42f), radius = size.width * 0.9f), radius = size.width * 0.9f, center = Offset(size.width * 0.75f, size.height * 0.42f))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF19191B), Color.Transparent), center = Offset(size.width * 0.1f, size.height * 0.8f), radius = size.width * 0.8f), radius = size.width * 0.8f, center = Offset(size.width * 0.1f, size.height * 0.8f))
    }
}

@Composable
internal fun SectionHeader(text: String) {
    Text(text, style = FFType.label(13.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.02.em), color = SectionLabel, modifier = Modifier.padding(start = 11.du))
}

/** Silver gradient used for the large IATA route. */
internal val MetalText = Brush.verticalGradient(listOf(Color(0xFFFAFAFB), Color(0xFFD9D9DC), Color(0xFFA3A3A8)))

@Composable
private fun RecentFlightCard(f: Flight?, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier.pressable(scaleDown = 0.985f, onClick = onClick), padding = 0.du, tint = Color(0xFF29292C), alpha = 0.86f) {
        if (f == null) {
            Column(Modifier.padding(start = 17.4.du, top = 22.du)) {
                Text("— → —", style = FFType.display(27.dsp).copy(brush = MetalText), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.du))
                Text(tx("Your first flight will land here"), style = FFType.label(12.5.dsp, FontWeight.Normal), color = Color(0xFFB8B8BC))
            }
            return@GlassCard
        }
        // round 4: the title column stops short of the status badge; long city pairs ellipsize on one line
        Column(Modifier.padding(start = 17.4.du, top = 17.8.du, end = 112.du)) {
            Text("${f.from.iata} → ${f.to.iata}", style = FFType.display(27.4.dsp).copy(brush = MetalText, fontWeight = FontWeight.Bold, letterSpacing = 0.005.em), maxLines = 1, softWrap = false)
            Spacer(Modifier.height(2.du))
            Text("${f.from.city} → ${f.to.city}", style = FFType.label(12.6.dsp, FontWeight.Normal), color = Color(0xFFBDBDC1), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        TicketBadge(f.status, Modifier.align(Alignment.TopEnd).padding(top = 19.8.du, end = 16.6.du))
        Row(Modifier.align(Alignment.BottomStart).padding(start = 17.4.du, bottom = 15.du).fillMaxWidth().padding(end = 34.du), verticalAlignment = Alignment.Bottom) {
            Text(f.seat, style = FFType.label(14.6.dsp, FontWeight.SemiBold), color = FFColors.White, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(16.du))
            Text(formatDistance(f.distanceKm, LocalDistanceUnit.current), style = FFType.label(14.6.dsp, FontWeight.SemiBold), color = FFColors.White, maxLines = 1, softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)   // round 4: no weight here, or the spacer halves it ("5,10…")
            Spacer(Modifier.weight(1f).widthIn(min = 8.du))
            Text(com.focusflight.core.data.DayMath.fmt("yyyy/MM/dd", f.startedAt), style = FFType.label(14.dsp, FontWeight.Normal), color = Color(0xFFA9A9AD), maxLines = 1, softWrap = false)
        }
    }
}

/** COMPLETED / CANCELED badge: brushed silver plate with dark rim. */
@Composable
internal fun TicketBadge(status: FlightStatus, modifier: Modifier = Modifier, scale: Float = 1f) {
    val done = status == FlightStatus.COMPLETED
    Box(
        modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape((5.5f * scale).du))
            .background(if (done) Brush.verticalGradient(listOf(Color(0xFF8D8D92), Color(0xFF4E4E53), Color(0xFF6B6B70))) else Brush.verticalGradient(listOf(Color(0xFF4A4A4E), Color(0xFF39393C))))
            .padding(1.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape((5f * scale).du))
            .background(if (done) Brush.verticalGradient(listOf(Color(0xFF6F6F74), Color(0xFF3F3F43), Color(0xFF55555A))) else Brush.verticalGradient(listOf(Color(0xFF3E3E42), Color(0xFF2F2F32))))
            .padding(horizontal = (6.6f * scale).du, vertical = (2.6f * scale).du),
    ) {
        Text(tx(status.name), style = FFType.label((9.6f * scale).dsp, FontWeight.SemiBold).copy(letterSpacing = 0.03.em), color = Color(0xFFEDEDEF), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun YourGlobeCard(modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier.pressable(scaleDown = 0.97f, onClick = onClick), padding = 0.du, tint = Color(0xFF29292C), alpha = 0.86f) {
        // live, slowly turning globe (CPU renderer; tiny, cheap)
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin").animateFloat(
            0f, 360f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(60_000, easing = androidx.compose.animation.core.LinearEasing)), label = "lon",
        )
        Box(Modifier.align(Alignment.TopStart).offset(x = 106.5.du, y = 14.5.du).size(43.du)) {
            SoftwareGlobe(
                orientation = { 12f to (-20f + t.value) },
                framing = { w, h -> Triple(w / 2f, h / 2f, w / 2f - 0.5f) },
                resolution = 1f,
            )
            Canvas(Modifier.fillMaxSize()) {
                val r = size.width / 2
                drawCircle(Brush.radialGradient(0f to Color.Transparent, 0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f), center = center, radius = r), r)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), center = Offset(r * 0.6f, r * 0.55f), radius = r * 0.9f), r)
            }
        }
        val serif = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 12.6.dsp, lineHeight = 15.4.dsp, color = Color(0xFFE2E2E4))
        Text(tx("Your Globe\nExplore in 3D"), style = serif, textAlign = TextAlign.End, modifier = Modifier.align(Alignment.TopEnd).padding(top = 64.du, end = 15.4.du))
        Text("→", style = FFType.label(15.dsp), color = Color(0xFFD5D5D8), modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.du, bottom = 13.du))
    }
}

@Composable
private fun WorldCardTile(flights: List<Flight>, modifier: Modifier, onClick: () -> Unit) {
    val km = flights.filter { it.status == FlightStatus.COMPLETED }.sumOf { it.distanceKm }
    GlassCard(modifier.pressable(scaleDown = 0.97f, onClick = onClick).clipToBounds(), padding = 0.du, tint = Color(0xFF29292C), alpha = 0.86f) {
        WorldCardArt(km, Modifier.fillMaxSize())
        Text(tx("World Card"), style = FFType.label(13.3.dsp, FontWeight.Normal), color = Color(0xFFE6E6E8), modifier = Modifier.padding(start = 13.4.du, top = 15.6.du))
    }
}

/** Dark world map with three fanned membership cards ("AROUND EARTH 0.0x / Flown 0 m"). */
@Composable
internal fun WorldCardArt(km: Int, modifier: Modifier, big: Boolean = false) {
    val map = rememberAsset("img/world_dark.png")
    val s = LocalDesignScale.current
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val u = s * density
            map?.let {
                val w = 230f * u; val h = w * it.height / it.width
                drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset((-28f * u).toInt(), (50f * u).toInt()), IntSize(w.toInt(), h.toInt()), alpha = 0.9f, filterQuality = FilterQuality.Medium)
            }
            // globe limb bottom-right
            drawCircle(Brush.radialGradient(listOf(Color(0xFF6E6E72), Color(0xFF2A2A2D)), center = Offset(size.width + 2f * u, size.height + 6f * u), radius = 48f * u), 46f * u, Offset(size.width + 2f * u, size.height + 6f * u))
        }
        val around = km / 40_075.0
        val flown = if (km < 1) "0 m" else formatDistance(km, LocalDistanceUnit.current)
        for (i in 2 downTo 0) {
            WorldMiniCard(
                if (i == 0) "%.1fx".format(around) else "", if (i == 0) "Flown $flown" else "",
                Modifier.align(Alignment.TopStart).offset(x = (74 - i * 11).du, y = (58 + i * 12).du)
                    .graphicsLayer { rotationZ = -14f + i * 9f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f) },
            )
        }
    }
}

@Composable
private fun WorldMiniCard(value: String, sub: String, modifier: Modifier) {
    Box(
        modifier.requiredSize(92.du, 60.du)
            .background(Brush.linearGradient(listOf(Color(0xFF2C2C2F), Color(0xFF151517))), androidx.compose.foundation.shape.RoundedCornerShape(7.du))
            .background(Color.Transparent)
            .padding(1.dp),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFBDBDC1), Color(0xFF5A5A5E))), cornerRadius = androidx.compose.ui.geometry.CornerRadius(7.dp.toPx()), style = Stroke(1.3.dp.toPx()))
        }
        if (value.isNotEmpty()) {
            Column(Modifier.padding(start = 9.du, top = 7.du)) {
                Text(tx("AROUND EARTH"), style = FFType.label(5.4.dsp, FontWeight.Medium), color = Color(0xFFD0D0D3))
                Spacer(Modifier.height(5.du))
                Text(value, style = FFType.display(11.5.dsp).copy(fontFamily = FontFamily.Serif), color = FFColors.White)
                Spacer(Modifier.height(3.du))
                Box(Modifier.width(20.du).height(0.6.dp).background(Color(0xFF8C8C90)))
                Spacer(Modifier.height(3.du))
                Text(sub, style = FFType.label(5.2.dsp), color = Color(0xFFB8B8BC))
            }
        }
    }
}

@Composable
private fun AirportsCard(count: Int, modifier: Modifier, onClick: () -> Unit) {
    val plane = rememberAsset("img/airliner_side.png")
    Box(modifier.pressable(scaleDown = 0.985f, onClick = onClick)) {
        GlassCard(Modifier.fillMaxSize(), padding = 0.du, tint = Color(0xFF2A2A2D), alpha = 0.86f) {
            val map = rememberAsset("img/world_dark.png")
            Canvas(Modifier.fillMaxSize().clipToBounds()) {
                map?.let {
                    val u = size.width / 339f
                    val w = 420f * u; val h = w * it.height / it.width
                    drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset((-40 * u).toInt(), (-10 * u).toInt()), IntSize(w.toInt(), h.toInt()), alpha = 0.35f)
                }
            }
            Text(tx("Airports"), style = FFType.label(13.3.dsp, FontWeight.Normal), color = Color(0xFFC9C9CD), modifier = Modifier.padding(start = 14.5.du, top = 20.du))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 14.5.du, bottom = 18.6.du)) {
                Text("$count", style = FFType.display(27.dsp), color = FFColors.White)
                Spacer(Modifier.height(4.du))
                Text(if (count == 1) tx("Airport Visited") else "Airports Visited", style = FFType.label(13.3.dsp, FontWeight.Normal), color = FFColors.White)
            }
            Row(Modifier.align(Alignment.BottomEnd).padding(end = 14.du, bottom = 18.6.du), verticalAlignment = Alignment.CenterVertically) {
                Text("→", style = FFType.label(14.dsp), color = Color(0xFFB4B4B8))
                Spacer(Modifier.width(7.du))
                Text(tx("View Details"), style = FFType.label(13.3.dsp, FontWeight.Normal), color = Color(0xFFB4B4B8))
            }
        }
        // the airliner overflows the card top edge, as on P3
        if (plane != null) {
            Image(
                plane, "Airliner", contentScale = ContentScale.FillBounds,
                modifier = Modifier.offset(x = 141.7.du, y = (-12.4).du).size(229.du, (229f * plane.height / plane.width).du),
            )
        }
    }
}

@Composable
private fun PrefTile(title: String, value: String?, modifier: Modifier, onClick: () -> Unit, chevron: Boolean = true, art: @Composable BoxScope.() -> Unit) {
    GlassCard(modifier.pressable(scaleDown = 0.97f, onClick = onClick).clipToBounds(), padding = 0.du, tint = Color(0xFF2B2B2E), alpha = 0.84f) {
        art()
        if (chevron) Icon(FFIcons.ChevronRight, null, tint = Color(0xFFCFCFD2), modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.du, end = 12.du).size(13.du))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 13.7.du, bottom = if (value != null) 13.3.du else 18.du)) {
            Text(title, style = FFType.label(14.4.dsp, FontWeight.SemiBold), color = FFColors.White)
            if (value != null) {
                Spacer(Modifier.height(4.du))
                Text(value, style = FFType.label(12.5.dsp, FontWeight.Normal), color = Color(0xFFA0A0A4))
            }
        }
    }
}

@Composable
private fun BoxScope.AirplaneArt() {
    Canvas(Modifier.matchParentSize()) {
        val u = size.width / 161.7f
        val p = FFIcons.planePath()
        translate(-36f * u, -40f * u) {
            rotate(45f, Offset(60f * u, 60f * u)) {
                scale(5.0f * u, 5.0f * u, Offset.Zero) {
                    drawPath(p, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.18f)), startY = 0f, endY = 24f))
                }
            }
        }
    }
}

@Composable
private fun BoxScope.AppIconArt() {
    Canvas(Modifier.matchParentSize()) {
        val u = size.width / 161.7f
        // tilted rounded quad (a phone tile)
        val q = Path().apply {
            moveTo(31f * u, 14f * u); lineTo(57f * u, 11f * u); quadraticTo(60f * u, 11f * u, 60f * u, 14f * u)
            lineTo(57f * u, 58f * u); quadraticTo(56.5f * u, 61f * u, 53.5f * u, 61f * u); lineTo(21f * u, 64f * u)
            quadraticTo(18f * u, 64f * u, 18.5f * u, 61f * u); lineTo(28f * u, 17f * u); quadraticTo(28.6f * u, 14.2f * u, 31f * u, 14f * u); close()
        }
        drawPath(q, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.22f))))
        // the sweeping band
        val band = Path().apply {
            moveTo(78f * u, -6f * u); cubicTo(84f * u, 30f * u, 88f * u, 62f * u, 72f * u, 76f * u)
            cubicTo(56f * u, 90f * u, 22f * u, 84f * u, -6f * u, 74f * u)
        }
        drawPath(band, Color.White.copy(alpha = 0.16f), style = Stroke(9f * u))
    }
}

@Composable
private fun BoxScope.MapStyleArt() {
    val stars = remember { val r = Random(7); List(38) { Triple(r.nextFloat(), r.nextFloat() * 0.33f, 0.3f + r.nextFloat() * 0.7f) } }
    Canvas(Modifier.matchParentSize()) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0E0E10), Color(0xFF1C1C1E), Color(0xFF222225))))
        for ((x, y, a) in stars) drawCircle(Color.White.copy(alpha = 0.45f * a), 0.9f * density * a, Offset(x * w, y * h))
        // planet limb
        val c = Offset(w * 0.45f, h * 0.36f + w * 2.2f)
        val r = w * 2.2f
        drawCircle(Brush.radialGradient(0f to Color(0xFF2E2E31), 0.985f to Color(0xFF2B2B2E), 0.995f to Color(0xFF9A9A9E), 1f to Color.Transparent, center = c, radius = r), r, c)
        drawCircle(Brush.radialGradient(0.97f to Color.Transparent, 1f to Color.White.copy(alpha = 0.10f), 1.03f to Color.Transparent, center = c, radius = r * 1.03f), r * 1.03f, c)
        // terrain highlight on the right
        val t = Path().apply {
            moveTo(w * 0.92f, h * 0.36f); cubicTo(w * 0.80f, h * 0.48f, w * 0.88f, h * 0.62f, w * 0.72f, h * 0.70f)
            lineTo(w, h * 0.78f); lineTo(w, h * 0.36f); close()
        }
        drawPath(t, Color(0xFF3A3A3D).copy(alpha = 0.8f))
    }
}

private val ChipTints = listOf(Color(0xFF3F5A44), Color(0xFF39565A), Color(0xFF3A3A50), Color(0xFF3B3B3E), Color(0xFF4B3D52), Color(0xFF3B3B3E), Color(0xFF4A4A40))

@Composable
private fun BoxScope.ScenarioChipsArt(list: List<String>) {
    val rows = list.chunked(3).take(3)
    Column(Modifier.matchParentSize().padding(start = 7.du, top = 12.du).graphicsLayer { alpha = 0.95f }, verticalArrangement = Arrangement.spacedBy(8.du)) {
        rows.forEachIndexed { ri, row ->
            Row(Modifier.offset(x = (if (ri % 2 == 1) -8 else 0).du).wrapContentSize(unbounded = true, align = Alignment.TopStart), horizontalArrangement = Arrangement.spacedBy(7.du)) {
                row.forEachIndexed { ci, s ->
                    val tint = ChipTints[(ri * 3 + ci) % ChipTints.size]
                    Row(
                        Modifier.height(22.du).background(tint.copy(alpha = if (ri == 0) 0.75f else 0.45f), CircleShape).padding(horizontal = 8.du),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(FFIcons.scenarioIcon(s), null, tint = Color.White.copy(alpha = if (ri == 0) 0.8f else 0.4f), modifier = Modifier.size(12.du))
                        Spacer(Modifier.width(5.du))
                        Text(s, style = FFType.label(10.dsp), color = Color.White.copy(alpha = if (ri == 0) 0.8f else 0.4f))
                    }
                }
            }
        }
    }
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 0.9f to Color(0xFF2B2B2E).copy(alpha = 0.92f))))
}

@Composable
private fun BoxScope.GearArt() {
    Canvas(Modifier.matchParentSize()) {
        val u = size.width / 161.7f
        val c = Offset(36f * u, 24f * u)
        val ro = 52f * u; val ri = 40f * u
        val p = Path()
        val n = 9 * 4
        for (i in 0 until n) {
            val a = Math.toRadians(i * 360.0 / n)
            val r = if ((i / 2) % 2 == 0) ro else ri
            val x = c.x + r * kotlin.math.cos(a).toFloat(); val y = c.y + r * kotlin.math.sin(a).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        drawPath(p, Color.White.copy(alpha = 0.13f), style = Stroke(9f * u, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(Color.White.copy(alpha = 0.13f), 16f * u, c, style = Stroke(8f * u))
    }
}

