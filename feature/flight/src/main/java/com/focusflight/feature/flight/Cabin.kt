package com.focusflight.feature.flight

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

        SeatMap(lay, seat, scroll, Modifier.fillMaxSize().padding(top = topInset(95.du))) { s -> seat = s; haptics.select() }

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
            GlassButton(tx("Continue"), { pickScenario = true; haptics.pop() }, height = 41.du)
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

@Composable
private fun SeatMap(lay: CabinLayout, selected: String, scroll: ScrollState, modifier: Modifier, onPick: (String) -> Unit) {
    val podD = rememberAsset("img/seat_pod.jpg")
    val podG = rememberAsset("img/seat_pod_r.jpg")
    val podA = rememberAsset("img/seat_pod_a.jpg")
    val glow by rememberInfiniteTransition(label = "glow").animateFloat(0.55f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    val k = lay.podScale
    val rowsH = (lay.rows.last - lay.rows.first + 1) * lay.pitch * k.coerceAtMost(1.2f) + 230f
    Box(modifier.clipToBounds().verticalScroll(scroll)) {
        Box(Modifier.fillMaxWidth().height(rowsH.du)) {
            // fuselage walls
            val dsv = LocalDesignScale.current
            Canvas(Modifier.fillMaxSize()) { drawFuselage(dsv * density) }
            // column letters
            lay.cols.forEach { (c, x) -> Text("$c", style = FFType.label(10.dsp), color = Color(0xFF9A9A9E), modifier = Modifier.offset(x = (x - 3).du, y = 18.du)) }
            lay.rows.forEachIndexed { i, r ->
                val y = 42f + i * lay.pitch * k.coerceAtMost(1.2f)
                Text("$r", style = FFType.label(11.dsp), color = Color(0xFF9A9A9E), modifier = Modifier.offset(x = 30.du, y = (y + lay.pitch * 0.42f).du))
                lay.cols.forEachIndexed { ci, (c, x) ->
                    val id = "$r$c"
                    val sel = id == selected
                    val taken = id in lay.taken
                    val img: ImageBitmap? = when (ci) { 0 -> podA; lay.cols.size - 1 -> podA; else -> if (x < 187.5f) podD else podG }
                    val mirror = ci == lay.cols.size - 1
                    val w = (if (ci == 0 || ci == lay.cols.size - 1) 55f else 47f) * k
                    val h = 62f * k
                    val press by animateFloatAsState(if (sel) 1f else 0f, tween(260), label = "sel$id")
                    Box(
                        Modifier.offset(x = (x - w / 2).du, y = y.du).size(w.du, h.du)
                            .graphicsLayer { alpha = if (taken) 0.42f else 1f }
                            .let { if (!taken) it.pressable(scaleDown = 0.95f) { onPick(id) } else it },
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            img?.let { b ->
                                if (mirror) scale(-1f, 1f) { drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High) }
                                else drawImage(b, IntOffset.Zero, IntSize(b.width, b.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.High)
                            }
                            if (lay.flat) {
                                // lie-flat: draw the bed surface over the seat cushion
                                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2A2A2D), Color(0xFF1A1A1C))), Offset(size.width * 0.32f, size.height * 0.12f), Size(size.width * 0.36f, size.height * 0.78f), CornerRadius(6f * density))
                                drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(size.width * 0.32f, size.height * 0.12f), Size(size.width * 0.36f, size.height * 0.78f), CornerRadius(6f * density), style = Stroke(1f * density))
                            }
                            if (press > 0f) {
                                val r = CornerRadius(9f * density)
                                drawRoundRect(Color.White.copy(alpha = 0.10f * press * glow), cornerRadius = r, style = Stroke(10f * density))
                                drawRoundRect(Color.White.copy(alpha = 0.35f * press * glow), cornerRadius = r, style = Stroke(4f * density))
                                drawRoundRect(Color.White.copy(alpha = 0.95f * press), cornerRadius = r, style = Stroke(1.6f * density))
                            }
                        }
                    }
                    if (sel) {
                        Row(
                            Modifier.offset(x = (x - 22f).du, y = (y + h - 9f).du).background(Color(0xFF161618).copy(alpha = 0.95f), CircleShape).padding(horizontal = 8.du, vertical = 3.du),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(3.du).background(Color.White, CircleShape))
                            Spacer(Modifier.width(5.du))
                            Text(id, style = FFType.label(9.5.dsp, FontWeight.Medium), color = Color.White)
                        }
                    }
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
