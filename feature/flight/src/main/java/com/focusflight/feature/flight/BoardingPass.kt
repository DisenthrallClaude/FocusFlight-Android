package com.focusflight.feature.flight

import androidx.activity.compose.BackHandler
import com.focusflight.core.data.formatDistance
import com.focusflight.core.data.LocalDistanceUnit
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.Booking
import com.focusflight.core.data.DayMath
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.WorldMap
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.components.bottomInset
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberAsset
import com.focusflight.core.designsystem.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.random.Random

private const val PASS_W = 331f
private const val BODY_H = 220f   // above the perforation
private const val STUB_H = 82.5f  // barcode stub

/**
 * P6 boarding pass → P7 tear-off. "Check in" moves the pass to the centre over black; the user
 * then drags a finger along the perforation to tear the barcode stub, which falls away under gravity
 * with spin and a softening shadow. [autoTear] performs the gesture by itself (demo / autopilot).
 */
@Composable
fun BoardingScreen(booking: Booking, onBack: () -> Unit, onTorn: () -> Unit, startCheckedIn: Boolean = false, autoTear: Boolean = false, freezeTear: Float? = null) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    var checkedIn by remember { mutableStateOf(startCheckedIn) }
    val move = remember { Animatable(if (startCheckedIn) 1f else 0f) }
    val tear = remember { Animatable(freezeTear ?: 0f) }
    var released by remember { mutableStateOf(false) }
    var fallY by remember { mutableFloatStateOf(0f) }
    var fallRot by remember { mutableFloatStateOf(0f) }
    var fallX by remember { mutableFloatStateOf(0f) }
    BackHandler { if (checkedIn && !released) { checkedIn = false; scope.launch { move.animateTo(0f, FFMotion.layout()); tear.snapTo(0f) } } else onBack() }

    fun release() {
        if (released) return
        released = true
        haptics.engage()
        scope.launch {
            // simple rigid-body fall: gravity, initial kick, angular velocity, air drag
            var vy = -260f; var vx = 60f; var w = 70f
            var last = 0L
            while (fallY < 2600f) {
                withFrameNanos { t ->
                    val dt = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f)
                    last = t
                    vy += 2600f * dt; vx *= (1f - 0.6f * dt); w *= (1f - 0.3f * dt)
                    fallY += vy * dt; fallX += vx * dt; fallRot += w * dt
                }
            }
        }
        scope.launch { delay(950); onTorn() }
    }

    LaunchedEffect(autoTear) {
        if (autoTear && !checkedIn) { delay(2200); checkedIn = true; haptics.engage(); move.animateTo(1f, spring(0.82f, 140f)) }
    }
    LaunchedEffect(autoTear, checkedIn) {
        if (autoTear && checkedIn && !released) {
            delay(900)
            var last = 0f
            tear.animateTo(1f, tween(1500, easing = LinearEasing)) {
                if (value - last > 0.06f) { last = value; haptics.tear(0.3f + value * 0.5f) }
            }
            release()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0C0C0D))) {
        val ds = LocalDesignScale.current
        val hDu = constraints.maxHeight / (ds * androidx.compose.ui.platform.LocalDensity.current.density)
        // background map fades out on check-in
        PassBackground(booking, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - move.value })
        // pass position: P6 top 262.5 du → P7 top 160 du (both on a 667 du board)
        val topP6 = 262.5f / 667f * hDu
        val topP7 = 160f / 667f * hDu
        val top = topP6 + (topP7 - topP6) * move.value
        Box(Modifier.fillMaxWidth().offset(y = top.du), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.requiredSize(PASS_W.du, (BODY_H + STUB_H).du)) {
                PassBody(booking, dots = move.value > 0.5f, Modifier.align(Alignment.TopStart))
                // the stub: peels (rotates about its right end) while tearing, then falls
                val t = tear.value
                val stubShape = RoundedCornerShape(10.du)
                Box(
                    Modifier.align(Alignment.TopStart).offset(y = BODY_H.du)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(1f, 0f)
                            rotationZ = if (released) fallRot + 8f * t else 8f * t * t
                            rotationX = 16f * t
                            translationY = (if (released) fallY else 0f) + 10f * t * density
                            translationX = if (released) fallX else -6f * t * density
                            cameraDistance = 12f * density
                            shadowElevation = (14f * (1f + t)) * density
                            shape = stubShape
                            clip = false
                        },
                ) { PassStub(booking, t) }
                // tearing gesture strip along the perforation
                if (checkedIn && !released && freezeTear == null) {
                    Box(
                        Modifier.align(Alignment.TopStart).offset(y = (BODY_H - 30).du).fillMaxWidth().height(60.du)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    var x = down.position.x
                                    var lastTick = tear.value
                                    drag(down.id) { c ->
                                        x += c.positionChange().x
                                        c.consume()
                                        val f = (x / size.width).coerceIn(0f, 1f)
                                        if (f > tear.value) {
                                            scope.launch { tear.snapTo(f) }
                                            if (f - lastTick > 0.05f) { lastTick = f; haptics.tear(0.25f + f * 0.6f) }
                                        }
                                        if (f > 0.93f) release()
                                    }
                                    if (!released) scope.launch { tear.animateTo(0f, spring(0.5f, 300f)) }
                                }
                            },
                    )
                    TearHint(Modifier.align(Alignment.TopStart).offset(y = (BODY_H + 36).du).fillMaxWidth(), visible = tear.value < 0.05f)
                }
            }
        }
        GlassIconButton(FFIcons.Back, { onBack() }, modifier = Modifier.padding(start = 18.du, top = topInset(9.du)), size = 36.du, contentDescription = "Back")
        if (!checkedIn) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset(24.5.du), start = 33.5.du, end = 33.5.du)) {
                MetalButton("Check in", {
                    checkedIn = true
                    scope.launch { move.animateTo(1f, spring(0.82f, 140f)) }
                }, height = 52.5.du)
            }
        }
    }
}

