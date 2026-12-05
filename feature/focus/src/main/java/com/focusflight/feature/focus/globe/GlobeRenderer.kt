package com.focusflight.feature.focus.globe

import android.content.Context
import android.opengl.Matrix
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.focusflight.feature.focus.three.FilamentSupport
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors

/**
 * Filament PBR globe: unit sphere glTF with monochrome albedo, tangent-space normal (coast bevel +
 * relief) and ORM maps. Lit by a key directional light plus a dim SH sky, filmic tone mapping, MSAA.
 *
 * Progressive loading: the GLB bytes are read on a background thread; a 1K-texture globe appears
 * first, then the 4K globe is decoded (Filament job system) and swapped in when fully resident.
 * Every Filament call stays on the main thread. Any exception is reported through [onFailure] so the
 * stage can drop to the CPU-rendered globe.
 */
class GlobeRenderer(
    private val context: Context,
    private val textureView: TextureView,
    private val orientation: () -> Pair<Float, Float>, // (viewLat, viewLon) in degrees
    private val tint: () -> Float = { 1f },
    private val onFirstFrame: () -> Unit = {},
    private val onFailure: (Throwable) -> Unit = {},
) : Choreographer.FrameCallback {

    companion object {
        @Volatile private var nativeReady = false
        fun ensureNative() {
            if (!nativeReady) { Filament.init(); Gltfio.init(); nativeReady = true }
        }
        const val SUN_LUX = 125_000f
        const val SKY_INTENSITY = 2_600f
        val LIGHT_DIR = floatArrayOf(0.38f, -0.46f, -0.80f)
        private val io = Executors.newSingleThreadExecutor()
    }

    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val cameraEntity: Int
    private val camera: Camera
    private val sun: Int
    private val sky: IndirectLight
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private var swapChain: SwapChain? = null
    private val choreographer = Choreographer.getInstance()
    private val main = Handler(Looper.getMainLooper())

    private val materialProvider: UbershaderProvider
    private val assetLoader: AssetLoader
    private val resourceLoader: ResourceLoader
    private var shown: FilamentAsset? = null
    private var pending: FilamentAsset? = null
    private var hiRequested = false
    private var firstFrameSent = false
    private var healthyFrames = 0
    private var running = false
    private var destroyed = false
    private var lastTint = -1f
    var paused = false

    private val rx = FloatArray(16)
    private val ry = FloatArray(16)
    private val model = FloatArray(16)

    init {
        ensureNative()
        FilamentSupport.arm(context)
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()
        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        sun = EntityManager.get().create()
        materialProvider = UbershaderProvider(engine)
        assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
        resourceLoader = ResourceLoader(engine, true)

        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        view.antiAliasing = View.AntiAliasing.NONE
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
        view.bloomOptions = view.bloomOptions.apply { enabled = true; strength = 0.045f; levels = 7; threshold = true }
        view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)
        renderer.clearOptions = renderer.clearOptions.apply { clear = true; clearColor = floatArrayOf(0f, 0f, 0f, 0f) }
        camera.setExposure(16f, 1f / 125f, 100f)

        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.985f, 0.965f).intensity(SUN_LUX)
            .direction(LIGHT_DIR[0], LIGHT_DIR[1], LIGHT_DIR[2]).castShadows(false)
            .build(engine, sun)
        scene.addEntity(sun)
        val sh = FloatArray(27)
        sh[0] = 1.0f; sh[1] = 1.0f; sh[2] = 1.03f
        sh[3] = 0.22f; sh[4] = 0.22f; sh[5] = 0.24f
        sky = IndirectLight.Builder().irradiance(3, sh).intensity(SKY_INTENSITY).build(engine)
        scene.indirectLight = sky

        uiHelper.isOpaque = false
        textureView.isOpaque = false
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                guard {
                    swapChain?.let { engine.destroySwapChain(it) }
                    swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
                    textureView.display?.let { displayHelper.attach(renderer, it) }
                }
            }
            override fun onDetachedFromSurface() {
                guard {
                    displayHelper.detach()
                    swapChain?.let { engine.destroySwapChain(it); engine.flushAndWait(); swapChain = null }
                }
            }
            override fun onResized(width: Int, height: Int) {
                guard {
                    view.viewport = Viewport(0, 0, width, height)
                    val d = GlobeMath.cameraDistance(width.toFloat(), height.toFloat())
                    camera.setProjection(GlobeMath.FOV_V_DEG, width.toDouble() / height, 0.05, d + 4.0, Camera.Fov.VERTICAL)
                    camera.lookAt(0.0, 0.0, d, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
                }
            }
        }
        uiHelper.attachTo(textureView)
        loadAsync("globe_lo.glb") { lo -> pending = lo }
    }

    private inline fun guard(block: () -> Unit) {
        if (destroyed) return
        try { block() } catch (t: Throwable) { fail(t) }
    }

    private fun fail(t: Throwable) {
        if (destroyed) return
        stop()
        onFailure(t)
    }

    /** Read bytes off the main thread, then parse + start async texture decode on the main thread. */
    private fun loadAsync(name: String, onParsed: (FilamentAsset) -> Unit) {
        io.execute {
            val bytes = runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull()
            main.post {
                if (destroyed) return@post
                guard {
                    if (bytes == null) error("$name missing")
                    val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).also { it.flip() }
                    val a = assetLoader.createAsset(buffer) ?: error("$name failed to parse")
                    resourceLoader.asyncBeginLoad(a)
                    onParsed(a)
                }
            }
        }
    }

    fun start() { if (running || destroyed) return; running = true; choreographer.postFrameCallback(this) }
    fun stop() { running = false; choreographer.removeFrameCallback(this) }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running || destroyed) return
        choreographer.postFrameCallback(this)
        guard { frame(frameTimeNanos) }
    }

    private fun frame(frameTimeNanos: Long) {
        resourceLoader.asyncUpdateLoad()
        val p = pending
        if (p != null && resourceLoader.asyncGetLoadProgress() >= 1f) {
            // swap: hide the current globe, show the fully decoded one
            shown?.let { old -> scene.removeEntities(old.entities) ; assetLoader.destroyAsset(old) }
            p.releaseSourceData()
            scene.addEntities(p.entities)
            shown = p; pending = null; lastTint = -1f
            if (!hiRequested) { hiRequested = true; loadAsync("globe.glb") { hi -> pending = hi } }
        }
        val a = shown ?: return
        val k = tint()
        if (k != lastTint) {
            lastTint = k
            val rm = engine.renderableManager
            for (e in a.entities) {
                val ri = rm.getInstance(e); if (ri == 0) continue
                for (i in 0 until rm.getPrimitiveCount(ri)) {
                    rm.getMaterialInstanceAt(ri, i).setParameter("baseColorFactor", com.google.android.filament.Colors.RgbaType.LINEAR, k, k, k, 1f)
                }
            }
        }
        val (vLat, vLon) = orientation()
        Matrix.setRotateM(ry, 0, -vLon, 0f, 1f, 0f)
        Matrix.setRotateM(rx, 0, vLat, 1f, 0f, 0f)
        Matrix.multiplyMM(model, 0, rx, 0, ry, 0)
        val tm = engine.transformManager
        tm.setTransform(tm.getInstance(a.root), model)

        if (paused || !uiHelper.isReadyToRender) return
        val sc = swapChain ?: return
        if (renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
            if (!firstFrameSent) { firstFrameSent = true; onFirstFrame() }
            if (++healthyFrames == 45) FilamentSupport.disarm(context)
        }
    }

    fun destroy() {
        if (destroyed) return
        stop()
        destroyed = true
        runCatching {
            uiHelper.detach()
            for (a in listOfNotNull(shown, pending)) { scene.removeEntities(a.entities); assetLoader.destroyAsset(a) }
            resourceLoader.asyncCancelLoad()
            resourceLoader.destroy()
            materialProvider.destroyMaterials()
            materialProvider.destroy()
            assetLoader.destroy()
            engine.destroyEntity(sun)
            engine.destroyIndirectLight(sky)
            engine.destroyRenderer(renderer)
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
            EntityManager.get().destroy(sun)
            engine.destroy()
        }
        if (healthyFrames in 1..44) FilamentSupport.disarm(context)
    }
}
