package com.focusflight.feature.focus.globe

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalContext
import com.focusflight.feature.focus.three.FilamentSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
enum class GlobeBackend { Probing, Shader, Filament, Software }

/**
 * The 3D globe "stage": Filament render (or the CPU ray-cast fallback) + atmosphere/limb overlay +
 * pulsing location pin + optional flown routes + gestures.
 * [interactive] false keeps it as a dimmed living backdrop (Stats tab), [visible] false parks the renderer.
 * [preview] replaces the renderer (JVM screenshot tests / IDE preview) with a static render.
 */
@Composable
fun GlobeStage(
    state: GlobeState,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    visible: Boolean = true,
    showPin: Boolean = true,
    brightness: Float = 1f,
    /** HomeMapStyle ordinal: 0 Terra · 1 Graphite · 2 Silver · 3 Satellite · 4 City (AGSL globe). */
    style: Int = 0,
    routes: List<GlobeRoute> = emptyList(),
    /** Major airports drawn as fine glowing city points (home globe). */
    cities: List<Pair<Double, Double>> = emptyList(),
    preview: (@Composable () -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val inspection = LocalInspectionMode.current
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(preview != null || inspection) }
    val fade = remember { Animatable(if (ready) 1f else 0f) }
    val scale = LocalDesignScale.current
    val visibleState by rememberUpdatedState(visible)
    val brightState by rememberUpdatedState(brightness)
    // round 3: the AGSL globe (Android 13+) is the primary renderer; Filament, then the CPU globe, below it
    var backend by remember { mutableStateOf(if (ShaderGlobeSupport.possible) GlobeBackend.Shader else FilamentSupport.available?.let { if (it) GlobeBackend.Filament else GlobeBackend.Software } ?: GlobeBackend.Probing) }

    LaunchedEffect(backend) {
        if (backend == GlobeBackend.Probing) {
            val ok = withContext(Dispatchers.IO) { FilamentSupport.check(ctx) }
            backend = if (ok) GlobeBackend.Filament else GlobeBackend.Software
        }
    }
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

        // round 4: pinch zoom scales every visual layer together (crisp: AGSL / vector layers re-render, no offscreen)
        Box(Modifier.fillMaxSize().graphicsLayer {
            val z = state.zoom
            scaleX = z; scaleY = z; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, GlobeMath.CENTER_Y)
        }) {
        // --- 3D globe ---
        // round 4: zoomed out below 1× the globe body is rendered into a wider canvas (same radius / centre, framed from
        // the screen size) so its sides are never cut by the screen-sized canvas edges; normal zoom keeps the cheap size
        val zoomedOut by androidx.compose.runtime.remember { androidx.compose.runtime.derivedStateOf { state.zoom < 0.995f } }
        val wideDp = with(androidx.compose.ui.platform.LocalDensity.current) { (w * 1.8f).toDp() }
        val widen = zoomedOut && (backend == GlobeBackend.Shader || backend == GlobeBackend.Software)
        Box((if (widen) Modifier.wrapContentWidth(unbounded = true).requiredWidth(wideDp).fillMaxHeight() else Modifier.fillMaxSize()).graphicsLayer { alpha = fade.value }) {
            when {
                preview != null -> Box(Modifier.fillMaxSize().graphicsLayer { translationY = offsetPx }) { preview() }
                inspection -> Unit
                backend == GlobeBackend.Shader -> Box(Modifier.fillMaxSize().graphicsLayer {
                    alpha = if (visibleState) 1f else 0f
                    val k = 0.9f + 0.1f * com.focusflight.core.designsystem.FFMotion.Cinematic.transform(fade.value)
                    scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, GlobeMath.CENTER_Y)
                }) {
                    ShaderGlobe(
                        orientation = { state.renderLat to state.renderLon }, mode = style, brightness = { 1f },
                        appear = { fade.value }, animate = visible, camW = w,
                        onReady = { ready = true },
                        onFail = { backend = FilamentSupport.available?.let { if (it) GlobeBackend.Filament else GlobeBackend.Software } ?: GlobeBackend.Probing },
                    )
                }
                backend == GlobeBackend.Filament -> Box(Modifier.fillMaxSize().graphicsLayer { translationY = offsetPx }) {
                    var rendererRef by remember { mutableStateOf<GlobeRenderer?>(null) }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { c ->
                            TextureView(c).also { tv ->
                                try {
                                    val r = GlobeRenderer(
                                        c, tv, { state.renderLat to state.renderLon }, tint = { brightState },
                                        onFirstFrame = { ready = true },
                                        onFailure = { t -> FilamentSupport.fail(c, t); backend = GlobeBackend.Software },
                                    )
                                    r.start()
                                    rendererRef = r
                                } catch (t: Throwable) {
                                    FilamentSupport.fail(c, t)
                                    backend = GlobeBackend.Software
                                }
                            }
                        },
                        update = { rendererRef?.paused = !visibleState },
                        onRelease = { rendererRef?.destroy(); rendererRef = null },
                    )
                }
                // kept composed while hidden (paused) so its lookup table and last frame survive tab switches
                backend == GlobeBackend.Software -> Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (visibleState) 1f else 0f }) {
                    SoftwareGlobe(
                        animate = visible,
                        orientation = { state.renderLat to state.renderLon },
                        framing = { fw, fh -> Triple(fw / 2f, fh * GlobeMath.CENTER_Y, GlobeMath.silhouetteRadius(w, fh)) },
                        camDist = { _, fh -> GlobeMath.cameraDistance(w, fh) },
                        resolution = 0.42f,
                        brightness = { brightState * 1.05f },
                        onFirstFrame = { ready = true },
                    )
                }
                else -> Unit
            }
        }

        // --- atmosphere, limb darkening, rim light ---
        if (backend != GlobeBackend.Shader) Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
            drawAtmosphere(Offset(w / 2f, cy), radius)
        }

        // --- city points: tiny, crisp, brighter on the night side (same light as the AGSL globe) ---
        if (cities.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
                val m = worldFromView(state.renderLat, state.renderLon)
                val lw = mulRows(m, globeLightView(style))
                for ((la, lo) in cities) {
                    val pr = GlobeMath.project(la, lo, state.renderLat.toDouble(), state.renderLon.toDouble(), w, h, cy)
                    if (pr.facing < 0.12f) continue
                    val a = Math.toRadians(la); val b = Math.toRadians(lo)
                    val sun = (kotlin.math.cos(a) * kotlin.math.sin(b) * lw[0] + kotlin.math.sin(a) * lw[1] + kotlin.math.cos(a) * kotlin.math.cos(b) * lw[2]).toFloat()
                    val night = ((0.1f - sun) / 0.3f).coerceIn(0f, 1f)
                    val vis = ((pr.facing - 0.12f) / 0.3f).coerceIn(0f, 1f)
                    val c = Offset(pr.x, pr.y)
                    drawCircle(com.focusflight.core.designsystem.FFColors.BrassLight.copy(alpha = (0.10f + 0.25f * night) * vis), (2.6f + 2f * night) * density * 0.6f, c)
                    drawCircle(Color.White.copy(alpha = (0.45f + 0.5f * night) * vis), 0.9f * density, c)
                }
            }
        }

        // --- flown routes (explore mode) ---
        if (routes.isNotEmpty()) {
            val dash = rememberInfiniteTransition(label = "dash").animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "d")
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) {
                for (r in routes) drawRoute(r, state.renderLat.toDouble(), state.renderLon.toDouble(), w, h, cy, scale * density, dash.value)
            }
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
                        // round 4: one finger rotates, two fingers pinch-zoom (with inertia and spring-back at the limits)
                        var pinching = false
                        var zoomVel = 0f
                        var lastMs = down.uptimeMillis
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            val now = ev.changes.maxOf { it.uptimeMillis }
                            val dt = ((now - lastMs).coerceAtLeast(1L)) / 1000f
                            lastMs = now
                            if (pressed.size >= 2) {
                                if (!pinching) { pinching = true; haptics.tick() }
                                val zf = ev.calculateZoom()
                                state.zoomBy(zf)
                                zoomVel = zoomVel * 0.6f + ((zf - 1f) * state.zoom / dt) * 0.4f
                                ev.changes.forEach { it.consume() }
                            } else if (!pinching) {
                                val change = pressed.first()
                                val d = change.positionChange()
                                travelled += hypot(d.x, d.y)
                                tracker.addPosition(change.uptimeMillis, change.position)
                                state.dragBy(d.x, d.y, radius * state.zoom)
                                change.consume()
                                if (travelled - lastTick > 90.dp.toPx()) { lastTick = travelled; haptics.tick() }
                            }
                        }
                        if (pinching) { state.zoomRelease(zoomVel); state.dragEnd(0f, 0f, radius * state.zoom); return@awaitEachGesture }
                        val v = tracker.calculateVelocity()
                        val vx = if (abs(v.x) < 50f) 0f else v.x
                        val vy = if (abs(v.y) < 50f) 0f else v.y
                        if (hypot(vx, vy) > 1800f) com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.GlobeSpin, (hypot(vx, vy) / 6000f).coerceIn(0.4f, 1f))
                        state.dragEnd(vx, vy, radius * state.zoom)
                    }
                },
            )
        }
    }
}

