package com.focusflight.feature.flight

import com.focusflight.core.data.tx
import androidx.activity.compose.BackHandler
import com.focusflight.core.data.formatDistance
import com.focusflight.core.data.LocalDistanceUnit
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.focusflight.core.data.Airport
import com.focusflight.core.data.Booking
import com.focusflight.core.data.Geo
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.components.bottomInset
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberHaptics
import com.focusflight.feature.flight.map.Cam
import com.focusflight.feature.flight.map.FlightMap
import com.focusflight.feature.flight.map.MapLook
import com.focusflight.feature.flight.map.MapStyles
import com.focusflight.feature.flight.map.rememberMapController
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

private const val MIN_MIN = 10
private const val MAX_MIN = 720

/**
 * P5 — choose a destination. The map centres on the departure airport; concentric rings mark the
 * distance the chosen focus time can fly; nearby airports are labelled; the ruler picks the time
 * (haptic detent every minute, stronger every 5/10); cards list airports closest to that time.
 * Shuffle picks a random reachable airport, search finds any airport by IATA / city / name.
 */
@Composable
fun RoutePlannerScreen(origin: Airport, onBack: () -> Unit, onStart: (Booking) -> Unit, initialMinutes: Int = 30, autopilot: Boolean = false, initialDest: Airport? = null) {
    val graph = LocalAppGraph.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val controller = rememberMapController()
    var minutes by remember { mutableIntStateOf(initialMinutes) }
    var scope3 by remember { mutableStateOf(RouteScope.All) }
    val candidates by remember(origin) { derivedStateOf {
        val pool = graph.airports.forDuration(origin, minutes, 60)
        when (scope3) {
            RouteScope.All -> pool
            RouteScope.Domestic -> pool.filter { it.first.country == origin.country }
            RouteScope.International -> pool.filter { it.first.country != origin.country }
        }.take(14)
    } }
    var selected by remember { mutableStateOf<Airport?>(null) }
    var pinned by remember { mutableStateOf<Pair<Airport, Double>?>(initialDest?.let { it to Geo.distanceKm(origin.lat, origin.lon, it.lat, it.lon) }) } // from search / shuffle / debug
    var searching by remember { mutableStateOf(false) }
    val list = remember(candidates, pinned) { (listOfNotNull(pinned) + candidates).distinctBy { it.first.iata } }
    LaunchedEffect(list) { if (selected == null || list.none { it.first.iata == selected?.iata }) selected = list.firstOrNull()?.first }
    val targetKm = Geo.kmFor(minutes)
    val ringKm by animateFloatAsState(targetKm.toFloat(), spring(0.9f, 120f), label = "ring")
    BackHandler { if (searching) searching = false else onBack() }
    LaunchedEffect(autopilot) {
        if (!autopilot) return@LaunchedEffect
        kotlinx.coroutines.delay(3200)
        val d = selected ?: list.firstOrNull()?.first ?: return@LaunchedEffect
        val km = Geo.distanceKm(origin.lat, origin.lon, d.lat, d.lon)
        haptics.engage()
        onStart(Booking(origin, d, Geo.minutesFor(km).coerceAtLeast(1), km.roundToInt()))
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF111113))) {
        val ds = LocalDesignScale.current
        val ringDu = 114f
        // zoom so the target ring has a 114 du radius (P5)
        val dens = androidx.compose.ui.platform.LocalDensity.current.density
        fun zoomFor(km: Double): Double {
            val ringPx = ringDu * ds * dens
            val metersPerDp = km * 1000.0 / ringPx * dens
            // MapLibre zoom uses dp-scaled tiles: metersPerDp = 156543 cos(lat) / 2^z
            return (ln(78_271.517 * kotlin.math.cos(Math.toRadians(origin.lat)) / metersPerDp) / ln(2.0)).coerceIn(2.0, 14.0)
        }
        val centerYFrac = 218.5f / 667f
        FlightMap(
            controller, MapStyles.json(MapLook.Graphite, labels = false), Cam(origin.lat, origin.lon, zoomFor(targetKm)),
            gestures = true, // round 4: pinch / pan after the auto framing
            onReady = { c -> c.setRings(origin.lat, origin.lon, listOf(targetKm, targetKm * 0.58, targetKm * 0.31)) },
        )
        // keep camera/rings in sync with the ruler; the map centre is offset so the origin sits at y = 218.5 du
        // round 4: auto framing — once a destination is chosen the camera glides to show both airports and the whole
        // great-circle route inside the free area above the cards (margins kept); long hauls zoom out and pan across,
        // antimeridian-safe. Rings follow the ruler; manual pinch / pan is allowed until the next selection.
        val wDp = constraints.maxWidth / dens; val hDp = constraints.maxHeight / dens
        val freeTop = 78f * ds; val freeBottom = hDp * 0.50f; val side = 62f * ds   // room for the IATA badges at both ends
        fun frameCam(a: Airport, b: Airport): Cam {
            val pts = (0..48).map { Geo.interpolate(a.lat, a.lon, b.lat, b.lon, it / 48.0) }
            var prev = pts[0].second
            val lons = pts.map { var l = it.second; while (l - prev > 180) l -= 360; while (l - prev < -180) l += 360; prev = l; l }
            fun my(la: Double) = ln(kotlin.math.tan(Math.PI / 4 + Math.toRadians(la.coerceIn(-84.0, 84.0)) / 2))
            val ys = pts.map { my(it.first) }
            val x0 = lons.min(); val x1 = lons.max(); val y0 = ys.min(); val y1 = ys.max()
            val spanX = ((x1 - x0) / 360.0 * 512.0).coerceAtLeast(1e-6)
            val spanY = ((y1 - y0) / (2 * Math.PI) * 512.0).coerceAtLeast(1e-6)
            val availW = (wDp - 2 * side).toDouble(); val availH = (freeBottom - freeTop - 2 * 28f * ds).toDouble()
            val z = (ln(minOf(availW / spanX, availH / spanY)) / ln(2.0)).coerceIn(0.2, 9.5)   // long hauls (PEK–LHR, SFO–HND) need < z1.2 to keep both ends on screen
            val cx = (x0 + x1) / 2; val cyM = (y0 + y1) / 2
            // the free area's centre sits above the screen centre: move the camera target south by that many dp
            val dyDp = hDp / 2 - (freeTop + freeBottom) / 2
            val ty = cyM - dyDp / (512.0 * Math.pow(2.0, z)) * 2 * Math.PI
            val lat = Math.toDegrees(2 * kotlin.math.atan(kotlin.math.exp(ty)) - Math.PI / 2)
            val lon = ((cx + 540.0) % 360.0) - 180.0
            return Cam(lat, lon, z)
        }
        var userMoved by remember { mutableStateOf(false) }
        DisposableEffect(controller) { controller.onUserGesture = { userMoved = true }; onDispose { controller.onUserGesture = null } }
        LaunchedEffect(selected?.iata, controller.ready) {
            val d = selected ?: return@LaunchedEffect
            if (!controller.ready) return@LaunchedEffect
            userMoved = false
            controller.animate(frameCam(origin, d), 900)
        }
        LaunchedEffect(ringKm, controller.ready) {
            if (!controller.ready) return@LaunchedEffect
            controller.setRings(origin.lat, origin.lon, listOf(ringKm.toDouble(), ringKm * 0.58, ringKm * 0.31))
            if (selected != null || userMoved) return@LaunchedEffect
            val z = zoomFor(ringKm.toDouble())
            val mpp = 78_271.517 * kotlin.math.cos(Math.toRadians(origin.lat)) / Math.pow(2.0, z) // m per dp
            val offsetDp = (0.5f - centerYFrac) * constraints.maxHeight / dens
            val (clat, clon) = Geo.destination(origin.lat, origin.lon, 180.0, offsetDp * mpp / 1000.0)
            controller.move(Cam(clat, clon, z))
            controller.setRings(origin.lat, origin.lon, listOf(ringKm.toDouble(), ringKm * 0.58, ringKm * 0.31))
        }

        // airport chips + line to the selection
        val tick = controller.cameraTick
        Canvas(Modifier.fillMaxSize()) {
            tick.hashCode()
            val o = controller.project(origin.lat, origin.lon) ?: Offset(size.width / 2, size.height * centerYFrac)
            val s = selected
            if (s != null) {
                // the real great-circle route, projected point by point (curves on long hauls)
                val sp = (0..40).mapNotNull { i -> val g = Geo.interpolate(origin.lat, origin.lon, s.lat, s.lon, i / 40.0); controller.project(g.first, g.second) }
                if (sp.size >= 2 && sp.zipWithNext().all { (q, r) -> (r - q).getDistance() < size.width * 0.8f }) {
                    val path = androidx.compose.ui.graphics.Path().apply { moveTo(sp[0].x, sp[0].y); sp.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(path, Color.Black.copy(alpha = 0.35f), style = androidx.compose.ui.graphics.drawscope.Stroke(6f * density, cap = StrokeCap.Round))
                    drawPath(path, Brush.linearGradient(listOf(Color.White, Color(0xFFD8D8DB)), sp.first(), sp.last()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.6f * density, cap = StrokeCap.Round))
                }
            }
            // origin pin
            drawCircle(Color.Black.copy(alpha = 0.4f), 13f * ds * density, o + Offset(0f, 2f * density))
            drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xFFCFCFD3)), o.y - 11f * ds * density, o.y + 11f * ds * density), 10.5f * ds * density, o)
            drawCircle(Color(0xFF070707), 7f * ds * density, o)
        }
        val chips = if (searching) emptyList() else list.take(9)
        chips.forEach { (a, _) ->
            val p = controller.project(a.lat, a.lon).also { tick.hashCode() }
            if (p != null) {
                AirportChip(a.iata, a.iata == selected?.iata,
                    Modifier.offset { IntOffset((p.x - 25 * ds * density).roundToInt(), (p.y - 12.5f * ds * density).roundToInt()) }
                        .pressable { selected = a; haptics.select() })
            }
        }

        // top buttons
        Row(Modifier.fillMaxWidth().padding(top = topInset(11.du), start = 19.5.du, end = 19.5.du), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(FFIcons.Back, onBack, size = 36.du, contentDescription = "Back")
            Spacer(Modifier.weight(1f))
            GlassIconButton(FFIcons.Shuffle, {
                val pool = graph.airports.within(origin, targetKm * 1.6, 30.0)
                pool.randomOrNull()?.let { pinned = it; selected = it.first; minutes = Geo.minutesFor(it.second).coerceIn(MIN_MIN, MAX_MIN) }
                haptics.pop()
            }, size = 36.du, contentDescription = "Random destination")
            Spacer(Modifier.width(8.5.du))
            GlassIconButton(FFIcons.Search, { searching = true }, size = 36.du, contentDescription = "Search airports")
        }

        // bottom: ruler, cards, start
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = bottomInset(18.du))) {
            Box(Modifier.fillMaxWidth().height(160.du).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF0111113))))) {
                DurationRuler(minutes, { m -> if (m != minutes) { haptics.detent(m % 5 == 0); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Tick, if (m % 5 == 0) 1f else 0.6f); minutes = m; pinned = null } }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.du))
            }
            Spacer(Modifier.height(4.du))
            // where to: everywhere / home country / abroad
            Row(Modifier.align(Alignment.CenterHorizontally).glass(corner = 16.du, tint = Color(0xFF1E1E20), alpha = 0.9f).padding(3.du), horizontalArrangement = Arrangement.spacedBy(3.du)) {
                RouteScope.entries.forEach { sc ->
                    val on = sc == scope3
                    val bg by animateColorAsState(if (on) Color(0xFFE9E9EC) else Color.Transparent, label = "sc")
                    Text(sc.label, style = FFType.label(10.5.dsp, FontWeight.Medium), color = if (on) Color(0xFF141416) else Color(0xFFCFCFD2),
                        modifier = Modifier.background(bg, RoundedCornerShape(13.du)).pressable { scope3 = sc; pinned = null; selected = null; haptics.select() }.padding(horizontal = 12.du, vertical = 5.du))
                }
            }
            Spacer(Modifier.height(8.du))
            val listState = rememberLazyListState()
            LazyRow(state = listState, contentPadding = PaddingValues(start = 71.5.du, end = 20.du), horizontalArrangement = Arrangement.spacedBy(8.du), verticalAlignment = Alignment.CenterVertically) {
                items(list, key = { it.first.iata }) { (a, km) ->
                    AirportCard(a, Geo.minutesFor(km), a.iata == selected?.iata) { selected = a; haptics.select() }
                }
            }
            Spacer(Modifier.height(14.du))
            Box(Modifier.padding(horizontal = 33.5.du)) {
                MetalButton(tx("Start Focus Flight"), {
                    val d = selected ?: return@MetalButton
                    val km = Geo.distanceKm(origin.lat, origin.lon, d.lat, d.lon)
                    onStart(Booking(origin, d, Geo.minutesFor(km).coerceAtLeast(1), km.roundToInt()))
                }, height = 47.du, enabled = selected != null)
            }
        }

        if (searching) Box(Modifier.fillMaxSize().zIndex(50f)) {
            AirportSearch(origin, onPick = { a ->
                val km = Geo.distanceKm(origin.lat, origin.lon, a.lat, a.lon)
                pinned = a to km; selected = a; minutes = Geo.minutesFor(km).coerceIn(MIN_MIN, MAX_MIN); searching = false
                scope.launch { }
            }, onClose = { searching = false })
        }
    }
}

