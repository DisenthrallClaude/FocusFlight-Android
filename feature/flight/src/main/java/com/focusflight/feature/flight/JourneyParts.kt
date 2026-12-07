package com.focusflight.feature.flight

import com.focusflight.core.data.tx
import androidx.compose.animation.core.Animatable
import com.focusflight.core.data.short
import com.focusflight.core.data.distanceValue
import com.focusflight.core.data.formatDistance
import com.focusflight.core.data.LocalDistanceUnit
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.ActiveFlight
import com.focusflight.core.data.Booking
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.tapProbe
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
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
import com.focusflight.core.designsystem.drawBrushedTitanium
import com.focusflight.feature.flight.map.Cam
import com.focusflight.feature.flight.map.FlightMap
import com.focusflight.feature.flight.map.MapLook
import com.focusflight.feature.flight.map.MapStyles
import com.focusflight.feature.flight.map.rememberMapController
import com.focusflight.core.data.Weather
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// =====================================================================================  P9

/**
 * P9 — dark stage with a dotted field and hairline behind the top-down airliner, and the
 * "FOCUS FLIGHT PASS" card that rises in (the airliner itself is drawn by the journey on top).
 */
@Composable
internal fun BoxScope.PassStage(b: Booking, t: Float, alpha: Float, cardAlpha: Float) {
    val ds = LocalDesignScale.current
    val tilt by com.focusflight.core.designsystem.rememberTilt()
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF1E1E20), Color(0xFF121213), Color(0xFF09090A)), Offset(size.width / 2, size.height * 0.3f), size.height * 0.85f))
            val u = ds * density
            // dotted field around the aircraft
            val cx = size.width / 2; val cy = size.height * 0.27f
            val step = 8.2f * u
            val rx = 200f * u; val ry = 118f * u
            var y = cy - ry
            while (y <= cy + ry) {
                var x = cx - rx
                while (x <= cx + rx) {
                    val d = sqrt(((x - cx) / rx).let { it * it } + ((y - cy) / ry).let { it * it })
                    val a = (1f - d).coerceIn(0f, 1f)
                    if (a > 0.02f) drawCircle(Color.White.copy(alpha = 0.13f * a), 0.75f * u, Offset(x, y))
                    x += step
                }
                y += step
            }
            // hairline through the wings
            val hy = size.height * 0.23f
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.22f), Color.Transparent)),
                Offset(21f * u, hy), Offset(size.width - 21f * u, hy), 0.8f * density)
        }
        // pass card
        val rise = 1f - ss(0.25f, 1.25f, t)
        Box(
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset(137.du), start = 21.du, end = 21.du).fillMaxWidth().height(163.du)
                .graphicsLayer { this.alpha = cardAlpha * (1f - rise); translationY = rise * 60f * density * ds + (1f - cardAlpha) * 40f * density }
        ) { PassCard(b, Modifier.fillMaxSize(), shimmer = t, tilt = tilt) }
    }
}

