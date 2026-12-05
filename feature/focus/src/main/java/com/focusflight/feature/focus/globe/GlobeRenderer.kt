package com.focusflight.feature.focus.globe

import android.content.Context
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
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

/**
 * Filament PBR globe: unit sphere glTF with 4K monochrome albedo, tangent-space normal (coast bevel +
 * relief) and ORM maps (rough land / glossier ocean). Lit by a key directional light from upper-left
 * front plus a dim spherical-harmonics sky, filmic tone mapping, 4× MSAA + FXAA, light bloom.
 * Renders into a transparent TextureView so the Compose starfield shows through.
 */
class GlobeRenderer(
    private val context: Context,
    private val textureView: TextureView,
    private val orientation: () -> Pair<Float, Float>, // (viewLat, viewLon) in degrees
    private val onFirstFrame: () -> Unit = {},
) : Choreographer.FrameCallback {

    companion object {
        init {
            Filament.init()
            Gltfio.init()
        }
        // Photometric calibration (see tools/render_globe.py): exposure f/16 1/125 ISO100.
        const val SUN_LUX = 125_000f
        const val SKY_INTENSITY = 2_600f
        val LIGHT_DIR = floatArrayOf(0.38f, -0.46f, -0.80f)
    }

    private val engine: Engine = Engine.create()
    private val renderer: Renderer = engine.createRenderer()
    private val scene: Scene = engine.createScene()
    private val view: View = engine.createView()
    private val cameraEntity = EntityManager.get().create()
    private val camera: Camera = engine.createCamera(cameraEntity)
    private val sun = EntityManager.get().create()
    private val sky: IndirectLight
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val displayHelper = DisplayHelper(context)
    private var swapChain: SwapChain? = null
    private val choreographer = Choreographer.getInstance()

    private val materialProvider = UbershaderProvider(engine)
    private val assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
    private val resourceLoader = ResourceLoader(engine, true)
    private var asset: FilamentAsset? = null
    private var loaded = false
    private var firstFrameSent = false
    private var running = false
    var paused = false

    private val rx = FloatArray(16)
    private val ry = FloatArray(16)
    private val model = FloatArray(16)

    init {
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        // FXAA fails to compile on some GLES 3.0 drivers (SwiftShader); 4× MSAA alone is clean on a sphere.
        view.antiAliasing = View.AntiAliasing.NONE
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
            enabled = true; sampleCount = 4
        }
        view.bloomOptions = view.bloomOptions.apply {
            enabled = true; strength = 0.045f; levels = 7; threshold = true
        }
        view.colorGrading = ColorGrading.Builder()
            .toneMapper(ToneMapper.Filmic())
            .build(engine)
        if (isSoftwareEmulator()) {
            // SwiftShader's GLSL compiler rejects Filament's post-process shaders (fxaa/blit) and aborts
            // the render thread. On emulators render straight to the swap chain (no tone mapping/MSAA).
            view.setPostProcessingEnabled(false)
        }
        renderer.clearOptions = renderer.clearOptions.apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
        camera.setExposure(16f, 1f / 125f, 100f)

        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.985f, 0.965f)
            .intensity(SUN_LUX)
            .direction(LIGHT_DIR[0], LIGHT_DIR[1], LIGHT_DIR[2])
            .castShadows(false)
            .build(engine, sun)
        scene.addEntity(sun)

        // 3-band SH: neutral ambient, slightly brighter from above (cool "space" fill).
        val sh = FloatArray(27)
        sh[0] = 1.0f; sh[1] = 1.0f; sh[2] = 1.03f      // L00
        sh[3] = 0.22f; sh[4] = 0.22f; sh[5] = 0.24f    // L1-1 (y)
        sky = IndirectLight.Builder().irradiance(3, sh).intensity(SKY_INTENSITY).build(engine)
        scene.indirectLight = sky

        loadGlobe()

        uiHelper.isOpaque = false
        textureView.isOpaque = false
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface, uiHelper.swapChainFlags)
                textureView.display?.let { displayHelper.attach(renderer, it) }
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                view.viewport = Viewport(0, 0, width, height)
                val d = GlobeMath.cameraDistance(width.toFloat(), height.toFloat())
                camera.setProjection(GlobeMath.FOV_V_DEG, width.toDouble() / height, 0.05, d + 4.0, Camera.Fov.VERTICAL)
                camera.lookAt(0.0, 0.0, d, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
            }
        }
        uiHelper.attachTo(textureView)
    }

    private fun loadGlobe() {
        val bytes = context.assets.open("globe.glb").use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes)
        buffer.flip()
        val a = assetLoader.createAsset(buffer) ?: error("globe.glb failed to parse")
        asset = a
        // Texture decode happens on Filament's job system; we poll progress each frame.
        resourceLoader.asyncBeginLoad(a)
    }

    private fun isSoftwareEmulator(): Boolean {
        val b = android.os.Build.HARDWARE + "|" + android.os.Build.PRODUCT + "|" + android.os.Build.FINGERPRINT
        return listOf("ranchu", "goldfish", "sdk_gphone", "emulator", "generic").any { b.contains(it, ignoreCase = true) }
    }

    fun start() {
        if (running) return
        running = true
        choreographer.postFrameCallback(this)
    }

    fun stop() {
        running = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        choreographer.postFrameCallback(this)
        val a = asset ?: return
        if (!loaded) {
            resourceLoader.asyncUpdateLoad()
            if (resourceLoader.asyncGetLoadProgress() >= 1f) {
                loaded = true
                a.releaseSourceData()
                scene.addEntities(a.entities)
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
            if (loaded && !firstFrameSent) {
                firstFrameSent = true
                onFirstFrame()
            }
        }
    }

    fun destroy() {
        stop()
        uiHelper.detach()
        asset?.let {
            scene.removeEntities(it.entities)
            resourceLoader.asyncCancelLoad()
            assetLoader.destroyAsset(it)
        }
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
}
