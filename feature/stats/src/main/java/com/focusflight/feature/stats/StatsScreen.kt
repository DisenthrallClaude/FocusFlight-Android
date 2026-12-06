package com.focusflight.feature.stats

import com.focusflight.core.data.tx
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.focusflight.core.data.DayMath
import com.focusflight.core.data.Flight
import com.focusflight.core.data.FlightStatus
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.Preferences
import com.focusflight.core.data.TimeRange
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.WorldMap
import com.focusflight.core.designsystem.components.ChipToggle
import com.focusflight.core.designsystem.components.FFBottomSheet
import com.focusflight.core.designsystem.components.GlassCard
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.StatusBadge
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberAsset
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min

private val CardTitle = Color(0xFFC9C9CD)
private val Bar = Color(0xFF3E3E42)

/**
 * P2 — Stats. Date capsule (drop-down calendar), edit (pencil: edit / delete records), filter
 * (scenario + time range); Focus Time with per-day bars, Scenarios donut, Flights count with the
 * silver world map and flown routes. Everything is a live Flow from Room.
 */
@Composable
fun StatsScreen(
    modifier: Modifier = Modifier,
    today: Long = System.currentTimeMillis(),
    onOpenGlobe: () -> Unit = {},
    onOpenFlights: () -> Unit = {},
    onOpenFlight: (Long) -> Unit = {},
) {
    val graph = LocalAppGraph.current
    val stored by graph.flights.flights().collectAsState(initial = emptyList())
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val active by com.focusflight.core.data.FlightSession.active.collectAsState()
    // live clock: a flight in the air counts into today's Focus Time as it goes; midnight rolls the day
    val clock = com.focusflight.core.designsystem.rememberTicker(if (active != null) 15_000L else 60_000L).coerceAtLeast(today)
    val todayStart = DayMath.startOfDay(clock)
    var day by remember { mutableLongStateOf(DayMath.startOfDay(today)) }
    var followToday by remember { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(todayStart) { if (followToday) day = todayStart }
    val flights = remember(stored, active, clock) {
        val a = active ?: return@remember stored
        val b = a.booking
        stored + Flight(
            id = -1, from = b.from, to = b.to, seat = b.seat, cabin = b.cabin.en, plannedMinutes = b.minutes,
            focusedSeconds = (a.elapsedMs(clock) / 1000).toInt(), distanceKm = (b.distanceKm * a.progress(clock)).toInt(),
            startedAt = a.startedAt, endedAt = clock, status = com.focusflight.core.data.FlightStatus.COMPLETED, scenario = b.scenario,
        )
    }
    var range by remember { mutableStateOf(TimeRange.Day) }
    var scenario by remember { mutableStateOf<String?>(null) }
    var calendarOpen by remember { mutableStateOf(false) }
    var filterOpen by remember { mutableStateOf(false) }
    var editOpen by remember { mutableStateOf(false) }

    val scoped = flights.filter { scenario == null || it.scenario == scenario }
    val (from, to) = DayMath.window(day, range)
    val inRange = scoped.filter { it.startedAt in from until to }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(top = topInset(16.7.du))) {
            // --- top bar ---
            Row(Modifier.fillMaxWidth().padding(end = 20.du), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                DatePill(day, range, open = calendarOpen) { calendarOpen = !calendarOpen; filterOpen = false }
                Spacer(Modifier.width(8.5.du))
                GlassIconButton(FFIcons.Pencil, { editOpen = true }, size = 37.5.du, iconSize = 17.du, contentDescription = tx("Edit records"))
                Spacer(Modifier.width(8.5.du))
                GlassIconButton(FFIcons.Sliders, { filterOpen = true }, size = 37.5.du, iconSize = 19.du, contentDescription = tx("Filter"),
                    selected = scenario != null || range != TimeRange.Day)
            }
            Spacer(Modifier.height(112.5.du))
            Row(Modifier.padding(horizontal = 18.75.du), horizontalArrangement = Arrangement.spacedBy(12.5.du)) {
                FocusTimeCard(scoped, day, range, Modifier.weight(1f).height(158.4.du))
                ScenariosCard(inRange, Modifier.weight(1f).height(158.4.du))
            }
            Spacer(Modifier.height(12.4.du))
            FlightsCard(inRange, Modifier.padding(horizontal = 18.75.du).fillMaxWidth().height(311.3.du), onOpenGlobe, onOpenFlights)
        }

        // calendar drop-down
        AnimatedVisibility(
            visible = calendarOpen,
            enter = fadeIn(tween(200)) + expandVertically(FFMotion.layout(), expandFrom = Alignment.Top),
            exit = fadeOut(tween(160)) + shrinkVertically(tween(220), shrinkTowards = Alignment.Top),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = topInset(16.7.du) + 44.du, end = 20.du),
        ) {
            CalendarPanel(day, flights, onPick = { day = it; followToday = it == todayStart; calendarOpen = false }, today = clock)
        }
    }

    FFBottomSheet(filterOpen, { filterOpen = false }) {
        FilterSheet(range, scenario, prefs.scenarios, onRange = { range = it }, onScenario = { scenario = it }, onDone = { filterOpen = false })
    }
    FFBottomSheet(editOpen, { editOpen = false }) {
        EditSheet(inRange.filter { it.id >= 0 }.ifEmpty { stored.take(30) }, prefs.scenarios, onOpenFlight = { editOpen = false; onOpenFlight(it) })
    }
}