@Composable
private fun TearHint(modifier: Modifier, visible: Boolean) {
    val x by rememberInfiniteTransition(label = "hint").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FFMotion.Gentle), RepeatMode.Restart), label = "x")
    if (!visible) return
    Box(modifier.height(130.du)) {
        Text("Swipe along the line to tear", style = FFType.label(11.dsp), color = FFColors.Steel300, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth())
        Canvas(Modifier.fillMaxSize()) {
            val y = -36f * density * (size.width / (PASS_W * density))
            val cx = size.width * (0.1f + 0.8f * x)
            drawCircle(Color.White.copy(alpha = 0.35f * (1f - x)), 14f * density, Offset(cx, y.coerceAtLeast(-200f)))
            drawCircle(Color.White.copy(alpha = 0.75f * (1f - x)), 6f * density, Offset(cx, y.coerceAtLeast(-200f)))
        }
    }
}

/** P6 background: polished light map around the route + the two airport tags joined by a light beam. */
@Composable
private fun PassBackground(b: Booking, modifier: Modifier) {
    val map = rememberAsset("img/world_light.png")
    val ds = LocalDesignScale.current
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val u = ds * density
            drawRect(Brush.verticalGradient(listOf(Color(0xFF303033), Color(0xFF1C1C1E), Color(0xFF0E0E0F))))
            map?.let { img ->
                val zoom = 3.3f * u
                val mid = WorldMap.project((b.from.lat + b.to.lat) / 2 + 22, (b.from.lon + b.to.lon) / 2 - 70)
                val ox = size.width / 2 - mid.x * zoom; val oy = size.height * 0.34f - mid.y * zoom
                drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(ox.toInt(), oy.toInt()), IntSize((WorldMap.WIDTH * zoom).toInt(), (WorldMap.HEIGHT * zoom).toInt()),
                    alpha = 0.95f, filterQuality = FilterQuality.High)
            }
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to Color(0xFF0C0C0D)))
            // beam between tags
            val a = Offset(118f * u, 150f * u); val c = Offset(312f * u, 190f * u)
            drawLine(Color.Black.copy(alpha = 0.3f), a, c, 5f * u, StrokeCap.Round)
            drawLine(Brush.linearGradient(listOf(Color(0xFFDADADD), Color.White, Color(0xFF9C9CA0)), a, c), a, c, 1.8f * u, StrokeCap.Round)
        }
        AirportTag(b.from.iata, b.from.city, Modifier.offset(x = 34.du, y = 139.du), selected = false)
        AirportTag(b.to.iata, b.to.city, Modifier.offset(x = 279.du, y = 178.du), selected = true)
    }
}