@Composable
internal fun PassCard(b: Booking, modifier: Modifier, shimmer: Float = 0f, tilt: Offset = Offset.Zero) {
    val ds = LocalDesignScale.current
    Box(modifier.drawBehind {
        val u = ds * density
        val r = 13f * u
        val notchY = 92f * u
        val path = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
        }
        val notches = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(Offset(0f, notchY), 6.5f * u))
            addOval(androidx.compose.ui.geometry.Rect(Offset(size.width, notchY), 6.5f * u))
        }
        val shape = Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, path, notches)
        drawPath(shape, Color.Black.copy(alpha = 0.55f), style = Stroke(10f * density))
        drawPath(shape, Brush.verticalGradient(listOf(Color(0xFF232325), Color(0xFF1A1A1C))))
        clipPath(shape) { drawBrushedTitanium(tilt, u, 0.8f) }
        drawPath(shape, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))), style = Stroke(1f * density))
        // slow sheen
        val sx = (shimmer / 3.4f).coerceIn(0f, 1f) * (size.width * 1.6f) - size.width * 0.3f
        drawPath(shape, Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent), Offset(sx - 80f * u, 0f), Offset(sx + 80f * u, size.height)))
        drawLine(Color.White.copy(alpha = 0.09f), Offset(22f * u, notchY), Offset(size.width - 22f * u, notchY), 1f * density)
        drawLine(Color.White.copy(alpha = 0.1f), Offset(113f * u, 110f * u), Offset(113f * u, 142f * u), 1f * density)
    }) {
        Text(tx("FOCUS FLIGHT PASS"), style = FFType.label(8.8.dsp).copy(letterSpacing = 0.2.em), color = Color(0xFF9C9CA0), modifier = Modifier.padding(start = 22.du, top = 26.du))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 18.dsp, color = Color.White)) { append(b.from.iata) }
                withStyle(SpanStyle(fontSize = 12.6.dsp, color = Color(0xFFCFCFD2))) { append("  /  ${b.from.city}  →  ") }
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 18.dsp, color = Color.White)) { append(b.to.iata) }
                withStyle(SpanStyle(fontSize = 12.6.dsp, color = Color(0xFFCFCFD2))) { append("  /  ${b.to.city}") }
            },
            style = FFType.label(18.dsp), maxLines = 1, modifier = Modifier.padding(start = 22.du, top = 54.du, end = 14.du),
        )
        Text(tx("Seat"), style = FFType.label(10.dsp), color = Color(0xFF8E8E93), modifier = Modifier.padding(start = 22.du, top = 108.du))
        Text(b.seat, style = FFType.label(12.8.dsp, FontWeight.SemiBold), color = Color.White, modifier = Modifier.padding(start = 22.du, top = 126.du))
        Text(com.focusflight.core.data.Geo.fmtDuration(b.minutes), style = FFType.label(12.8.dsp, FontWeight.Medium), color = Color.White, modifier = Modifier.padding(start = 132.du, top = 126.du))
    }
}

// =====================================================================================  P10

@Composable
internal fun BoxScope.RouteArc(alpha: Float, uPlane: Float, arc: (Float) -> Offset?, ground: (Float) -> Offset?, planeGround: Offset?) {
    val ds = LocalDesignScale.current
    Canvas(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        val u = ds * density
        val n = 72
        val air = Path(); val gnd = Path()
        var okA = false; var okG = false
        for (i in 0..n) {
            val f = i / n.toFloat()
            arc(f)?.let { if (!okA) { air.moveTo(it.x, it.y); okA = true } else air.lineTo(it.x, it.y) }
            ground(f)?.let { if (!okG) { gnd.moveTo(it.x, it.y); okG = true } else gnd.lineTo(it.x, it.y) }
        }
        if (okG) drawPath(gnd, Color.White.copy(alpha = 0.5f), style = Stroke(1.1f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * density, 5f * density))))
        if (okA) {
            drawPath(air, Color.Black.copy(alpha = 0.35f), style = Stroke(5f * density, cap = StrokeCap.Round))
            drawPath(air, Brush.linearGradient(listOf(Color(0xFFBFBFC3), Color.White, Color(0xFFDADADD))), style = Stroke(1.7f * density, cap = StrokeCap.Round))
        }
        // origin: small metal sphere; destination: ring on the runway
        arc(0f)?.let { o ->
            drawCircle(Color.Black.copy(alpha = 0.5f), 6.5f * u, o + Offset(1f, 2f) * density)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF9A9A9E), Color(0xFF4A4A4E)), o - Offset(1.5f, 1.5f) * u, 6f * u), 5f * u, o)
        }
        arc(1f)?.let { d ->
            drawCircle(Color.White.copy(alpha = 0.9f), 4.5f * u, d, style = Stroke(1.6f * density))
            drawCircle(Color.White.copy(alpha = 0.25f), 9f * u, d, style = Stroke(1f * density))
        }
        // the aircraft's ground point: concentric target under the plane
        planeGround?.let { g ->
            drawCircle(Color.White.copy(alpha = 0.55f), 8.5f * u, g, style = Stroke(1f * density))
            drawCircle(Color.White.copy(alpha = 0.7f), 2.2f * u, g)
        }
        uPlane.hashCode()
    }
}

