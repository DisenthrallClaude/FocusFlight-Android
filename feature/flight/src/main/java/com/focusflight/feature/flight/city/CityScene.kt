package com.focusflight.feature.flight.city

import android.content.Context
import androidx.compose.ui.geometry.Offset
import org.json.JSONObject
import kotlin.math.sqrt
import kotlin.math.tan

/** Simple 3-vector (metres, x east, y north, z up — the layout / Blender frame). */
data class V3(val x: Double, val y: Double, val z: Double) {
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun times(k: Double) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun norm(): V3 { val l = sqrt(this dot this); return if (l < 1e-12) this else this * (1.0 / l) }
    /** Blender Z-up → glTF / Filament Y-up. */
    fun yUp() = floatArrayOf(x.toFloat(), z.toFloat(), (-y).toFloat())
}

/**
 * Pinhole camera identical to the one in `ci/cities/layout.py` and the Blender build, so the Cycles
 * plate, the real-time Filament city and the Compose overlay (route arc, rings, destination tag) agree
 * to the pixel. [project] returns normalised frame coordinates (0…1, y down).
 */
class CityCam(val eye: V3, fwdIn: V3, val fovV: Double, val aspect: Double) {
    val fwd = fwdIn.norm()
    val right = (fwd cross V3(0.0, 0.0, 1.0)).norm()
    val up = right cross fwd
    private val tv = tan(Math.toRadians(fovV) / 2)
    private val th = tv * aspect
    fun project(p: V3): Offset? {
        val v = p - eye
        val zc = v dot fwd
        if (zc <= 1.0) return null
        return Offset((((v dot right) / (zc * th) + 1) / 2).toFloat(), ((1 - (v dot up) / (zc * tv)) / 2).toFloat())
    }
}

/** Everything the app needs about one rendered city (from `<name>_meta.json`). */
class CityMeta(
    val name: String,
    val eye: V3, val fwd: V3, val target: V3, val fovV: Double, val focus: Double,
    val route: List<V3>, val airport: V3, val sun: V3, val width: Int, val height: Int,
) {
    val aspect get() = width.toDouble() / height
    /** Camera dollied towards its target by [push] (1 = as rendered, 1.1 = 10 % closer). */
    fun camera(push: Float = 1f, yawDeg: Double = 0.0): CityCam {
        val dist = sqrt((eye - target) dot (eye - target)) / push
        val f = if (yawDeg == 0.0) fwd else {
            val a = Math.toRadians(yawDeg); val c = kotlin.math.cos(a); val s = kotlin.math.sin(a)
            V3(fwd.x * c - fwd.y * s, fwd.x * s + fwd.y * c, fwd.z)
        }.norm()
        return CityCam(target - f * dist, f, fovV, aspect)
    }
    fun routeAt(u: Float): V3 {
        val n = route.size - 1
        val x = (u.coerceIn(0f, 1f) * n).toDouble()
        val i = x.toInt().coerceAtMost(n - 1)
        val k = x - i
        return route[i] * (1 - k) + route[i + 1] * k
    }

    companion object {
        val NAMES = listOf("harbor", "isles", "delta", "bay")
        private val cache = HashMap<String, CityMeta>()

        fun load(ctx: Context, name: String): CityMeta? = cache[name] ?: runCatching {
            val o = JSONObject(ctx.assets.open("cities/${name}_meta.json").bufferedReader().use { it.readText() })
            fun v(a: org.json.JSONArray) = V3(a.getDouble(0), a.getDouble(1), if (a.length() > 2) a.getDouble(2) else 0.0)
            val cam = o.getJSONObject("cam")
            val r = o.getJSONArray("route3d")
            val res = o.getJSONArray("resolution")
            CityMeta(
                name, v(cam.getJSONArray("pos")), v(cam.getJSONArray("fwd")), v(cam.getJSONArray("target")), cam.getDouble("fov_v"),
                cam.optDouble("focus", 10_000.0), (0 until r.length()).map { v(r.getJSONArray(it)) },
                o.getJSONArray("airport").let { V3(it.getDouble(0), it.getDouble(1), 9.0) },
                o.optJSONArray("sun")?.let { v(it) } ?: V3(-0.6, 0.3, 0.4), res.getInt(0), res.getInt(1),
            )
        }.getOrNull()?.also { cache[name] = it }
    }
}