@Composable
private fun DatePill(day: Long, range: TimeRange, open: Boolean, onClick: () -> Unit) {
    val rot by animateFloatAsState(if (open) 180f else 0f, FFMotion.puck(), label = "chev")
    Row(
        Modifier.height(36.6.du).glass(corner = 18.3.du, elevation = 12.dp).pressable(onClick = onClick).padding(start = 13.du, end = 12.du),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = when (range) {
            TimeRange.Day -> DayMath.fmt("MMM d, yyyy", day)
            TimeRange.All -> "All time"
            else -> "${range.label} · ${DayMath.fmt("MMM d", day)}"
        }
        Text(label, style = FFType.label(14.6.dsp, FontWeight.Normal), color = FFColors.White)
        Spacer(Modifier.width(9.du))
        Icon(FFIcons.ChevronDown, null, tint = FFColors.White, modifier = Modifier.size(17.du).graphicsLayer { rotationZ = rot })
    }
}

@Composable
private fun FocusTimeCard(flights: List<Flight>, day: Long, range: TimeRange, modifier: Modifier) {
    val (from, to) = DayMath.window(day, range)
    val total = DayMath.minutes(flights, from, to)
    val d0 = DayMath.minutes(flights, day, DayMath.addDays(day, 1))
    val prev = DayMath.addDays(day, -1)
    val d1 = DayMath.minutes(flights, prev, day)
    val scale = max(60, max(d0, d1)).toFloat()
    GlassCard(modifier, padding = 0.du) {
        Column(Modifier.padding(start = 14.6.du, end = 13.4.du, top = 13.6.du)) {
            Text(tx("Focus Time"), style = FFType.label(13.3.dsp, FontWeight.Normal), color = CardTitle)
            Spacer(Modifier.height(7.du))
            Row(verticalAlignment = Alignment.Bottom) {
                AnimatedNumber(total) { Text(it, style = FFType.mono(25.dsp, FontWeight.Bold), color = FFColors.White) }
                Spacer(Modifier.width(4.du))
                Text("min", style = FFType.mono(14.6.dsp, FontWeight.Medium), color = FFColors.Silver100, modifier = Modifier.padding(bottom = 1.5.du))
            }
            Spacer(Modifier.height(13.du))
            DayBar(DayMath.fmt("EEE, MMM d", day), d0, d0 / scale)
            Spacer(Modifier.height(11.5.du))
            DayBar(DayMath.fmt("EEE, MMM d", prev), d1, d1 / scale)
        }
    }
}

@Composable
private fun DayBar(label: String, minutes: Int, frac: Float) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(frac) { grow.animateTo(frac.coerceIn(0f, 1f), FFMotion.layout()) }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(label, style = FFType.label(10.dsp, FontWeight.Normal), color = Color(0xFFD7D7DA), modifier = Modifier.weight(1f))
            Text("$minutes min", style = FFType.mono(9.6.dsp), color = Color(0xFFD7D7DA))
        }
        Spacer(Modifier.height(4.2.du))
        val ds = LocalDesignScale.current
        Canvas(Modifier.fillMaxWidth().height(16.3.du)) {
            val r = 6.6.dp.toPx() * ds
            drawRoundRect(Bar.copy(alpha = 0.75f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r))
            val w = size.width * grow.value
            if (w > 1f) drawRoundRect(
                Brush.horizontalGradient(listOf(Color(0xFFBDBDC1), Color(0xFFF2F2F4))),
                size = Size(max(w, r * 2), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
            )
        }
    }
}