@Composable
private fun AirportTag(iata: String, city: String, modifier: Modifier, selected: Boolean) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.shadow(8.dp, RoundedCornerShape(7.du))
                .background(Brush.verticalGradient(listOf(Color(0xFFE6E6E9), Color(0xFF8F8F93))), RoundedCornerShape(7.du))
                .padding(if (selected) 2.2.dp else 1.4.dp)
                .background(Color(0xFF1E1E20), RoundedCornerShape(6.du))
                .padding(horizontal = 8.du, vertical = 5.du),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FFIcons.Takeoff, null, tint = Color.White, modifier = Modifier.size(12.du))
            Spacer(Modifier.width(4.du))
            Text(iata, style = FFType.label(11.5.dsp, FontWeight.Bold), color = Color.White)
        }
        Spacer(Modifier.height(4.du))
        Text(city, style = FFType.label(9.5.dsp), color = Color(0xFFDADADD))
    }
}

/** Pass body (top part): header, route, seat/distance, boarding/date — on a dark card with a map. */
@Composable
fun PassBody(b: Booking, dots: Boolean, modifier: Modifier = Modifier) {
    val world = rememberAsset(if (dots) "img/world_dots.png" else "img/world_dark.png")
    val ds = LocalDesignScale.current
    Box(modifier.requiredSize(PASS_W.du, BODY_H.du).shadow(22.dp, PassBodyShape, ambientColor = Color.Black, spotColor = Color.Black)) {
        Canvas(Modifier.fillMaxSize()) {
            val u = ds * density
            val path = passBodyPath(size, u)
            clipPath(path) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF2E2E31), Color(0xFF232325))))
                world?.let { img ->
                    val w = 300f * u; val h = w * img.height / img.width
                    drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((22f * u).toInt(), (12f * u).toInt()), IntSize(w.toInt(), h.toInt()),
                        alpha = if (dots) 0.28f else 0.55f, filterQuality = FilterQuality.Medium)
                }
                drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.05f), Color.Transparent), center = Offset(size.width * 0.3f, 0f), radius = size.width))
            }
            drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))), style = Stroke(1.dp.toPx()))
            drawLine(Color.White.copy(alpha = 0.18f), Offset(14f * u, size.height - 0.5f), Offset(size.width - 14f * u, size.height - 0.5f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * u, 3f * u)))
        }
        val big = FFType.display(33.dsp).copy(fontWeight = FontWeight.Bold, brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFDCDCDF), Color(0xFFB0B0B4))))
        Text("FOCUS FLIGHT PASS", style = FFType.mono(9.4.dsp).copy(letterSpacing = 0.1.em), color = Color(0xFFBDBDC1), modifier = Modifier.offset(x = 22.5.du, y = 20.du))
        Text(b.from.iata, style = big, modifier = Modifier.offset(x = 21.5.du, y = 37.du))
        Text(b.to.iata, style = big, textAlign = TextAlign.End, modifier = Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 37.du))
        Icon(FFIcons.PlaneRight, null, tint = Color(0xFFBDBDC1), modifier = Modifier.align(Alignment.TopCenter).offset(y = 54.du).size(17.du))
        Text("${b.minutes} min", style = FFType.label(11.5.dsp, FontWeight.Medium), color = Color.White, modifier = Modifier.align(Alignment.TopCenter).offset(y = 85.du))
        Text(b.from.city, style = FFType.label(12.5.dsp), color = Color(0xFFBDBDC1), modifier = Modifier.offset(x = 22.5.du, y = 85.du))
        Text(b.to.city, style = FFType.label(12.5.dsp), color = Color(0xFFBDBDC1), textAlign = TextAlign.End, modifier = Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 85.du))
        Field("Seat", b.seat, Modifier.offset(x = 22.5.du, y = 118.du), end = false, mono = true)
        Field("Distance", formatDistance(b.distanceKm, LocalDistanceUnit.current, spaced = true), Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 118.du), end = true, mono = true)
        Field("Boarding", "Boarding Now", Modifier.offset(x = 22.5.du, y = 164.du), end = false, mono = false)
        Field("Date", DayMath.fmt("yyyy/MM/dd", b.createdAt), Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 164.du), end = true, mono = true)
    }
}

@Composable
private fun Field(label: String, value: String, modifier: Modifier, end: Boolean, mono: Boolean) {
    Column(modifier, horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
        Text(label, style = FFType.label(12.dsp), color = Color(0xFFAEAEB2))
        Spacer(Modifier.height(3.du))
        Text(value, style = if (mono) FFType.mono(13.6.dsp, FontWeight.Bold) else FFType.label(13.2.dsp, FontWeight.Medium), color = Color.White)
    }
}

