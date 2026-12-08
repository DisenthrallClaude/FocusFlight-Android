package com.focusflight.feature.flight

import com.focusflight.core.data.tx
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import com.focusflight.core.designsystem.components.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.focusflight.core.data.ActiveFlight
import com.focusflight.core.data.FlightRecorder
import com.focusflight.core.data.FlightSession
import com.focusflight.core.data.FlightStatus
import com.focusflight.core.data.Geo
import com.focusflight.core.designsystem.rememberHaptics
import com.focusflight.core.designsystem.FFSound
import com.focusflight.feature.flight.city.CityFrame
import com.focusflight.feature.flight.city.CityMeta
import com.focusflight.feature.flight.city.CityStage
import com.focusflight.feature.flight.city.V3
import com.focusflight.feature.flight.map.Cam
import com.focusflight.feature.flight.map.FlightMap
import com.focusflight.feature.flight.map.MapLook
import com.focusflight.feature.flight.map.MapStyles
import com.focusflight.feature.flight.map.Terminator
import com.focusflight.feature.flight.map.rememberMapController
import com.focusflight.feature.flight.service.Dnd
import com.focusflight.feature.flight.service.FocusFlightService
import com.focusflight.core.data.Weather
import com.focusflight.core.data.WeatherClient
import com.focusflight.feature.focus.three.AirlinerPose
import com.focusflight.feature.focus.three.AirlinerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/** Timeline marks of the P9 → P10 → P11 long take, in seconds. */
object Take {
    const val PASS_END = 3.4f      // P9 pass card + top-down airliner
    const val CLIMB_END = 5.4f     // airliner lifts off the city, camera tilts into 3D
    const val ROUTE_END = 9.6f     // P10: pull back along the dashed arc
    const val END = 12.5f          // dive into the P11 follow camera
}

enum class ViewMode { Follow, North, Overview, Free }

enum class Ending { None, Landing, Landed, Canceled }

/** P11: the aircraft sits at 60 % of the screen height (follow / north-up), so most of the map lies ahead of it. */
internal const val PLANE_Y = 0.60f

