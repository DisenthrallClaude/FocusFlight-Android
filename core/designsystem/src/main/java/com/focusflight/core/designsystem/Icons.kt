package com.focusflight.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/** Hand-drawn glyphs matching the reference boards (24×24 viewport, tinted by the caller). */
object FFIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.stroke(d: String, w: Float) = addPath(
        pathData = addPathNodes(d), fill = null, stroke = SolidColor(Color.White),
        strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    )

    private fun ImageVector.Builder.fill(d: String, evenOdd: Boolean = false) = addPath(
        pathData = addPathNodes(d), fill = SolidColor(Color.White),
        pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
    )

    /** Air-traffic control tower — "Focus". */
    val Tower: ImageVector = icon("Tower") {
        fill("M11.1,1.6h1.8v3.1h-1.8z")
        stroke("M3.9,5.4H20.1L17.6,10.6H6.4Z", 1.9f)
        stroke("M12,5.6V10.4", 1.5f)
        stroke("M9.1,10.8V21.2M14.9,10.8V21.2", 1.9f)
        stroke("M9.2,15.8H14.8", 1.5f)
        stroke("M6.4,21.3H17.6", 1.9f)
    }

    /** Circular route with an aircraft — "Stats". */
    val Stats: ImageVector = icon("Stats") {
        stroke("M4.3,14.6A8.3,8.3 0 1 0 5.6,6.6", 1.8f)
        stroke("M2.6,12.6L4.3,14.8L6.6,13.4", 1.7f)
        group(rotate = 90f, pivotX = 12f, pivotY = 12f, scaleX = 0.50f, scaleY = 0.50f) {
            fill("M21,16v-2l-8,-5V3.5c0,-0.83 -0.67,-1.5 -1.5,-1.5S10,2.67 10,3.5V9l-8,5v2l8,-2.5V19l-2,1.5V22l3.5,-1 3.5,1v-1.5L13,19v-5.5L21,16z")
        }
    }

    /** Ticket tray — "Archive". */
    val Archive: ImageVector = icon("Archive") {
        fill(
            "M5.6,3.6H18.4A2.6,2.6 0 0 1 21,6.2V17.8A2.6,2.6 0 0 1 18.4,20.4H5.6A2.6,2.6 0 0 1 3,17.8V6.2A2.6,2.6 0 0 1 5.6,3.6Z" +
                "M6,6.6H18V7.9H6Z M6,9.4H18V10.7H6Z" +
                "M3,12.6H8.6C9.1,14.4 10.3,15.3 12,15.3C13.7,15.3 14.9,14.4 15.4,12.6H21V13.8H16.3C15.6,15.6 14.1,16.5 12,16.5C9.9,16.5 8.4,15.6 7.7,13.8H3Z",
            evenOdd = true,
        )
    }

    /** Material "flight_takeoff" (Apache-2.0). */
    val Takeoff: ImageVector = icon("Takeoff") {
        fill("M2.5,19h19v2h-19V19zM22.07,9.64c-0.21,-0.8 -1.04,-1.28 -1.84,-1.06L14.92,10l-6.9,-6.43 -1.93,0.51 4.14,7.17 -4.97,1.33 -1.97,-1.54 -1.45,0.39 2.59,4.49c0,0 7.12,-1.9 16.57,-4.43C21.81,11.26 22.28,10.44 22.07,9.64z")
    }

    @Suppress("unused") private val parser = PathParser()
}
