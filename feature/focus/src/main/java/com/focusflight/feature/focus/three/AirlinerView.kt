package com.focusflight.feature.focus.three

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.focusflight.core.designsystem.rememberAsset
import com.focusflight.feature.focus.globe.GlobeRenderer
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin

/** Camera pose around the airliner, all angles in degrees. */
data class AirlinerPose(
    /** heading of the aircraft on screen, 0 = nose up */
    val heading: Float = 0f,
    /** camera elevation above the horizon: 90 = straight down */
    val elevation: Float = 90f,
    /** apparent wingspan as a fraction of the view width */
    val spanFrac: Float = 0.78f,
    val bank: Float = 0f,
)

/**
 * CC0 narrow-body airliner (tevy.dev "Twin-Jet Airliner", recoloured to monochrome metallic paint)
 * rendered with Filament PBR. Shadow is a soft pre-blurred silhouette composited underneath, so the
 * view itself stays transparent. Falls back to a high-quality pre-rendered top view.
 */
@Composable
fun AirlinerView(pose: () -> AirlinerPose, modifier: Modifier = Modifier, shadowOffset: () -> Offset = { Offset(0.035f, 0.05f) }, shadowAlpha: () -> Float = { 1f }) {
    val ctx = LocalContext.current
    val inspection = LocalInspectionMode.current
    var useFilament by remember { mutableStateOf<Boolean?>(if (inspection || FilamentSupport.disabledForTests || com.focusflight.core.designsystem.FFPerf.tier == com.focusflight.core.designsystem.Tier.Low) false else FilamentSupport.available) }
    LaunchedEffect(Unit) { if (useFilament == null) useFilament = withContext(Dispatchers.IO) { FilamentSupport.check(ctx) } }
    val poseState by rememberUpdatedState(pose)
    val shadow = rememberAsset("img/airliner_shadow.png")
    val fallback = rememberAsset("img/airliner_top.png")
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // soft contact shadow (top-down only)
        Canvas(Modifier.fillMaxSize()) {
            val p = poseState()
            val s = shadow ?: return@Canvas
            val k = ((p.elevation - 40f) / 50f).coerceIn(0f, 1f) * shadowAlpha().coerceIn(0f, 1f)
            if (k <= 0f) return@Canvas
            val spanPx = w * p.spanFrac
            // silhouette image: wingspan ≈ 432/552 of its width
            val iw = spanPx * 552f / 432f
            val ih = iw * s.height / s.width
            val so = shadowOffset()
            rotate(p.heading, Offset(w / 2 + so.x * w, h / 2 + so.y * w)) {
                drawImage(s, IntOffset.Zero, IntSize(s.width, s.height),
                    IntOffset((w / 2 - iw / 2 + so.x * w).toInt(), (h / 2 - ih / 2 + so.y * w).toInt()), IntSize(iw.toInt(), ih.toInt()),
                    alpha = 0.85f * k, filterQuality = FilterQuality.Medium)
            }
        }
        when (useFilament) {
            true -> {
                var ref by remember { mutableStateOf<AirlinerRenderer?>(null) }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        TextureView(c).also { tv ->
                            try {
                                ref = AirlinerRenderer(c, tv, { poseState() }) { t -> FilamentSupport.fail(c, t); useFilament = false }.also { it.start() }
                            } catch (t: Throwable) { FilamentSupport.fail(c, t); useFilament = false }
                        }
                    },
                    onRelease = { ref?.destroy(); ref = null },
                )
            }
            false -> Canvas(Modifier.fillMaxSize()) {
                val img = fallback ?: return@Canvas
                val p = poseState()
                // matte: wingspan spans ~ 96% of the image width
                val iw = w * p.spanFrac / 0.96f
                val ih = iw * img.height / img.width
                val squash = sin(Math.toRadians(p.elevation.toDouble())).toFloat().coerceIn(0.35f, 1f)
                rotate(p.heading, Offset(w / 2, h / 2)) {
                    drawImage(img, IntOffset.Zero, IntSize(img.width, img.height),
                        IntOffset((w / 2 - iw / 2).toInt(), (h / 2 - ih * squash / 2).toInt()), IntSize(iw.toInt(), (ih * squash).toInt()),
                        filterQuality = FilterQuality.High)
                }
            }
            null -> Unit
        }
    }
}