@Composable
private fun AirportChip(iata: String, selected: Boolean, modifier: Modifier) {
    val bg by animateColorAsState(if (selected) Color(0xFF1A1A1C) else Color(0xFF3A3A3D), label = "bg")
    val k by animateFloatAsState(if (selected) 1.08f else 1f, FFMotion.puck(), label = "k")
    Row(
        modifier.zIndex(if (selected) 2f else 1f).graphicsLayer { scaleX = k; scaleY = k }
            .shadow(8.dp, RoundedCornerShape(7.du))
            .background(Brush.verticalGradient(listOf(if (selected) Color(0xFFEDEDEF) else Color(0xFF8A8A8E), if (selected) Color(0xFFAFAFB3) else Color(0xFF5A5A5E))), RoundedCornerShape(7.du))
            .padding(1.6.dp)
            .background(bg.copy(alpha = 0.92f), RoundedCornerShape(6.du))
            .padding(horizontal = 7.du, vertical = 4.5.du),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FFIcons.PlaneDiag, null, tint = if (selected) Color.White else Color(0xFFD8D8DB), modifier = Modifier.size(11.du))
        Spacer(Modifier.width(4.du))
        Text(iata, style = FFType.mono(11.dsp, FontWeight.Bold), color = if (selected) Color.White else Color(0xFFDADADD))
    }
}