private val PassBodyShape = RoundedCornerShape(topStart = 10f, topEnd = 10f)

private fun passBodyPath(size: Size, u: Float): Path {
    val r = 10f * u; val notch = 8f * u
    val w = size.width; val h = size.height
    return Path().apply {
        moveTo(0f, r); quadraticTo(0f, 0f, r, 0f); lineTo(w - r, 0f); quadraticTo(w, 0f, w, r)
        lineTo(w, h - notch); arcTo(androidx.compose.ui.geometry.Rect(w - notch, h - notch, w + notch, h + notch), 270f, -90f, false)
        lineTo(0f, h); arcTo(androidx.compose.ui.geometry.Rect(-notch, h - notch, notch, h + notch), 0f, -90f, false)
        close()
    }
}

/** Barcode stub: deterministic 2-D bar pattern derived from the booking. */
@Composable
fun PassStub(b: Booking, tear: Float) {
    val ds = LocalDesignScale.current
    val pattern = remember(b) { barcode("${b.from.iata}${b.to.iata}${b.seat}${b.minutes}${b.createdAt / 60_000}") }
    Canvas(Modifier.requiredSize(PASS_W.du, STUB_H.du)) {
        val u = ds * density
        val w = size.width; val h = size.height
        val r = 10f * u; val notch = 8f * u
        val p = Path().apply {
            moveTo(0f, notch); arcTo(androidx.compose.ui.geometry.Rect(-notch, -notch, notch, notch), 90f, -90f, false)
            lineTo(w - notch, 0f); arcTo(androidx.compose.ui.geometry.Rect(w - notch, -notch, w + notch, notch), 180f, -90f, false)
            lineTo(w, h - r); quadraticTo(w, h, w - r, h); lineTo(r, h); quadraticTo(0f, h, 0f, h - r); close()
        }
        drawPath(p, Brush.verticalGradient(listOf(Color(0xFF262628), Color(0xFF1E1E20))))
        drawPath(p, Color.White.copy(alpha = 0.10f), style = Stroke(1.dp.toPx()))
        // torn edge: serrated highlight grows with the tear
        if (tear > 0f) {
            val n = 60
            val path = Path(); path.moveTo(0f, 0f)
            for (i in 0..(n * tear).toInt()) { val x = w * i / n; path.lineTo(x, if (i % 2 == 0) 0f else 2.2f * u) }
            drawPath(path, Color.White.copy(alpha = 0.5f), style = Stroke(0.8f * u))
        }
        drawBarcode(pattern, Offset(22.5f * u, 10f * u), Size(w - 45f * u, h - 30f * u))
    }
}

private class Barcode(val cols: Int, val rows: Int, val cells: BooleanArray)

private fun barcode(seed: String): Barcode {
    val cols = 76; val rows = 10
    val rnd = Random(seed.hashCode())
    val c = BooleanArray(cols * rows)
    for (y in 0 until rows) for (x in 0 until cols) {
        c[y * cols + x] = when {
            x < 4 -> x != 2                                       // start guard (wide + thin)
            x in 4..6 -> x == 5
            x > cols - 6 -> (x - cols) % 2 == 0                  // stop guard (thin bars)
            x in cols - 8..cols - 6 -> x == cols - 8
            else -> rnd.nextFloat() < 0.52f
        }
    }
    return Barcode(cols, rows, c)
}

private fun DrawScope.drawBarcode(b: Barcode, o: Offset, s: Size) {
    val cw = s.width / b.cols; val ch = s.height / b.rows
    val brush = Brush.verticalGradient(listOf(Color(0xFFF2F2F4), Color(0xFFC4C4C8), Color(0xFFE6E6E9)), o.y, o.y + s.height)
    for (y in 0 until b.rows) for (x in 0 until b.cols) {
        if (!b.cells[y * b.cols + x]) continue
        val guard = x < 7 || x > b.cols - 9
        drawRect(brush, Offset(o.x + x * cw, if (guard) o.y else o.y + y * ch), Size(max(cw * 0.92f, 1f), if (guard) s.height else ch * 1.02f))
    }
}

@Suppress("unused") private val keepCorner = CornerRadius.Zero
