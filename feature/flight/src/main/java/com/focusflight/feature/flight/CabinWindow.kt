package com.focusflight.feature.flight

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.PortholeView
import com.focusflight.core.data.Weather
import com.focusflight.core.data.tx
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.components.GlassIconButton
import com.focusflight.core.designsystem.components.bottomInset
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberHaptics
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

/**
 * Full-screen cabin window (舷窗). Tapping the small porthole dollies the camera into the cabin wall:
 * the window grows from where the small porthole sits until it fills the view, while the view outside
 * settles from a slight over-zoom (the eye refocusing through the glass). Exit plays it backwards.
 *
 * Built like a real airliner window, front to back:
 *  · cabin wall — warm off-white moulded plastic with soft ambient occlusion around the reveal;
 *  · inner bezel / dust cover — a thick rounded reveal with a lit top lip and shaded bottom;
 *  · window shade — drag down to close, up to open;
 *  · inner pane with its breather hole, a few hairline scratches and edge frost;
 *  · outer pane (double glazing) — offset a little inside, its own rim and a second, dimmer reflection;
 *  · cabin reflections — a faint diagonal sheen and the reading-light hotspot, drifting with "head" motion;
 *  · condensation fog at the glass edge that slowly breathes.
 */
@Composable
internal fun CabinWindowFullscreen(
    open: Boolean, origin: Offset, view: PortholeView, scene: String, course: Double, now: Long, weather: Weather?,
    onView: (PortholeView) -> Unit, onClose: () -> Unit,
) {
    val e = remember { Animatable(0f) }
    val shade = remember { Animatable(0f) } // 0 open, 1 closed
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    LaunchedEffect(open) {
        if (open) e.animateTo(1f, tween(900, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)))
        else e.animateTo(0f, tween(620, easing = androidx.compose.animation.core.CubicBezierEasing(0.5f, 0f, 0.7f, 0.4f)))
    }
    if (!open && e.value <= 0.001f) return
    BackHandler(enabled = open) { onClose() }
    val k = e.value
    val day = if (weather != null) (if (weather.isDay) daylight(now).coerceAtLeast(0.6f) else daylight(now).coerceAtMost(0.25f)) else daylight(now)
    val tsec = (now % 3_600_000L) / 1000f
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .graphicsLayer {
                // dolly from the small porthole into the wall
                val sc = 0.22f + 0.78f * k
                scaleX = sc; scaleY = sc
                val cx = size.width / 2; val cy = size.height / 2
                val ox = if (origin == Offset.Unspecified) cx else origin.x
                val oy = if (origin == Offset.Unspecified) cy else origin.y
                translationX = (ox - cx) * (1f - k); translationY = (oy - cy) * (1f - k)
                alpha = (k * 2.2f).coerceIn(0f, 1f)
            }
            .clickable(remember { MutableInteractionSource() }, null) { },
    ) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val winW = w * 0.80f; val winH = winW * 1.42f
        val left = (w - winW) / 2; val top = h * 0.44f - winH / 2
        val r = winW * 0.46f
        val head = Offset(sin(tsec * 0.21f) * 5f, sin(tsec * 0.17f + 1f) * 4f) // slow head sway (px)
        // ---- the outside, seen through the glass (drawn first, clipped to the pane) ----
        val paneInset = winW * 0.085f
        val dens = androidx.compose.ui.platform.LocalDensity.current
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset((left + paneInset).toInt(), (top + paneInset).toInt()) }
                .size(with(dens) { (winW - 2 * paneInset).toDp() }, with(dens) { (winH - 2 * paneInset).toDp() })
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(with(dens) { (r - paneInset).toDp() }))
                .acrylicRefraction(r - paneInset)
                .graphicsLayer {
                    val z = 1.18f - 0.18f * k // refocus
                    scaleX = z; scaleY = z
                    translationX = head.x * 2.5f; translationY = head.y * 2.5f
                },
        ) {
            when (view) {
                PortholeView.City -> CityWindow(scene, course, now, day)
                else -> CloudWindow(now, day, golden(now), course, rainbow = view == PortholeView.Rainbow)
            }
        }
        val scratches = remember { List(9) { Random(it * 31 + 7).let { r0 -> floatArrayOf(r0.nextFloat(), r0.nextFloat(), r0.nextFloat() * 0.18f + 0.04f, r0.nextFloat() * 3.14f) } } }
        Canvas(Modifier.fillMaxSize()) {
            val outer = RoundRect(left, top, left + winW, top + winH, CornerRadius(r))
            val pane = RoundRect(left + paneInset, top + paneInset, left + winW - paneInset, top + winH - paneInset, CornerRadius(r - paneInset))
            val pane2Inset = paneInset + winW * 0.022f
            val pane2 = RoundRect(left + pane2Inset + head.x * 0.6f, top + pane2Inset + head.y * 0.6f, left + winW - pane2Inset + head.x * 0.6f, top + winH - pane2Inset + head.y * 0.6f, CornerRadius(r - pane2Inset))
            // ---- cabin wall with a hole for the window ----
            val wall = Path().apply { fillType = PathFillType.EvenOdd; addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)); addRoundRect(pane) }
            val warm = 0.85f + 0.15f * day
            drawPath(wall, Brush.verticalGradient(
                0f to Color(0xFFD9D6D0).copy(red = 0.80f * warm, green = 0.79f * warm, blue = 0.76f * warm),
                0.5f to Color(0xFFC9C6C0).copy(red = 0.74f * warm, green = 0.73f * warm, blue = 0.70f * warm),
                1f to Color(0xFF8E8B86).copy(red = 0.50f * warm, green = 0.49f * warm, blue = 0.47f * warm),
            ))
            // night cabin: dim the wall, keep the window as the light source
            if (day < 0.8f) drawPath(wall, Color(0xFF0A0C12).copy(alpha = 0.62f * (1f - day)))
            // light spill from the window onto the wall
            drawPath(wall, Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.22f * (0.3f + day)), Color.Transparent),
                center = Offset(left + winW / 2, top + winH * 0.55f), radius = winW * 1.05f,
            ), blendMode = BlendMode.Plus)
            // ---- moulded bezel: AO ring outside, lit top lip, shaded lower reveal ----
            val bezel = Path().apply { fillType = PathFillType.EvenOdd; addRoundRect(outer); addRoundRect(pane) }
            drawPath(bezel, Brush.verticalGradient(
                0f to Color(0xFFF2F0EC), 0.12f to Color(0xFFDAD7D1), 0.55f to Color(0xFFB9B6B0), 0.9f to Color(0xFF8A8782), 1f to Color(0xFF6E6C68),
                startY = top, endY = top + winH,
            ))
            if (day < 0.8f) drawPath(bezel, Color(0xFF0A0C12).copy(alpha = 0.55f * (1f - day)))
            // inner reveal depth: dark gradient hugging the pane edge
            clipPath(bezel) {
                for (i in 0..5) {
                    val g = paneInset * (0.12f + i * 0.11f)
                    drawRoundRect(Color.Black.copy(alpha = 0.075f), Offset(pane.left - g, pane.top - g), Size(pane.width + 2 * g, pane.height + 2 * g),
                        CornerRadius(pane.topLeftCornerRadius.x + g), style = Stroke(paneInset * 0.12f))
                }
            }
            // outer AO
            for (i in 1..6) {
                val g = i * 3.5f * density
                drawRoundRect(Color.Black.copy(alpha = 0.045f), Offset(outer.left - g, outer.top - g), Size(outer.width + 2 * g, outer.height + 2 * g), CornerRadius(r + g), style = Stroke(3.5f * density))
            }
            drawRoundRect(Color.White.copy(alpha = 0.55f), Offset(outer.left, outer.top), Size(outer.width, outer.height), CornerRadius(r), style = Stroke(1.2f * density))
            // ---- window shade (slides down from inside the top of the reveal) ----
            val sh = shade.value
            if (sh > 0.001f) clipPath(Path().apply { addRoundRect(pane) }) {
                val bottom = pane.top + pane.height * sh
                drawRect(Brush.verticalGradient(0f to Color(0xFFE7E4DF), 0.92f to Color(0xFFCFCBC5), 1f to Color(0xFF9D9993), startY = pane.top, endY = bottom),
                    Offset(pane.left, pane.top), Size(pane.width, bottom - pane.top))
                for (y in 0..((bottom - pane.top) / (14f * density)).toInt()) drawLine(Color.Black.copy(alpha = 0.04f), Offset(pane.left, pane.top + y * 14f * density), Offset(pane.right, pane.top + y * 14f * density), 1f)
                drawRoundRect(Color(0xFF8C8882), Offset((pane.left + pane.width / 2) - winW * 0.09f, bottom - 10f * density), Size(winW * 0.18f, 6f * density), CornerRadius(3f * density))
            }
            // ---- inner pane: frost / condensation at the edge, breathing ----
            val fog = 0.55f + 0.2f * sin(tsec * 0.33f)
            clipPath(Path().apply { addRoundRect(pane) }) {
                for (i in 0..7) {
                    val g = paneInset * 0.18f * i
                    drawRoundRect(Color.White.copy(alpha = 0.035f * fog * (8 - i) / 8f), Offset(pane.left + g, pane.top + g), Size(pane.width - 2 * g, pane.height - 2 * g),
                        CornerRadius((pane.topLeftCornerRadius.x - g).coerceAtLeast(1f)), style = Stroke(paneInset * 0.22f))
                }
                // frost bloom along the lower edge (ice crystals forming in the cold corner)
                drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f * fog), Color.Transparent), Offset((pane.left + pane.width / 2), pane.bottom), pane.width * 0.6f),
                    Offset(pane.left - pane.width * 0.1f, pane.bottom - pane.height * 0.22f), Size(pane.width * 1.2f, pane.height * 0.44f))
                // cabin reflection: a soft diagonal sheen and the reading light
                drawRect(Brush.linearGradient(
                    0f to Color.Transparent, 0.36f to Color.Transparent, 0.42f to Color.White.copy(alpha = 0.11f), 0.47f to Color.White.copy(alpha = 0.03f),
                    0.55f to Color.White.copy(alpha = 0.07f), 0.6f to Color.Transparent, 1f to Color.Transparent,
                    start = Offset(pane.left + head.x * 4, pane.top), end = Offset(pane.right + head.x * 4, pane.bottom),
                ), blendMode = BlendMode.Plus)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF4E0).copy(alpha = 0.16f * (1.2f - day)), Color.Transparent), Offset(pane.left + pane.width * 0.3f - head.x * 3, pane.top + pane.height * 0.2f), pane.width * 0.25f),
                    pane.width * 0.25f, Offset(pane.left + pane.width * 0.3f - head.x * 3, pane.top + pane.height * 0.2f), blendMode = BlendMode.Plus)
                // hairline scratches
                scratches.forEach { s ->
                    val p0 = Offset(pane.left + pane.width * s[0], pane.top + pane.height * s[1])
                    val len = pane.width * s[2]
                    drawLine(Color.White.copy(alpha = 0.10f), p0, p0 + Offset(kotlin.math.cos(s[3]) * len, kotlin.math.sin(s[3]) * len * 0.3f), 0.8f * density)
                }
            }
            // ---- outer pane (double glazing): its own rim and a dimmer, offset reflection ----
            drawRoundRect(Color.Black.copy(alpha = 0.28f), Offset(pane2.left, pane2.top), Size(pane2.width, pane2.height), CornerRadius(pane2.topLeftCornerRadius.x), style = Stroke(2.4f * density))
            drawRoundRect(Color.White.copy(alpha = 0.10f), Offset(pane2.left + 1.5f * density, pane2.top + 1.5f * density), Size(pane2.width - 3 * density, pane2.height - 3 * density),
                CornerRadius(pane2.topLeftCornerRadius.x), style = Stroke(1f * density))
            clipPath(Path().apply { addRoundRect(pane2) }) {
                drawArc(Color.White.copy(alpha = 0.07f), 200f, 55f, false, Offset(pane2.left + pane2.width * 0.1f, pane2.top + pane2.height * 0.05f), Size(pane2.width * 0.8f, pane2.height * 0.55f), style = Stroke(3f * density))
            }
            // inner pane rim + breather hole
            drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(pane.left, pane.top), Size(pane.width, pane.height), CornerRadius(pane.topLeftCornerRadius.x), style = Stroke(3f * density))
            drawCircle(Color.Black.copy(alpha = 0.55f), 2.2f * density, Offset((pane.left + pane.width / 2), pane.bottom - paneInset * 0.9f))
            drawCircle(Color.White.copy(alpha = 0.25f), 2.2f * density, Offset((pane.left + pane.width / 2), pane.bottom - paneInset * 0.9f), style = Stroke(0.6f * density))
        }
        // round 3: ice crystals, breathing condensation, micro-scratches and the cabin's reflection on the pane
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset((left + paneInset).toInt(), (top + paneInset).toInt()) }
                .size(with(dens) { (winW - 2 * paneInset).toDp() }, with(dens) { (winH - 2 * paneInset).toDp() })
                .graphicsLayer { alpha = (1f - shade.value).coerceIn(0f, 1f) },
        ) { PaneOverlay(Modifier, r - paneInset, tsec, day, head, cold = 0.85f) }
        // shade drag handle area: drag along the window to pull the shade
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()) }
                .size(with(androidx.compose.ui.platform.LocalDensity.current) { winW.toDp() }, with(androidx.compose.ui.platform.LocalDensity.current) { winH.toDp() })
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            val t = if (shade.value > 0.5f) 1f else 0f
                            if (t == 1f) haptics.engage() else haptics.tick()
                            com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.WindowShade)
                            scope.launch { shade.animateTo(if (t == 1f) 0.96f else 0f, spring(0.7f, 300f)) }
                        },
                    ) { ch, dy -> ch.consume(); scope.launch { shade.snapTo((shade.value + dy / winH).coerceIn(0f, 0.96f)) } }
                },
        )
        // chrome
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((k - 0.6f) * 2.5f).coerceIn(0f, 1f) }) {
            GlassIconButton(FFIcons.Close, onClose, Modifier.align(Alignment.TopStart).padding(top = topInset(20.du), start = 18.du), contentDescription = "Leave window")
            Text(tx("Drag on the glass to pull the shade"), style = FFType.label(9.dsp), color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset(32.du)))
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset(30.du)), horizontalArrangement = Arrangement.spacedBy(8.du)) {
                PortholeView.entries.forEach { v ->
                    val sel = v == view
                    Box(
                        Modifier.glass(corner = 18.du, tint = if (sel) Color(0xFFE9E9EC) else Color(0xFF1E1E21), alpha = if (sel) 0.95f else 0.78f, elevation = 8.dp)
                            .pressable { onView(v) }.padding(horizontal = 11.du, vertical = 10.du),
                    ) {
                        Text(v.label.uppercase(), maxLines = 1, softWrap = false, style = FFType.label(8.dsp, FontWeight.Bold).copy(letterSpacing = 0.1.em), color = if (sel) Color(0xFF151517) else Color.White)
                    }
                }
            }
        }
    }
}
