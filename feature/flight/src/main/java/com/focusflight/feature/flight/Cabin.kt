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
    Cabin.Business -> CabinLayout(5..12, listOf('A' to 88f, 'D' to 163f, 'G' to 212f, 'K' to 285f), 74f, 1.15f, true, setOf("6D", "8K", "10A"))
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
        Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF1B1B1D), Color(0xFF1B1B1D), Color.Transparent))).padding(top = topInset(14.du), start = 17.du, end = 17.du).height(100.du)) {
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

/** One seat's exact footprint in design units (du) inside the scrolling map: drawing, outline and hit box share it. */
private data class SeatGeo(val id: String, val rect: Rect, val col: Int, val row: Int)

private fun seatGeometry(lay: CabinLayout, cabin: Cabin): List<SeatGeo> {
    val k = lay.podScale.coerceAtMost(1.2f)
    val out = ArrayList<SeatGeo>()
    lay.rows.forEachIndexed { i, r ->
        val y = 42f + i * lay.pitch * k
        lay.cols.forEachIndexed { ci, (c, x) ->
            val w = when (cabin) { Cabin.Economy -> 44f; Cabin.Premium -> 50f; Cabin.Business -> 58f; Cabin.First -> 82f }
            val h = when (cabin) { Cabin.Economy -> 54f; Cabin.Premium -> 58f; Cabin.Business -> lay.pitch * k * 0.9f; Cabin.First -> lay.pitch * k * 0.9f }
            out += SeatGeo("$r$c", Rect(x - w / 2, y + 2f, x + w / 2, y + 2f + h), ci, r)
        }
    }
    return out
}

/**
 * P8 seat map, drawn as vectors in one Canvas (round 3; the photo pods are gone): every seat is built
 * from its own [SeatGeo] rect — shell, cushion, armrests, headrest, bed or suite walls — and the
 * selection ring traces that same shape, so it sits exactly on every seat of every cabin. Taps are
 * hit-tested against the same rects (with a small slop), never against image bounds.
 */
@Composable
private fun SeatMap(lay: CabinLayout, cabin: Cabin, selected: String, scroll: ScrollState, modifier: Modifier, onPick: (String) -> Unit) {
    val glow by rememberInfiniteTransition(label = "glow").animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    val k = lay.podScale.coerceAtMost(1.2f)
    val rowsH = (lay.rows.last - lay.rows.first + 1) * lay.pitch * k + 230f
    val seats = remember(lay, cabin) { seatGeometry(lay, cabin) }
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(selected) { pop.snapTo(0.86f); pop.animateTo(1f, androidx.compose.animation.core.spring(0.45f, 520f)) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = FFType.label(10.dsp).copy(color = Color(0xFF9A9A9E))
    val tagStyle = FFType.label(9.5.dsp, FontWeight.SemiBold).copy(color = Color.White)
    val dsv = LocalDesignScale.current
    Box(modifier.clipToBounds().verticalScroll(scroll)) {
        Canvas(
            Modifier.fillMaxWidth().height(rowsH.du).pointerInput(seats) {
                detectTapGestures { o ->
                    val u = dsv * density
                    val p = Offset(o.x / u, o.y / u)
                    val hit = seats.firstOrNull { it.rect.inflate(3f).contains(p) && it.id !in lay.taken }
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
                val y = 42f + i * lay.pitch * k
                val t = measurer.measure("$r", labelStyle)
                drawText(t, topLeft = Offset(33f * u - t.size.width / 2f, (y + lay.pitch * k * 0.36f) * u))
            }
            seats.forEach { sg ->
                val taken = sg.id in lay.taken
                val sel = sg.id == selected
                val rr = Rect(sg.rect.left * u, sg.rect.top * u, sg.rect.right * u, sg.rect.bottom * u)
                val scaleK = if (sel) pop.value else 1f
                withTransform({ scale(scaleK, scaleK, rr.center) }) {
                    when (cabin) {
                        Cabin.Economy, Cabin.Premium -> drawSeat(rr, u, premium = cabin == Cabin.Premium, taken = taken, sel = sel)
                        Cabin.Business -> drawPod(rr, u, mirror = sg.col % 2 == 1, taken = taken, sel = sel)
                        Cabin.First -> drawSuite(rr, u, mirror = sg.col == lay.cols.size - 1, taken = taken, sel = sel)
                    }
                    if (sel) {
                        val outline = seatOutline(rr, u, cabin)
                        drawPath(outline, FFColors.Brass.copy(alpha = 0.16f * glow), style = Stroke(9f * u))
                        drawPath(outline, FFColors.Brass.copy(alpha = 0.42f * glow), style = Stroke(3.6f * u))
                        drawPath(outline, FFColors.BrassLight, style = Stroke(1.4f * u))
                    }
                }
                if (sel) {
                    // seat tag pinned under the seat's own rect
                    val t = measurer.measure(sg.id, tagStyle)
                    val tw = t.size.width + 22f * u; val th = t.size.height + 6f * u
                    val tl = Offset(rr.center.x - tw / 2, rr.bottom - th / 2)
                    drawRoundRect(Color(0xF0161618), tl, Size(tw, th), CornerRadius(th / 2))
                    drawRoundRect(FFColors.Brass.copy(alpha = 0.6f), tl, Size(tw, th), CornerRadius(th / 2), style = Stroke(0.8f * u))
                    drawCircle(FFColors.Brass, 1.8f * u, Offset(tl.x + 8f * u, tl.y + th / 2))
                    drawText(t, topLeft = Offset(tl.x + 14f * u, tl.y + 3f * u))
                }
            }
        }
    }
}

/** The exact outline of a seat's shell (selection ring). */
private fun seatOutline(r: Rect, u: Float, cabin: Cabin): Path = Path().apply {
    val rad = when (cabin) { Cabin.Economy -> 9f; Cabin.Premium -> 10f; Cabin.Business -> 10f; Cabin.First -> 12f } * u
    addRoundRect(RoundRect(r.inflate(1.5f * u), CornerRadius(rad)))
}

private val Leather = listOf(Color(0xFF3A3A3E), Color(0xFF2A2A2E), Color(0xFF1E1E21))
private val Shell = listOf(Color(0xFF4A4A4F), Color(0xFF2C2C30))

/** Economy / premium: top-down seat facing forward (up): shell, cushion, backrest, headrest, armrests. */
private fun DrawScope.drawSeat(r: Rect, u: Float, premium: Boolean, taken: Boolean, sel: Boolean) {
    val a = if (taken) 0.38f else 1f
    val rad = (if (premium) 10f else 9f) * u
    // soft contact shadow
    drawRoundRect(Color.Black.copy(alpha = 0.45f * a), Offset(r.left + 1.5f * u, r.top + 3f * u), r.size, CornerRadius(rad))
    // shell
    drawRoundRect(Brush.verticalGradient(Shell.map { it.copy(alpha = a) }, r.top, r.bottom), r.topLeft, r.size, CornerRadius(rad))
    drawRoundRect(Color.White.copy(alpha = 0.12f * a), r.topLeft, r.size, CornerRadius(rad), style = Stroke(0.8f * u))
    // armrests
    val arm = (if (premium) 6f else 5f) * u
    for (x in listOf(r.left + 2f * u, r.right - 2f * u - arm)) {
        drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF55555A), Color(0xFF323236)).map { it.copy(alpha = a) }, x, x + arm), Offset(x, r.top + r.height * 0.18f), Size(arm, r.height * 0.7f), CornerRadius(arm / 2))
    }
    // cushion (front) and backrest (rear)
    val inner = Rect(r.left + arm + 3.5f * u, r.top + 4f * u, r.right - arm - 3.5f * u, r.bottom - 4f * u)
    val cushion = Rect(inner.left, inner.top, inner.right, inner.top + inner.height * 0.58f)
    val back = Rect(inner.left, inner.top + inner.height * 0.62f, inner.right, inner.bottom)
    val selTint = if (sel) FFColors.Brass.copy(alpha = 0.10f) else Color.Transparent
    drawRoundRect(Brush.verticalGradient(Leather.map { it.copy(alpha = a) }, cushion.top, cushion.bottom), cushion.topLeft, cushion.size, CornerRadius(6f * u))
    drawRoundRect(selTint, cushion.topLeft, cushion.size, CornerRadius(6f * u))
    // stitched seam on the cushion
    drawLine(Color.White.copy(alpha = 0.07f * a), Offset(cushion.left + 3f * u, cushion.top + cushion.height * 0.5f), Offset(cushion.right - 3f * u, cushion.top + cushion.height * 0.5f), 0.6f * u,
        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2f * u, 1.6f * u)))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF46464B), Color(0xFF2B2B2F)).map { it.copy(alpha = a) }, back.top, back.bottom), back.topLeft, back.size, CornerRadius(5f * u))
    // headrest
    val hw = inner.width * 0.62f
    drawRoundRect(Color(0xFF58585E).copy(alpha = a), Offset(inner.center.x - hw / 2, back.bottom - 4.5f * u), Size(hw, 3.6f * u), CornerRadius(2f * u))
    // top light
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f * a), Color.Transparent), r.top, r.top + r.height * 0.4f), r.topLeft, r.size, CornerRadius(rad))
}