@Composable
private fun AirportCard(a: Airport, minutes: Int, selected: Boolean, onClick: () -> Unit) {
    val w by animateDpAsState(if (selected) 100.du else 86.du, FFMotion.puck(), label = "w")
    val t by animateFloatAsState(if (selected) 1f else 0f, tween(260), label = "t")
    Box(
        Modifier.width(w).height(100.du)
            .shadow(if (selected) 18.dp else 8.dp, RoundedCornerShape(14.du), ambientColor = Color.Black, spotColor = Color.Black)
            .background(Brush.verticalGradient(listOf(lerp(Color(0xFF323235), Color(0xFFF0F0F2), t), lerp(Color(0xFF262628), Color(0xFFBDBDC1), t))), RoundedCornerShape(14.du))
            .pressable(onClick = onClick)
            .padding(start = 12.du, top = 11.du, end = 8.du),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.du).background(if (selected) Brush.verticalGradient(listOf(Color.White, Color(0xFFD5D5D8))) else Brush.verticalGradient(listOf(Color(0xFF444447), Color(0xFF38383B))), RoundedCornerShape(5.du)),
                    contentAlignment = Alignment.Center,
                ) { Icon(FFIcons.PlaneDiag, null, tint = if (selected) Color(0xFF1C1C1E) else Color(0xFFE0E0E3), modifier = Modifier.size(13.du)) }
                Spacer(Modifier.width(5.du))
                Text(a.iata, style = FFType.label(12.dsp, FontWeight.Medium), color = lerp(Color(0xFFE6E6E9), Color(0xFF1A1A1C), t))
            }
            Spacer(Modifier.height(14.du))
            Text("${a.city} /", style = FFType.label(12.dsp, FontWeight.Medium), color = lerp(Color.White, Color(0xFF141416), t), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.du))
            Text((if (a.country.isNotBlank()) "${a.country} · " else "") + Geo.fmtDuration(minutes, short = true), style = FFType.label(11.5.dsp, FontWeight.Normal), color = lerp(Color(0xFF9E9EA2), Color(0xFF55555A), t))
        }
    }
}

