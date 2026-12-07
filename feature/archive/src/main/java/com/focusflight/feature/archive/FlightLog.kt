package com.focusflight.feature.archive

import com.focusflight.core.data.tx
import androidx.activity.compose.BackHandler
import com.focusflight.core.data.formatDistance
import com.focusflight.core.data.LocalDistanceUnit
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.zIndex
import com.focusflight.core.data.DayMath
import com.focusflight.core.data.Flight
import com.focusflight.core.data.FlightStatus
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberHaptics
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal object FolderBounds { var rect by mutableStateOf(Rect.Zero) }

const val TICKET_W = 272f
const val TICKET_H = 118f

/** A paper ticket from the flight log (P4). */
@Composable
fun TicketCard(f: Flight, modifier: Modifier = Modifier) {
    Box(
        modifier.requiredSize(TICKET_W.du, TICKET_H.du)
            .shadow(14.dp, RoundedCornerShape(9.du), ambientColor = Color.Black, spotColor = Color.Black)
            .background(Brush.verticalGradient(listOf(Color(0xFF39393C), Color(0xFF2C2C2F), Color(0xFF262628))), RoundedCornerShape(9.du)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = CornerRadius(9.dp.toPx() * (size.width / (TICKET_W * density)))
            drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))), cornerRadius = r, style = Stroke(1.dp.toPx()))
            // perforation notches + dashed tear line near the right end
            val x = size.width * 0.78f
            drawLine(Color.White.copy(alpha = 0.10f), Offset(x, 10f), Offset(x, size.height - 10f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            drawCircle(Color(0xFF111113), 6.dp.toPx(), Offset(x, 0f)); drawCircle(Color(0xFF111113), 6.dp.toPx(), Offset(x, size.height))
        }
        // round 4 layout: four fixed bands so nothing can collide, whatever the language, font or font scale —
        // ① date (single line, leaves room for the status chip) ② seat · distance · time ③ IATA codes ④ cities
        val ell = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        Text(DayMath.fmt(if (com.focusflight.core.data.I18n.zh) "yyyy年M月d日" else "MMM d, yyyy", f.startedAt), style = FFType.label(11.6.dsp, FontWeight.Normal),
            color = Color(0xFFC2C2C6), maxLines = 1, softWrap = false, overflow = ell,
            modifier = Modifier.padding(start = 15.du, top = 14.du, end = 96.du))
        TicketBadge(f.status, Modifier.align(Alignment.TopEnd).padding(top = 12.du, end = 14.du), scale = 0.92f)
        Text("${f.seat} · ${formatDistance(f.distanceKm, LocalDistanceUnit.current)} · ${f.focusedSeconds / 60} min", style = FFType.mono(8.dsp), color = FFColors.Steel400,
            maxLines = 1, softWrap = false, overflow = ell, modifier = Modifier.padding(start = 15.du, top = 32.du, end = 72.du))
        Row(Modifier.align(Alignment.BottomStart).padding(start = 15.du, end = 14.du, bottom = 30.du).fillMaxWidth().height(30.du), verticalAlignment = Alignment.CenterVertically) {
            Text(f.from.iata, style = FFType.mono(24.dsp, FontWeight.Bold).copy(brush = MetalText), maxLines = 1, softWrap = false)
            Spacer(Modifier.width(10.du))
            Icon(FFIcons.PlaneRight, null, tint = Color(0xFFBDBDC1), modifier = Modifier.size(14.du))
            Canvas(Modifier.weight(1f).height(2.du)) {
                drawLine(Color(0xFF8E8E93), Offset(4f, size.height / 2), Offset(size.width - 8f, size.height / 2), 1.dp.toPx())
                drawCircle(Color(0xFFBDBDC1), 2.dp.toPx(), Offset(size.width - 3f, size.height / 2))
            }
            Spacer(Modifier.width(10.du))
            Text(f.to.iata, style = FFType.mono(24.dsp, FontWeight.Bold).copy(brush = MetalText), maxLines = 1, softWrap = false)
        }
        Row(Modifier.align(Alignment.BottomStart).padding(start = 15.du, end = 14.du, bottom = 11.du).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.du)) {
            Text(f.from.city, style = FFType.label(8.6.dsp), color = FFColors.Steel300, maxLines = 1, softWrap = false, overflow = ell, modifier = Modifier.weight(1f))
            Text(f.to.city, style = FFType.label(8.6.dsp), color = FFColors.Steel300, maxLines = 1, softWrap = false, overflow = ell,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

/** The closed FLIGHT LOG folder: back panel, the top tickets peeking out, front flap with tab. */
@Composable
fun FlightLogFolder(flights: List<Flight>, modifier: Modifier, open: Boolean, onOpen: () -> Unit) {
    val haptics = rememberHaptics()
    val peek = flights.take(2)
    val breathe = remember { Animatable(0f) }
    LaunchedEffect(open) { if (!open) { breathe.snapTo(-1f); breathe.animateTo(0f, spring(0.45f, 300f)) } }
    Box(
        modifier.onGloballyPositioned { FolderBounds.rect = it.boundsInRoot() }
            .pressable(scaleDown = 0.985f) { if (flights.isNotEmpty()) { haptics.pop(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.FolderOpen); onOpen() } },
    ) {
        // back panel
        Canvas(Modifier.fillMaxSize()) {
            val r = CornerRadius(15.dp.toPx() * (size.width / (339f * density)))
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2A2A2D), Color(0xFF1E1E20))), cornerRadius = r)
            drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f))), cornerRadius = r, style = Stroke(1.dp.toPx()))
        }
        // tickets (oldest drawn last = in front, as on P4)
        peek.withIndex().reversed().forEach { (i, f) ->
            val k = if (i == 0) 0 else 1
            TicketCard(
                f,
                Modifier.align(Alignment.TopStart)
                    .offset(x = (26f + k * 10f).du, y = (19f + k * 44f).du)
                    .graphicsLayer {
                        alpha = if (open) 0f else 1f
                        rotationZ = if (k == 0) -1.6f else 1.8f
                        translationY = breathe.value * (6f + 4f * k) * density
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                    }
                    .zIndex((2 - i).toFloat()),
            )
        }
        if (flights.isEmpty()) {
            Text(tx("No tickets yet"), style = FFType.label(11.dsp), color = FFColors.Steel400, modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.du))
        }
        // front flap with tab
        val ds = LocalDesignScale.current
        Canvas(Modifier.fillMaxSize().zIndex(5f)) {
            val u = ds * density
            val w = size.width; val h = size.height
            val r = 15f * u
            val top = 105f * u; val tabTop = 90f * u; val tabX = 168f * u
            val p = Path().apply {
                moveTo(0f, top + r); quadraticTo(0f, top, r, top)
                lineTo(tabX, top); cubicTo(tabX + 8f * u, top, tabX + 9f * u, tabTop, tabX + 20f * u, tabTop)
                lineTo(w - r, tabTop); quadraticTo(w, tabTop, w, tabTop + r)
                lineTo(w, h - r); quadraticTo(w, h, w - r, h); lineTo(r, h); quadraticTo(0f, h, 0f, h - r); close()
            }
            drawPath(p, Color.Black.copy(alpha = 0.45f), style = Stroke(6f * u))
            drawPath(p, Brush.verticalGradient(listOf(Color(0xFF323235), Color(0xFF29292B), Color(0xFF232325)), startY = tabTop, endY = h))
            drawPath(p, Brush.radialGradient(listOf(Color.White.copy(alpha = 0.06f), Color.Transparent), center = Offset(w * 0.7f, h * 0.55f), radius = w * 0.6f))
            drawPath(p, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f)), startY = tabTop, endY = tabTop + 40f * u), style = Stroke(1f * u))
        }
        // embossed label
        val label = FFType.display(22.dsp).copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.03.em)
        Text(tx("FLIGHT LOG"), style = label, color = Color.White.copy(alpha = 0.05f), modifier = Modifier.align(Alignment.TopStart).offset(x = 26.du, y = 212.du).zIndex(6f))
        Text(tx("FLIGHT LOG"), style = label, color = Color(0xFF1B1B1D), modifier = Modifier.align(Alignment.TopStart).offset(x = 25.4.du, y = 211.2.du).zIndex(6f))
    }
}

