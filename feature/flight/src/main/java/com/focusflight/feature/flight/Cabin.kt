package com.focusflight.feature.flight

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.drawText
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput

import com.focusflight.core.data.tx
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.focusflight.core.data.Booking
import com.focusflight.core.data.Cabin
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.Preferences
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.components.ChipToggle
import com.focusflight.core.designsystem.components.FFBottomSheet
import com.focusflight.core.designsystem.components.GlassButton
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.components.bottomInset
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberAsset
import com.focusflight.core.designsystem.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Seat map definition per cabin: rows, columns (letter + x centre in du), pod scale, lie-flat. */
private class CabinLayout(val rows: IntRange, val cols: List<Pair<Char, Float>>, val pitch: Float, val podScale: Float, val flat: Boolean, val taken: Set<String>)

private fun layout(c: Cabin) = when (c) {
    Cabin.First -> CabinLayout(1..3, listOf('A' to 95f, 'E' to 187.5f, 'K' to 280f), 92f, 1.45f, true, setOf("2A"))
    Cabin.Business -> CabinLayout(5..12, listOf('A' to 86f, 'D' to 155f, 'G' to 220f, 'K' to 289f), 74f, 1.15f, true, setOf("6D", "8K", "10A"))
    Cabin.Premium -> CabinLayout(14..16, listOf('A' to 88f, 'D' to 163f, 'G' to 212f, 'K' to 285f), 66f, 1.0f, false, setOf("15G"))
    Cabin.Economy -> CabinLayout(17..40, listOf('A' to 88f, 'D' to 163f, 'G' to 212f, 'K' to 285f), 65f, 1.0f, false, setOf("18A", "21K", "23D", "24G", "27A", "30K", "33D"))
}