@Composable
private fun AnimatedNumber(value: Int, content: @Composable (String) -> Unit) {
    val a = remember { Animatable(value.toFloat()) }
    LaunchedEffect(value) { a.animateTo(value.toFloat(), tween(900, easing = FFMotion.Cinematic)) }
    content(a.value.toInt().toString())
}

private val SegmentColors = listOf(Color(0xFFF2F2F4), Color(0xFFB8B8BD), Color(0xFF85858B), Color(0xFF5E5E64), Color(0xFFD5D5D9), Color(0xFF9D9DA2), Color(0xFF707076))

@Composable
private fun ScenariosCard(flights: List<Flight>, modifier: Modifier) {
    val byScenario = flights.filter { it.focusedSeconds > 0 }.groupBy { it.scenario ?: "专注" }
        .mapValues { (_, l) -> l.sumOf { it.focusedSeconds } }.toList().sortedByDescending { it.second }
    val total = byScenario.sumOf { it.second }.toFloat()
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(byScenario) { sweep.snapTo(0f); sweep.animateTo(1f, tween(1100, easing = FFMotion.Cinematic)) }
    GlassCard(modifier, padding = 0.du) {
        Text(tx("Scenarios"), style = FFType.label(13.3.dsp, FontWeight.Normal), color = CardTitle, modifier = Modifier.padding(start = 14.6.du, top = 13.6.du))
        Box(Modifier.align(Alignment.TopStart).offset(x = 31.25.du, y = 41.6.du).size(100.du), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = size.width * 0.092f
                val inset = sw / 2
                val arcSize = Size(size.width - sw, size.height - sw)
                drawArc(Color(0xFF3B3B3F), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
                if (total > 0f) {
                    var start = -90f
                    byScenario.forEachIndexed { i, (_, s) ->
                        val sweepDeg = 360f * s / total * sweep.value
                        drawArc(SegmentColors[i % SegmentColors.size], start + 1f, max(0f, sweepDeg - 2f), false, Offset(inset, inset), arcSize, style = Stroke(sw, cap = StrokeCap.Butt))
                        start += sweepDeg
                    }
                }
            }
            if (total <= 0f) {
                Text(tx("No Data"), style = FFType.label(12.4.dsp, FontWeight.Normal), color = Color(0xFFC2C2C6))
            } else {
                val top = byScenario.first()
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(top.first, style = FFType.label(12.dsp, FontWeight.Medium), color = FFColors.White)
                    Text("${(top.second / total * 100).toInt()}%", style = FFType.mono(10.dsp), color = FFColors.Steel200)
                }
            }
        }
    }
}

@Composable
private fun FlightsCard(flights: List<Flight>, modifier: Modifier, onGlobe: () -> Unit, onOpen: () -> Unit) {
    val map = rememberAsset("img/world_silver.png")
    val draw = remember { Animatable(0f) }
    LaunchedEffect(flights.size) { draw.snapTo(0f); draw.animateTo(1f, tween(1600, easing = FFMotion.Cinematic)) }
    val s = LocalDesignScale.current
    GlassCard(modifier.clipToBounds(), padding = 0.du) {
        // map: lon 0 at the card centre, equator 208.9 du below the card top (measured on P2)
        Canvas(Modifier.fillMaxSize()) {
            val u = s * density
            val mapLeft = size.width / 2f - WorldMap.WIDTH / 2f * u
            val mapTop = 75.8f * u
            map?.let {
                drawImage(it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset(mapLeft.toInt(), mapTop.toInt()),
                    IntSize((WorldMap.WIDTH * u).toInt(), (WorldMap.HEIGHT * u).toInt()), filterQuality = FilterQuality.High)
            }
            for (f in flights) {
                val a = WorldMap.project(f.from.lat, f.from.lon) * u + Offset(mapLeft, mapTop)
                val b = WorldMap.project(f.to.lat, f.to.lon) * u + Offset(mapLeft, mapTop)
                val mid = (a + b) / 2f
                val lift = (b - a).getDistance() * 0.35f + 6f * u
                val ctrl = Offset(mid.x, mid.y - lift)
                val path = Path().apply { moveTo(a.x, a.y); quadraticTo(ctrl.x, ctrl.y, b.x, b.y) }
                val pm = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
                val seg = Path(); pm.getSegment(0f, pm.length * draw.value, seg, true)
                val done = f.status == FlightStatus.COMPLETED
                drawPath(seg, Color.Black.copy(alpha = 0.5f), style = Stroke(3.2f * u, cap = StrokeCap.Round))
                drawPath(seg, if (done) Color.White else Color.White.copy(alpha = 0.6f), style = Stroke(1.4f * u, cap = StrokeCap.Round,
                    pathEffect = if (done) null else PathEffect.dashPathEffect(floatArrayOf(3f * u, 2.6f * u))))
                drawCircle(Color.White, 2.2f * u, a)
                if (draw.value > 0.98f) { drawCircle(Color.Black, 3.2f * u, b); drawCircle(Color.White, 2.2f * u, b) }
            }
        }
        Column(Modifier.padding(start = 14.6.du, top = 13.6.du)) {
            Text(tx("Flights"), style = FFType.label(13.3.dsp, FontWeight.Normal), color = CardTitle)
            Spacer(Modifier.height(4.du))
            AnimatedNumber(flights.size) { Text(it, style = FFType.mono(25.dsp, FontWeight.Bold), color = Color(0xFFE6E6E9)) }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(top = 14.du, end = 9.du), horizontalArrangement = Arrangement.spacedBy(10.du)) {
            Box(Modifier.size(28.du).pressable(onClick = onGlobe), contentAlignment = Alignment.Center) {
                Icon(FFIcons.Globe, "Open 3D globe", tint = Color(0xFFBFBFC3), modifier = Modifier.size(19.du))
            }
            Box(Modifier.size(28.du).pressable(onClick = onOpen), contentAlignment = Alignment.Center) {
                Icon(FFIcons.ExternalLink, "Open flight list", tint = Color(0xFFBFBFC3), modifier = Modifier.size(19.du))
            }
        }
    }
}