private fun lerp(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, a.alpha + (b.alpha - a.alpha) * t)

/**
 * Horizontal ruler: centre marker fixed, the scale slides under it. One tick per minute (8.9 du),
 * taller every 5, labelled every 10. Fling with decay, snaps to whole minutes.
 */
@Composable
fun DurationRuler(minutes: Int, onChange: (Int) -> Unit, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val pos = remember { Animatable(minutes.toFloat()) }
    LaunchedEffect(minutes) { if (!pos.isRunning && pos.value.roundToInt() != minutes) pos.animateTo(minutes.toFloat(), spring(0.85f, 300f)) }
    val ds = LocalDesignScale.current
    var widthPx by remember { mutableIntStateOf(1) }
    Box(
        modifier.onSizeChanged { widthPx = it.width }.pointerInput(Unit) {
            val stepPx = 8.9f * ds * density
            val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            detectHorizontalDragGestures(
                onDragStart = { tracker.resetTracking() },
                onDragEnd = {
                    val v = -tracker.calculateVelocity().x / stepPx
                    scope.launch {
                        pos.updateBounds(MIN_MIN.toFloat(), MAX_MIN.toFloat())
                        val target = pos.animateDecay(v, exponentialDecay(2.2f)).endState.value
                        pos.animateTo(target.roundToInt().toFloat().coerceIn(MIN_MIN.toFloat(), MAX_MIN.toFloat()), spring(0.85f, 400f))
                        onChange(pos.value.roundToInt())
                    }
                },
            ) { change, dx ->
                tracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                scope.launch {
                    pos.snapTo((pos.value - dx / stepPx).coerceIn(MIN_MIN.toFloat(), MAX_MIN.toFloat()))
                    onChange(pos.value.roundToInt())
                }
            }
        },
    ) {
        val labelStyle = FFType.label(9.4.dsp, FontWeight.Medium)
        Canvas(Modifier.fillMaxSize()) {
            val step = 8.9f * ds * density
            val cx = size.width / 2
            val base = size.height * 0.62f
            val v = pos.value
            val first = (v - cx / step).toInt() - 1
            val last = (v + cx / step).toInt() + 1
            for (m in first..last) {
                if (m < MIN_MIN || m > MAX_MIN) continue
                val x = cx + (m - v) * step
                val major = m % 10 == 0; val mid = m % 5 == 0
                val h = (if (major) 17f else if (mid) 12f else 8f) * ds * density
                val fade = (1f - abs(x - cx) / (size.width * 0.55f)).coerceIn(0f, 1f)
                drawLine(Color.White.copy(alpha = (if (major) 0.95f else 0.6f) * fade), Offset(x, base - h), Offset(x, base), (if (major) 1.6f else 1.1f) * density)
            }
            // centre marker
            val tri = androidx.compose.ui.graphics.Path().apply {
                moveTo(cx - 4.5f * ds * density, base - 26f * ds * density); lineTo(cx + 4.5f * ds * density, base - 26f * ds * density); lineTo(cx, base - 19f * ds * density); close()
            }
            drawPath(tri, Color.White)
        }
        // labels every 10 minutes
        val v = pos.value
        val stepDu = 8.9f
        val halfDu = widthPx / (ds * androidx.compose.ui.platform.LocalDensity.current.density) / 2f
        val firstL = ((v - halfDu / stepDu) / 10).toInt() * 10
        for (m in firstL..(v + halfDu / stepDu).toInt() + 10 step 10) {
            if (m < MIN_MIN || m > MAX_MIN) continue
            val xDu = halfDu + (m - v) * stepDu
            Text(Geo.fmtDuration(m), style = labelStyle, color = Color.White.copy(alpha = (1f - abs(xDu - halfDu) / (halfDu * 1.1f)).coerceIn(0f, 1f)),
                modifier = Modifier.offset(x = (xDu - 16f).du, y = 41.du))
        }
    }
}