/**
 * P8 — Select Cabin: top-down cabin with photographic pods (A/D/G/K), cabin class switcher,
 * glowing selection outline + seat tag, locate button, bottom sheet "Seat 19D / Continue" and the
 * focus-scenario picker that follows Continue.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CabinScreen(booking: Booking, onBack: () -> Unit, onBoard: (Booking) -> Unit, autopilot: Boolean = false) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    var cabin by remember { mutableStateOf(booking.cabin) }
    var seat by remember { mutableStateOf(booking.seat) }
    var pickScenario by remember { mutableStateOf(false) }
    var scenario by remember { mutableStateOf(booking.scenario ?: prefs.scenarios.firstOrNull()) }
    var classMenu by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val lay = layout(cabin)
    BackHandler { if (pickScenario) pickScenario = false else onBack() }

    LaunchedEffect(autopilot) {
        if (autopilot) { delay(1600); pickScenario = true; delay(1700); onBoard(booking.copy(seat = seat, cabin = cabin, scenario = scenario ?: "专注")) }
    }

    val ds = LocalDesignScale.current
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B1B1D), Color(0xFF0D0D0E))))) {
        val dens = androidx.compose.ui.platform.LocalDensity.current.density
        // locate: scroll so the selected row sits mid-screen
        fun locate() {
            val row = seat.dropLast(1).toIntOrNull() ?: return
            val idx = row - lay.rows.first
            val y = (idx * lay.pitch * lay.podScale.coerceAtMost(1.2f)) * ds * dens
            scope.launch { scroll.animateScrollTo((y - 120f * ds * dens).toInt().coerceAtLeast(0)) }
        }
        LaunchedEffect(cabin) { scroll.scrollTo(0); if (layout(cabin).rows.contains(seat.dropLast(1).toIntOrNull() ?: -1)) locate() }

        SeatMap(lay, cabin, seat, scroll, Modifier.fillMaxSize().padding(top = topInset(95.du))) { s -> seat = s; haptics.select(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.SeatSelect) }

        // header
        // round 4: opaque down past the route row, so rows / column letters scrolled under it never show through the text
        Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color(0xFF1B1B1D), 0.8f to Color(0xFF1B1B1D), 1f to Color.Transparent)).padding(top = topInset(14.du), start = 17.du, end = 17.du).height(100.du)) {
            Text(tx("Select Cabin"), style = FFType.display(19.5.dsp), color = FFColors.White, modifier = Modifier.padding(top = 6.du))
            GlassIconButton(FFIcons.Locate, { locate() }, Modifier.align(Alignment.TopEnd), size = 29.du, iconSize = 15.du, contentDescription = "Locate my seat")
            Row(Modifier.align(Alignment.TopStart).padding(top = 47.du).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Row(Modifier.pressable { classMenu = !classMenu }, verticalAlignment = Alignment.CenterVertically) {
                    Text(cabin.label.split(" ").first(), style = FFType.label(15.5.dsp, FontWeight.Medium), color = Color(0xFFCFCFD2))
                    Spacer(Modifier.width(4.du))
                    androidx.compose.material3.Icon(FFIcons.ChevronDown, null, tint = Color(0xFF8E8E93), modifier = Modifier.size(13.du))
                }
                Spacer(Modifier.weight(1f))
                Text(booking.from.iata, style = FFType.label(11.dsp, FontWeight.Bold), color = Color.White)
                Text(" / ${booking.from.city}  →  ", style = FFType.label(9.5.dsp), color = Color(0xFFBDBDC1))
                Text(booking.to.iata, style = FFType.label(11.dsp, FontWeight.Bold), color = Color.White)
                Text(" / ${booking.to.city}", style = FFType.label(9.5.dsp), color = Color(0xFFBDBDC1))
            }
        }
        if (classMenu) {
            Column(Modifier.padding(top = topInset(14.du) + 70.du, start = 17.du).glass(corner = 16.du, tint = Color(0xFF242427), alpha = 0.97f).padding(6.du)) {
                Cabin.entries.forEach { c ->
                    Row(Modifier.width(190.du).pressable {
                        cabin = c; classMenu = false
                        val l = layout(c); seat = "${l.rows.first + (l.rows.last - l.rows.first) / 2}${l.cols[1.coerceAtMost(l.cols.size - 1)].first}"
                    }.padding(horizontal = 12.du, vertical = 10.du), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = FFType.label(13.dsp, FontWeight.SemiBold), color = Color.White)
                            Text(when (c) { Cabin.Economy -> "Pod seats · rows 17–40"; Cabin.Premium -> "Extra legroom · rows 14–16"; Cabin.Business -> "Lie-flat suites · rows 5–12"; Cabin.First -> "Private suites · rows 1–3" },
                                style = FFType.label(9.dsp), color = FFColors.Steel300)
                        }
                        if (c == cabin) androidx.compose.material3.Icon(FFIcons.Check, null, tint = Color.White, modifier = Modifier.size(15.du))
                    }
                }
            }
        }

        // bottom sheet
        Column(
            Modifier.align(Alignment.BottomCenter).padding(horizontal = 11.du).fillMaxWidth()
                .glass(corner = 18.du, tint = Color(0xFF222224), alpha = 0.96f, elevation = 30.dp)
                .padding(start = 18.du, end = 18.du, top = 30.du, bottom = bottomInset(30.du)),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(tx("Seat "), style = FFType.display(24.dsp), color = FFColors.White)
                Text(seat, style = FFType.display(24.dsp), color = FFColors.White)
                Spacer(Modifier.weight(1f))
                if (lay.flat) Text(tx("Lie-flat"), style = FFType.label(10.dsp, FontWeight.SemiBold), color = FFColors.Steel200, modifier = Modifier.padding(bottom = 5.du))
            }
            Spacer(Modifier.height(20.du))
            GlassButton(tx("Continue"), { pickScenario = true; haptics.pop(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.SeatbeltClick) }, height = 41.du)
        }

        FFBottomSheet(pickScenario, { pickScenario = false }) {
            Text(tx("What are you focusing on?"), style = FFType.display(19.dsp), color = FFColors.White)
            Spacer(Modifier.height(4.du))
            Text(tx("Your scenario is stamped on the ticket and counted in Stats."), style = FFType.label(10.5.dsp), color = FFColors.Steel300)
            Spacer(Modifier.height(14.du))
            var custom by remember { mutableStateOf("") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.du), verticalArrangement = Arrangement.spacedBy(8.du)) {
                prefs.scenarios.forEach { s -> ChipToggle(s, s == scenario, { scenario = s }, icon = FFIcons.scenarioIcon(s)) }
            }
            Spacer(Modifier.height(12.du))
            Row(Modifier.fillMaxWidth().glass(corner = 20.du, tint = Color(0xFF2A2A2D), alpha = 0.95f, elevation = 2.dp).padding(start = 14.du, end = 6.du, top = 5.du, bottom = 5.du), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (custom.isEmpty()) Text(tx("Custom…"), style = FFType.label(12.dsp), color = FFColors.Steel400)
                    BasicTextField(custom, { custom = it.take(12) }, singleLine = true, textStyle = FFType.label(12.dsp).copy(color = Color.White), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth())
                }
                GlassIconButton(FFIcons.Plus, {
                    val t = custom.trim()
                    if (t.isNotEmpty()) { scope.launch { graph.prefs.update { if (t in it.scenarios) it else it.copy(scenarios = it.scenarios + t) } }; scenario = t; custom = "" }
                }, size = 32.du, iconSize = 14.du, contentDescription = "Add scenario")
            }
            Spacer(Modifier.height(18.du))
            MetalButton(tx("Board"), { pickScenario = false; onBoard(booking.copy(seat = seat, cabin = cabin, scenario = scenario)) }, height = 48.du)
        }
    }
}

/** One seat's exact footprint in design units (du): the image is drawn into it, the ring traces it, taps test it. */
private data class SeatGeo(val id: String, val rect: Rect, val col: Int, val row: Int, val edge: Boolean, val mirror: Boolean)

