package com.focusflight.feature.flight

import com.focusflight.core.designsystem.tapProbe
import com.focusflight.core.data.tx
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.mutableLongStateOf
import com.focusflight.core.designsystem.FFSound
import com.focusflight.core.designsystem.drawBrushedTitanium
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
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
fun BoardingScreen(booking: Booking, onBack: () -> Unit, onTorn: () -> Unit, startCheckedIn: Boolean = false, autoTear: Boolean = false, freezeTear: Float? = null, freezeFall: Float? = null) {
    val haptics = rememberHaptics()
    val tilt by com.focusflight.core.designsystem.rememberTilt(enabled = freezeTear == null)
    val scope = rememberCoroutineScope()
    var checkedIn by remember { mutableStateOf(startCheckedIn) }
    val move = remember { Animatable(if (startCheckedIn) 1f else 0f) }
    val tear = remember { Animatable(freezeTear ?: 0f) }
    var released by remember { mutableStateOf(freezeFall != null) }
    val fall = remember { StubFall().also { f -> freezeFall?.let { k -> f.x = 70f * k; f.y = 900f * k * k + 120f * k; f.rot = 28f * k; f.flip = 2.3f * k } } }
    var frameTick by remember { mutableLongStateOf(0L) }
    BackHandler { if (checkedIn && !released) { checkedIn = false; scope.launch { move.animateTo(0f, FFMotion.layout()); tear.snapTo(0f) } } else onBack() }

    fun release() {
        if (released) return
        released = true
        haptics.engage(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.PaperFall)
        scope.launch {
            // paper sheet: gravity against strong air drag, a leaf-like flutter about the long axis
            // that couples into sideways glide, spin that slowly dies out
            var vy = -320f; var vx = 90f; var w = 40f; var wf = 5.5f
            var last = 0L
            while (fall.y < 3200f) {
                withFrameNanos { t ->
                    val dt = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f)
                    last = t
                    val drag = 1.6f + 1.2f * kotlin.math.abs(sin(fall.flip))
                    vy += (2300f - vy * drag) * dt
                    vx += (cos(fall.flip) * 380f - vx * 1.3f) * dt
                    w *= (1f - 0.5f * dt); wf *= (1f - 0.12f * dt)
                    fall.y += vy * dt; fall.x += vx * dt; fall.rot += (w + vx * 0.05f) * dt; fall.flip += wf * dt
                    frameTick = t
                }
            }
        }
        scope.launch { delay(950); onTorn() }
    }

    LaunchedEffect(autoTear) {
        if (autoTear && !checkedIn) { delay(2200); checkedIn = true; haptics.engage(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.CardFlip); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Stamp, 0.7f); move.animateTo(1f, spring(0.82f, 140f)) }
    }
    LaunchedEffect(autoTear, checkedIn) {
        if (autoTear && checkedIn && !released) {
            delay(900)
            var last = 0f
            tear.animateTo(1f, tween(1500, easing = LinearEasing)) {
                if (value - last > 0.06f) { last = value; haptics.tear(0.3f + value * 0.5f); if (!com.focusflight.core.designsystem.FFAudio.has(com.focusflight.core.designsystem.Sfx.PaperTear) || value < 0.07f) com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.PaperTear) }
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
            Box(Modifier.requiredSize(PASS_W.du, (BODY_H + STUB_H).du).graphicsLayer {
                // the pass leans with the phone: a few degrees of real 3-D rotation, plus a slight lift
                rotationY = tilt.x * 5f; rotationX = -tilt.y * 4f; cameraDistance = 14f * density
            }) {
                PassBody(booking, dots = move.value > 0.5f, Modifier.align(Alignment.TopStart), tilt = tilt)
                // the stub: a deforming paper mesh — separates, hinges and curls while tearing, then flutters down
                Box(Modifier.align(Alignment.TopStart).offset(y = BODY_H.du)) {
                    TearStub(booking, tear.value, released, fall, frameTick)
                }
                // torn fibres left hanging on the body's lower edge
                if (tear.value > 0f) TornEdgeFibres(tear.value, Modifier.align(Alignment.TopStart).offset(y = (BODY_H - 1).du))
                // tearing gesture strip along the perforation
                if (checkedIn && !released && freezeTear == null) {
                    Box(
                        Modifier.align(Alignment.TopStart).offset(y = (BODY_H - 30).du).fillMaxWidth().height(60.du)
                            .tapProbe("tear-line")
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    var lastTick = tear.value
                                    var f = (down.position.x / size.width).coerceIn(0f, 1f)
                                    var maxF = tear.value
                                    // manual loop (not drag {}): slow devices deliver a quick swipe as one or two
                                    // coalesced events, and the release event's own position must count too
                                    while (!released) {
                                        val ev = awaitPointerEvent()
                                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                        f = (c.position.x / size.width).coerceIn(0f, 1f)
                                        if (c.pressed) c.consume()
                                        if (f > maxF) {
                                            maxF = f
                                            val v = f
                                            scope.launch { tear.snapTo(v) }
                                            if (f - lastTick > 0.05f) { lastTick = f; haptics.tear(0.25f + f * 0.6f); if (!com.focusflight.core.designsystem.FFAudio.has(com.focusflight.core.designsystem.Sfx.PaperTear) || f < 0.06f) com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.PaperTear) }
                                        }
                                        if (maxF > 0.93f) { release(); break }
                                        if (!c.pressed) break
                                    }
                                    // a decisive stroke that ran most of the line tears clean through
                                    if (!released && maxF > 0.8f) release()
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
                MetalButton(tx("Check in"), {
                    checkedIn = true; com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.CardFlip); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Stamp, 0.7f)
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
        Text(tx("Swipe along the line to tear"), style = FFType.label(11.dsp), color = FFColors.Steel300, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().tapProbe("tear-hint"))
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
fun PassBody(b: Booking, dots: Boolean, modifier: Modifier = Modifier, tilt: Offset = Offset.Zero) {
    val world = rememberAsset(if (dots) "img/world_dots.png" else "img/world_dark.png")
    val ds = LocalDesignScale.current
    val emboss = androidx.compose.ui.text.rememberTextMeasurer()
    val embossStyle = FFType.mono(5.2.dsp).copy(letterSpacing = 0.18.em)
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
                drawBrushedTitanium(tilt, u)
                // embossed micro-print just above the perforation: lit lower lip, shadowed upper edge
                val line = "FOCUS FLIGHT CLUB · ".repeat(8)
                val style = embossStyle
                val y = size.height - 13f * u
                drawText(emboss, line, Offset(16f * u, y + 0.5f * u), style.copy(color = Color.White.copy(alpha = 0.09f)), maxLines = 1, softWrap = false)
                drawText(emboss, line, Offset(16f * u, y - 0.4f * u), style.copy(color = Color.Black.copy(alpha = 0.45f)), maxLines = 1, softWrap = false)
            }
            drawPath(path, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))), style = Stroke(1.dp.toPx()))
            drawLine(Color.White.copy(alpha = 0.18f), Offset(14f * u, size.height - 0.5f), Offset(size.width - 14f * u, size.height - 0.5f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * u, 3f * u)))
        }
        val big = FFType.display(33.dsp).copy(fontWeight = FontWeight.Bold, brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFDCDCDF), Color(0xFFB0B0B4))))
        Text(tx("FOCUS FLIGHT PASS"), style = FFType.mono(9.4.dsp).copy(letterSpacing = 0.1.em), color = Color(0xFFBDBDC1), modifier = Modifier.offset(x = 22.5.du, y = 20.du))
        Text(b.from.iata, style = big, modifier = Modifier.offset(x = 21.5.du, y = 37.du))
        Text(b.to.iata, style = big, textAlign = TextAlign.End, modifier = Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 37.du))
        Icon(FFIcons.PlaneRight, null, tint = Color(0xFFBDBDC1), modifier = Modifier.align(Alignment.TopCenter).offset(y = 54.du).size(17.du))
        Text(com.focusflight.core.data.Geo.fmtDuration(b.minutes), style = FFType.label(11.5.dsp, FontWeight.Medium), color = Color.White, modifier = Modifier.align(Alignment.TopCenter).offset(y = 85.du))
        Text(b.from.city, style = FFType.label(12.5.dsp), color = Color(0xFFBDBDC1), modifier = Modifier.offset(x = 22.5.du, y = 85.du))
        Text(b.to.city, style = FFType.label(12.5.dsp), color = Color(0xFFBDBDC1), textAlign = TextAlign.End, modifier = Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 85.du))
        Field(tx("Seat"), b.seat, Modifier.offset(x = 22.5.du, y = 118.du), end = false, mono = true)
        Field(tx("Distance"), formatDistance(b.distanceKm, LocalDistanceUnit.current, spaced = true), Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 118.du), end = true, mono = true)
        Field(tx("Boarding"), tx("Boarding Now"), Modifier.offset(x = 22.5.du, y = 164.du), end = false, mono = false)
        Field(tx("Date"), DayMath.fmt("yyyy/MM/dd", b.createdAt), Modifier.align(Alignment.TopEnd).offset(x = (-23.5).du, y = 164.du), end = true, mono = true)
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

