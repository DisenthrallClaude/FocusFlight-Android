package com.focusflight.feature.focus.three

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.util.Log

/**
 * Decides whether Filament may run on this device, so a broken GPU driver never takes the app down.
 *
 * Filament aborts natively (SIGABRT on its render thread) when a driver rejects one of its shaders —
 * that cannot be caught from Kotlin. So we:
 *  1. probe the GL driver up-front with a throw-away EGL context (renderer string, ES version) and refuse
 *     known-bad software rasterisers (SwiftShader / llvmpipe / ES < 3.0);
 *  2. keep a crash sentinel: it is armed before the engine is created and disarmed after N healthy frames.
 *     If the process dies in between, the next launch finds it armed and stays on the CPU fallback.
 * The decision is cached per app version. `force` (debug intent extra) bypasses 1 but not 2.
 */
object FilamentSupport {
    private const val TAG = "FilamentSupport"
    private const val PREF = "ff_gpu"

    @Volatile var available: Boolean? = null; private set
    @Volatile var reason: String = ""; private set
    @Volatile var renderer: String = ""; private set
    @Volatile var force: Boolean = false
    @Volatile var disabledForTests: Boolean = false

    fun check(context: Context): Boolean {
        if (disabledForTests) return false
        available?.let { return it }
        synchronized(this) {
            available?.let { return it }
            val sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val ver = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
            if (sp.getLong("ver", -1) != ver) sp.edit().clear().putLong("ver", ver).apply()
            if (sp.getBoolean("crashed", false)) {
                reason = "previous Filament start did not survive"; available = false; return false
            }
            if (sp.getBoolean("pending", false)) {
                // armed sentinel left over from a launch that died while starting Filament
                sp.edit().putBoolean("crashed", true).putBoolean("pending", false).apply()
                reason = "crash sentinel tripped"; available = false; return false
            }
            val probe = probeGl()
            renderer = probe.first
            val ok = force || probe.second
            reason = if (ok) "ok (${probe.first})" else "unsupported GPU: ${probe.first}"
            Log.i(TAG, "Filament available=$ok — $reason")
            available = ok
            return ok
        }
    }

    fun arm(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("pending", true).commit()
    }

    fun disarm(context: Context) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("pending", false).putBoolean("healthy", true).apply()
    }

    /** A Kotlin-visible failure (exception while creating the engine / loading assets). */
    fun fail(context: Context, t: Throwable) {
        Log.e(TAG, "Filament failed, falling back", t)
        reason = "exception: ${t.message}"
        available = false
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("pending", false).putBoolean("crashed", true).apply()
    }

    private fun probeGl(): Pair<String, Boolean> = runCatching {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return "egl init failed" to false
        val attrs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, attrs, 0, configs, 0, 1, n, 0) || n[0] == 0) return "no ES3 config" to false
        val ctx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        val surf = EGL14.eglCreatePbufferSurface(dpy, configs[0], intArrayOf(EGL14.EGL_WIDTH, 4, EGL14.EGL_HEIGHT, 4, EGL14.EGL_NONE), 0)
        EGL14.eglMakeCurrent(dpy, surf, surf, ctx)
        val r = GLES20.glGetString(GLES20.GL_RENDERER) ?: "?"
        val v = GLES20.glGetString(GLES20.GL_VERSION) ?: "?"
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(dpy, surf)
        EGL14.eglDestroyContext(dpy, ctx)
        val desc = "$r | $v"
        val bad = listOf("swiftshader", "llvmpipe", "softpipe", "android emulator").any { desc.contains(it, ignoreCase = true) }
        val es3 = Regex("OpenGL ES (\\d+)\\.").find(v)?.groupValues?.get(1)?.toIntOrNull()?.let { it >= 3 } ?: false
        desc to (!bad && es3 && !isEmulatorBuild())
    }.getOrElse { "probe failed: ${it.message}" to false }

    private fun isEmulatorBuild(): Boolean {
        val b = Build.HARDWARE + "|" + Build.PRODUCT + "|" + Build.FINGERPRINT
        return listOf("ranchu", "goldfish", "sdk_gphone", "emulator").any { b.contains(it, ignoreCase = true) }
    }
}