/** Business lie-flat pod: angled privacy shell, long bed, ottoman, console with reading light. */
private fun DrawScope.drawPod(r: Rect, u: Float, mirror: Boolean, taken: Boolean, sel: Boolean) {
    val a = if (taken) 0.38f else 1f
    val rad = 10f * u
    drawRoundRect(Color.Black.copy(alpha = 0.5f * a), Offset(r.left + 2f * u, r.top + 4f * u), r.size, CornerRadius(rad))
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF3F3F44), Color(0xFF26262A)).map { it.copy(alpha = a) }, r.top, r.bottom), r.topLeft, r.size, CornerRadius(rad))
    drawRoundRect(Color.White.copy(alpha = 0.13f * a), r.topLeft, r.size, CornerRadius(rad), style = Stroke(0.9f * u))
    // console wall on the aisle side
    val cw = r.width * 0.24f
    val cx = if (mirror) r.left + 3f * u else r.right - 3f * u - cw
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF55555B), Color(0xFF38383D)).map { it.copy(alpha = a) }, r.top, r.bottom), Offset(cx, r.top + 4f * u), Size(cw, r.height - 8f * u), CornerRadius(5f * u))
    drawCircle(FFColors.Amber.copy(alpha = 0.75f * a), 1.7f * u, Offset(cx + cw / 2, r.top + 11f * u)) // reading light
    drawCircle(FFColors.Amber.copy(alpha = 0.18f * a), 5f * u, Offset(cx + cw / 2, r.top + 11f * u))
    drawRoundRect(Color(0xFF15161A).copy(alpha = a), Offset(cx + cw * 0.18f, r.top + r.height * 0.42f), Size(cw * 0.64f, r.height * 0.2f), CornerRadius(2f * u)) // remote / tray
    // bed: seat back at the rear, flat surface running forward to the ottoman
    val bx0 = if (mirror) cx + cw + 3f * u else r.left + 4f * u
    val bx1 = if (mirror) r.right - 4f * u else cx - 3f * u
    val bed = Rect(bx0, r.top + 6f * u, bx1, r.bottom - 5f * u)
    drawRoundRect(Brush.verticalGradient(Leather.map { it.copy(alpha = a) }, bed.top, bed.bottom), bed.topLeft, bed.size, CornerRadius(7f * u))
    if (sel) drawRoundRect(FFColors.Brass.copy(alpha = 0.10f), bed.topLeft, bed.size, CornerRadius(7f * u))
    // ottoman (front) and pillow (rear)
    drawRoundRect(Color(0xFF4C4C52).copy(alpha = a), Offset(bed.left + 3f * u, bed.top + 3f * u), Size(bed.width - 6f * u, bed.height * 0.16f), CornerRadius(4f * u))
    drawRoundRect(Color(0xFFDADAD6).copy(alpha = 0.22f * a), Offset(bed.left + 4f * u, bed.bottom - bed.height * 0.17f), Size(bed.width - 8f * u, bed.height * 0.12f), CornerRadius(4f * u))
    // quilted lines on the mattress
    var yy = bed.top + bed.height * 0.28f
    while (yy < bed.bottom - bed.height * 0.22f) { drawLine(Color.White.copy(alpha = 0.05f * a), Offset(bed.left + 3f * u, yy), Offset(bed.right - 3f * u, yy), 0.6f * u); yy += 7f * u }
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f * a), Color.Transparent), r.top, r.top + r.height * 0.3f), r.topLeft, r.size, CornerRadius(rad))
}

