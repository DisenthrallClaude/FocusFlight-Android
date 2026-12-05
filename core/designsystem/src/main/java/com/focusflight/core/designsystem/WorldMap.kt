package com.focusflight.core.designsystem

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.tan

/**
 * Projection of the pre-rendered world maps (img/world_*.png, see tools/make_maps.py):
 * x = (lon + 180) · SX,  y = EQUATOR − K · miller(lat), in design units relative to the image's
 * top-left. The image is 360° wide (lon 0 at its centre) and spans lat 84° … −58°.
 */
object WorldMap {
    const val SX = 0.948f
    const val K = 66.5f
    const val WIDTH = 341.28f
    const val HEIGHT = 209.28f
    const val EQUATOR = 133.1076f

    fun miller(lat: Double): Double = 1.25 * ln(tan(PI / 4 + 0.4 * Math.toRadians(lat.coerceIn(-89.0, 89.0))))

    /** Design-unit position inside the map image (lon wrapped into −180…180). */
    fun project(lat: Double, lon: Double): Offset {
        val l = ((lon + 540.0) % 360.0) - 180.0
        return Offset(((l + 180.0) * SX).toFloat(), (EQUATOR - K * miller(lat)).toFloat())
    }
}
