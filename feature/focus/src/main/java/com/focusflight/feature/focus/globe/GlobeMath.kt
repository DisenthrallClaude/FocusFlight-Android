package com.focusflight.feature.focus.globe

import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Single source of truth for globe framing, shared by the Filament renderer and the Compose overlay
 * (marker, atmosphere) so both line up exactly. Also mirrored by tools/render_globe.py.
 *
 * Framing measured on board P1: silhouette radius ≈ 0.70 × screen width, centre at 52 % of height.
 */
object GlobeMath {
    const val FOV_V_DEG = 28.0
    const val RADIUS_FRAC_W = 0.70
    /** Globe centre as a fraction of the host height; the TextureView is offset to realise it. */
    const val CENTER_Y = 0.52f
    /** Home view sits 8° south of the city so the pin lands slightly above centre (as on P1). */
    const val PITCH_OFFSET = -8f

    private val tanHalf = tan(Math.toRadians(FOV_V_DEG / 2))

    /** Camera distance (sphere radius = 1) giving the wanted silhouette radius for a w×h viewport. */
    fun cameraDistance(w: Float, h: Float): Double {
        val rPx = RADIUS_FRAC_W * w
        val tanA = rPx / (h / 2.0) * tanHalf
        return 1.0 / sin(atan(tanA))
    }

    /** Exact on-screen silhouette radius in px. */
    fun silhouetteRadius(w: Float, h: Float): Float {
        val d = cameraDistance(w, h)
        val a = asin(1.0 / d)
        return (tan(a) / tanHalf * h / 2.0).toFloat()
    }

    class Projection(val x: Float, val y: Float, /** cos of angle to camera, >0 visible */ val facing: Float)

    /**
     * Project geographic (lat, lon) onto a w×h viewport whose optical centre is (w/2, cy) for a globe
     * oriented so that (viewLat, viewLon) faces the camera.
     */
    fun project(lat: Double, lon: Double, viewLat: Double, viewLon: Double, w: Float, h: Float, cy: Float): Projection {
        val la = Math.toRadians(lat); val lo = Math.toRadians(lon)
        var x = cos(la) * sin(lo); var y = sin(la); var z = cos(la) * cos(lo)
        // Ry(-viewLon)
        val b = Math.toRadians(-viewLon)
        val x1 = x * cos(b) + z * sin(b); val z1 = -x * sin(b) + z * cos(b)
        x = x1; z = z1
        // Rx(viewLat)
        val a = Math.toRadians(viewLat)
        val y2 = y * cos(a) - z * sin(a); val z2 = y * sin(a) + z * cos(a)
        y = y2; z = z2
        val d = cameraDistance(w, h)
        val ez = d - z
        val ndcY = (y / ez) / tanHalf
        val ndcX = (x / ez) / (tanHalf * (w / h))
        val toCam = doubleArrayOf(-x, -y, d - z)
        val len = sqrt(toCam[0] * toCam[0] + toCam[1] * toCam[1] + toCam[2] * toCam[2])
        val facing = (x * toCam[0] + y * toCam[1] + z * toCam[2]) / len
        return Projection(((ndcX * 0.5 + 0.5) * w).toFloat(), (cy - ndcY * h / 2.0).toFloat(), facing.toFloat())
    }

    /** Projects a point at radius [alt] (1 = surface); null when hidden behind the globe. */
    fun projectPoint(lat: Double, lon: Double, alt: Double, viewLat: Double, viewLon: Double, w: Float, h: Float, cy: Float): androidx.compose.ui.geometry.Offset? {
        val la = Math.toRadians(lat); val lo = Math.toRadians(lon)
        var x = alt * cos(la) * sin(lo); var y = alt * sin(la); var z = alt * cos(la) * cos(lo)
        val b = Math.toRadians(-viewLon)
        val x1 = x * cos(b) + z * sin(b); val z1 = -x * sin(b) + z * cos(b); x = x1; z = z1
        val a = Math.toRadians(viewLat)
        val y2 = y * cos(a) - z * sin(a); val z2 = y * sin(a) + z * cos(a); y = y2; z = z2
        val d = cameraDistance(w, h)
        // occlusion: the ray from the camera to the point must not pass through the unit sphere first
        val dx = x; val dy = y; val dz = z - d
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        val ux = dx / len; val uy = dy / len; val uz = dz / len
        val bb = d * uz // dot(o, u) with o = (0,0,d)
        val disc = bb * bb - (d * d - 1.0)
        if (disc > 0) { val t = -bb - sqrt(disc); if (t > 0 && t < len - 1e-4) return null }
        val ez = d - z
        val ndcY = (y / ez) / tanHalf
        val ndcX = (x / ez) / (tanHalf * (w / h))
        return androidx.compose.ui.geometry.Offset(((ndcX * 0.5 + 0.5) * w).toFloat(), (cy - ndcY * h / 2.0).toFloat())
    }
}
