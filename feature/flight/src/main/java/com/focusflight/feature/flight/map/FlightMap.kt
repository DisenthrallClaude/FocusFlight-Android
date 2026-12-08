package com.focusflight.feature.flight.map

import android.content.Context
import android.graphics.PointF
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.focusflight.core.designsystem.WorldMap
import com.focusflight.core.designsystem.rememberAsset
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/** Camera of a [FlightMap]. */
data class Cam(val lat: Double, val lon: Double, val zoom: Double, val tilt: Double = 0.0, val bearing: Double = 0.0,
    /** Top padding (px) that pushes the focal point down the screen: the target is drawn at (H + padTop) / 2. */
    val padTop: Double = 0.0)

/**
 * Imperative handle over the MapLibre map, safe to call before the map is ready (no-ops).
 * Overlay layers: rings (P5), route (dashed great circle), trail (flown part, gradient), points.
 */
class MapController {
    internal var map: MapLibreMap? = null
    internal var style: Style? = null
    /** Bumped whenever the camera moves, so Compose overlays re-project. */
    var cameraTick by mutableIntStateOf(0)
    var ready by mutableStateOf(false)

    fun move(c: Cam) { val m = map; if (m != null) m.moveCamera(CameraUpdateFactory.newCameraPosition(c.toPosition())) else if (previewSizePx != null) { previewCam = c; cameraTick++ } }

    // ---- stand-in projection when no GL map exists (JVM screenshot tests) ----
    internal var previewCam: Cam? = null
    internal var previewSizePx: Pair<Float, Float>? = null
    internal var previewDensity = 1f
    private fun previewProject(lat: Double, lon: Double): Offset? {
        val c = previewCam ?: return null
        val (w, h) = previewSizePx ?: return null
        val world = 512.0 * Math.pow(2.0, c.zoom)
        fun mx(lo: Double) = (lo + 180.0) / 360.0 * world
        fun my(la: Double): Double { val r = Math.toRadians(la.coerceIn(-85.0, 85.0)); return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * world }
        val dx = mx(lon) - mx(c.lon); val dy = my(lat) - my(c.lat)
        val b = Math.toRadians(-c.bearing)
        val rx = dx * Math.cos(b) - dy * Math.sin(b); val ry = dx * Math.sin(b) + dy * Math.cos(b)
        val squash = Math.cos(Math.toRadians(c.tilt)).coerceAtLeast(0.45)
        return Offset((w / 2 + rx * previewDensity).toFloat(), (h / 2 + ry * squash * previewDensity).toFloat())
    }
    fun animate(c: Cam, ms: Int) { map?.animateCamera(CameraUpdateFactory.newCameraPosition(c.toPosition()), ms) }
    fun ease(c: Cam, ms: Int) { map?.easeCamera(CameraUpdateFactory.newCameraPosition(c.toPosition()), ms) }
    /** Linear ease over [ms] (round 4: throttled follow camera on medium / low tiers, no speed pulsing between updates). */
    fun easeLinear(c: Cam, ms: Int) { val m = map; if (m != null) m.easeCamera(CameraUpdateFactory.newCameraPosition(c.toPosition()), ms, false) else move(c) }
    fun fit(points: List<Pair<Double, Double>>, paddingPx: Int, ms: Int = 1200) {
        val m = map ?: return
        if (points.size < 2) return
        val b = LatLngBounds.Builder().apply { points.forEach { include(LatLng(it.first, it.second)) } }.build()
        runCatching { m.animateCamera(CameraUpdateFactory.newLatLngBounds(b, paddingPx), ms) }
    }
    /** Called when the user drags / pinches the map (not for programmatic moves). */
    var onUserGesture: (() -> Unit)? = null

    fun setGestures(enabled: Boolean) {
        map?.uiSettings?.apply { isScrollGesturesEnabled = enabled; isZoomGesturesEnabled = enabled; isDoubleTapGesturesEnabled = enabled }
    }