/** A flown route drawn on the globe in explore mode. */
data class GlobeRoute(val fromLat: Double, val fromLon: Double, val toLat: Double, val toLon: Double, val completed: Boolean)

private fun DrawScope.drawRoute(r: GlobeRoute, vLat: Double, vLon: Double, w: Float, h: Float, cy: Float, u: Float, dash: Float) {
    drawArcRoute(r, vLat, vLon, w, h, cy, u, dash)
    val n = 48
    val path = androidx.compose.ui.graphics.Path()
    var started = false
    for (i in 0..n) {
        val f = i / n.toDouble()
        val (la, lo) = com.focusflight.core.data.Geo.interpolate(r.fromLat, r.fromLon, r.toLat, r.toLon, f)
        val p = GlobeMath.project(la, lo, vLat, vLon, w, h, cy)
        if (p.facing <= 0.02f) { started = false; continue }
        val o = Offset(p.x, p.y)
        if (!started) { path.moveTo(o.x, o.y); started = true } else path.lineTo(o.x, o.y)
    }
    val col = if (r.completed) Color.White else Color.White.copy(alpha = 0.45f)
    drawPath(path, col.copy(alpha = col.alpha * 0.25f), style = Stroke(5f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    drawPath(path, col, style = Stroke(1.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        pathEffect = if (r.completed) null else androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f * u, 5f * u), -dash * 11f * u)))
    for ((la, lo) in listOf(r.fromLat to r.fromLon, r.toLat to r.toLon)) {
        val p = GlobeMath.project(la, lo, vLat, vLon, w, h, cy)
        if (p.facing > 0.02f) {
            drawCircle(Color.Black, 4.2f * u, Offset(p.x, p.y))
            drawCircle(Color.White, 2.6f * u, Offset(p.x, p.y))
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


/** Round 3: the route lifted off the surface as a great-circle arc (height ∝ distance), brass glow + comet. */
private fun DrawScope.drawArcRoute(r: GlobeRoute, vLat: Double, vLon: Double, w: Float, h: Float, cy: Float, u: Float, phase: Float) {
    val n = 56
    val km = com.focusflight.core.data.Geo.distanceKm(r.fromLat, r.fromLon, r.toLat, r.toLon)
    val lift = (km / 20000.0).coerceIn(0.01, 0.12)
    val pts = ArrayList<Offset?>(n + 1)
    for (i in 0..n) {
        val f = i / n.toDouble()
        val (la, lo) = com.focusflight.core.data.Geo.interpolate(r.fromLat, r.fromLon, r.toLat, r.toLon, f)
        val alt = 1.0 + lift * kotlin.math.sin(Math.PI * f)
        pts += GlobeMath.projectPoint(la, lo, alt, vLat, vLon, w, h, cy)
    }
    val path = androidx.compose.ui.graphics.Path(); var started = false
    for (p in pts) { if (p == null) { started = false; continue }; if (!started) { path.moveTo(p.x, p.y); started = true } else path.lineTo(p.x, p.y) }
    val brass = com.focusflight.core.designsystem.FFColors.Brass
    drawPath(path, brass.copy(alpha = 0.10f), style = Stroke(7f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    drawPath(path, brass.copy(alpha = 0.55f), style = Stroke(1.3f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    val k = ((phase * n).toInt()).coerceIn(0, n)
    pts.getOrNull(k)?.let { c ->
        drawCircle(Brush.radialGradient(listOf(com.focusflight.core.designsystem.FFColors.BrassLight.copy(alpha = 0.9f), Color.Transparent), c, 7f * u), 7f * u, c)
        drawCircle(Color.White, 1.6f * u, c)
    }
}