@Composable
internal fun BoxScope.TakeoffChrome(b: Booking, alpha: Float, destTag: Offset?, onLocate: () -> Unit) {
    val ds = LocalDesignScale.current
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }) {
        Box(Modifier.fillMaxWidth().height(150.du).background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))))
        Text("Focus Flight", style = FFType.brand(17.dsp), color = Color.White,
            modifier = Modifier.padding(top = topInset(22.du), start = 20.du))
        GlassIconButton(FFIcons.Locate, onLocate, Modifier.align(Alignment.TopEnd).padding(top = topInset(17.du), end = 20.du), size = 31.du, iconSize = 15.du, contentDescription = "Jump to the aircraft")
        destTag?.let { p ->
            Row(
                Modifier.offset { IntOffset((p.x + 14 * ds * density).toInt(), (p.y - 11 * ds * density).toInt()) }
                    .glass(corner = 11.du, tint = Color(0xFF2A2A2D), alpha = 0.9f).padding(horizontal = 9.du, vertical = 5.du),
            ) {
                Text(b.to.iata, style = FFType.label(9.dsp, FontWeight.Bold), color = Color.White)
                Text(" / ${b.to.city}", style = FFType.label(8.5.dsp), color = Color(0xFFD0D0D3))
            }
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(260.du).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 20.du, bottom = bottomInset(98.du))) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 12.6.dsp)) { append(b.from.iata) }
                    withStyle(SpanStyle(fontSize = 10.4.dsp, color = Color(0xFFD2D2D5))) { append(" / ${b.from.city}") }
                    withStyle(SpanStyle(fontSize = 13.dsp)) { append("   →   ") }
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 12.6.dsp)) { append(b.to.iata) }
                    withStyle(SpanStyle(fontSize = 10.4.dsp, color = Color(0xFFD2D2D5))) { append(" / ${b.to.city}") }
                }, style = FFType.label(12.6.dsp), color = Color.White,
            )
            Spacer(Modifier.height(88.du))
            Row(Modifier.glass(corner = 11.du, tint = Color(0xFF2A2A2D), alpha = 0.88f).padding(horizontal = 10.du, vertical = 5.5.du), verticalAlignment = Alignment.CenterVertically) {
                Icon(FFIcons.Clock, null, tint = Color.White, modifier = Modifier.size(11.du))
                Spacer(Modifier.width(6.du))
                Text(com.focusflight.core.data.Geo.fmtDuration(b.minutes), style = FFType.label(9.5.dsp, FontWeight.Medium), color = Color.White)
            }
        }
    }
}