    fun setLayerVisible(id: String, visible: Boolean) {
        runCatching { style?.getLayer(id)?.setProperties(PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)) }
    }

    fun camera(): Cam? = map?.cameraPosition?.let { Cam(it.target?.latitude ?: 0.0, it.target?.longitude ?: 0.0, it.zoom, it.tilt, it.bearing, it.padding?.getOrNull(1) ?: 0.0) } ?: previewCam

    /** Screen position (px, relative to the map view) of a coordinate. */
    fun project(lat: Double, lon: Double): Offset? = map?.projection?.toScreenLocation(LatLng(lat, lon))?.let { Offset(it.x, it.y) } ?: previewProject(lat, lon)
    fun unproject(x: Float, y: Float): Pair<Double, Double>? = map?.projection?.fromScreenLocation(PointF(x, y))?.let { it.latitude to it.longitude }
    fun metersPerPixel(lat: Double): Double = map?.projection?.getMetersPerPixelAtLatitude(lat) ?: 1000.0

    /** JSON of the style last requested. */
    var styleJson: String? = null; private set

    fun setStyle(json: String, onLoaded: (Style) -> Unit = {}) {
        val m = map ?: return
        styleJson = json
        ready = false
        m.setStyle(Style.Builder().fromJson(json)) { s -> style = s; installOverlay(s); ready = true; onLoaded(s) }
    }

    /** Round 5: frozen frame of the old style drawn over the map while the new one loads, then faded out. */
    var fadeShot by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    val fadeAlpha = androidx.compose.animation.core.Animatable(0f)
    internal var fadePending = false
    internal var fadeDone: (() -> Unit)? = null

    /**
     * Switches style without a hard cut: snapshot the current frame, cover the map with it, load the new style
     * underneath, and fade the snapshot out once the new style has rendered (camera idle) — the screen never freezes
     * on a blank map while satellite tiles stream in.
     */
    fun setStyleFaded(json: String, onLoaded: (Style) -> Unit = {}) {
        val m = map ?: return
        if (styleJson == json) return
        runCatching {
            m.snapshot { bmp ->
                fadeShot = bmp.asImageBitmap()
                fadePending = true
                setStyle(json, onLoaded)
            }
        }.onFailure { setStyle(json, onLoaded) }
    }

    // ---- overlay data ----
    fun setRings(lat: Double, lon: Double, radiiKm: List<Double>) {
        val fc = FeatureCollection.fromFeatures(radiiKm.map { r -> Feature.fromGeometry(circle(lat, lon, r)).apply { addNumberProperty("r", r) } })
        source("ff-rings")?.setGeoJson(fc)
    }
    fun setRoute(points: List<Pair<Double, Double>>) = source("ff-route")?.setGeoJson(line(points))
    fun setTrail(points: List<Pair<Double, Double>>) = source("ff-trail")?.setGeoJson(line(points))
    /** Round 5: the night side of the Earth (day/night terminator), a soft shade under the route layers. */
    fun setNight(ring: List<Pair<Double, Double>>) {
        val src = source("ff-night") ?: return
        if (ring.size < 4) { src.setGeoJson(FeatureCollection.fromFeatures(emptyList())); return }
        val pts = ring.map { Point.fromLngLat(it.second, it.first) }
        src.setGeoJson(FeatureCollection.fromFeature(Feature.fromGeometry(Polygon.fromLngLats(listOf(pts + pts.first())))))
    }
    fun setPoints(points: List<Pair<Double, Double>>) =
        source("ff-points")?.setGeoJson(FeatureCollection.fromFeatures(points.map { Feature.fromGeometry(Point.fromLngLat(it.second, it.first)) }))

    private fun source(id: String): GeoJsonSource? = runCatching { style?.getSourceAs<GeoJsonSource>(id) }.getOrNull()

    private fun installOverlay(s: Style) = runCatching {
        s.addSource(GeoJsonSource("ff-night"))
        s.addLayer(FillLayer("ff-night-fill", "ff-night").withProperties(PropertyFactory.fillColor("#02040A"), PropertyFactory.fillOpacity(0.30f), PropertyFactory.fillAntialias(true)))
        s.addLayer(LineLayer("ff-night-edge", "ff-night").withProperties(PropertyFactory.lineColor("#FFB46A"), PropertyFactory.lineOpacity(0.22f), PropertyFactory.lineWidth(6f), PropertyFactory.lineBlur(6f)))
        s.addSource(GeoJsonSource("ff-rings"))
        s.addSource(GeoJsonSource("ff-route"))
        s.addSource(GeoJsonSource("ff-trail", GeoJsonOptions().withLineMetrics(true)))
        s.addSource(GeoJsonSource("ff-points"))
        val rings: Layer = FillLayer("ff-rings-fill", "ff-rings").withProperties(PropertyFactory.fillColor("#FFFFFF"), PropertyFactory.fillOpacity(0.075f))
        s.addLayer(rings)
        s.addLayer(LineLayer("ff-rings-line", "ff-rings").withProperties(PropertyFactory.lineColor("#FFFFFF"), PropertyFactory.lineOpacity(0.10f), PropertyFactory.lineWidth(1f)))
        s.addLayer(LineLayer("ff-route-line", "ff-route").withProperties(
            PropertyFactory.lineColor("#FFFFFF"), PropertyFactory.lineOpacity(0.75f), PropertyFactory.lineWidth(1.6f),
            PropertyFactory.lineDasharray(arrayOf(2.2f, 2.2f)), PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        ))
        s.addLayer(LineLayer("ff-trail-line", "ff-trail").withProperties(
            PropertyFactory.lineWidth(3.2f), PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineGradient(Expression.interpolate(Expression.linear(), Expression.lineProgress(),
                Expression.stop(0f, Expression.rgba(255, 255, 255, 0.0f)), Expression.stop(1f, Expression.rgba(255, 255, 255, 0.85f)))),
        ))
        s.addLayer(CircleLayer("ff-points-c", "ff-points").withProperties(
            PropertyFactory.circleRadius(4.5f), PropertyFactory.circleColor("#FFFFFF"), PropertyFactory.circleStrokeColor("#000000"), PropertyFactory.circleStrokeWidth(2f),
        ))
    }.onFailure { Log.w("FlightMap", "overlay", it) }

    companion object {
        fun line(points: List<Pair<Double, Double>>): FeatureCollection =
            if (points.size < 2) FeatureCollection.fromFeatures(emptyList())
            else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.second, it.first) })))

        fun circle(lat: Double, lon: Double, km: Double, n: Int = 96): Polygon {
            val pts = (0..n).map { i -> com.focusflight.core.data.Geo.destination(lat, lon, i * 360.0 / n, km).let { Point.fromLngLat(it.second, it.first) } }
            return Polygon.fromLngLats(listOf(pts))
        }
    }
}

