package com.focusflight.core.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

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

    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0Z"

    const val PLANE = "M21,16v-2l-8,-5V3.5c0,-0.83 -0.67,-1.5 -1.5,-1.5S10,2.67 10,3.5V9l-8,5v2l8,-2.5V19l-2,1.5V22l3.5,-1 3.5,1v-1.5L13,19v-5.5L21,16z"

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
        group(rotate = 90f, pivotX = 12f, pivotY = 12f, scaleX = 0.50f, scaleY = 0.50f) { fill(PLANE) }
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

    /** Material "flight_land" (Apache-2.0). */
    val Landing: ImageVector = icon("Landing") {
        fill("M2.5,19h19v2h-19v-2zM9.68,13.27l4.35,1.16 5.31,1.42c0.8,0.21 1.62,-0.26 1.84,-1.06 0.21,-0.8 -0.26,-1.62 -1.06,-1.84l-5.31,-1.42 -2.76,-9.02L10.12,2v8.28L5.15,8.95l-0.93,-2.32 -1.45,-0.39v5.17l1.6,0.43 5.31,1.43z")
    }

    /** Airliner seen from above, nose up. */
    val Plane: ImageVector = icon("Plane") { fill(PLANE) }

    /** Airliner pointing right (labels, chips). */
    val PlaneRight: ImageVector = icon("PlaneRight") { group(rotate = 90f, pivotX = 12f, pivotY = 12f) { fill(PLANE) } }

    /** Airliner pointing up-right (45°) as on the P5 airport chips. */
    val PlaneDiag: ImageVector = icon("PlaneDiag") { group(rotate = 45f, pivotX = 12f, pivotY = 12f, scaleX = 0.92f, scaleY = 0.92f) { fill(PLANE) } }

    val Back: ImageVector = icon("Back") { stroke("M14.6,5.2L8,12L14.6,18.8", 2.1f) }
    val ChevronDown: ImageVector = icon("ChevronDown") { stroke("M6.5,9.5L12,15L17.5,9.5", 2.1f) }
    val ChevronRight: ImageVector = icon("ChevronRight") { stroke("M9.5,6L15.5,12L9.5,18", 2f) }
    val Pencil: ImageVector = icon("Pencil") {
        stroke("M4.6,19.4L5.3,15.6L15.6,5.3A1.9,1.9 0 0 1 18.3,5.3L18.7,5.7A1.9,1.9 0 0 1 18.7,8.4L8.4,18.7Z", 1.55f)
        stroke("M14,7L17,10", 1.55f)
    }
    val Filter: ImageVector = icon("Filter") { stroke("M4.5,5.5H19.5L14,12.4V18.3L10,19.8V12.4Z", 1.55f) }
    val Sliders: ImageVector = icon("Sliders") {
        stroke("M3.8,7H13M17.4,7H20.2 M3.8,12H6.6M11,12H20.2 M3.8,17H11.8M16.2,17H20.2", 1.5f)
        stroke(circle(15.2f, 7f, 2.2f), 1.5f); stroke(circle(8.8f, 12f, 2.2f), 1.5f); stroke(circle(14f, 17f, 2.2f), 1.5f)
    }
    val Search: ImageVector = icon("Search") { stroke(circle(10.6f, 10.6f, 6.1f), 2f); stroke("M15.2,15.2L20,20", 2.1f) }
    val Shuffle: ImageVector = icon("Shuffle") {
        stroke("M4,6.5H7.2C11,6.5 12.8,17.5 16.8,17.5H20 M4,17.5H7.2C9,17.5 10.2,15.4 11.2,13.4 M13.2,10.2C14.2,8.2 15.3,6.5 16.8,6.5H20", 1.8f)
        stroke("M17.6,4L20.2,6.5L17.6,9 M17.6,15L20.2,17.5L17.6,20", 1.8f)
    }
    val Globe: ImageVector = icon("Globe") {
        stroke(circle(12f, 12f, 8.3f), 1.5f)
        stroke("M12,3.7C9.2,6.5 9.2,17.5 12,20.3C14.8,17.5 14.8,6.5 12,3.7Z", 1.3f)
        stroke("M4,9.3H20M4,14.7H20", 1.3f)
    }
    val ExternalLink: ImageVector = icon("ExternalLink") { stroke("M8,16L16.2,7.8 M9.8,7.6H16.4V14.2", 1.8f) }
    val Pause: ImageVector = icon("Pause") { fill("M7.2,5H10.4V19H7.2Z M13.6,5H16.8V19H13.6Z") }
    val Play: ImageVector = icon("Play") { fill("M8,5.2V18.8L19,12Z") }
    val Route: ImageVector = icon("Route") {
        stroke("M6.5,17.5C6.5,12.5 17.5,11.5 17.5,6.5", 1.9f)
        fill(circle(6.5f, 18.2f, 2.3f)); fill(circle(17.5f, 5.8f, 2.3f))
    }
    val North: ImageVector = icon("North") { fill("M12,3.2L18.6,20L12,16.4L5.4,20Z") }
    val MapLayers: ImageVector = icon("Map") {
        fill("M3,6.4L8.6,4.2V17.6L3,19.8Z M9.8,4.2L14.2,6.4V19.8L9.8,17.6Z M15.4,6.4L21,4.2V17.6L15.4,19.8Z")
    }
    val Fullscreen: ImageVector = icon("Fullscreen") {
        stroke("M4,9V4.5H8.5 M15.5,4.5H20V9 M20,15V19.5H15.5 M8.5,19.5H4V15", 1.9f)
        stroke("M9,13.2C10.4,14.8 13.6,14.8 15,13.2", 1.6f)
    }
    val Window: ImageVector = icon("Window") {
        stroke("M8.4,2.8H15.6A4.2,4.2 0 0 1 19.8,7V17A4.2,4.2 0 0 1 15.6,21.2H8.4A4.2,4.2 0 0 1 4.2,17V7A4.2,4.2 0 0 1 8.4,2.8Z", 1.6f)
        stroke("M9.2,6.2H14.8A2.2,2.2 0 0 1 17,8.4V15.6A2.2,2.2 0 0 1 14.8,17.8H9.2A2.2,2.2 0 0 1 7,15.6V8.4A2.2,2.2 0 0 1 9.2,6.2Z", 1.3f)
    }
    val Locate: ImageVector = icon("Locate") {
        stroke(circle(12f, 12f, 6.6f), 1.6f); fill(circle(12f, 12f, 2.1f))
        stroke("M12,2.6V5.4M12,18.6V21.4M2.6,12H5.4M18.6,12H21.4", 1.6f)
    }
    val Close: ImageVector = icon("Close") { stroke("M6.5,6.5L17.5,17.5M17.5,6.5L6.5,17.5", 2f) }
    val Plus: ImageVector = icon("Plus") { stroke("M12,5.5V18.5M5.5,12H18.5", 2f) }
    val Check: ImageVector = icon("Check") { stroke("M5.2,12.6L10,17.2L18.8,7.4", 2.2f) }
    val Trash: ImageVector = icon("Trash") { stroke("M4.8,7H19.2 M9.8,7V4.6H14.2V7 M6.8,7L7.8,20H16.2L17.2,7 M10.4,10.5V16.5M13.6,10.5V16.5", 1.6f) }
    val Clock: ImageVector = icon("Clock") { stroke(circle(12f, 12f, 8f), 1.7f); stroke("M12,7.5V12.3L15,14", 1.7f) }
    val Weather: ImageVector = icon("Weather") {
        stroke("M7.5,18.5H17A3.6,3.6 0 0 0 17,11.3A5,5 0 0 0 7.6,12.2A3.2,3.2 0 0 0 7.5,18.5Z", 1.6f)
    }
    val Gear: ImageVector = icon("Gear") { stroke(gearPath(12f, 12f, 8.6f, 6.6f, 8), 1.5f); stroke(circle(12f, 12f, 2.9f), 1.5f) }
    val Sparkle: ImageVector = icon("Sparkle") { fill("M12,2.5C12.8,8 16,11.2 21.5,12C16,12.8 12.8,16 12,21.5C11.2,16 8,12.8 2.5,12C8,11.2 11.2,8 12,2.5Z") }
    val Vibrate: ImageVector = icon("Vibrate") { stroke("M8.5,4.5H15.5V19.5H8.5Z M5,8.5V15.5 M19,8.5V15.5", 1.6f) }

    // scenario glyphs (P4 chips / P8 sheet)
    val Book: ImageVector = icon("Book") {
        stroke("M12,6.8C10.2,5.4 7.2,5 4,5.4V18.2C7.2,17.8 10.2,18.2 12,19.6C13.8,18.2 16.8,17.8 20,18.2V5.4C16.8,5 13.8,5.4 12,6.8Z M12,6.8V19.6", 1.5f)
    }
    val Run: ImageVector = icon("Run") {
        fill(circle(14.6f, 4.6f, 1.9f))
        stroke("M8.5,9.8L11.6,8L15,9.4L16.6,12.4L19,13 M11.6,8L10.3,13.2L13.4,15.6L12.4,20.4 M10.3,13.2L8.2,16.4L4.8,16.4", 1.7f)
    }
    val Laptop: ImageVector = icon("Laptop") { stroke("M5.5,6.2H18.5V15.2H5.5Z M3,18.2H21", 1.6f) }
    val Lotus: ImageVector = icon("Lotus") {
        stroke("M12,6C9.6,8.4 9.6,13.6 12,16C14.4,13.6 14.4,8.4 12,6Z M12,16C8.8,16 5.6,14.2 4,11.2C7,10.8 10,12.2 12,16Z M12,16C15.2,16 18.4,14.2 20,11.2C17,10.8 14,12.2 12,16Z M5.5,18.6H18.5", 1.4f)
    }
    val Brain: ImageVector = icon("Brain") {
        stroke(circle(12f, 12f, 7.6f), 1.5f); stroke(circle(12f, 12f, 4.2f), 1.3f); fill(circle(12f, 12f, 1.4f))
    }
    val Pen: ImageVector = icon("Pen") { stroke("M5,19L6.2,14.6L15.4,5.4L18.6,8.6L9.4,17.8Z M13.6,7.2L16.8,10.4 M5,19H19", 1.5f) }
    val Cap: ImageVector = icon("Cap") { stroke("M2.8,9.4L12,5L21.2,9.4L12,13.8Z M6.6,11.4V15.6C9.4,17.8 14.6,17.8 17.4,15.6V11.4 M21.2,9.4V14.2", 1.5f) }

    /** The airliner glyph as a Compose path in its 24×24 box. */
    fun planePath(): androidx.compose.ui.graphics.Path = androidx.compose.ui.graphics.vector.PathParser().parsePathString(PLANE).toPath()

    fun scenarioIcon(name: String): ImageVector = when {
        name.contains("读") || name.contains("Read", true) -> Book
        name.contains("锻") || name.contains("运动") || name.contains("Gym", true) || name.contains("Exerc", true) -> Run
        name.contains("工作") || name.contains("Work", true) -> Laptop
        name.contains("冥想") || name.contains("Medit", true) -> Lotus
        name.contains("学") || name.contains("Stud", true) -> Cap
        name.contains("创") || name.contains("写") || name.contains("Writ", true) -> Pen
        else -> Brain
    }

    private fun gearPath(cx: Float, cy: Float, ro: Float, ri: Float, teeth: Int): String {
        val sb = StringBuilder()
        val n = teeth * 4
        for (i in 0 until n) {
            val a = Math.toRadians(i * 360.0 / n - 90.0 + 360.0 / n / 2)
            val r = if ((i / 2) % 2 == 0) ro else ri
            val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
            sb.append(if (i == 0) "M" else "L").append(x).append(',').append(y).append(' ')
        }
        return sb.append("Z").toString()
    }
}
