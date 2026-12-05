package com.focusflight.feature.flight.city

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import com.focusflight.feature.focus.globe.GlobeRenderer
import com.focusflight.feature.focus.three.FilamentSupport
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.Skybox
import com.google.android.filament.SwapChain
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.util.concurrent.Executors

/**
 * Real-time P10 city (GPU devices): the procedural layout built into a GLB at runtime ([CityGlb]),
 * lit by a low sun with soft cascaded shadows, SSAO for the street canyons, a gentle depth of field
 * focused on the destination runway, height fog over the sea and filmic tone mapping. The camera is
 * the same pinhole as the Cycles plate ([CityMeta.camera]) so the Compose overlay stays aligned.
 */
class CityRenderer(
    private val context: Context,
    private val textureView: TextureView,
    private val meta: CityMeta,
    private val camera: () -> CityCam,
    private val onReady: () -> Unit,
    private val onFailure: (Throwable) -> Unit,
) : Choreographer.FrameCallback {
    private val engine: Engine
    private val renderer: Renderer
    private val scene: Scene
    private val view: View
    private val camEntity: Int
    private val cam: Camera
    private val sun: Int
    private val sky: IndirectLight
    private val skybox: Skybox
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
        cam = engine.createCamera(camEntity)
        provider = UbershaderProvider(engine)
        loader = AssetLoader(engine, provider, EntityManager.get())
        resources = ResourceLoader(engine, true)
        view.scene = scene; view.camera = cam
        view.antiAliasing = View.AntiAliasing.NONE
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply { enabled = true; sampleCount = 4 }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = true; radius = 14f; intensity = 1.4f; power = 1.2f; quality = View.QualityLevel.HIGH }
        view.depthOfFieldOptions = view.depthOfFieldOptions.apply { enabled = true; cocScale = 2.2f; maxApertureDiameter = 0.02f }
        view.fogOptions = view.fogOptions.apply {
            enabled = true; distance = 6000f; density = 0.00009f; height = 0f; heightFalloff = 0.0016f
            color = floatArrayOf(0.17f, 0.18f, 0.2f)
        }
        view.bloomOptions = view.bloomOptions.apply { enabled = true; strength = 0.06f; levels = 6 }
        view.setShadowingEnabled(true)
        view.setShadowType(View.ShadowType.PCF)
        view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).saturation(0.12f).contrast(1.12f).build(engine)
        cam.setExposure(16f, 1f / 125f, 100f)
        cam.setFocusDistance(meta.focus.toFloat())
        sun = EntityManager.get().create()
        val s = meta.sun.norm()
        val dir = V3(-s.x, -s.y, -s.z).yUp()
        LightManager.Builder(LightManager.Type.SUN).color(1f, 0.985f, 0.965f).intensity(120_000f)
            .direction(dir[0], dir[1], dir[2]).sunAngularRadius(1.8f).castShadows(true)
            .shadowOptions(LightManager.ShadowOptions().apply {
                mapSize = 2048; shadowCascades = 3; shadowFar = 22_000f; stable = true; constantBias = 1.5f; normalBias = 1.2f
                shadowFarHint = 20_000f
            })
            .build(engine, sun)
        scene.addEntity(sun)
        val sh = FloatArray(27)
        // dim cool ambient: dark zenith, brighter horizon haze
        sh[0] = 0.9f; sh[1] = 0.93f; sh[2] = 1.0f
        sh[3] = -0.25f; sh[4] = -0.25f; sh[5] = -0.24f
        sky = IndirectLight.Builder().irradiance(3, sh).intensity(14_000f).build(engine)
        scene.indirectLight = sky
        skybox = Skybox.Builder().color(0.03f, 0.032f, 0.038f, 1f).build(engine)
        scene.skybox = skybox
        ui.isOpaque = true
        ui.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) = guard {
                swap?.let { engine.destroySwapChain(it) }; swap = engine.createSwapChain(surface, ui.swapChainFlags)
            }
            override fun onDetachedFromSurface() = guard { swap?.let { engine.destroySwapChain(it); engine.flushAndWait(); swap = null } }
            override fun onResized(width: Int, height: Int) = guard { vw = width; vh = height; view.viewport = Viewport(0, 0, width, height) }
        }
        ui.attachTo(textureView)
        io.execute {
            val glb = runCatching {
                val json = context.assets.open("cities/${meta.name}.json").bufferedReader().use { it.readText() }
                CityGlb.build(json)
            }
            main.post {
                if (destroyed) return@post
                guard {
                    val buf = glb.getOrThrow()
                    val a = loader.createAsset(buf) ?: error("city glb parse failed")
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
            val c = camera()
            val eye = c.eye.yUp(); val at = (c.eye + c.fwd * 1000.0).yUp(); val up = c.up.yUp()
            val aspect = vw.toDouble() / vh
            cam.setProjection(c.fovV, aspect, 20.0, 80_000.0, Camera.Fov.VERTICAL)
            cam.lookAt(eye[0].toDouble(), eye[1].toDouble(), eye[2].toDouble(), at[0].toDouble(), at[1].toDouble(), at[2].toDouble(), up[0].toDouble(), up[1].toDouble(), up[2].toDouble())
            if (!ui.isReadyToRender) return@guard
            val sc = swap ?: return@guard
            if (renderer.beginFrame(sc, frameTimeNanos)) {
                renderer.render(view); renderer.endFrame()
                frames++
                if (added && frames == 3) main.post { onReady() }
                if (frames == 45) FilamentSupport.disarm(context)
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
            engine.destroyEntity(sun)
            engine.destroyIndirectLight(sky); engine.destroySkybox(skybox)
            engine.destroyRenderer(renderer); engine.destroyView(view); engine.destroyScene(scene)
            engine.destroyCameraComponent(camEntity)
            EntityManager.get().destroy(camEntity); EntityManager.get().destroy(sun)
            engine.destroy()
        }
        if (frames in 1..44) FilamentSupport.disarm(context)
    }
}