/** First suite: enclosed walls with a sliding door gap, wide seat-bed, ottoman, monitor, brass trim. */
private fun DrawScope.drawSuite(r: Rect, u: Float, mirror: Boolean, taken: Boolean, sel: Boolean) {
    val a = if (taken) 0.38f else 1f
    val rad = 12f * u
    drawRoundRect(Color.Black.copy(alpha = 0.55f * a), Offset(r.left + 2f * u, r.top + 5f * u), r.size, CornerRadius(rad))
    // floor of the suite
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2D2D31), Color(0xFF1D1D20)).map { it.copy(alpha = a) }, r.top, r.bottom), r.topLeft, r.size, CornerRadius(rad))
    // walls: 4 px thick, door gap on the aisle side
    val wall = 4f * u
    val wallBrush = Brush.verticalGradient(listOf(Color(0xFF6A6A70), Color(0xFF3E3E43)).map { it.copy(alpha = a) }, r.top, r.bottom)
    drawRoundRect(wallBrush, r.topLeft, r.size, CornerRadius(rad), style = Stroke(wall))
    val doorY0 = r.top + r.height * 0.55f; val doorY1 = r.top + r.height * 0.85f
    val doorX = if (mirror) r.left else r.right
    drawLine(Color(0xFF1D1D20).copy(alpha = a), Offset(doorX, doorY0), Offset(doorX, doorY1), wall * 1.6f)
    // brass trim on the wall cap
    drawRoundRect(FFColors.Brass.copy(alpha = 0.55f * a), Offset(r.left + wall / 2, r.top + wall / 2), Size(r.width - wall, r.height - wall), CornerRadius(rad - wall / 2), style = Stroke(0.7f * u))
    // monitor on the forward wall
    drawRoundRect(Color(0xFF0B0C0F).copy(alpha = a), Offset(r.left + r.width * 0.22f, r.top + wall + 1.5f * u), Size(r.width * 0.56f, 3.2f * u), CornerRadius(1.5f * u))
    drawLine(FFColors.Cyan.copy(alpha = 0.35f * a), Offset(r.left + r.width * 0.25f, r.top + wall + 3f * u), Offset(r.left + r.width * 0.75f, r.top + wall + 3f * u), 0.6f * u)
    // wide seat-bed + ottoman
    val inner = Rect(r.left + wall + 5f * u, r.top + wall + 10f * u, r.right - wall - 5f * u, r.bottom - wall - 5f * u)
    val bedX0 = if (mirror) inner.left + inner.width * 0.3f else inner.left
    val bed = Rect(bedX0, inner.top + inner.height * 0.12f, bedX0 + inner.width * 0.7f, inner.bottom)
    drawRoundRect(Brush.verticalGradient(Leather.map { it.copy(alpha = a) }, bed.top, bed.bottom), bed.topLeft, bed.size, CornerRadius(8f * u))
    if (sel) drawRoundRect(FFColors.Brass.copy(alpha = 0.10f), bed.topLeft, bed.size, CornerRadius(8f * u))
    drawRoundRect(Color(0xFFE4E2DC).copy(alpha = 0.22f * a), Offset(bed.left + 4f * u, bed.bottom - bed.height * 0.2f), Size(bed.width - 8f * u, bed.height * 0.13f), CornerRadius(4f * u))
    var yy = bed.top + bed.height * 0.15f
    while (yy < bed.bottom - bed.height * 0.25f) { drawLine(Color.White.copy(alpha = 0.05f * a), Offset(bed.left + 3f * u, yy), Offset(bed.right - 3f * u, yy), 0.6f * u); yy += 8f * u }
    // side table with lamp + a small vase
    val tx0 = if (mirror) inner.left else bed.right + 4f * u
    val tw = inner.width * 0.3f - 4f * u
    drawRoundRect(Color(0xFF4D4740).copy(alpha = a), Offset(tx0, inner.top + inner.height * 0.12f), Size(tw, inner.height * 0.42f), CornerRadius(4f * u))
    drawCircle(FFColors.Amber.copy(alpha = 0.8f * a), 2f * u, Offset(tx0 + tw / 2, inner.top + inner.height * 0.22f))
    drawCircle(FFColors.Amber.copy(alpha = 0.16f * a), 7f * u, Offset(tx0 + tw / 2, inner.top + inner.height * 0.22f))
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.09f * a), Color.Transparent), r.top, r.top + r.height * 0.35f), r.topLeft, r.size, CornerRadius(rad))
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