private fun Cam.toPosition() = CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).tilt(tilt).bearing(bearing).padding(0.0, padTop, 0.0, 0.0).build()

@Composable
fun rememberMapController() = remember { MapController() }

object MapLibreBoot {
    @Volatile private var done = false
    @Volatile var http: okhttp3.OkHttpClient? = null; private set
    fun ensure(context: Context) {
        if (done) return
        val app = context.applicationContext
        MapLibre.getInstance(app)
        done = true
        // round 5: one shared OkHttp client with a 200 MB disk cache for every tile request (MapLibre's and the route
        // prefetcher's), plus a 256 MB MapLibre ambient cache — set by reflection so an SDK rename can never break the build
        runCatching {
            val client = okhttp3.OkHttpClient.Builder()
                .cache(okhttp3.Cache(java.io.File(app.cacheDir, "ff-tiles"), 200L * 1024 * 1024))
                .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 12; maxRequests = 48 })
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS).readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            http = client
            Class.forName("org.maplibre.android.module.http.HttpRequestUtil").getMethod("setOkHttpClient", okhttp3.OkHttpClient::class.java).invoke(null, client)
        }.onFailure { Log.w("FlightMap", "okhttp cache", it) }
        runCatching {
            val om = Class.forName("org.maplibre.android.offline.OfflineManager")
            val inst = om.getMethod("getInstance", Context::class.java).invoke(null, app)
            val m = om.methods.firstOrNull { it.name == "setMaximumAmbientCacheSize" && it.parameterTypes.size == 2 }
            m?.invoke(inst, 256L * 1024 * 1024, null)
        }.onFailure { Log.w("FlightMap", "ambient cache", it) }
    }
}

/**
 * MapLibre map as a Compose node (TextureView mode so it composes with animated overlays).
 * In screenshot tests / previews it draws a static stand-in from the bundled world map.
 */
