package com.focusflight.feature.focus.globe

import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.rememberHaptics
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun rememberGlobeState(homeLat: Double, homeLon: Double): GlobeState {
    val scope = rememberCoroutineScope()
    return remember { GlobeState(scope, homeLat, homeLon) }
}

/**
 * The 3D globe "stage": Filament render + atmosphere/limb overlay + pulsing location pin + gestures.
 * [interactive] false keeps it as a dimmed living backdrop (Stats tab), [visible] false parks the renderer.
 * [preview] replaces the Filament view (JVM screenshot tests / IDE preview) with a static render.
 */
@Composable
fun GlobeStage(
    state: GlobeState,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    visible: Boolean = true,
    showPin: Boolean = true,
    preview: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val inspection = LocalInspectionMode.current
    var ready by remember { mutableStateOf(preview != null || inspection) }
    val fade = remember { Animatable(if (ready) 1f else 0f) }
    val scale = LocalDesignScale.current
    val visibleState by rememberUpdatedState(visible)

    LaunchedEffect(Unit) {
        while (true) withFrameNanos { state.tick(it) }
    }
    LaunchedEffect(ready) {
        if (ready) {
            fade.animateTo(1f, tween(1400))
            if (!state.introDone) state.intro()
        }
    }
    DisposableEffect(state) {
        state.onSettled = { haptics.settle() }
        onDispose { state.onSettled = null }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val cy = h * GlobeMath.CENTER_Y
        val offsetPx = cy - h / 2f
        val radius = GlobeMath.silhouetteRadius(w, h)

        // --- 3D globe ---
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = offsetPx; alpha = fade.value },
        ) {
            when {
                preview != null -> preview()
                inspection -> Unit
                else -> {
                    var rendererRef by remember { mutableStateOf<GlobeRenderer?>(null) }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            TextureView(ctx).also { tv ->
                                val r = GlobeRenderer(ctx, tv, { state.renderLat to state.renderLon }, onFirstFrame = { ready = true })
                                r.start()
                                rendererRef = r
                            }
                        },
                        update = { rendererRef?.paused = !visibleState },
                        onRelease = { rendererRef?.destroy(); rendererRef = null },
                    )
                }
            }
        }

        // --- atmosphere, limb darkening, rim light ---
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
            drawAtmosphere(Offset(w / 2f, cy), radius)
        }

        // --- location pin ---
        if (showPin) {
            val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(
                0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "p",
            )
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
                val p = GlobeMath.project(state.homeLat, state.homeLon, state.renderLat.toDouble(), state.renderLon.toDouble(), w, h, cy)
                val vis = ((p.facing - 0.08f) / 0.25f).coerceIn(0f, 1f)
                if (vis > 0f) drawPin(Offset(p.x, p.y), scale * density, pulse.value, vis)
            }
        }

        // --- gestures ---
        if (interactive) {
            Box(
                Modifier.fillMaxSize().pointerInput(radius) {
                    val tracker = VelocityTracker()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        tracker.resetTracking()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        state.dragStart()
                        var travelled = 0f
                        var lastTick = 0f
                        drag(down.id) { change ->
                            val d = change.positionChange()
                            travelled += hypot(d.x, d.y)
                            tracker.addPosition(change.uptimeMillis, change.position)
                            state.dragBy(d.x, d.y, radius)
                            change.consume()
                            if (travelled - lastTick > 90.dp.toPx()) { lastTick = travelled; haptics.tick() }
                        }
                        val v = tracker.calculateVelocity()
                        val vx = if (abs(v.x) < 50f) 0f else v.x
                        val vy = if (abs(v.y) < 50f) 0f else v.y
                        state.dragEnd(vx, vy, radius)
                    }
                },
            )
        }
    }
}

private fun DrawScope.drawAtmosphere(c: Offset, r: Float) {
    // limb darkening — deepens the terminator like the reference
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent, 0.60f to Color.Transparent, 0.86f to Color.Black.copy(alpha = 0.22f),
            0.985f to Color.Black.copy(alpha = 0.50f), 1f to Color.Black.copy(alpha = 0.0f),
            center = c, radius = r,
        ),
        radius = r, center = c,
    )
    // thin atmospheric rim + faint outer halo
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent, 0.905f to Color.Transparent, 0.936f to Color.White.copy(alpha = 0.075f),
            0.944f to Color.White.copy(alpha = 0.045f), 0.975f to Color.White.copy(alpha = 0.012f), 1f to Color.Transparent,
            center = c, radius = r * 1.06f,
        ),
        radius = r * 1.06f, center = c,
    )
}

/** Frosted disc + white ring + black core, with a slow sonar pulse. Sizes in design units × [u]. */
private fun DrawScope.drawPin(c: Offset, u: Float, pulse: Float, vis: Float) {
    // pulse ring
    val pr = (11f + 26f * pulse) * u
    drawCircle(Color.White.copy(alpha = 0.30f * (1f - pulse) * vis), radius = pr, center = c, style = Stroke(1.1f * u))
    val pulse2 = (pulse + 0.5f) % 1f
    drawCircle(Color.White.copy(alpha = 0.16f * (1f - pulse2) * vis), radius = (11f + 26f * pulse2) * u, center = c, style = Stroke(0.9f * u))
    // frosted disc
    val dr = 22.5f * u
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = 0.30f * vis), 0.7f to Color.White.copy(alpha = 0.22f * vis), 1f to Color.White.copy(alpha = 0.16f * vis),
            center = c + Offset(-dr * 0.25f, -dr * 0.35f), radius = dr * 1.3f,
        ), radius = dr, center = c,
    )
    drawCircle(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f * vis), Color.White.copy(alpha = 0.08f * vis)), startY = c.y - dr, endY = c.y + dr),
        radius = dr - 0.5f * u, center = c, style = Stroke(0.9f * u),
    )
    // white ring with soft drop shadow
    drawCircle(Color.Black.copy(alpha = 0.30f * vis), radius = 10.8f * u, center = c + Offset(0f, 1.4f * u))
    drawCircle(
        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFD0D0D3)), startY = c.y - 10f * u, endY = c.y + 10f * u),
        radius = 10f * u, center = c, alpha = vis,
    )
    // black core with inner shading
    drawCircle(Color(0xFF050505), radius = 6.9f * u, center = c, alpha = vis)
    drawCircle(Color.White.copy(alpha = 0.10f * vis), radius = 6.9f * u, center = c, style = Stroke(0.6f * u))
}