/** Soft cloud sprites: a punch-through on the climb, slow drifting wisps over the P10 vista. */
@Composable
internal fun CloudLayer(t: Float, intro: Boolean, modifier: Modifier) {
    val wa = rememberAsset("img/cloud_wisp_a.png")
    val wb = rememberAsset("img/cloud_wisp_b.png")
    if (!intro || wa == null || wb == null) return
    var alt = false
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun cloud(cx: Float, cy: Float, sw: Float, a: Float, flip: Boolean = false) {
            if (a <= 0.01f) return
            alt = !alt
            val img = if (alt) wa else wb
            val sh = sw * img.height / img.width
            val dstW = sw.toInt(); val dstH = sh.toInt()
            if (flip) scale(-1f, 1f, Offset(cx, cy)) { drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((cx - sw / 2).toInt(), (cy - sh / 2).toInt()), IntSize(dstW, dstH), alpha = a, filterQuality = FilterQuality.Medium) }
            else drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((cx - sw / 2).toInt(), (cy - sh / 2).toInt()), IntSize(dstW, dstH), alpha = a, filterQuality = FilterQuality.Medium)
        }
        // climb: clouds rush towards the camera
        val c = ((t - 3.7f) / 1.9f)
        if (c in 0f..1f) {
            val a = sin(c * PI).toFloat() * 0.85f
            cloud(w * (0.2f - c * 0.5f), h * (0.42f + c * 0.1f), w * (0.9f + c * 2.2f), a)
            cloud(w * (0.85f + c * 0.5f), h * (0.6f - c * 0.15f), w * (0.8f + c * 2.0f), a * 0.9f, flip = true)
            cloud(w * 0.5f, h * (0.3f - c * 0.2f), w * (0.6f + c * 2.8f), a * 0.6f)
        }
        // P10 -> P11: the aircraft climbs through a deck of cloud that hides the hand-over to the live map
        val c2 = ((t - (Take.ROUTE_END + 0.15f)) / 2.4f)
        if (c2 in 0f..1f) {
            val a = sin(c2 * PI).toFloat()
            cloud(w * (0.15f + c2 * 0.2f), h * (0.55f - c2 * 0.3f), w * (1.3f + c2 * 2.6f), a * 0.95f)
            cloud(w * (0.9f - c2 * 0.25f), h * (0.38f + c2 * 0.2f), w * (1.2f + c2 * 2.4f), a * 0.9f, flip = true)
            cloud(w * 0.5f, h * (0.75f - c2 * 0.5f), w * (1.0f + c2 * 3.0f), a * 0.8f)
            cloud(w * (0.45f + c2 * 0.1f), h * 0.45f, w * (0.8f + c2 * 3.4f), a * 0.7f, flip = true)
        }
        // P10 wisps
        val v = ss(5.2f, 6.4f, t) * (1f - ss(Take.ROUTE_END + 0.6f, Take.END - 0.2f, t))
        if (v > 0.01f) {
            val drift = (t - 5f) * 0.012f
            cloud(w * (0.78f - drift), h * 0.17f, w * 0.95f, 0.55f * v, flip = true)
            cloud(w * (0.12f - drift * 0.7f), h * 0.43f, w * 0.75f, 0.42f * v)
            cloud(w * (0.08f - drift * 0.6f), h * 0.5f, w * 0.55f, 0.3f * v, flip = true)
            cloud(w * (0.95f - drift * 1.2f), h * 0.86f, w * 1.0f, 0.5f * v)
        }
    }
}


// =====================================================================================  P11

/** Rounded-square map control (P11). */
@Composable
internal fun MapSquareButton(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, description: String? = null, iconSize: Dp = 18.du) {
    Box(
        modifier.size(43.du)
            .then(if (description != null) Modifier.tapProbe(description) else Modifier)
            .graphicsLayer { shadowElevation = 10f; shape = RoundedCornerShape(9.dp); clip = true }
            .background(if (selected) Brush.verticalGradient(listOf(Color(0xFFF4F4F6), Color(0xFFDCDCE0))) else Brush.verticalGradient(listOf(Color(0xF2303033), Color(0xF2252527))), RoundedCornerShape(9.du))
            .border(0.8.dp, Color.White.copy(alpha = if (selected) 0.5f else 0.07f), RoundedCornerShape(9.du))
            .pressable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (selected) Color(0xFF121214) else Color.White, modifier = Modifier.size(iconSize)) }
}

/** Round 4: a map control with its name under it — every P11 control says what it does. */
@Composable
internal fun LabeledMapButton(icon: ImageVector, label: String, onClick: () -> Unit, selected: Boolean = false, probe: String? = null, iconRotation: Float = 0f) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(44.du)
                .then(if (probe != null) Modifier.tapProbe(probe) else Modifier)
                .graphicsLayer { shadowElevation = 10f; shape = RoundedCornerShape(10.dp); clip = true }
                .background(if (selected) Brush.verticalGradient(listOf(Color(0xFFF4F4F6), Color(0xFFDCDCE0))) else Brush.verticalGradient(listOf(Color(0xF2303033), Color(0xF2252527))), RoundedCornerShape(10.du))
                .border(0.8.dp, if (selected) FFColors.Brass.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.du))
                .pressable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (selected) Color(0xFF121214) else Color.White, modifier = Modifier.size(19.du).graphicsLayer { rotationZ = iconRotation }) }
        Spacer(Modifier.height(3.du))
        Text(label, style = FFType.label(8.5.dsp, FontWeight.SemiBold), color = if (selected) FFColors.BrassLight else Color.White.copy(alpha = 0.78f), maxLines = 1)
    }
}