/** Round-2 layout (photo pods), sizes exactly as round 2 drew them. */
private fun seatGeometry(lay: CabinLayout): List<SeatGeo> {
    val k = lay.podScale
    val pitch = lay.pitch * k.coerceAtMost(1.2f)
    val out = ArrayList<SeatGeo>()
    lay.rows.forEachIndexed { i, r ->
        val y = 42f + i * pitch
        lay.cols.forEachIndexed { ci, (c, x) ->
            val edge = ci == 0 || ci == lay.cols.size - 1
            // round 5: rects keep the exact aspect of the re-cut pod photos (window pod 244×281, aisle pods 208/206×265),
            // so the shell and the window slit are never squeezed or cropped when drawn
            val h = 62f * k
            val w = h * (if (edge) 244f / 281f else 207f / 265f)
            out += SeatGeo("$r$c", Rect(x - w / 2, y, x + w / 2, y + h), ci, r, edge, mirror = ci == lay.cols.size - 1)
        }
    }
    return out
}

/**
 * P8 seat map — round 4 restores the round-2 photographed seats (seat_pod*.jpg) and their layout, but draws them in
 * one Canvas from a single list of [SeatGeo] rects: the photo, the selection ring and the hit box are the same rect,
 * and a tap picks the seat whose centre is nearest among the rects it falls in, so neighbouring pods can never steal
 * a tap (round 2 used separately offset boxes and the rings drifted from the photos).
 */
