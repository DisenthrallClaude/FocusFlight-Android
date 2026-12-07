package com.focusflight.core.designsystem

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.util.Log
import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** Visual quality tier. Every heavy effect asks [FFPerf.tier] and degrades on its own. */
enum class Tier { High, Medium, Low }

/** What the device check measured (Settings → Device check). */
data class DeviceReport(
    val gpu: String = "",
    val glVersion: String = "",
    val ramMb: Long = 0,
    val lowRam: Boolean = false,
    val cores: Int = 0,
    val maxGhz: Float = 0f,
    val sdk: Int = Build.VERSION.SDK_INT,
    val agsl: Boolean = false,
    val software: Boolean = false,
    val fps: Float = 0f,
    val jankPct: Float = 0f,
    val score: Int = 0,
    val tier: Tier = Tier.Medium,
    val reasons: List<String> = emptyList(),
)

/**
 * Round 4 device performance tiers. On first launch (per app version) a background thread probes the GPU with a
 * throw-away EGL context, reads RAM / CPU / Android version / AGSL, and the activity runs a short Choreographer
 * frame-rate test over the first ~90 frames. Score → High / Medium / Low; a manual choice in Settings overrides.
 *
 * Scoring: RAM ≥8 GB +2, ≥4 GB +1 · CPU ≥8 cores & ≥2.4 GHz +2, ≥2.0 GHz +1 · GPU high-end +2, mid +1 ·
 * AGSL +1 · fps ≥55 +1. ≥6 High, ≥3 Medium, else Low. Software GL / emulator / low-RAM / <3 GB / fps <25 → Low;
 * fps <40 or no AGSL → at most Medium.
 */
object FFPerf {
    private const val TAG = "FFPerf"
    private const val PREF = "ff_perf"

    var report by mutableStateOf(DeviceReport()); private set
    /** null = automatic. */
    var override by mutableStateOf<Tier?>(null)
    /** Debug / CI only (`--es tier Low`): beats both the device check and the Settings choice. */
    @Volatile var forced: Tier? = null
    val tier: Tier get() = forced ?: override ?: report.tier
    val detected: Boolean get() = report.gpu.isNotEmpty()

    // ---- per-effect decisions (read inside composition / draw) ----
    val moonShader: Boolean get() = tier != Tier.Low && report.agsl
    val moonHalfRes: Boolean get() = tier == Tier.Medium
    val glassShader: Boolean get() = tier != Tier.Low && report.agsl
    val glassLens: Boolean get() = tier == Tier.High
    val windowShader: Boolean get() = tier != Tier.Low && report.agsl
    val globeShader: Boolean get() = tier != Tier.Low
    /** Camera updates per second on P11. */
    val mapHz: Int get() = when (tier) { Tier.High -> 30; Tier.Medium -> 15; Tier.Low -> 8 }
    val cloudShadows: Boolean get() = tier == Tier.High
    val contrails: Boolean get() = tier != Tier.Low
    val stickerCount: Int get() = when (tier) { Tier.High -> 40; Tier.Medium -> 20; Tier.Low -> 12 }

    fun effects(): List<Pair<String, String>> {
        val t = tier
        fun st(on: Boolean, simplified: Boolean = false) = if (!on) "off" else if (simplified) "simplified" else "full"
        return listOf(
            "Launch moon" to (if (!moonShader) "static" else st(true, moonHalfRes)),
            "Liquid glass" to (if (!glassShader) "simplified" else st(true, !glassLens)),
            "Globe" to (if (report.agsl) "full" else "simplified"),
            "3D aircraft & city" to (if (t == Tier.Low) "simplified" else "full"),
            "Cabin window clouds" to (if (!windowShader) "static" else st(true, t == Tier.Medium)),
            "Map camera" to "${mapHz} Hz",
            "Cloud shadows" to st(cloudShadows),
            "Contrails & nav lights" to st(contrails),
        )
    }