/** Swatch colours for the map-style strip (approximate look of each style). */
private fun lookSwatch(l: com.focusflight.feature.flight.map.MapLook): List<Color> = when (l.name) {
    "Graphite" -> listOf(Color(0xFF2B2B2E), Color(0xFF5A5A60))
    "Satellite" -> listOf(Color(0xFF1F3B2C), Color(0xFF3E5C7A))
    "Streets" -> listOf(Color(0xFF2E3440), Color(0xFFE8A33D))
    "Silver" -> listOf(Color(0xFFD9D9DC), Color(0xFF9A9AA0))
    else -> listOf(Color(0xFF3B3326), Color(0xFF8C7A5A))
}

@Composable
internal fun BoxScope.InFlightChrome(
    f: ActiveFlight, now: Long, alpha: Float, mode: ViewMode, dnd: Boolean, porthole: Boolean, weather: Weather?, freezeProgress: Float?,
    onPause: () -> Unit, onDnd: () -> Unit, onWindow: () -> Unit, onMode: (ViewMode) -> Unit,
    look: com.focusflight.feature.flight.map.MapLook, stylesOpen: Boolean, onStyles: () -> Unit, onPickLook: (com.focusflight.feature.flight.map.MapLook) -> Unit,
    onFullscreen: () -> Unit, onWeather: () -> Unit,
) {
    val ds = LocalDesignScale.current
    val slide = (1f - alpha)
    // left column: flight controls + aircraft / window switch
    Column(
        Modifier.padding(top = topInset(60.du), start = 14.du).graphicsLayer { this.alpha = alpha; translationX = -slide * 40f * density * ds },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.du),
    ) {
        LabeledMapButton(if (f.paused) FFIcons.Play else FFIcons.Pause, if (f.paused) tx("Resume") else tx("Pause"), onPause, probe = if (f.paused) "Resume" else "Pause")
        LabeledMapButton(FFIcons.Plane, tx("Airplane mode"), onDnd, selected = dnd, probe = "p11-dnd", iconRotation = 90f)
        // aircraft ⇄ window: one segmented control, both states named
        Column(
            Modifier.width(52.du).glass(corner = 12.du, tint = Color(0xFF1F1F22), alpha = 0.9f).padding(3.du).tapProbe("p11-view-switch"),
            verticalArrangement = Arrangement.spacedBy(3.du),
        ) {
            listOf(false to tx("Aircraft"), true to tx("Window")).forEach { (win, label) ->
                val sel = porthole == win
                Box(
                    Modifier.fillMaxWidth().height(40.du).clip(RoundedCornerShape(9.du))
                        .background(if (sel) Brush.verticalGradient(listOf(Color(0xFFF4F4F6), Color(0xFFDCDCE0))) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)))
                        .pressable { if (!sel) onWindow() }.tapProbe(if (win) "p11-window" else "p11-aircraft"),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (win) FFIcons.Window else FFIcons.Plane, null, tint = if (sel) Color(0xFF121214) else Color.White, modifier = Modifier.size(15.du))
                        Text(label, style = FFType.label(7.5.dsp, FontWeight.SemiBold), color = if (sel) Color(0xFF121214) else Color.White.copy(alpha = 0.8f), maxLines = 1)
                    }
                }
            }
        }
    }
    // right column: the three view modes are one tap each, then map style and full screen
    Column(
        Modifier.align(Alignment.TopEnd).padding(top = topInset(60.du), end = 14.du).graphicsLayer { this.alpha = alpha; translationX = slide * 40f * density * ds },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.du),
    ) {
        LabeledMapButton(FFIcons.Plane, tx("Follow"), { onMode(ViewMode.Follow) }, selected = mode == ViewMode.Follow || mode == ViewMode.Free, probe = "p11-follow")
        LabeledMapButton(FFIcons.North, tx("North"), { onMode(ViewMode.North) }, selected = mode == ViewMode.North, probe = "p11-north")
        LabeledMapButton(FFIcons.Route, tx("Route"), { onMode(if (mode == ViewMode.Overview) ViewMode.Follow else ViewMode.Overview) }, selected = mode == ViewMode.Overview, probe = "p11-route")
        LabeledMapButton(FFIcons.MapLayers, tx("Map style"), onStyles, selected = stylesOpen, probe = "p11-map-style")
        LabeledMapButton(FFIcons.Fullscreen, tx("Full screen"), onFullscreen, probe = "p11-fullscreen")
    }
    // map-style strip: every look visible at once, one tap to switch (round 3 cycled blindly through five)
    androidx.compose.animation.AnimatedVisibility(
        visible = stylesOpen && alpha > 0.5f,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset(112.du)),
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
    ) {
        Row(
            Modifier.padding(horizontal = 12.du).glass(corner = 16.du, tint = Color(0xFF1C1C1F), alpha = 0.94f, elevation = 18.dp).padding(8.du),
            horizontalArrangement = Arrangement.spacedBy(6.du),
        ) {
            com.focusflight.feature.flight.map.MapLook.entries.forEach { l ->
                val sel = l == look
                Column(
                    Modifier.width(58.du).clip(RoundedCornerShape(10.du))
                        .background(if (sel) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                        .border(1.dp, if (sel) FFColors.Brass else Color.Transparent, RoundedCornerShape(10.du))
                        .pressable { onPickLook(l) }.tapProbe("p11-look-${l.name}").padding(vertical = 6.du),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(38.du, 28.du).clip(RoundedCornerShape(6.du)).background(Brush.linearGradient(lookSwatch(l))))
                    Spacer(Modifier.height(4.du))
                    Text(l.label, style = FFType.label(8.dsp, FontWeight.SemiBold), color = if (sel) FFColors.BrassLight else Color.White, maxLines = 1)
                }
            }
        }
    }
    // weather pill
    weather?.let { w ->
        Row(
            Modifier.align(Alignment.TopCenter).padding(top = topInset(14.du)).graphicsLayer { this.alpha = alpha }
                .glass(corner = 12.du, tint = Color(0xFF262628), alpha = 0.82f).pressable(onClick = onWeather).padding(horizontal = 10.du, vertical = 5.du),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(FFIcons.Weather, null, tint = Color.White, modifier = Modifier.size(12.du))
            Spacer(Modifier.width(5.du))
            Text("${w.tempC.toInt()}°  ${w.label}", style = FFType.label(9.dsp, FontWeight.Medium), color = Color.White)
        }
    }
    // remaining
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(170.du).graphicsLayer { this.alpha = alpha }.background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000), Color(0xF0050505)))))
    val remainMs = if (freezeProgress != null) (f.totalMs * (1 - freezeProgress)).toLong() else f.remainingMs(now)
    val remainKm = (f.booking.distanceKm * (1f - (freezeProgress ?: f.progress(now)))).toInt().coerceAtLeast(0)
    val mins = ((remainMs + 59_999) / 60_000).toInt()
    Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 15.du, end = 15.du, bottom = bottomInset(26.du))
            .graphicsLayer { this.alpha = alpha; translationY = slide * 30f * density * ds },
        verticalAlignment = Alignment.Bottom,
    ) {
        Column {
            Text(tx("Time Remaining"), style = FFType.label(13.5.dsp), color = Color(0xFFB4B4B8), modifier = Modifier.tapProbe("p11-time-remaining"))
            Spacer(Modifier.height(4.du))
            Text(buildAnnotatedString {
                if (remainMs < 60_000) {
                    withStyle(SpanStyle(fontSize = 24.dsp, fontWeight = FontWeight.SemiBold)) { append("${(remainMs / 1000).coerceAtLeast(0)}") }
                    withStyle(SpanStyle(fontSize = 16.dsp, color = Color(0xFFCFCFD2))) { append(" sec") }
                } else {
                    withStyle(SpanStyle(fontSize = 24.dsp, fontWeight = FontWeight.SemiBold)) { append("$mins") }
                    withStyle(SpanStyle(fontSize = 16.dsp, color = Color(0xFFCFCFD2))) { append(" min") }
                }
            }, style = FFType.label(24.dsp), color = Color.White)
        }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(tx("Distance Remaining"), style = FFType.label(13.5.dsp), color = Color(0xFFB4B4B8))
            Spacer(Modifier.height(4.du))
            Text(buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 24.dsp, fontWeight = FontWeight.SemiBold)) { append("${distanceValue(remainKm, LocalDistanceUnit.current)}") }
                withStyle(SpanStyle(fontSize = 16.dsp, color = Color(0xFFCFCFD2))) { append(" ${LocalDistanceUnit.current.short()}") }
            }, style = FFType.label(24.dsp), color = Color.White)
        }
    }
}