// =====================================================================================  P7 paper tear

/** Top margin baked into the stub bitmap so the torn fibres can stick out above the edge. */
private const val FIBRE_MARGIN_DU = 5f

/** Stub artwork rendered once into a bitmap with a paper grain, fibres and a torn, fibrous top edge. */
private fun buildStubBitmap(b: Booking, u: Float, density: Float, seed: Int): android.graphics.Bitmap {
    val w = (PASS_W * u).toInt(); val h = (STUB_H * u).toInt(); val m = (FIBRE_MARGIN_DU * u).toInt()
    val img = androidx.compose.ui.graphics.ImageBitmap(w, h + m)
    val canvas = androidx.compose.ui.graphics.Canvas(img)
    val pattern = barcode("${b.from.iata}${b.to.iata}${b.seat}${b.minutes}${b.createdAt / 60_000}")
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(density), androidx.compose.ui.unit.LayoutDirection.Ltr, canvas, Size(w.toFloat(), (h + m).toFloat())) {
        translate(0f, m.toFloat()) {
            val r = 10f * u; val notch = 8f * u
            val p = Path().apply {
                moveTo(0f, notch); arcTo(androidx.compose.ui.geometry.Rect(-notch, -notch, notch, notch), 90f, -90f, false)
                lineTo(w - notch, 0f); arcTo(androidx.compose.ui.geometry.Rect(w - notch, -notch, w + notch, notch), 180f, -90f, false)
                lineTo(w.toFloat(), h - r); quadraticTo(w.toFloat(), h.toFloat(), w - r, h.toFloat()); lineTo(r, h.toFloat()); quadraticTo(0f, h.toFloat(), 0f, h - r); close()
            }
            drawPath(p, Brush.verticalGradient(listOf(Color(0xFF2A2A2C), Color(0xFF1F1F21))))
            drawPath(p, Color.White.copy(alpha = 0.10f), style = Stroke(1f * density))
            drawBarcode(pattern, Offset(22.5f * u, 12f * u), Size(w - 45f * u, h - 32f * u))
            // micro print under the code
            drawLine(Color.White.copy(alpha = 0.12f), Offset(22.5f * u, h - 12f * u), Offset(w - 22.5f * u, h - 12f * u), 0.6f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.2f * u, 1.6f * u)))
        }
    }
    val bmp = img.asAndroidBitmapCompat()
    val c = android.graphics.Canvas(bmp)
    val rnd = kotlin.random.Random(seed)
    // paper grain: tiled noise, kept inside the artwork (SRC_ATOP)
    val gs = 192
    val noise = IntArray(gs * gs) { val v = rnd.nextInt(0, 256); android.graphics.Color.argb(rnd.nextInt(0, 34), v, v, v) }
    val grain = android.graphics.Bitmap.createBitmap(noise, gs, gs, android.graphics.Bitmap.Config.ARGB_8888)
    val atop = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
    c.drawRect(0f, 0f, w.toFloat(), (h + m).toFloat(), android.graphics.Paint().apply {
        shader = android.graphics.BitmapShader(grain, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT); xfermode = atop
    })
    // cellulose fibres: short curved hairs, light and dark
    val fp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; xfermode = atop }
    repeat(420) {
        val x = rnd.nextFloat() * w; val y = m + rnd.nextFloat() * h
        val len = (2f + rnd.nextFloat() * 9f) * u; val a = rnd.nextFloat() * 6.283f
        fp.strokeWidth = (0.25f + rnd.nextFloat() * 0.5f) * density
        val light = rnd.nextBoolean()
        fp.color = if (light) android.graphics.Color.argb(rnd.nextInt(10, 30), 255, 255, 255) else android.graphics.Color.argb(rnd.nextInt(14, 40), 0, 0, 0)
        val path = android.graphics.Path().apply {
            moveTo(x, y); quadTo(x + kotlin.math.cos(a) * len * 0.5f + rnd.nextFloat() * u, y + kotlin.math.sin(a) * len * 0.5f + rnd.nextFloat() * u, x + kotlin.math.cos(a) * len, y + kotlin.math.sin(a) * len)
        }
        c.drawPath(path, fp)
    }
    // soft emboss of the bars: light top edge
    // torn top edge: cut a jagged profile out of the artwork, then let fibres stick out of it
    val clear = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR) }
    val jag = android.graphics.Path().apply {
        moveTo(0f, 0f); lineTo(0f, m + 1.2f * u)
        var x = 0f
        while (x < w) {
            val d = (0.3f + rnd.nextFloat() * rnd.nextFloat() * 2.6f) * u
            lineTo(x, m + d); x += (0.6f + rnd.nextFloat() * 1.8f) * u
        }
        lineTo(w.toFloat(), m + 1.0f * u); lineTo(w.toFloat(), 0f); close()
    }
    c.drawPath(jag, clear)
    val hair = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND }
    repeat((w / (1.4f * u)).toInt()) {
        val x = rnd.nextFloat() * w
        val len = (0.6f + rnd.nextFloat() * rnd.nextFloat() * 4.2f) * u
        val ang = -1.5708f + (rnd.nextFloat() - 0.5f) * 1.6f
        hair.strokeWidth = (0.22f + rnd.nextFloat() * 0.35f) * density
        hair.color = android.graphics.Color.argb(rnd.nextInt(60, 150), 210, 210, 214)
        val y0 = m + 1.6f * u
        c.drawLine(x, y0, x + kotlin.math.cos(ang) * len, y0 + kotlin.math.sin(ang) * len, hair)
    }
    // pale torn rim (exposed paper core)
    val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeWidth = 0.9f * density; color = android.graphics.Color.argb(120, 200, 200, 204)
    }
    c.drawLine(0f, m + 1.4f * u, w.toFloat(), m + 1.4f * u, rim.apply { pathEffect = android.graphics.DiscretePathEffect(1.5f * u, 0.8f * u) })
    return bmp
}