    /** Loads the cached result or probes in the background (GPU / RAM / CPU / AGSL). */
    fun init(context: Context) {
        val app = context.applicationContext
        val sp = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val ver = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        if (sp.getLong("ver", -1) == ver && sp.contains("gpu")) {
            report = score(DeviceReport(
                gpu = sp.getString("gpu", "") ?: "", glVersion = sp.getString("gl", "") ?: "",
                ramMb = sp.getLong("ram", 0), lowRam = sp.getBoolean("lowRam", false), cores = sp.getInt("cores", 0),
                maxGhz = sp.getFloat("ghz", 0f), agsl = sp.getBoolean("agsl", false), software = sp.getBoolean("sw", false),
                fps = sp.getFloat("fps", 0f), jankPct = sp.getFloat("jank", 0f),
            ))
            return
        }
        // a provisional tier right away from RAM / CPU / SDK, refined when the GPU probe returns
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val base = DeviceReport(
            gpu = "", ramMb = mi.totalMem / (1024 * 1024), lowRam = am.isLowRamDevice,
            cores = Runtime.getRuntime().availableProcessors(), maxGhz = maxCpuGhz(), agsl = agslWorks(),
        )
        report = score(base.copy(gpu = ""))
        Thread {
            val (r, v) = probeGl()
            val sw = listOf("swiftshader", "llvmpipe", "softpipe", "android emulator").any { "$r $v".contains(it, true) } || isEmulator()
            val rep = score(base.copy(gpu = r, glVersion = v, software = sw))
            report = rep
            save(sp, ver, rep)
            Log.i(TAG, "device check: $rep")
        }.apply { isDaemon = true; name = "ff-perf-probe" }.start()
    }