@Composable
private fun SeatMap(lay: CabinLayout, cabin: Cabin, selected: String, scroll: ScrollState, modifier: Modifier, onPick: (String) -> Unit) {
    val podD = rememberAsset("img/seat_pod.jpg")
    val podG = rememberAsset("img/seat_pod_r.jpg")
    val podA = rememberAsset("img/seat_pod_a.jpg")
    val glow by rememberInfiniteTransition(label = "glow").animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    val k = lay.podScale
    val rowsH = (lay.rows.last - lay.rows.first + 1) * lay.pitch * k.coerceAtMost(1.2f) + 230f
    val seats = remember(lay) { seatGeometry(lay) }
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(selected) { pop.snapTo(0.94f); pop.animateTo(1f, androidx.compose.animation.core.spring(0.45f, 520f)) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = FFType.label(10.dsp).copy(color = Color(0xFF9A9A9E))
    val rowStyle = FFType.label(11.dsp).copy(color = Color(0xFF9A9A9E))
    val tagStyle = FFType.label(9.5.dsp, FontWeight.Medium).copy(color = Color.White)
    val dsv = LocalDesignScale.current
    cabin.hashCode()
    Box(modifier.clipToBounds().verticalScroll(scroll)) {
        Canvas(
            Modifier.fillMaxWidth().height(rowsH.du).pointerInput(seats) {
                detectTapGestures { o ->
                    val u = dsv * density
                    val p = Offset(o.x / u, o.y / u)
                    val hit = seats.filter { it.rect.inflate(2f).contains(p) && it.id !in lay.taken }
                        .minByOrNull { (it.rect.center - p).getDistanceSquared() }
                    if (hit != null) onPick(hit.id)
                }
            },
        ) {
            val u = dsv * density
            drawFuselage(u)
            lay.cols.forEach { (c, x) ->
                val t = measurer.measure("$c", labelStyle)
                drawText(t, topLeft = Offset(x * u - t.size.width / 2f, 18f * u))
            }
            lay.rows.forEachIndexed { i, r ->
                val y = 42f + i * lay.pitch * k.coerceAtMost(1.2f)
                val t = measurer.measure("$r", rowStyle)
                drawText(t, topLeft = Offset(33f * u - t.size.width / 2f, (y + lay.pitch * 0.42f) * u))
            }
            seats.forEach { sg ->
                val taken = sg.id in lay.taken
                val sel = sg.id == selected
                val rr = Rect(sg.rect.left * u, sg.rect.top * u, sg.rect.right * u, sg.rect.bottom * u)
                val img: ImageBitmap? = if (sg.edge) podA else if (sg.rect.center.x < 187.5f) podD else podG
                val sc = if (sel) pop.value else 1f
                withTransform({ scale(sc, sc, rr.center) }) {
                    img?.let { b ->
                        val dst = IntSize(rr.width.toInt(), rr.height.toInt())
                        val at = IntOffset(rr.left.toInt(), rr.top.toInt())
                        if (sg.mirror) scale(-1f, 1f, rr.center) { drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), at, dst, alpha = if (taken) 0.42f else 1f, filterQuality = FilterQuality.High) }
                        else drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), at, dst, alpha = if (taken) 0.42f else 1f, filterQuality = FilterQuality.High)
                    }
                    if (lay.flat) {
                        // lie-flat: the bed surface over the seat cushion
                        val bed = Rect(rr.left + rr.width * 0.32f, rr.top + rr.height * 0.12f, rr.left + rr.width * 0.68f, rr.top + rr.height * 0.90f)
                        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2A2A2D), Color(0xFF1A1A1C)), bed.top, bed.bottom), bed.topLeft, bed.size, CornerRadius(6f * u))
                        drawRoundRect(Color.White.copy(alpha = 0.06f), bed.topLeft, bed.size, CornerRadius(6f * u), style = Stroke(1f * u))
                    }
                    if (sel) {
                        val cr = CornerRadius(9f * u)
                        drawRoundRect(Color.White.copy(alpha = 0.10f * glow), rr.topLeft, rr.size, cr, style = Stroke(10f * u))
                        drawRoundRect(Color.White.copy(alpha = 0.35f * glow), rr.topLeft, rr.size, cr, style = Stroke(4f * u))
                        drawRoundRect(Color.White.copy(alpha = 0.95f), rr.topLeft, rr.size, cr, style = Stroke(1.6f * u))
                    }
                }
                if (sel) {
                    val t = measurer.measure(sg.id, tagStyle)
                    val tw = t.size.width + 22f * u; val th = t.size.height + 6f * u
                    val tl = Offset(rr.center.x - tw / 2, rr.bottom - 9f * u)
                    drawRoundRect(Color(0xF2161618), tl, Size(tw, th), CornerRadius(th / 2))
                    drawCircle(Color.White, 1.6f * u, Offset(tl.x + 8f * u, tl.y + th / 2))
                    drawText(t, topLeft = Offset(tl.x + 14f * u, tl.y + 3f * u))
                }
            }
        }
    }
}

private fun DrawScope.drawFuselage(u: Float) {
    val w = size.width; val h = size.height
    val left = 52f * u; val right = w - 52f * u
    // floor
    drawRect(Brush.horizontalGradient(listOf(Color(0xFF161618), Color(0xFF1F1F21), Color(0xFF161618)), left, right), Offset(left, 0f), Size(right - left, h))
    // aisles
    for (x in listOf(128f, 247f)) drawRect(Color(0xFF111113), Offset(x * u, 0f), Size(10f * u, h))
    // dotted floor lights
    for (x in listOf(133f, 252f)) { var y = 20f * u; while (y < h) { drawCircle(Color.White.copy(alpha = 0.10f), 0.8f * u, Offset(x * u, y)); y += 14f * u } }
    // curved walls
    val wall = Brush.horizontalGradient(listOf(Color(0xFF2E2E31), Color(0xFF0E0E0F)), 0f, left)
    drawRoundRect(wall, Offset(left - 22f * u, -40f * u), Size(24f * u, h + 80f * u), CornerRadius(40f * u))
    drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF0E0E0F), Color(0xFF2E2E31)), right, right + 22f * u), Offset(right - 2f * u, -40f * u), Size(24f * u, h + 80f * u), CornerRadius(40f * u))
    drawLine(Color.White.copy(alpha = 0.10f), Offset(left, 0f), Offset(left, h), 1f * u)
    drawLine(Color.White.copy(alpha = 0.10f), Offset(right, 0f), Offset(right, h), 1f * u)
}
