package com.focusflight.feature.focus.globe

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.focusflight.core.designsystem.FFMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Orientation model of the globe, expressed as the geographic point facing the camera.
 *  - cinematic intro spin that lands on the home city
 *  - drag with 1:1 surface tracking, fling with exponential decay (inertia)
 *  - after a pause it glides back to the home city on a soft spring
 *  - while idle at home it "breathes": a slow ±5° rotation drift (keeps the city in frame)
 */
@Stable
class GlobeState(private val scope: CoroutineScope, homeLat: Double, homeLon: Double) {
    var homeLat by mutableStateOf(homeLat); private set
    var homeLon by mutableStateOf(homeLon); private set

    private val lon = Animatable((homeLon - 150.0).toFloat())
    private val lat = Animatable((homeLat + GlobeMath.PITCH_OFFSET + 22.0).toFloat())
    private val sway = Animatable(0f)
    private val extra = Animatable(0f)
    /** Round 4: pinch zoom of the whole globe (visual scale around its centre). */
    private val zoomA = Animatable(1f)
    val zoom: Float get() = zoomA.value

    /** Values sampled once per frame (read in draw phase / by the renderer). */
    var renderLon by mutableFloatStateOf(lon.value); private set
    var renderLat by mutableFloatStateOf(lat.value); private set
    var interacting by mutableStateOf(false); private set
    var introDone by mutableStateOf(false); private set

    private var job: Job? = null
    private var startNanos = 0L
    var onSettled: (() -> Unit)? = null
    /** Idle drift; disabled for deterministic screenshots. */
    var swayEnabled = true

    private val homeViewLat get() = (homeLat + GlobeMath.PITCH_OFFSET).toFloat().coerceIn(-60f, 60f)

    fun tick(frameNanos: Long) {
        if (startNanos == 0L) startNanos = frameNanos
        val t = (frameNanos - startNanos) / 1e9
        val drift = (5.0 * sin(2 * PI * t / 46.0)).toFloat() * sway.value * (if (swayEnabled) 1f else 0f)
        renderLon = lon.value + drift
        renderLat = (lat.value + drift * 0.12f + extra.value).coerceIn(-85f, 85f)
    }

    fun intro() {
        job?.cancel()
        job = scope.launch {
            val a = launch { lon.animateTo(homeLon.toFloat(), tween(3200, easing = FFMotion.Cinematic)) }
            val b = launch { lat.animateTo(homeViewLat, tween(3400, easing = FFMotion.Cinematic)) }
            joinAll(a, b)
            introDone = true
            onSettled?.invoke()
            sway.animateTo(1f, tween(4000))
        }
    }

    /** Extra pitch on top of the home view (Stats tilts the globe toward the pole). */
    fun setExtraPitch(deg: Float) {
        scope.launch { extra.animateTo(deg, tween(1600, easing = FFMotion.Cinematic)) }
    }

    fun setHome(newLat: Double, newLon: Double) {
        if (abs(newLat - homeLat) < 1e-4 && abs(newLon - homeLon) < 1e-4) return
        homeLat = newLat; homeLon = newLon
        if (!interacting) goHome(delayMs = 0)
    }

    // ---- pinch zoom: rubber band past the limits, inertia on release, spring back into range ----
    fun zoomBy(factor: Float) {
        if (factor <= 0f || factor.isNaN()) return
        val cur = zoomA.value
        var next = cur * factor
        // resistance outside [MIN, MAX]: only a third of the gesture applies
        if (next > ZOOM_MAX) next = ZOOM_MAX * Math.pow((next / ZOOM_MAX).toDouble(), 0.33).toFloat()
        if (next < ZOOM_MIN) next = ZOOM_MIN * Math.pow((next / ZOOM_MIN).toDouble(), 0.33).toFloat()
        scope.launch { zoomA.snapTo(next.coerceIn(ZOOM_MIN * 0.75f, ZOOM_MAX * 1.25f)) }
    }

    /** [velocity] in zoom units per second at release. */
    fun zoomRelease(velocity: Float) {
        scope.launch {
            zoomA.updateBounds(ZOOM_MIN * 0.8f, ZOOM_MAX * 1.2f)
            if (kotlin.math.abs(velocity) > 0.05f && zoomA.value in ZOOM_MIN..ZOOM_MAX)
                zoomA.animateDecay(velocity.coerceIn(-6f, 6f), exponentialDecay(frictionMultiplier = 3.2f))
            zoomA.updateBounds(null, null)
            val target = zoomA.value.coerceIn(ZOOM_MIN, ZOOM_MAX)
            if (target != zoomA.value) zoomA.animateTo(target, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 260f))
        }
    }

    /** Screenshots: pin the zoom. */
    fun snapZoom(z: Float) { scope.launch { zoomA.snapTo(z.coerceIn(ZOOM_MIN, ZOOM_MAX)) } }

    companion object { const val ZOOM_MIN = 0.75f; const val ZOOM_MAX = 2.6f }

    fun dragStart() {
        job?.cancel()
        interacting = true
        scope.launch { sway.animateTo(0f, tween(250)) }
        scope.launch { lon.stop(); lat.stop() }
    }

    /** dx, dy in px; [radiusPx] is the on-screen globe radius so the surface tracks the finger. */
    fun dragBy(dx: Float, dy: Float, radiusPx: Float) {
        val k = (180.0 / PI / radiusPx).toFloat()
        scope.launch {
            lon.snapTo(lon.value - dx * k)
            lat.snapTo((lat.value + dy * k).coerceIn(-70f, 70f))
        }
    }

    fun dragEnd(vx: Float, vy: Float, radiusPx: Float) {
        val k = (180.0 / PI / radiusPx).toFloat()
        job = scope.launch {
            val decay = exponentialDecay<Float>(frictionMultiplier = 1.6f)
            val a = launch { lon.animateDecay(-vx * k, decay) }
            val b = launch {
                lat.updateBounds(-70f, 70f)
                lat.animateDecay(vy * k, decay)
            }
            joinAll(a, b)
            interacting = false
            goHomeInner(3200)
        }
    }

    private fun goHome(delayMs: Long) {
        job?.cancel()
        job = scope.launch { goHomeInner(delayMs) }
    }

    private suspend fun goHomeInner(delayMs: Long) {
        delay(delayMs)
        // take the short way round
        var target = homeLon.toFloat()
        while (target - lon.value > 180f) target -= 360f
        while (target - lon.value < -180f) target += 360f
        coroutineScopeJoin(
            { lon.animateTo(target, FFMotion.globeHome()) },
            { lat.animateTo(homeViewLat, FFMotion.globeHome()) },
        )
        lon.snapTo(((lon.value + 540f) % 360f) - 180f)
        onSettled?.invoke()
        sway.animateTo(1f, tween(3000))
    }

    private suspend fun coroutineScopeJoin(vararg blocks: suspend () -> Unit) {
        kotlinx.coroutines.coroutineScope { blocks.forEach { b -> launch { b() } } }
    }
}