/**
 * Opened flight log: tickets spring out of the folder with a staggered 3-D lift, settle into a
 * perspective carousel (swipe left/right, haptic detents), tap the centre ticket for its details.
 * Closing plays the same motion in reverse back into the folder.
 */
@Composable
fun FlightLogFan(flights: List<Flight>, open: Boolean, onClose: () -> Unit, onOpenFlight: (Long) -> Unit) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    val page = remember { Animatable(0f) }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val pageScope = rememberCoroutineScope()
    // synchronous snap for drag frames: start the snap undispatched so the value is set before the next frame
    fun pageSnap(v: Float) { pageScope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { page.snapTo(v) } }
    var closing by remember { mutableStateOf(false) }
    val list = flights.take(12)
    LaunchedEffect(open) {
        if (open) {
            closing = false
            page.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 170f))
        }
    }
    fun close() {
        if (closing) return
        closing = true
        haptics.pop(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.FolderClose)
        scope.launch {
            page.animateTo(0f, spring(0.9f, 400f))
            progress.animateTo(0f, spring(dampingRatio = 0.95f, stiffness = 260f))
            onClose()
        }
    }
    if (!open && progress.value <= 0.001f) return
    BackHandler(enabled = open) { close() }
    val ds = LocalDesignScale.current
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(50f)) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val p = progress.value.coerceIn(0f, 1.2f)
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = p.coerceIn(0f, 1f) }
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.92f), Color(0xFF0B0B0C).copy(alpha = 0.96f))))
                .clickable(remember { MutableInteractionSource() }, null) { close() },
        )
        Column(Modifier.fillMaxWidth().padding(top = topInset(20.du), start = 18.du, end = 18.du).graphicsLayer { alpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(FFIcons.Close, { close() }, contentDescription = "Close flight log")
                Spacer(Modifier.width(12.du))
                Column(Modifier.weight(1f)) {
                    Text(tx("Flight Log"), style = FFType.display(22.dsp), color = FFColors.White, maxLines = 1)
                    Text(if (com.focusflight.core.data.I18n.zh) "${flights.size} 张机票 · 左右滑动浏览" else "${flights.size} tickets · swipe to browse", style = FFType.label(10.dsp),
                        color = FFColors.Steel300, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
        val density = androidx.compose.ui.platform.LocalDensity.current.density
        val u = ds * density
        val folder = FolderBounds.rect
        val startX = if (folder.width > 0) folder.left + 26f * u else (wPx - TICKET_W * u) / 2
        val startY = if (folder.height > 0) folder.top + 19f * u else hPx
        val endX = (wPx - TICKET_W * u) / 2
        val endY = hPx * 0.40f - TICKET_H * u / 2
        Box(
            // Round-2 swipe: one gesture loop that claims a horizontal drag on the Initial pass (before the
            // ticket's clickable or any parent scroll sees it) with a reduced slop, moves the carousel 1:1
            // with the finger (no coroutine per move event), and settles by velocity + distance: a flick
            // > 380 px/s or a drag past 16 % of a page turns it, carrying the finger's velocity into the spring.
            Modifier.fillMaxSize().pointerInput(list.size) {
                val pageW = wPx * 0.74f
                val maxP = (list.size - 1).coerceAtLeast(0).toFloat()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val tracker = VelocityTracker(); tracker.addPosition(down.uptimeMillis, down.position)
                    val slop = viewConfiguration.touchSlop * 0.6f
                    var total = Offset.Zero
                    var dragging = false
                    val startPage = page.value
                    var origin = startPage
                    var lastDetent = startPage.roundToInt()
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        val d = ch.position - ch.previousPosition
                        total += d
                        if (!dragging && abs(total.x) > slop && abs(total.x) > abs(total.y) * 0.8f) {
                            dragging = true
                            settleJob?.cancel()
                            origin = page.value + total.x / pageW // keep the slop distance, no jump
                        }
                        if (!dragging && abs(total.y) > viewConfiguration.touchSlop * 1.5f) break // vertical: let others have it
                        if (dragging) {
                            ch.consume()
                            val raw = origin - total.x / pageW
                            // rubber-band past the ends
                            val v = when { raw < 0f -> raw * 0.35f; raw > maxP -> maxP + (raw - maxP) * 0.35f; else -> raw }
                            pageSnap(v)
                            val r = v.roundToInt()
                            if (r != lastDetent) { lastDetent = r; haptics.detent(true); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.PageFlip, 0.7f) }
                        }
                    }
                    if (dragging) {
                        val vx = tracker.calculateVelocity().x
                        val pv = -vx / pageW // pages per second
                        val cur = page.value
                        val base = startPage.roundToInt()
                        val moved = cur - base
                        val target = when {
                            pv > 0.52f -> kotlin.math.ceil(cur - 0.02f)
                            pv < -0.52f -> kotlin.math.floor(cur + 0.02f)
                            moved > 0.16f -> (base + 1).toFloat()
                            moved < -0.16f -> (base - 1).toFloat()
                            else -> base.toFloat()
                        }.coerceIn(0f, maxP)
                        settleJob = scope.launch { page.animateTo(target, spring(0.8f, 420f), initialVelocity = pv) }
                    }
                }
            },
        ) {
            list.forEachIndexed { i, f ->
                val n = list.size
                val stagger = 0.11f
                val local = ((p * (1f + stagger * (n - 1).coerceAtMost(6))) - i.coerceAtMost(6) * stagger).coerceIn(0f, 1.15f)
                val off = i - page.value
                val e = local.coerceIn(0f, 1f)
                Box(
                    Modifier.offset { androidx.compose.ui.unit.IntOffset(0, 0) }
                        .graphicsLayer {
                            val restX = endX + off * wPx * 0.74f
                            val restY = endY + abs(off) * 22f * u
                            val sx = startX + (if (i > 1) 10f * u else i * 10f * u)
                            val sy = startY + (if (i == 0) 0f else 44f * u) + i.coerceAtMost(2) * 4f * u
                            translationX = sx + (restX - sx) * local
                            translationY = sy + (restY - sy) * local - sin(e * Math.PI).toFloat() * 120f * u
                            val sc = 1f - 0.1f * abs(off).coerceAtMost(2f) * e
                            scaleX = sc * (0.96f + 0.04f * e) * (1f + 0.06f * e)
                            scaleY = scaleX
                            rotationZ = (if (i % 2 == 0) -1.6f else 1.8f) * (1f - e)
                            rotationY = -off.coerceIn(-2f, 2f) * 32f * e
                            rotationX = 18f * sin(e * Math.PI).toFloat()
                            cameraDistance = 14f * density
                            alpha = if (e <= 0f && i > 1) 0f else (1f - (abs(off) - 1.6f).coerceIn(0f, 1f))
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                        }
                        .zIndex(100f - abs(off) * 10f)
                        .pressable(scaleDown = 0.97f) { if (abs(off) < 0.5f) onOpenFlight(f.id) else scope.launch { page.animateTo(i.toFloat(), spring(0.8f, 300f)) } },
                ) {
                    TicketCard(f)
                }
            }
        }
        // pager dots
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 120.du).graphicsLayer { alpha = ((p - 0.6f) * 2.5f).coerceIn(0f, 1f) }) {
            list.indices.forEach { i ->
                val sel = (page.value.roundToInt() == i)
                Box(Modifier.padding(horizontal = 3.du).size(if (sel) 16.du else 6.du, 6.du).background(if (sel) Color.White else Color.White.copy(alpha = 0.3f), RoundedCornerShape(3.du)))
            }
        }
    }
}

@Suppress("unused") private val keepStatus = FlightStatus.COMPLETED
@Suppress("unused") private val keepTween = tween<Float>(1)