@Composable
internal fun BoxScope.RouteOverviewCard(f: ActiveFlight, now: Long, destWeather: Weather?, alpha: Float, freezeProgress: Float?) {
    val b = f.booking
    val p = freezeProgress ?: f.progress(now)
    Column(
        Modifier.align(Alignment.BottomCenter).padding(start = 15.du, end = 15.du, bottom = bottomInset(104.du)).fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }.glass(corner = 16.du, tint = Color(0xFF232325), alpha = 0.93f).padding(16.du),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(b.from.iata, style = FFType.display(20.dsp), color = Color.White)
                Text(b.from.city, style = FFType.label(10.dsp), color = FFColors.Steel300)
            }
            Icon(FFIcons.PlaneRight, null, tint = Color.White, modifier = Modifier.size(16.du))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(b.to.iata, style = FFType.display(20.dsp), color = Color.White)
                Text(b.to.city, style = FFType.label(10.dsp), color = FFColors.Steel300)
            }
        }
        Spacer(Modifier.height(12.du))
        Box(Modifier.fillMaxWidth().height(4.du).clip(RoundedCornerShape(2.du)).background(Color.White.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color(0xFF8E8E93), Color.White))))
        }
        Spacer(Modifier.height(10.du))
        val elapsedMin = (f.elapsedMs(now) / 60_000).toInt()
        Text(
            "Elapsed $elapsedMin min · ${(p * 100).toInt()}%  ·  Seat ${b.seat}" + (b.scenario?.let { "  ·  $it" } ?: "") +
                (destWeather?.let { "\n${b.to.city}: ${it.tempC.toInt()}° ${it.label}, wind ${it.windKmh.toInt()} km/h" } ?: ""),
            style = FFType.label(10.dsp), color = FFColors.Silver100,
        )
    }
}