@Composable
private fun CalendarPanel(selected: Long, flights: List<Flight>, onPick: (Long) -> Unit, today: Long) {
    var month by remember { mutableLongStateOf(selected) }
    val cal = java.util.Calendar.getInstance(DayMath.zone).apply { timeInMillis = month; set(java.util.Calendar.DAY_OF_MONTH, 1) }
    val first = DayMath.startOfDay(cal.timeInMillis)
    val offset = (cal.get(java.util.Calendar.DAY_OF_WEEK) - java.util.Calendar.SUNDAY)
    val daysIn = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val flownDays = flights.map { DayMath.startOfDay(it.startedAt) }.toSet()
    Column(Modifier.width(262.du).glass(corner = 20.du, tint = Color(0xFF232326), alpha = 0.97f, elevation = 26.dp).padding(14.du)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(DayMath.fmt("MMMM yyyy", first), style = FFType.label(13.dsp, FontWeight.SemiBold), color = FFColors.White, modifier = Modifier.weight(1f))
            GlassIconButton(FFIcons.Back, { month = DayMath.addDays(first, -1) }, size = 28.du, iconSize = 13.du, contentDescription = "Previous month")
            Spacer(Modifier.width(8.du))
            GlassIconButton(FFIcons.ChevronRight, { month = DayMath.addDays(first, daysIn) }, size = 28.du, iconSize = 13.du, contentDescription = "Next month")
        }
        Spacer(Modifier.height(10.du))
        Row { listOf("S", "M", "T", "W", "T", "F", "S").forEach { Text(it, Modifier.weight(1f), style = FFType.label(9.dsp), color = FFColors.Steel400, textAlign = TextAlign.Center) } }
        Spacer(Modifier.height(6.du))
        val cells = offset + daysIn
        for (row in 0 until (cells + 6) / 7) {
            Row {
                for (c in 0 until 7) {
                    val i = row * 7 + c - offset
                    Box(Modifier.weight(1f).height(30.du), contentAlignment = Alignment.Center) {
                        if (i in 0 until daysIn) {
                            val d = DayMath.addDays(first, i)
                            val sel = d == DayMath.startOfDay(selected)
                            val future = d > DayMath.startOfDay(today)
                            Box(
                                Modifier.size(28.du).background(if (sel) Color(0xFFEDEDF0) else Color.Transparent, CircleShape)
                                    .let { if (!future) it.pressable { onPick(d) } else it },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${i + 1}", style = FFType.label(11.dsp, if (sel) FontWeight.SemiBold else FontWeight.Normal),
                                    color = when { sel -> Color(0xFF111113); future -> FFColors.Graphite500; else -> FFColors.Silver100 })
                                if (d in flownDays) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.du).size(3.du).background(if (sel) Color.Black else Color.White, CircleShape))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.du))
        Text(tx("Today"), style = FFType.label(11.dsp, FontWeight.Medium), color = FFColors.Silver100,
            modifier = Modifier.align(Alignment.End).pressable { onPick(DayMath.startOfDay(today)) }.padding(6.du))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(range: TimeRange, scenario: String?, scenarios: List<String>, onRange: (TimeRange) -> Unit, onScenario: (String?) -> Unit, onDone: () -> Unit) {
    Text(tx("Filter"), style = FFType.display(20.dsp), color = FFColors.White)
    Spacer(Modifier.height(16.du))
    Text(tx("TIME RANGE"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = FFColors.Steel400)
    Spacer(Modifier.height(8.du))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.du), verticalArrangement = Arrangement.spacedBy(8.du)) {
        TimeRange.entries.forEach { r -> ChipToggle(r.label, r == range, { onRange(r) }) }
    }
    Spacer(Modifier.height(18.du))
    Text(tx("SCENARIO"), style = FFType.label(9.dsp, FontWeight.SemiBold), color = FFColors.Steel400)
    Spacer(Modifier.height(8.du))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.du), verticalArrangement = Arrangement.spacedBy(8.du)) {
        ChipToggle(tx("All"), scenario == null, { onScenario(null) })
        scenarios.forEach { s -> ChipToggle(s, s == scenario, { onScenario(s) }, icon = FFIcons.scenarioIcon(s)) }
    }
    Spacer(Modifier.height(20.du))
    com.focusflight.core.designsystem.components.MetalButton(tx("Done"), onDone, height = 48.du)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditSheet(flights: List<Flight>, scenarios: List<String>, onOpenFlight: (Long) -> Unit) {
    val graph = LocalAppGraph.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Flight?>(null) }
    Text(tx("Edit records"), style = FFType.display(20.dsp), color = FFColors.White)
    Spacer(Modifier.height(4.du))
    Text(tx("Tap a flight to change its scenario or status, or remove it."), style = FFType.label(10.5.dsp), color = FFColors.Steel300)
    Spacer(Modifier.height(12.du))
    if (flights.isEmpty()) {
        Text(tx("No flights yet."), style = FFType.label(12.dsp), color = FFColors.Steel300, modifier = Modifier.padding(vertical = 24.du))
        return
    }
    LazyColumn(Modifier.fillMaxWidth().height(min(flights.size * 62, 330).du), verticalArrangement = Arrangement.spacedBy(8.du)) {
        items(flights, key = { it.id }) { f ->
            val open = editing?.id == f.id
            Column(Modifier.fillMaxWidth().glass(corner = 14.du, tint = Color(0xFF2A2A2D), alpha = 0.95f, elevation = 4.dp)) {
                Row(Modifier.fillMaxWidth().pressable(scaleDown = 0.985f) { editing = if (open) null else f }.padding(12.du), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${f.from.iata} → ${f.to.iata}", style = FFType.label(13.dsp, FontWeight.SemiBold), color = FFColors.White)
                        Text("${DayMath.fmt("MMM d, yyyy · HH:mm", f.startedAt)} · ${f.focusedSeconds / 60} min · ${f.scenario ?: "—"}", style = FFType.label(9.5.dsp), color = FFColors.Steel300)
                    }
                    StatusBadge(f.status.name)
                }
                AnimatedVisibility(open) {
                    Column(Modifier.padding(start = 12.du, end = 12.du, bottom = 12.du)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.du), verticalArrangement = Arrangement.spacedBy(6.du)) {
                            scenarios.forEach { s -> ChipToggle(s, f.scenario == s, { scope.launch { graph.flights.update(f.copy(scenario = s)); editing = f.copy(scenario = s) } }) }
                        }
                        Spacer(Modifier.height(10.du))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.du), verticalAlignment = Alignment.CenterVertically) {
                            val next = if (f.status == FlightStatus.COMPLETED) FlightStatus.CANCELED else FlightStatus.COMPLETED
                            ChipToggle("Mark ${next.name.lowercase()}", false, { scope.launch { graph.flights.update(f.copy(status = next)); editing = null } })
                            ChipToggle(tx("Details"), false, { onOpenFlight(f.id) })
                            Spacer(Modifier.weight(1f))
                            GlassIconButton(FFIcons.Trash, { scope.launch { graph.flights.delete(f.id); editing = null } }, size = 34.du, iconSize = 16.du, tint = Color(0xFFE5484D), contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }
}