private fun androidx.compose.ui.graphics.ImageBitmap.asAndroidBitmapCompat(): android.graphics.Bitmap =
    this.asAndroidBitmap().let { if (it.isMutable) it else it.copy(android.graphics.Bitmap.Config.ARGB_8888, true) }

/** State of the stub once it came free: rigid body with a leaf-like flutter. */
class StubFall {
    var x = 0f; var y = 0f; var rot = 0f; var flip = 0f
}

/**
 * The barcode stub drawn as a deforming paper mesh (Canvas.drawBitmapMesh):
 *  · while tearing, the part left of the tear front separates downward from the perforation,
 *    hinges about the front and curls its torn edge towards the viewer (lit per vertex: the
 *    curl darkens, a crest highlight runs along it);
 *  · after release it falls as a rigid sheet that flutters about its long axis (perspective
 *    foreshortening + back-face darkening), with a soft shadow that spreads as it drops.
 */
@Composable
fun TearStub(b: Booking, tear: Float, released: Boolean, fall: StubFall, frameTick: Long) {
    val ds = LocalDesignScale.current
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    val u = ds * dens
    val bmp = remember(b, u) { buildStubBitmap(b, u, dens, (b.createdAt % 100_000).toInt()) }
    val cols = 30; val rows = 10
    val verts = remember { FloatArray((cols + 1) * (rows + 1) * 2) }
    val colors = remember { IntArray((cols + 1) * (rows + 1)) }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG) }
    val shadowPaint = remember(u) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; maskFilter = android.graphics.BlurMaskFilter(10f * u, android.graphics.BlurMaskFilter.Blur.NORMAL) }
    }
    Canvas(Modifier.requiredSize(PASS_W.du, STUB_H.du)) {
        frameTick.hashCode()
        val w = bmp.width.toFloat(); val hTot = bmp.height.toFloat(); val m = FIBRE_MARGIN_DU * u
        val front = tear * w * 1.04f
        val tearing = tear > 0f && !released
        // perspective for the flutter
        val camD = hTot * 7f
        val cr = cos(Math.toRadians(fall.rot.toDouble())).toFloat(); val sr = sin(Math.toRadians(fall.rot.toDouble())).toFloat()
        val cf = cos(fall.flip); val sf = sin(fall.flip)
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var k = 0
        for (j in 0..rows) for (i in 0..cols) {
            val x = w * i / cols; val y = hTot * j / rows
            var px = x; var py = y - m; var shade = 1f
            if (tearing) {
                val s = ((front - x) / (w * 0.55f)).coerceIn(0f, 1f)
                if (s > 0f) {
                    val v = (y - m).coerceAtLeast(0f) / (hTot - m)
                    // separation + hinge about the tear front
                    val theta = Math.toRadians((10.0 * tear * s)).toFloat()
                    val dx = x - front; val dy = py + s * s * (5f + 14f * tear) * u
                    px = front + dx * cos(theta) + dy * sin(theta)
                    py = dy * cos(theta) - dx * sin(theta)
                    // curl of the torn edge: rolls towards the viewer, foreshortened, darker underside
                    val curl = s * kotlin.math.exp(-v * 3.4f)
                    val phi = curl * 1.9f
                    val rr = 9f * u
                    py += -rr * sin(phi) * 0.9f + rr * (1 - cos(phi)) * 0.4f
                    px += curl * 2.5f * u
                    shade = 1f - 0.42f * (1 - cos(phi)) - 0.08f * s
                    if (phi in 1.0f..1.8f) shade += 0.12f
                }
            } else if (released) {
                // round 3: the free stub stays paper — it keeps the curl of its torn edge, flexes along its
                // length and twists at the corners as it flutters, and is lit per vertex from that shape
                val lx = x - w / 2; val ly0 = (y - m) - (hTot - m) / 2
                val v = (y - m).coerceAtLeast(0f) / (hTot - m)
                val nx = 2f * lx / w; val ny = 2f * ly0 / (hTot - m)
                val flex = sin(fall.flip * 1.7f + 0.6f)
                val bendA = 11f * u * flex
                val zBend = bendA * (1f - nx * nx)
                val zTwist = 7f * u * nx * ny * sin(fall.flip * 1.3f + 1.1f)
                val curl = (0.55f + 0.35f * (1f - x / w)) * kotlin.math.exp(-v * 3.4f) * (0.85f + 0.15f * cos(fall.flip * 2.1f))
                val phi = curl * 1.9f
                val rr = 9f * u
                val ly = ly0 - rr * sin(phi) * 0.9f
                val z = zBend + zTwist + rr * (1f - cos(phi))
                // flutter = rotation about the long axis, then perspective
                val ry = ly * cf - z * sf; val rz = ly * sf + z * cf
                val pz = camD / (camD - rz)
                val qx = lx * pz; val qy = ry * pz
                px = w / 2 + fall.x + qx * cr - qy * sr
                py = (hTot - m) / 2 + fall.y + qx * sr + qy * cr
                // lighting: facing term, slope of the flex (key light top-left), curl darkening + crest highlight
                val facing = if (cf >= 0f) 0.66f + 0.34f * cf else 0.34f + 0.22f * (-cf)
                val slope = (-8f * lx / (w * w)) * bendA + 7f * u * ny * sin(fall.flip * 1.3f + 1.1f) * 2f / w
                shade = facing + slope * 0.9f - 0.38f * (1 - cos(phi))
                if (phi in 0.9f..1.6f) shade += 0.10f
            }
            verts[k * 2] = px; verts[k * 2 + 1] = py
            if (px < minX) minX = px; if (px > maxX) maxX = px; if (py < minY) minY = py; if (py > maxY) maxY = py
            val g = (shade.coerceIn(0f, 1f) * 255).toInt()
            colors[k] = android.graphics.Color.argb(255, g, g, g)
            k++
        }
        drawIntoCanvas { cv ->
            val nc = cv.nativeCanvas
            // shadow: grows and softens as the sheet separates / drops
            val lift = if (released) (fall.y / (size.height * 9f)).coerceIn(0f, 1f) else tear * 0.25f
            shadowPaint.alpha = (110 * (1f - lift * 0.8f)).toInt()
            val so = (6f + 30f * lift) * u
            nc.save(); nc.translate(so * 0.5f, so)
            nc.drawRoundRect(minX + 4 * u, minY + 6 * u, maxX - 4 * u, maxY, 10f * u, 10f * u, shadowPaint)
            nc.restore()
            nc.drawBitmapMesh(bmp, cols, rows, verts, 0, colors, 0, paint)
        }
    }
}


/** Paper hairs on the pass body where the stub has torn away (left of the tear front). */
@Composable
private fun TornEdgeFibres(tear: Float, modifier: Modifier) {
    val ds = LocalDesignScale.current
    val fibres = remember { val r = kotlin.random.Random(41); List(220) { floatArrayOf(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat()) } }
    Canvas(modifier.requiredSize(PASS_W.du, 6.du)) {
        val u = ds * density
        val front = tear * size.width * 1.04f
        for (f in fibres) {
            val x = f[0] * size.width
            if (x > front) continue
            val len = (0.5f + f[1] * f[1] * 3.6f) * u
            val ang = 1.5708f + (f[2] - 0.5f) * 1.5f
            drawLine(Color(0xFFCFCFD3).copy(alpha = 0.25f + 0.4f * f[3]), Offset(x, 0.6f * u), Offset(x + cos(ang) * len, 0.6f * u + sin(ang) * len), (0.25f + 0.35f * f[3]) * density)
        }
    }
}