@Composable
fun FlightMap(
    controller: MapController,
    styleJson: String,
    initial: Cam,
    modifier: Modifier = Modifier,
    gestures: Boolean = true,
    attributionBottomDp: Int = 8,
    /** Render pixel ratio; null = the panel density (at least 2). P11 caps it to keep satellite tiles light. */
    pixelRatio: Float? = null,
    onReady: (MapController) -> Unit = {},
) {
    val inspection = LocalInspectionMode.current || MapPreview.enabled
    if (inspection) { MapPlaceholder(controller, initial, modifier); return }
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val styleState by rememberUpdatedState(styleJson)
    val ready by rememberUpdatedState(onReady)
    val view = remember {
        MapLibreBoot.ensure(ctx)
        val opts = MapLibreMapOptions.createFromAttributes(ctx)
            .textureMode(true)
            // round-2: render at the panel's real density (some OEM builds report a lower default ratio → blurry tiles/labels)
            .pixelRatio(pixelRatio ?: ctx.resources.displayMetrics.density.coerceAtLeast(2f))
            .foregroundLoadColor(0xFF111113.toInt())
            .translucentTextureSurface(false)
            .localIdeographFontFamily("sans-serif")
            .camera(initial.toPosition())
            .logoEnabled(false)
            .compassEnabled(false)
            .attributionEnabled(true)
        MapView(ctx, opts).apply { onCreate(null) }
    }
    DisposableEffect(lifecycle, view) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            controller.map = null; controller.style = null; controller.ready = false
            runCatching { view.onPause(); view.onStop(); view.onDestroy() }
        }
    }
    LaunchedEffect(view) {
        view.getMapAsync { m ->
            controller.map = m
            // fetch lower zoom levels first so something is always on screen, and keep a bigger tile cache
            runCatching { m.prefetchZoomDelta = 3 }
            m.uiSettings.apply {
                isRotateGesturesEnabled = false; isTiltGesturesEnabled = false
                isScrollGesturesEnabled = gestures; isZoomGesturesEnabled = gestures; isDoubleTapGesturesEnabled = gestures
                attributionGravity = android.view.Gravity.BOTTOM or android.view.Gravity.START
                val d = ctx.resources.displayMetrics.density; setAttributionMargins((16 * d).toInt(), 0, 0, (attributionBottomDp * d).toInt())
            }
            m.addOnCameraMoveListener { controller.cameraTick++ }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) controller.onUserGesture?.invoke()
            }
            m.addOnCameraIdleListener { controller.cameraTick++ }
            // faded style switch: once the new style has drawn a full frame, fade the old snapshot away
            view.addOnDidFinishRenderingMapListener { _ ->
                if (controller.fadePending && controller.ready) { controller.fadePending = false; controller.fadeDone?.invoke() }
            }
            controller.setStyle(styleState) { ready(controller) }
        }
    }
    val fadeScope = androidx.compose.runtime.rememberCoroutineScope()
    DisposableEffect(controller) {
        controller.fadeDone = {
            fadeScope.launch {
                controller.fadeAlpha.snapTo(1f)
                controller.fadeAlpha.animateTo(0f, androidx.compose.animation.core.tween(520))
                controller.fadeShot = null
            }
        }
        onDispose { controller.fadeDone = null }
    }
    // never leave the old frame up for long (offline imagery): fade out after 2.4 s regardless
    LaunchedEffect(controller.fadeShot) {
        if (controller.fadeShot != null) { kotlinx.coroutines.delay(2400); if (controller.fadePending) { controller.fadePending = false; controller.fadeDone?.invoke() } }
    }
    Box(modifier.fillMaxSize()) {
        AndroidView({ view }, Modifier.fillMaxSize())
        val shot = controller.fadeShot
        if (shot != null) Canvas(Modifier.fillMaxSize()) {
            val a = if (controller.fadePending) 1f else controller.fadeAlpha.value
            drawImage(shot, IntOffset.Zero, IntSize(shot.width, shot.height), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), alpha = a, filterQuality = FilterQuality.Low)
        }
    }
}

/** Screenshot/preview switch: tests set this so maps render the static stand-in. */
object MapPreview { @Volatile var enabled = false }

@Composable
private fun MapPlaceholder(controller: MapController, initial: Cam, modifier: Modifier) {
    val map = rememberAsset("img/world_light.png")
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            if (controller.previewSizePx == null) { controller.previewSizePx = size.width to size.height; controller.previewDensity = density; controller.previewCam = controller.previewCam ?: initial; controller.cameraTick++ }
            controller.cameraTick.hashCode()
            val c = controller.previewCam ?: initial
            drawRect(Color(0xFF0E0E10))
            val img = map ?: return@Canvas
            // zoom the bundled map around the camera target
            val k = (size.width / (WorldMap.WIDTH * density)) * Math.pow(2.0, (c.zoom - 2.0).coerceIn(0.0, 6.0)).toFloat() * density
            val p = WorldMap.project(c.lat, c.lon)
            val ox = size.width / 2 - p.x * k; val oy = size.height / 2 - p.y * k
            drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(ox.toInt(), oy.toInt()), IntSize((WorldMap.WIDTH * k).toInt(), (WorldMap.HEIGHT * k).toInt()),
                alpha = 0.55f, filterQuality = FilterQuality.Medium)
            drawRect(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent, Color(0x99000000))))
        }
    }
}