class AirlinerRenderer(
    private val context: Context,
    private val textureView: TextureView,
    private val pose: () -> AirlinerPose,
    private val onFailure: (Throwable) -> Unit,
) : Choreographer.FrameCallback {
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camEntity: Int
    private val camera: Camera
    private val key: Int
    private val fill: Int
    private val sky: IndirectLight
    private val ui = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private var swap: SwapChain? = null
    private val provider: UbershaderProvider
    private val loader: AssetLoader
    private val resources: ResourceLoader
    private var asset: FilamentAsset? = null
    private var added = false
    private var running = false
    private var destroyed = false
    private var frames = 0
    private var vw = 1; private var vh = 1
    private val main = Handler(Looper.getMainLooper())

    companion object { private val io = Executors.newSingleThreadExecutor() }

    init {
        GlobeRenderer.ensureNative()
        FilamentSupport.arm(context)
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()
        camEntity = EntityManager.get().create()
        camera = engine.createCamera(camEntity)
        provider = UbershaderProvider(engine)
        loader = AssetLoader(engine, provider, EntityManager.get())
        resources = ResourceLoader(engine, true)
        view.scene = scene; view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        view.antiAliasing = View.AntiAliasing.NONE
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = true; radius = 1.2f; intensity = 1.2f }
        view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
        renderer.clearOptions = renderer.clearOptions.apply { clear = true; clearColor = floatArrayOf(0f, 0f, 0f, 0f) }
        camera.setExposure(16f, 1f / 125f, 100f)
        key = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SUN).color(1f, 0.98f, 0.96f).intensity(110_000f)
            .direction(0.35f, -0.85f, -0.4f).sunAngularRadius(1.6f).castShadows(true).build(engine, key)
        fill = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).color(0.9f, 0.93f, 1f).intensity(28_000f)
            .direction(-0.6f, -0.3f, 0.7f).castShadows(false).build(engine, fill)
        scene.addEntity(key); scene.addEntity(fill)
        val sh = FloatArray(27); sh[0] = 1f; sh[1] = 1f; sh[2] = 1.04f; sh[3] = 0.35f; sh[4] = 0.35f; sh[5] = 0.37f
        sky = IndirectLight.Builder().irradiance(3, sh).intensity(9_000f).build(engine)
        scene.indirectLight = sky
        ui.isOpaque = false; textureView.isOpaque = false
        ui.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) = guard {
                swap?.let { engine.destroySwapChain(it) }; swap = engine.createSwapChain(surface, ui.swapChainFlags)
            }
            override fun onDetachedFromSurface() = guard { swap?.let { engine.destroySwapChain(it); engine.flushAndWait(); swap = null } }
            override fun onResized(width: Int, height: Int) = guard { vw = width; vh = height; view.viewport = Viewport(0, 0, width, height) }
        }
        ui.attachTo(textureView)
        io.execute {
            val bytes = runCatching { context.assets.open("airliner.glb").use { it.readBytes() } }.getOrNull()
            main.post {
                if (destroyed) return@post
                guard {
                    if (bytes == null) error("airliner.glb missing")
                    val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip() }
                    val a = loader.createAsset(buf) ?: error("airliner.glb parse failed")
                    resources.asyncBeginLoad(a)
                    asset = a
                }
            }
        }
    }

    private inline fun guard(block: () -> Unit) {
        if (destroyed) return
        try { block() } catch (t: Throwable) { stop(); onFailure(t) }
    }

    fun start() { if (!running) { running = true; Choreographer.getInstance().postFrameCallback(this) } }
    fun stop() { running = false; Choreographer.getInstance().removeFrameCallback(this) }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running || destroyed) return
        Choreographer.getInstance().postFrameCallback(this)
        guard {
            val a = asset
            if (a != null && !added) {
                resources.asyncUpdateLoad()
                if (resources.asyncGetLoadProgress() >= 1f) {
                    a.releaseSourceData(); scene.addEntities(a.entities); added = true
                    val rm = engine.renderableManager
                    for (e in a.entities) { val ri = rm.getInstance(e); if (ri != 0) { rm.setCastShadows(ri, true); rm.setReceiveShadows(ri, true) } }
                }
            }
            val p = pose()
            // aircraft: nose along +Z, centre ≈ (0, 6, -2) — rotate heading about Y, bank about Z
            if (a != null) {
                val m = FloatArray(16)
                android.opengl.Matrix.setIdentityM(m, 0)
                android.opengl.Matrix.rotateM(m, 0, -p.heading, 0f, 1f, 0f)
                android.opengl.Matrix.rotateM(m, 0, p.bank, 0f, 0f, 1f)
                android.opengl.Matrix.translateM(m, 0, 0f, -6f, 2f)
                val tm = engine.transformManager
                tm.setTransform(tm.getInstance(a.root), m)
            }
            val fov = 30.0
            val aspect = vw.toDouble() / vh
            // distance so that a 35.3 m wingspan fills spanFrac of the width
            val halfW = 35.3 / 2 / p.spanFrac
            val dist = halfW / (Math.tan(Math.toRadians(fov / 2)) * aspect)
            val el = Math.toRadians(p.elevation.toDouble().coerceIn(5.0, 89.9))
            val ex = 0.0; val ey = dist * sin(el); val ez = -dist * cos(el)
            camera.setProjection(fov, aspect, 0.5, dist * 3, Camera.Fov.VERTICAL)
            camera.lookAt(ex, ey, ez, 0.0, 0.0, 0.0, 0.0, if (p.elevation > 89f) 0.0 else 1.0, if (p.elevation > 89f) 1.0 else 0.0)
            if (!ui.isReadyToRender) return@guard
            val sc = swap ?: return@guard
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view); renderer.endFrame()
                if (++frames == 45) FilamentSupport.disarm(context)
            }
        }
    }

    fun destroy() {
        if (destroyed) return
        stop(); destroyed = true
        runCatching {
            ui.detach()
            asset?.let { scene.removeEntities(it.entities); loader.destroyAsset(it) }
            resources.asyncCancelLoad(); resources.destroy()
            provider.destroyMaterials(); provider.destroy(); loader.destroy()
            engine.destroyEntity(key); engine.destroyEntity(fill)
            engine.destroyIndirectLight(sky); engine.destroyRenderer(renderer); engine.destroyView(view); engine.destroyScene(scene)
            engine.destroyCameraComponent(camEntity)
            EntityManager.get().destroy(camEntity); EntityManager.get().destroy(key); EntityManager.get().destroy(fill)
            engine.destroy()
        }
        if (frames in 1..44) FilamentSupport.disarm(context)
    }
}