internal fun ss(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
internal fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun lerpD(a: Double, b: Double, t: Double) = a + (b - a) * t
internal fun lerpAngle(a: Double, b: Double, t: Double): Double { val d = ((b - a + 540.0) % 360.0) - 180.0; return a + d * t }
internal fun easeInOut(t: Float): Float { val x = t.coerceIn(0f, 1f); return if (x < 0.5f) 4 * x * x * x else 1 - (-2 * x + 2).toDouble().pow(3.0).toFloat() / 2 }

private fun lerpCam(a: Cam, b: Cam, t: Float): Cam {
    val k = t.toDouble()
    return Cam(lerpD(a.lat, b.lat, k), lerpD(a.lon, b.lon, k), lerpD(a.zoom, b.zoom, k), lerpD(a.tilt, b.tilt, k), (lerpAngle(a.bearing, b.bearing, k) + 360) % 360, lerpD(a.padTop, b.padTop, k))
}

/** Metres per dp at a latitude / zoom (MapLibre: 512 dp world tile at z0). */
internal fun mpd(lat: Double, zoom: Double) = 78_271.517 * cos(Math.toRadians(lat)) / 2.0.pow(zoom)

/**
 * P9 → P10 → P11 as one uninterrupted shot over one MapLibre map, then the in-flight screen and
 * the landing ceremony. Nothing needs a tap: the boarding card hands over to the climb out of the 3D
 * city, the camera pulls back along the dashed arc, then dives into the follow camera of P11.
 *
 * @param intro play the long take (false when resuming a flight already in the air).
 * @param demo autopilot for screen recordings: closes the landing card on its own.
 * @param freezeAt pins the timeline (seconds) for screenshot tests.
 */
@Composable
fun FlightJourneyScreen(
    intro: Boolean,
    onExit: () -> Unit,
    onOpenFlight: (Long) -> Unit = {},
    demo: Boolean = false,
    freezeAt: Float? = null,
    freezeProgress: Float? = null,
    /** Screenshot hook: open the cabin window on this view. */
    openWindow: com.focusflight.core.data.PortholeView? = null,
    /** Screenshot hook: force a map look. */
    lookOverride: MapLook? = null,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val activeState by FlightSession.active.collectAsState()
    // keep the last flight around while landing / after the session was recorded and cleared
    val last = remember { mutableStateOf(activeState) }
    SideEffect { if (activeState != null) last.value = activeState }
    val f: ActiveFlight = activeState ?: last.value ?: run { LaunchedEffect(Unit) { onExit() }; return }
    val b = f.booking

    val graph = com.focusflight.core.data.LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = com.focusflight.core.data.Preferences())
    val reduceMotion = com.focusflight.core.designsystem.LocalReduceMotion.current
    val city = remember(b.scene) { CityMeta.load(ctx, b.scene) ?: CityMeta.load(ctx, "harbor") }
    // decode the takeoff plate while the P9 pass is on screen
    com.focusflight.core.designsystem.rememberAsset("cities/${city?.name ?: "harbor"}.jpg")
    val controller = rememberMapController()
    val clock = remember { Animatable(freezeAt ?: if (intro) 0f else Take.END) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var frameMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var mode by remember { mutableStateOf(ViewMode.Follow) }
    var look by remember { mutableStateOf(MapLook.Graphite) }
    LaunchedEffect(prefs.flightMapLook, lookOverride) { (lookOverride ?: MapLook.entries.firstOrNull { it.name == prefs.flightMapLook })?.let { look = it } }
    var fullscreen by remember { mutableStateOf(false) }
    var stylesOpen by remember { mutableStateOf(false) }
    var porthole by remember { mutableStateOf(openWindow != null) }
    var windowFull by remember { mutableStateOf(openWindow != null) }
    var windowOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified) }
    var portholeView by remember { mutableStateOf(com.focusflight.core.data.PortholeView.Clouds) }
    LaunchedEffect(prefs.portholeView, openWindow) { portholeView = openWindow ?: prefs.portholeView }
    var dnd by remember { mutableStateOf(Dnd.isOn(ctx)) }
    var weather by remember { mutableStateOf<Weather?>(null) }
    var destWeather by remember { mutableStateOf<Weather?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var ending by remember { mutableStateOf(Ending.None) }
    var recordedId by remember { mutableLongStateOf(0L) }
    var confirmEnd by remember { mutableStateOf(false) }
    val landK = remember { Animatable(0f) }
    var landFrom by remember { mutableStateOf<Cam?>(null) }
    var landPlaneFrom by remember { mutableStateOf<Offset?>(null) }
    var lastTrail by remember { mutableFloatStateOf(-1f) }

    val t = clock.value
    val inIntro = t < Take.END
    val progress = freezeProgress ?: if (ending == Ending.None) f.progress(now) else 1f
    val pos = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, progress.toDouble())
    val ahead = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, (progress + 0.002f).coerceAtMost(1f).toDouble())
    val course = if (progress < 0.998f) Geo.bearing(pos.first, pos.second, ahead.first, ahead.second) else Geo.bearing(b.from.lat, b.from.lon, b.to.lat, b.to.lon)
    val routeCourse = Geo.bearing(b.from.lat, b.from.lon, b.to.lat, b.to.lon)

    BackHandler {
        when {
            fullscreen -> fullscreen = false
            ending == Ending.Landed || ending == Ending.Canceled -> onExit()
            else -> onExit() // the flight keeps going in the foreground service
        }
    }

    // ---- clocks ----
    // round 4: the whole screen recomposes when `now` changes — tick it at the tier's rate, not every vsync
    // round 5: `now` (read by the chrome) ticks once a second in cruise; the light effects read [frameMs] only inside
    // their draw lambdas, so per-frame motion invalidates drawing, never recomposition
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos {
            val t = System.currentTimeMillis()
            frameMs = t
            if (t - last >= 1000L || clock.isRunning || landK.isRunning) { now = t; last = t }
        }
    }
    LaunchedEffect(freezeAt) {
        if (freezeAt != null || !intro) return@LaunchedEffect
        clock.animateTo(Take.PASS_END - 0.4f, tween(((Take.PASS_END - 0.4f) * 1000).toInt(), easing = LinearEasing))
        withTimeoutOrNull(6000) { while (!controller.ready) delay(50) }
        haptics.rumble()
        clock.animateTo(Take.END, tween(((Take.END - Take.PASS_END + 0.4f) * 1000).toInt(), easing = LinearEasing))
    }
    LaunchedEffect(Unit) {
        if (!intro || freezeAt != null) return@LaunchedEffect
        // cabin door closes, then the engines spool up (door_close.wav → engine_spool.wav)
        com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.DoorClose)
        delay(700)
        com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.EngineSpool)
        delay(2900); haptics.engage(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Takeoff); delay(1900); haptics.tick(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.GearUp); delay(6800); haptics.settle(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Chime, 0.6f)
    }
    // weather every 10 min (Open-Meteo)
    LaunchedEffect(b.to.iata) {
        while (true) {
            val p = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, f.progress().toDouble())
            weather = withContext(Dispatchers.IO) { WeatherClient.current(p.first, p.second) } ?: weather
            destWeather = withContext(Dispatchers.IO) { WeatherClient.current(b.to.lat, b.to.lon) } ?: destWeather
            delay(600_000)
        }
    }
    LaunchedEffect(toast) { if (toast != null) { delay(2000); toast = null } }
    // Do Not Disturb may change in Settings while we are away
    LaunchedEffect(Unit) { while (true) { delay(1500); dnd = Dnd.isOn(ctx) } }

    // ---- Settings: keep the screen on in flight, cabin ambience ----
    DisposableEffect(prefs.settings.keepScreenOn) {
        view.keepScreenOn = prefs.settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    // ---- round 4: white noise (Settings → White noise, default cabin) loops for the whole flight ----
    // Root cause of "no sound in flight": the old cabin-ambience switch defaulted to off.
    val noise = prefs.settings.whiteNoise
    val noiseLoop = when (noise) {
        com.focusflight.core.data.WhiteNoise.Cabin -> com.focusflight.core.designsystem.Loop.Cabin
        com.focusflight.core.data.WhiteNoise.Rain -> com.focusflight.core.designsystem.Loop.Rain
        com.focusflight.core.data.WhiteNoise.Wind -> com.focusflight.core.designsystem.Loop.Wind
        com.focusflight.core.data.WhiteNoise.Off -> null
    }
    val noiseOn = noiseLoop != null && prefs.settings.sounds && ending == Ending.None
    DisposableEffect(noiseLoop, noiseOn) {
        if (noiseOn && noiseLoop != null) { com.focusflight.core.designsystem.FFAudio.enabled = true; com.focusflight.core.designsystem.FFAudio.startLoop(noiseLoop) }
        onDispose { noiseLoop?.let { com.focusflight.core.designsystem.FFAudio.stopLoop(it) } }
    }
    DisposableEffect(Unit) { onDispose { com.focusflight.core.designsystem.FFAudio.stopStreams() } }
    LaunchedEffect(noiseLoop, f.paused) { noiseLoop?.let { com.focusflight.core.designsystem.FFAudio.setLoopGain(it, if (f.paused) 0.3f else 1f) } }

    // ---- window ambience: wind through the clouds while the cabin window is open, rain when it rains outside ----
    val raining = weather?.code?.let { it in 51..67 || it in 80..82 || it in 95..99 } == true
    DisposableEffect(windowFull, portholeView, raining, prefs.settings.sounds, noiseLoop) {
        val A = com.focusflight.core.designsystem.FFAudio
        val open = windowFull && prefs.settings.sounds
        // extra beds while the window is open, never touching the one the user chose as white noise
        if (noiseLoop != com.focusflight.core.designsystem.Loop.Wind) { if (open) A.startLoop(com.focusflight.core.designsystem.Loop.Wind) else A.stopLoop(com.focusflight.core.designsystem.Loop.Wind) }
        if (noiseLoop != com.focusflight.core.designsystem.Loop.Rain) { if (open && raining) A.startLoop(com.focusflight.core.designsystem.Loop.Rain) else A.stopLoop(com.focusflight.core.designsystem.Loop.Rain) }
        onDispose { if (noiseLoop != com.focusflight.core.designsystem.Loop.Wind) A.stopLoop(com.focusflight.core.designsystem.Loop.Wind); if (noiseLoop != com.focusflight.core.designsystem.Loop.Rain) A.stopLoop(com.focusflight.core.designsystem.Loop.Rain) }
    }
    // a soft reminder five minutes before landing (only on flights longer than 15 min)
    val remindAt = remember(f.startedAt) { if (b.minutes > 15) (b.minutes - 5) / b.minutes.toFloat() else 2f }
    var reminded by remember(f.startedAt) { mutableStateOf(f.progress() >= remindAt) }
    LaunchedEffect(progress >= remindAt) { if (progress >= remindAt && !reminded && freezeAt == null) { reminded = true; com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Reminder); haptics.tick() } }

    // ---- fullscreen: hide system bars ----
    DisposableEffect(fullscreen) {
        val w = (ctx as? Activity)?.window
        if (w != null) {
            val c = WindowCompat.getInsetsController(w, view)
            if (fullscreen) { c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; c.hide(WindowInsetsCompat.Type.systemBars()) }
            else c.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (w != null) WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars()) }
    }

    // ---- landing trigger ----
    val shouldLand = progress >= 1f && !inIntro
    LaunchedEffect(shouldLand) {
        if (freezeAt != null || freezeProgress != null) return@LaunchedEffect
        if (shouldLand && ending == Ending.None) {
            landFrom = controller.camera()
            ending = Ending.Landing
            haptics.settle()
            FocusFlightService.stop(ctx)
            FlightRecorder.finish(ctx, FlightStatus.COMPLETED) { recordedId = it }
            landK.snapTo(0f)
            landK.animateTo(1f, tween(4200, easing = LinearEasing))
            ending = Ending.Landed
            haptics.pop(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Touchdown); delay(900); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.FocusComplete)
            if (demo) { delay(3800); onExit() }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0E0E10))) {
        val dens = LocalDensity.current.density
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val hDp = hPx / dens
        val anchorP9 = Offset(wPx * 0.5f, hPx * 0.27f)
        val anchorP11 = Offset(wPx * 0.5f, hPx * PLANE_Y)
        val km = Geo.distanceKm(b.from.lat, b.from.lon, b.to.lat, b.to.lon).coerceAtLeast(5.0)

        // ---------- camera keyframes ----------
        // round 4: heading-up follow camera. Target = the aircraft itself, tilted, rotated to the course; the focal
        // point is pushed down with camera padding so the plane sits at 60 % height and the route runs straight up
        // ahead of its nose. North-up keeps the same framing without rotation / tilt.
        val tierLow = com.focusflight.core.designsystem.FFPerf.tier == com.focusflight.core.designsystem.Tier.Low
        val followTilt = if (tierLow) 35.0 else 50.0
        val padTopPx = (2.0 * (PLANE_Y - 0.5) * hPx)
        fun followCam(p: Pair<Double, Double>, crs: Double, m: ViewMode): Cam {
            val tb = System.currentTimeMillis() / 1000.0
            val breathe = if (reduceMotion || freezeAt != null) 0.0 else 1.0
            // round 5: "breathing" camera — a slow zoom swell and a hint of tilt, eased with sines (no throttled steps)
            val z = 12.4 + 0.06 * sin(tb * 2 * PI / 11.0) * breathe
            val tl = followTilt + 1.6 * sin(tb * 2 * PI / 15.0 + 1.1) * breathe
            return if (m == ViewMode.North) Cam(p.first, p.second, z, 0.0, 0.0, padTopPx)
            else Cam(p.first, p.second, z, tl, (crs + 360.0) % 360.0, padTopPx)
        }
        // P9/P10 play over the stylised city; the real map waits underneath at the P11 framing (same zoom, so its tiles
        // are loaded at the reveal), tilting into the follow view only during the last second of the shot
        fun introCam(tt: Float): Cam = followCam(pos, course, ViewMode.Follow).let { c ->
            c.copy(zoom = 12.4, tilt = followTilt * easeInOut((tt - (Take.END - 1.3f)) / 1.3f).toDouble())
        }
        fun landCam(k: Float): Cam {
            val from = landFrom ?: followCam(pos, course, mode)
            val to = Cam(b.to.lat, b.to.lon, 15.2, 58.0, routeCourse)
            return lerpCam(from, to, easeInOut(k))
        }

        // drive the camera every frame
        LaunchedEffect(controller.ready, mode, ending) {
            if (!controller.ready) return@LaunchedEffect
            if (mode == ViewMode.Overview && ending == Ending.None && clock.value >= Take.END) {
                // drop the follow padding / tilt first, then fit the whole route
                controller.camera()?.let { controller.animate(it.copy(padTop = 0.0, tilt = 0.0), 350) }
                delay(360)
                val pts = (0..32).map { Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, it / 32.0) }
                controller.fit(pts, (90 * dens).toInt(), 1400)
                return@LaunchedEffect
            }
            // switching back to follow / north-up glides into the new framing instead of jumping
            if ((mode == ViewMode.Follow || mode == ViewMode.North) && ending == Ending.None && clock.value >= Take.END) {
                val pr = (freezeProgress ?: f.progress()).toDouble()
                val p0 = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, pr)
                val p1 = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, (pr + 0.002).coerceAtMost(1.0))
                controller.animate(followCam(p0, if (pr < 0.998) Geo.bearing(p0.first, p0.second, p1.first, p1.second) else routeCourse, mode), 700)
                delay(720)
            }
            // round 5: one camera update per vsync from the continuous flight clock — position and heading are
            // interpolated every frame, so the aircraft glides instead of stepping at 8–30 Hz
            var smoothBearing = Double.NaN
            while (true) {
                withFrameNanos { }
                val tt = clock.value
                val cam = when {
                    ending != Ending.None -> landCam(landK.value)
                    tt < Take.END -> introCam(tt)
                    mode == ViewMode.Follow || mode == ViewMode.North -> {
                        val pr = freezeProgress ?: f.progress()
                        val p = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, pr.toDouble())
                        val a = Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, (pr + 0.002f).coerceAtMost(1f).toDouble())
                        followCam(p, Geo.bearing(p.first, p.second, a.first, a.second).takeIf { pr < 0.998f } ?: routeCourse, mode)
                    }
                    else -> null
                }
                if (cam != null) {
                    // low-pass the bearing so heading changes along the great circle never snap
                    smoothBearing = if (smoothBearing.isNaN() || tt < Take.END || ending != Ending.None) cam.bearing else (lerpAngle(smoothBearing, cam.bearing, 0.08) + 360.0) % 360.0
                    controller.move(cam.copy(bearing = smoothBearing))
                }
            }
        }
        // labels / route layers per phase
        LaunchedEffect(controller.ready, inIntro, mode, look) {
            if (!controller.ready) return@LaunchedEffect
            controller.setLayerVisible("places", !inIntro)
            controller.setLayerVisible("water-names", !inIntro)
            val showRoute = !inIntro && mode != ViewMode.Follow
            controller.setLayerVisible("ff-route-line", showRoute)
            controller.setLayerVisible("ff-trail-line", showRoute)
            controller.setLayerVisible("ff-points-c", !inIntro)
            val wide = !inIntro && (mode == ViewMode.Overview || mode == ViewMode.Free)
            controller.setLayerVisible("ff-night-fill", wide)
            controller.setLayerVisible("ff-night-edge", wide)
            controller.setRoute((0..64).map { Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, it / 64.0) })
            controller.setPoints(listOf(b.from.lat to b.from.lon, b.to.lat to b.to.lon))
            lastTrail = -1f
        }
        LaunchedEffect(controller.ready, (progress * 200).toInt()) {
            if (!controller.ready || progress - lastTrail < 0.005f) return@LaunchedEffect
            lastTrail = progress
            val n = 48
            controller.setTrail((0..n).map { Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, it.toDouble() / n * progress) })
        }
        DisposableEffect(controller) {
            controller.onUserGesture = { if (clock.value >= Take.END && ending == Ending.None && mode != ViewMode.Free) { mode = ViewMode.Free } }
            onDispose { controller.onUserGesture = null }
        }
        LaunchedEffect(controller.ready, inIntro, ending) { controller.setGestures(!inIntro && ending == Ending.None) }

        // ---------- map ----------
        val highTier = com.focusflight.core.designsystem.FFPerf.tier == com.focusflight.core.designsystem.Tier.High
        val style = remember(look, highTier) { MapStyles.json(look, buildings3d = false, labels = true, hillshade = false, satTile = if (highTier) 256 else 512) }
        // round 5: switching style cross-fades from a snapshot of the old map instead of cutting to a blank screen
        LaunchedEffect(style, controller.ready) { if (controller.ready && controller.styleJson != style) controller.setStyleFaded(style) }
        val mapRatio = remember { (dens.coerceAtMost(if (highTier) 2.5f else 2f)).coerceAtLeast(1.5f) }
        FlightMap(controller, style, remember(b) { followCam(pos, course, ViewMode.Follow) }, gestures = false, attributionBottomDp = 112, pixelRatio = mapRatio)
        DayNightGrade(now, Modifier.fillMaxSize())
        // day / night terminator on the map (visible when zoomed out), refreshed every minute
        LaunchedEffect(controller.ready, look) { if (!controller.ready) return@LaunchedEffect; while (true) { controller.setNight(Terminator.nightRing(System.currentTimeMillis())); delay(60_000) } }
        // prefetch the tiles ahead of the aircraft along the route so the map is already there when it arrives
        LaunchedEffect(look, controller.ready) {
            if (!controller.ready || freezeAt != null) return@LaunchedEffect
            while (true) {
                val pr = f.progress().toDouble()
                val ahead = (1..8).map { k -> Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, (pr + k * (8.0 / km)).coerceAtMost(1.0)) }
                com.focusflight.feature.flight.map.TilePrefetch.along(ahead, look == MapLook.Satellite)
                delay(40_000)
            }
        }

        // ---------- P10 city (Filament real time, Cycles plate fallback) ----------
        val cityA = ss(Take.PASS_END + 0.2f, Take.PASS_END + 1.4f, t) * (1f - ss(Take.ROUTE_END + 0.9f, Take.END - 0.45f, t))
        val push = 1.16f - 0.17f * easeInOut((t - Take.PASS_END) / 2.0f) + 0.04f * easeInOut((t - Take.CLIMB_END) / (Take.ROUTE_END + 1.5f - Take.CLIMB_END))
        val drift = Offset(-0.012f * easeInOut((t - Take.PASS_END) / (Take.END - Take.PASS_END)), 0.006f * easeInOut((t - Take.PASS_END) / (Take.END - Take.PASS_END)))
        val frame = remember(city, wPx, hPx) { city?.let { CityFrame(it, wPx, hPx) } }
        if (city != null && inIntro && cityA > 0.005f) CityStage(city, push = { push }, drift = { drift }, alpha = { cityA })

        // ---------- plane geometry (screen space) ----------
        // only subscribe to camera ticks when the overlay really re-projects (intro / landing / free / overview):
        // in follow & north-up the aircraft is pinned to the camera focal point, so the screen stays still
        val needProject = inIntro || ending != Ending.None || mode == ViewMode.Free || mode == ViewMode.Overview
        val tick = if (needProject) controller.cameraTick else 0
        fun arcPoint(u: Float, lift: Float): Offset? {
            val c = city ?: return null; val fr = frame ?: return null
            val p = c.routeAt(u)
            return fr.toScreen(if (lift > 0f) p else V3(p.x, p.y, 0.0), push, drift)
        }
        val liftPx = 1f
        val uIntro = lerpF(0.05f, 0.43f, easeInOut((t - Take.PASS_END) / (Take.ROUTE_END - Take.PASS_END)))
        tick.hashCode()
        val planeGround = if (needProject) controller.project(pos.first, pos.second) else null
        val arcNow = arcPoint(uIntro, liftPx)
        val arcAhead = arcPoint((uIntro + 0.01f).coerceAtMost(1f), liftPx)
        val tangent = if (arcNow != null && arcAhead != null) Math.toDegrees(atan2((arcAhead.x - arcNow.x).toDouble(), -(arcAhead.y - arcNow.y).toDouble())).toFloat() else 0f
        val camNow = controller.camera()
        val camBearing = camNow?.bearing ?: 0.0
        val camTilt = (camNow?.tilt ?: 0.0).toFloat()
        // round 4: the nose points where the route really goes on screen — project the aircraft and a point 20 km ahead
        // on its great circle; correct under any map rotation and tilt (falls back to course − bearing)
        fun screenHeading(lat: Double, lon: Double, crs: Double): Float {
            val a = controller.project(lat, lon); val ah = Geo.destination(lat, lon, crs, 20.0)
            val bb = controller.project(ah.first, ah.second)
            return if (a != null && bb != null && (bb - a).getDistanceSquared() > 4f) Math.toDegrees(atan2((bb.x - a.x).toDouble(), -(bb.y - a.y).toDouble())).toFloat()
            else (crs - camBearing).toFloat()
        }
        val cruiseHeading = if (needProject) screenHeading(pos.first, pos.second, course) else 0f
        val followElev = 90f - camTilt.coerceIn(0f, 60f)

        val planePos: Offset
        val planeHeading: Float
        val planeSpan: Float
        val planeElev: Float
        when {
            ending != Ending.None -> {
                val from = landPlaneFrom ?: anchorP11
                val dest = controller.project(b.to.lat, b.to.lon) ?: anchorP11
                val k = easeInOut(landK.value)
                planePos = Offset(lerpF(from.x, dest.x, k), lerpF(from.y, dest.y, k))
                planeHeading = screenHeading(b.to.lat, b.to.lon, routeCourse)
                planeSpan = lerpF(0.47f, 0.2f, k)
                planeElev = lerpF(62f, 88f, k)
            }
            t <= Take.PASS_END -> {
                planePos = anchorP9; planeHeading = 0f
                planeSpan = 0.75f + 0.03f * easeInOut(t / Take.PASS_END); planeElev = 90f
            }
            t <= Take.CLIMB_END -> {
                val e = easeInOut((t - Take.PASS_END) / (Take.CLIMB_END - Take.PASS_END))
                val a = arcNow ?: anchorP9
                planePos = Offset(lerpF(anchorP9.x, a.x, e), lerpF(anchorP9.y, a.y, e))
                planeHeading = lerpAngle(0.0, tangent.toDouble(), e.toDouble()).toFloat()
                planeSpan = lerpF(0.78f, 0.21f, e); planeElev = lerpF(90f, 64f, e)
            }
            t <= Take.ROUTE_END -> {
                planePos = arcNow ?: anchorP9; planeHeading = tangent
                planeSpan = lerpF(0.21f, 0.185f, (t - Take.CLIMB_END) / (Take.ROUTE_END - Take.CLIMB_END)); planeElev = 62f
            }
            t < Take.END -> {
                val e = easeInOut((t - Take.ROUTE_END) / (Take.END - Take.ROUTE_END))
                val a = arcNow ?: anchorP11
                planePos = Offset(lerpF(a.x, anchorP11.x, e), lerpF(a.y, anchorP11.y, e))
                planeHeading = lerpAngle(tangent.toDouble(), 0.0, e.toDouble()).toFloat()
                planeSpan = lerpF(0.185f, 0.42f, e); planeElev = lerpF(62f, followElev, e)
            }
            // heading-up: the map turns under the aircraft, the nose always points straight up the screen
            mode == ViewMode.Follow -> { planePos = anchorP11; planeHeading = 0f; planeSpan = 0.42f; planeElev = 90f - followTilt.toFloat() }
            mode == ViewMode.North -> { planePos = anchorP11; planeHeading = course.toFloat(); planeSpan = 0.42f; planeElev = 90f }
            else -> { planePos = planeGround ?: anchorP11; planeHeading = cruiseHeading; planeSpan = 0.3f; planeElev = 90f - camTilt }
        }
        LaunchedEffect(ending) { if (ending == Ending.Landing && landPlaneFrom == null) landPlaneFrom = planePos }

        // ---------- P10 overlay: arc, ground ring, clouds ----------
        val p10 = ss(5.0f, 6.0f, t) * (1f - ss(Take.ROUTE_END + 0.2f, Take.ROUTE_END + 1.2f, t))
        val arcA = ss(3.8f, 5.2f, t) * (1f - ss(Take.ROUTE_END + 0.4f, Take.END - 0.4f, t))
        if (arcA > 0.01f) RouteArc(alpha = arcA, uPlane = uIntro, arc = { u -> arcPoint(u, liftPx) }, ground = { u -> arcPoint(u, 0f) }, planeGround = arcPoint(uIntro, 0f))
        CloudLayer(t = t, intro = inIntro, modifier = Modifier.fillMaxSize())

        // ---------- contrails + airliner ----------
        val trails = if (ending == Ending.None) ss(Take.END - 1.2f, Take.END, t) else 1f - ss(0f, 0.5f, landK.value)
        val P = com.focusflight.core.designsystem.FFPerf
        // round 5: lightweight in-flight effects only — a light stream running ahead along the route, a fading wake and a
        // soft halo under the aircraft (the cloud banks and the 200-puff volumetric contrails are gone)
        if (!inIntro && ending == Ending.None) RouteStream(
            pts = { (0..16).mapNotNull { k -> Geo.interpolate(b.from.lat, b.from.lon, b.to.lat, b.to.lon, ((freezeProgress ?: f.progress()) + k * (2.2 / km)).coerceAtMost(1.0).toDouble()).let { controller.project(it.first, it.second) } } },
            frame = { frameMs }, alpha = ss(Take.END - 1.3f, Take.END, t), reduceMotion = reduceMotion,
        )
        if (trails > 0.01f) LightWake(planePos, planeHeading, planeSpan * wPx, trails, { frameMs })
        if (!inIntro) PlaneHalo(planePos, planeSpan * wPx, { frameMs })
        val boxPx = wPx
        Box(
            Modifier.offset { IntOffset((planePos.x - boxPx / 2).toInt(), (planePos.y - boxPx / 2).toInt()) }
                .size((boxPx / dens).dp),
        ) {
            AirlinerView(
                pose = { AirlinerPose(heading = planeHeading, elevation = planeElev, spanFrac = planeSpan, bank = if (inIntro || reduceMotion) 0f else 2.2f * sin(now / 7000.0 * 2 * PI).toFloat()) },
                shadowAlpha = { 1f - ss(Take.PASS_END, Take.PASS_END + 1.2f, clock.value) + if (ending != Ending.None) ss(0.6f, 1f, landK.value) else 0f },
            )
            if ((!inIntro || t > Take.CLIMB_END) && P.tier == com.focusflight.core.designsystem.Tier.High) NavLights(planeHeading, planeSpan, { frameMs })
        }


        // ---------- P9 boarding layer (covers the map while it loads) ----------
        val passA = 1f - ss(Take.PASS_END - 0.2f, Take.PASS_END + 1.1f, t)
        if (passA > 0.01f) PassStage(b, t, alpha = passA, cardAlpha = 1f - ss(Take.PASS_END - 0.4f, Take.PASS_END + 0.5f, t))
        // re-draw the plane above the P9 backdrop while it fades
        if (passA > 0.01f) {
            Box(Modifier.offset { IntOffset((planePos.x - boxPx / 2).toInt(), (planePos.y - boxPx / 2).toInt()) }.size((boxPx / dens).dp).graphicsLayer { alpha = passA }) {
                AirlinerView(pose = { AirlinerPose(heading = planeHeading, elevation = planeElev, spanFrac = planeSpan) })
            }
        }

        // ---------- P10 chrome ----------
        if (p10 > 0.01f) TakeoffChrome(b, p10, destTag = city?.let { frame?.toScreen(it.airport, push, drift) }, onLocate = { scope.launch { clock.snapTo(Take.END) } })

        // ---------- P11 chrome ----------
        val chromeA = ss(Take.END - 1.3f, Take.END, t) * (if (fullscreen) 0f else 1f) * (if (ending == Ending.None) 1f else 1f - ss(0f, 0.25f, landK.value))
        if (chromeA > 0.01f) {
            InFlightChrome(
                f = f, now = now, alpha = chromeA, mode = mode, dnd = dnd, porthole = porthole, weather = weather,
                freezeProgress = freezeProgress,
                onPause = { if (f.paused) { FlightSession.resume(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Resume) } else { FlightSession.pause(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Pause) }; haptics.select() },
                onDnd = { val target = !dnd; if (Dnd.set(ctx, target)) { dnd = target; toast = if (target) tx("Airplane mode · Do Not Disturb on") else tx("Do Not Disturb off") } else toast = tx("Allow Do Not Disturb access for FocusFlight") },
                onWindow = { porthole = !porthole },
                onMode = { m -> if (m != mode) { mode = m; haptics.select(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Select) } else if (m == ViewMode.Follow) mode = ViewMode.Follow },
                look = look, stylesOpen = stylesOpen, onStyles = { stylesOpen = !stylesOpen; haptics.tick() },
                onPickLook = { next ->
                    look = next; stylesOpen = false; haptics.select(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.MapSelect)
                    scope.launch { graph.prefs.update { it.copy(flightMapLook = next.name) } }
                },
                onFullscreen = { fullscreen = true },
                onWeather = { destWeather?.let { toast = "${b.to.city} · ${it.tempC.toInt()}° ${it.label}" } },
            )
            if (mode == ViewMode.Overview) RouteOverviewCard(f, now, destWeather, chromeA, freezeProgress)
        }
        if (porthole && !fullscreen && !inIntro && ending == Ending.None) {
            Porthole(view = portholeView, scene = city?.name ?: "harbor", course = course, now = now, weather = weather, alpha = chromeA * (1f - if (windowFull) 1f else 0f),
                onCenter = { windowOrigin = it }, onToggle = { haptics.engage(); windowFull = true })
        }
        // round-2: tapping the porthole dollies into a full-screen, realistic cabin window
        CabinWindowFullscreen(
            open = windowFull && porthole && ending == Ending.None, origin = windowOrigin, view = portholeView, scene = city?.name ?: "harbor",
            course = course, now = now, weather = weather,
            onView = { next -> portholeView = next; haptics.select(); scope.launch { graph.prefs.update { it.copy(portholeView = next) } } },
            onClose = { haptics.tick(); windowFull = false },
        )
        if (fullscreen) Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { fullscreen = false })

        // paused sheet
        if (f.paused && ending == Ending.None && !inIntro) {
            PausedPanel(f, now, confirmEnd,
                onResume = { confirmEnd = false; FlightSession.resume() },
                onEnd = {
                    if (!confirmEnd) { confirmEnd = true; haptics.tick() } else {
                        ending = Ending.Canceled; FocusFlightService.stop(ctx)
                        FlightRecorder.finish(ctx, FlightStatus.CANCELED) { recordedId = it }
                        haptics.rumble()
                    }
                })
        }
        // landing / canceled ceremony
        if (ending == Ending.Landed || ending == Ending.Canceled || (ending == Ending.Landing && landK.value > 0.7f)) {
            ArrivalCard(
                b = b, canceled = ending == Ending.Canceled, focusedSec = if (ending == Ending.Canceled) (f.elapsedMs(now) / 1000).toInt() else b.minutes * 60,
                km = if (ending == Ending.Canceled) (b.distanceKm * f.progress(now)).toInt() else b.distanceKm,
                onDone = onExit, onTicket = { if (recordedId > 0) onOpenFlight(recordedId) else onExit() },
            )
        }
        Toast(toast)
    }
}

/** Bottom fade used by the in-flight chrome. */
internal val BottomShade = Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000)))

@Composable
internal fun ShadeBox(modifier: Modifier) = Box(modifier.fillMaxWidth().height(190.dp).background(BottomShade))