@Composable
private fun AirportSearch(origin: Airport, onPick: (Airport) -> Unit, onClose: () -> Unit) {
    val graph = LocalAppGraph.current
    var q by remember { mutableStateOf("") }
    val results = remember(q) { graph.airports.search(q) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize().background(Color(0xFF0A0A0B)).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }.padding(top = topInset(14.du), start = 18.du, end = 18.du)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(44.du).glass(corner = 22.du).padding(horizontal = 14.du), verticalAlignment = Alignment.CenterVertically) {
                Icon(FFIcons.Search, null, tint = FFColors.Steel300, modifier = Modifier.size(16.du))
                Spacer(Modifier.width(8.du))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text(tx("City, airport or IATA code"), style = FFType.label(13.dsp), color = FFColors.Steel400)
                    BasicTextField(q, { q = it }, singleLine = true, textStyle = FFType.label(13.dsp).copy(color = Color.White), cursorBrush = SolidColor(Color.White), modifier = Modifier.fillMaxWidth().focusRequester(focus))
                }
            }
            Spacer(Modifier.width(10.du))
            Text(tx("Cancel"), style = FFType.label(13.dsp), color = FFColors.Silver100, modifier = Modifier.pressable(onClick = onClose).padding(6.du))
        }
        Spacer(Modifier.height(12.du))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.du)) {
            itemsIndexed(results, key = { _, a -> a.iata }) { _, a ->
                val km = Geo.distanceKm(origin.lat, origin.lon, a.lat, a.lon)
                Row(Modifier.fillMaxWidth().glass(corner = 14.du, tint = Color(0xFF242427), alpha = 0.95f, elevation = 4.dp).pressable { onPick(a) }.padding(12.du), verticalAlignment = Alignment.CenterVertically) {
                    Text(a.iata, style = FFType.mono(17.dsp, FontWeight.Bold), color = Color.White, modifier = Modifier.width(52.du))
                    Column(Modifier.weight(1f)) {
                        Text("${a.city}, ${a.country}", style = FFType.label(12.5.dsp, FontWeight.Medium), color = Color.White)
                        Text(a.name, style = FFType.label(9.5.dsp), color = FFColors.Steel300, maxLines = 1)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(formatDistance(km.roundToInt(), LocalDistanceUnit.current), style = FFType.mono(10.dsp), color = FFColors.Silver100)
                        Text(Geo.fmtDuration(Geo.minutesFor(km)), style = FFType.mono(9.dsp), color = FFColors.Steel400)
                    }
                }
            }
        }
    }
}

@Suppress("unused") private val keepIntSize = IntSize.Zero
@Suppress("unused") private val keepStroke = Stroke(1f)


/** Recommendation filter on P5. */
enum class RouteScope(private val en: String) { All("Anywhere"), Domestic("Domestic"), International("International");
    val label: String get() = tx(en) }