@Composable
internal fun BoxScope.PausedPanel(f: ActiveFlight, now: Long, confirmEnd: Boolean, onResume: () -> Unit, onEnd: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(remember { MutableInteractionSource() }, null) {})
    Column(
        Modifier.align(Alignment.Center).padding(horizontal = 30.du).fillMaxWidth()
            .glass(corner = 22.du, tint = Color(0xFF232325), alpha = 0.96f, elevation = 30.dp).padding(22.du),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tx("Holding pattern"), style = FFType.display(20.dsp), color = Color.White)
        Spacer(Modifier.height(6.du))
        Text("Paused · ${(f.remainingMs(now) / 60_000).toInt()} min and ${formatDistance((f.booking.distanceKm * (1 - f.progress(now))).toInt(), LocalDistanceUnit.current)} to ${f.booking.to.city}",
            style = FFType.label(10.5.dsp), color = FFColors.Steel200)
        Spacer(Modifier.height(18.du))
        MetalButton(tx("Resume Flight"), onResume, height = 46.du)
        Spacer(Modifier.height(10.du))
        GlassButton(if (confirmEnd) tx("Tap again to end the flight") else tx("End Flight"), onEnd, height = 42.du)
    }
}

@Composable
internal fun BoxScope.ArrivalCard(b: Booking, canceled: Boolean, focusedSec: Int, km: Int, onDone: () -> Unit, onTicket: () -> Unit) {
    val ds = LocalDesignScale.current
    val enter = remember { Animatable(0f) }
    val stamp = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.animateTo(1f, spring(0.82f, 140f))
        stamp.animateTo(1f, spring(0.45f, 320f))
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) }.background(Brush.verticalGradient(listOf(Color(0x55000000), Color(0xDD000000)))))
    Column(
        Modifier.align(Alignment.BottomCenter).padding(start = 16.du, end = 16.du, bottom = bottomInset(24.du)).fillMaxWidth()
            .graphicsLayer { translationY = (1f - enter.value) * 260f * density * ds; alpha = enter.value.coerceIn(0f, 1f) },
    ) {
        Box(Modifier.fillMaxWidth().height(206.du)) {
            Column(Modifier.fillMaxSize().glass(corner = 18.du, tint = Color(0xFF1F1F21), alpha = 0.97f, elevation = 30.dp).padding(20.du)) {
                Text(if (canceled) tx("FLIGHT ENDED EARLY") else tx("WELCOME TO"), style = FFType.label(8.8.dsp).copy(letterSpacing = 0.22.em), color = Color(0xFF9C9CA0))
                Spacer(Modifier.height(6.du))
                Text(if (canceled) "${b.from.iata} → ${b.to.iata}" else b.to.city, style = FFType.display(30.dsp), color = Color.White, maxLines = 1)
                Text(if (canceled) "Diverted before ${b.to.city}" else "${b.to.iata} · ${b.to.name}", style = FFType.label(10.dsp), color = FFColors.Steel300, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Row {
                    Stat(tx("Focus"), com.focusflight.core.data.Geo.fmtDuration(focusedSec / 60), Modifier.weight(1f))
                    Stat(tx("Distance"), formatDistance(km, LocalDistanceUnit.current), Modifier.weight(1f))
                    Stat(tx("Seat"), b.seat, Modifier.weight(0.8f))
                    Stat(tx("Scenario"), b.scenario ?: "—", Modifier.weight(1f))
                }
            }
            // stamp
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 16.du, end = 16.du)
                    .graphicsLayer {
                        val s = stamp.value
                        alpha = s.coerceIn(0f, 1f); scaleX = 1.8f - 0.8f * s; scaleY = scaleX; rotationZ = -12f + 2f * s
                    }
                    .border(2.dp, if (canceled) Color(0xFF9A9A9E) else Color.White, RoundedCornerShape(6.du))
                    .padding(horizontal = 9.du, vertical = 4.du),
            ) { Text(if (canceled) tx("CANCELED") else tx("COMPLETED"), style = FFType.label(10.dsp, FontWeight.Bold).copy(letterSpacing = 0.14.em), color = if (canceled) Color(0xFFB0B0B4) else Color.White) }
        }
        Spacer(Modifier.height(14.du))
        Row(horizontalArrangement = Arrangement.spacedBy(10.du)) {
            Box(Modifier.weight(1f)) { GlassButton(tx("View Ticket"), onTicket, height = 46.du) }
            Box(Modifier.weight(1f)) { MetalButton(tx("Done"), onDone, height = 46.du) }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = FFType.label(8.5.dsp), color = Color(0xFF8E8E93))
        Spacer(Modifier.height(3.du))
        Text(value, style = FFType.label(12.dsp, FontWeight.SemiBold), color = Color.White, maxLines = 1)
    }
}