    /** Frame-rate test: counts ~90 frames on the UI thread after launch; demotes the tier when the device is slow. */
    fun runFrameTest(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (sp.getFloat("fps", 0f) > 0f) return
        val ch = Choreographer.getInstance()
        val stamps = ArrayList<Long>(96)
        ch.postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(t: Long) {
                stamps += t
                if (stamps.size < 90) { ch.postFrameCallback(this); return }
                val dts = stamps.zipWithNext { a, b -> (b - a) / 1e6 }.drop(10) // skip the first frames (startup)
                if (dts.isEmpty()) return
                val avg = dts.average()
                val fps = (1000.0 / avg).toFloat().coerceAtMost(144f)
                val jank = dts.count { it > 25.0 } * 100f / dts.size
                val rep = score(report.copy(fps = fps, jankPct = jank))
                report = rep
                val ver = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
                if (rep.gpu.isNotEmpty()) save(sp, ver, rep) else sp.edit().putFloat("fps", fps).putFloat("jank", jank).apply()
                Log.i(TAG, "frame test: ${"%.1f".format(fps)} fps, jank ${"%.0f".format(jank)}% → ${rep.tier}")
            }
        })
    }

    private fun save(sp: android.content.SharedPreferences, ver: Long, r: DeviceReport) {
        val e = sp.edit()
        e.putLong("ver", ver); e.putString("gpu", r.gpu); e.putString("gl", r.glVersion); e.putLong("ram", r.ramMb)
        e.putBoolean("lowRam", r.lowRam); e.putInt("cores", r.cores); e.putFloat("ghz", r.maxGhz); e.putBoolean("agsl", r.agsl); e.putBoolean("sw", r.software)
        val fps = if (r.fps > 0f) r.fps else sp.getFloat("fps", 0f)
        val jank = if (r.fps > 0f) r.jankPct else sp.getFloat("jank", 0f)
        if (fps > 0f) { e.putFloat("fps", fps); e.putFloat("jank", jank) }
        e.apply()
    }

    internal fun score(r0: DeviceReport): DeviceReport {
        val r = r0
        val why = ArrayList<String>()
        var s = 0
        when { r.ramMb >= 7600 -> { s += 2; why += "RAM ≥8G +2" }; r.ramMb >= 3700 -> { s += 1; why += "RAM ≥4G +1" } }
        when { r.cores >= 8 && r.maxGhz >= 2.4f -> { s += 2; why += "CPU ${r.cores}×${"%.1f".format(r.maxGhz)}GHz +2" }; r.maxGhz >= 2.0f -> { s += 1; why += "CPU ≥2.0GHz +1" } }
        val g = gpuClass(r.gpu)
        if (g > 0) { s += g; why += "GPU +$g" }
        if (r.agsl) { s += 1; why += "AGSL +1" }
        if (r.fps >= 55f) { s += 1; why += "fps ${r.fps.toInt()} +1" }
        var t = when { s >= 6 -> Tier.High; s >= 3 -> Tier.Medium; else -> Tier.Low }
        if (r.software) { t = Tier.Low; why += "software GL → Low" }
        if (r.lowRam || (r.ramMb in 1..2999)) { t = Tier.Low; why += "low RAM → Low" }
        if (r.fps in 0.1f..24.9f) { t = Tier.Low; why += "fps <25 → Low" }
        if (t == Tier.High && (r.fps in 0.1f..39.9f || !r.agsl)) { t = Tier.Medium; why += "fps <40 / no AGSL → ≤Medium" }
        return r.copy(score = s, tier = t, reasons = why)
    }

    /** 2 = high-end, 1 = mid, 0 = entry / unknown. */
    private fun gpuClass(gpu: String): Int {
        val g = gpu.lowercase()
        Regex("adreno.*?(\\d{3})").find(g)?.groupValues?.get(1)?.toIntOrNull()?.let { n ->
            return when { n >= 640 || (n in 700..799) -> 2; n >= 610 -> 1; n >= 530 -> 1; else -> 0 }
        }
        if ("immortalis" in g || "xclipse" in g) return 2
        Regex("mali-g(\\d+)").find(g)?.groupValues?.get(1)?.toIntOrNull()?.let { n ->
            return when { n >= 610 || n in 76..99 -> 2; n in 57..75 || n in 310..609 -> 1; else -> 0 }
        }
        if ("powervr" in g || "maleoon" in g) return 1
        return 0
    }

    private fun maxCpuGhz(): Float = runCatching {
        (0 until Runtime.getRuntime().availableProcessors()).maxOf { i ->
            File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").takeIf { it.canRead() }?.readText()?.trim()?.toLongOrNull() ?: 0L
        } / 1_000_000f
    }.getOrDefault(0f).let { if (it < 0.3f || it > 6f) 0f else it }   // emulators report nonsense (e.g. "2" kHz) → unknown

    private fun agslWorks(): Boolean = Build.VERSION.SDK_INT >= 33 && runCatching {
        android.graphics.RuntimeShader("half4 main(float2 p) { return half4(1.0); }"); true
    }.getOrDefault(false)

    private fun isEmulator(): Boolean {
        val b = Build.HARDWARE + "|" + Build.PRODUCT + "|" + Build.FINGERPRINT
        return listOf("ranchu", "goldfish", "sdk_gphone", "emulator").any { b.contains(it, ignoreCase = true) }
    }

    private fun probeGl(): Pair<String, String> = runCatching {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return "egl init failed" to ""
        val attrs = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, attrs, 0, configs, 0, 1, n, 0) || n[0] == 0) return "no EGL config" to ""
        val ctx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surf = EGL14.eglCreatePbufferSurface(dpy, configs[0], intArrayOf(EGL14.EGL_WIDTH, 4, EGL14.EGL_HEIGHT, 4, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
        val r = GLES20.glGetString(GLES20.GL_RENDERER) ?: "?"
        val v = GLES20.glGetString(GLES20.GL_VERSION) ?: "?"
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, surf); EGL14.eglDestroyContext(dpy, ctx)
        r to v
    }.getOrElse { "probe failed" to "" }
}
