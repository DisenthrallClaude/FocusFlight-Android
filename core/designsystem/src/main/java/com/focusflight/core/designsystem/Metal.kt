package com.focusflight.core.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** Finish of a brushed metal control. */
enum class MetalFinish { Silver, Graphite }

/**
 * Spun / brushed metal: concentric anisotropic highlights (sweep gradient lobes), micro concentric
 * brush lines, bevelled rim with a lit top edge and a shadowed bottom edge.
 * [sheenAngle] rotates the anisotropic highlight (degrees) — animate it for a light sweep.
 * Works for circles and stadiums (corner = height/2).
 */
fun Modifier.brushedMetal(
    finish: MetalFinish,
    sheenAngle: () -> Float = { 0f },
    pressed: () -> Float = { 0f },
): Modifier = drawWithCache {
    val w = size.width; val h = size.height
    val cr = CornerRadius(h / 2f)
    val brushLines: ImageBitmap = BrushLines.get(min(512, (maxOf(w, h)).toInt().coerceAtLeast(64)))
    val (c0, c1, c2, c3) = when (finish) {
        MetalFinish.Silver -> listOf(Color(0xFFF2F2F4), Color(0xFFB9BABD), Color(0xFF8C8D90), Color(0xFFDADBDE))
        MetalFinish.Graphite -> listOf(Color(0xFF4A4A4D), Color(0xFF27272A), Color(0xFF17171A), Color(0xFF3A3A3D))
    }
    val vignette = Brush.radialGradient(
        0f to Color.Transparent, 0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = if (finish == MetalFinish.Silver) 0.22f else 0.35f),
        center = Offset(w / 2, h / 2), radius = maxOf(w, h) / 2f,
    )
    val topLight = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (finish == MetalFinish.Silver) 0.35f else 0.10f),
        0.5f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.25f),
    )
    val rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (finish == MetalFinish.Silver) 0.95f else 0.28f),
        0.5f to Color.White.copy(alpha = 0.06f),
        1f to Color.Black.copy(alpha = 0.55f),
    )
    val rimW = 1.2.dp.toPx()
    onDrawBehind {
        val p = pressed()
        // body with anisotropic lobes (rotated for the light sweep)
        clipStadium(w, h) {
            rotate(sheenAngle(), Offset(w / 2, h / 2)) {
                val d = maxOf(w, h) * 1.5f
                translate((w - d) / 2, (h - d) / 2) {
                    drawRect(Brush.sweepGradient(
                        0.00f to c0, 0.08f to c1, 0.20f to c2, 0.30f to c1, 0.42f to c3,
                        0.50f to c0, 0.58f to c1, 0.70f to c2, 0.80f to c1, 0.92f to c3, 1.00f to c0,
                        center = Offset(d / 2, d / 2),
                    ), size = Size(d, d))
                }
            }
            // concentric micro brush lines
            val s = maxOf(w, h)
            translate((w - s) / 2, (h - s) / 2) {
                drawImage(brushLines, dstSize = androidx.compose.ui.unit.IntSize(s.toInt(), s.toInt()),
                    alpha = if (finish == MetalFinish.Silver) 0.5f else 0.35f, blendMode = BlendMode.Overlay)
            }
            drawRect(topLight)
            drawRect(vignette)
            if (p > 0f) drawRect(Color.Black.copy(alpha = 0.18f * p))
        }
        drawRoundRect(rim, topLeft = Offset(rimW / 2, rimW / 2), size = Size(w - rimW, h - rimW),
            cornerRadius = CornerRadius(cr.x - rimW / 2), style = Stroke(rimW))
    }
}

private inline fun DrawScope.clipStadium(w: Float, h: Float, block: DrawScope.() -> Unit) {
    val path = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(h / 2f)))
    }
    drawContext.canvas.save()
    drawContext.canvas.clipPath(path)
    block()
    drawContext.canvas.restore()
}

/** Pre-rendered concentric brush-line texture (spun metal). */
internal object BrushLines {
    private val cache = HashMap<Int, ImageBitmap>()
    fun get(size: Int): ImageBitmap = cache.getOrPut(size) {
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        val rnd = kotlin.random.Random(9)
        val cx = size / 2f
        var r = 0.6f
        while (r < size * 0.72f) {
            val v = 128 + rnd.nextInt(-90, 90)
            p.color = android.graphics.Color.argb(rnd.nextInt(30, 110), v, v, v)
            c.drawCircle(cx, cx, r, p)
            r += 0.6f + rnd.nextFloat() * 0.9f
        }
        bmp.asImageBitmap()
    }
}

/** Fine linear brushing (horizontal), used by the brushed-titanium pass cards. */
object LinearBrush {
    private var cached: ImageBitmap? = null
    fun get(): ImageBitmap = cached ?: run {
        val w = 512; val h = 256
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
        val rnd = kotlin.random.Random(17)
        var y = 0f
        while (y < h) {
            val v = 128 + rnd.nextInt(-110, 110)
            p.color = android.graphics.Color.argb(rnd.nextInt(25, 120), v, v, v)
            p.strokeWidth = 0.35f + rnd.nextFloat() * 0.8f
            val x0 = rnd.nextFloat() * w * 0.3f - w * 0.1f; val x1 = w * (0.6f + rnd.nextFloat() * 0.6f)
            c.drawLine(x0, y, x1, y + rnd.nextFloat() * 0.6f - 0.3f, p)
            if (rnd.nextFloat() < 0.6f) c.drawLine(x1 + 4f, y, w + 10f, y, p)
            y += 0.5f + rnd.nextFloat() * 0.9f
        }
        bmp.asImageBitmap().also { cached = it }
    }
}

/**
 * Light-reactive brushed metal on a card: linear brushing, an anisotropic highlight band that slides
 * and turns with the device tilt, a second softer glint, an engraved guilloche rosette pattern and a
 * rim light that follows the light direction. Call inside the card's clip.
 * [tilt] −1…1 per axis (see rememberTilt).
 */
fun DrawScope.drawBrushedTitanium(tilt: Offset, u: Float, strength: Float = 1f) {
    val w = size.width; val h = size.height
    val lines = LinearBrush.get()
    drawImage(lines, srcOffset = androidx.compose.ui.unit.IntOffset.Zero, srcSize = androidx.compose.ui.unit.IntSize(lines.width, lines.height),
        dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()), alpha = 0.32f * strength, blendMode = BlendMode.Overlay)
    // engraved guilloche: interleaved sine ribbons, each a dark groove with a lit lip
    val rows = 16
    for (i in 0 until rows) {
        val path = androidx.compose.ui.graphics.Path()
        val base = h * (0.18f + 0.64f * i / rows)
        var x = 0f
        path.moveTo(0f, base)
        while (x <= w) {
            val yy = base + kotlin.math.sin(x / (22f * u) + i * 0.55f).toFloat() * 7f * u + kotlin.math.sin(x / (61f * u) - i * 0.3f).toFloat() * 4f * u
            path.lineTo(x, yy); x += 3f * u
        }
        translate(0f, 0.55f * u) { drawPath(path, Color.White.copy(alpha = 0.028f * strength), style = Stroke(0.6f * u)) }
        drawPath(path, Color.Black.copy(alpha = 0.16f * strength), style = Stroke(0.6f * u))
    }
    // anisotropic highlight: a band perpendicular to the brushing, moved by roll, its spread by pitch
    val cx = w * (0.5f + 0.62f * tilt.x)
    val spread = w * (0.2f + 0.08f * tilt.y)
    val tiltY = h * 0.35f * tilt.y
    drawRect(Brush.linearGradient(
        0f to Color.Transparent, 0.42f to Color.White.copy(alpha = 0.05f * strength), 0.5f to Color.White.copy(alpha = 0.16f * strength),
        0.58f to Color.White.copy(alpha = 0.05f * strength), 1f to Color.Transparent,
        start = Offset(cx - spread, -tiltY), end = Offset(cx + spread, h + tiltY)), blendMode = BlendMode.Screen)
    // second, broader glint mirrored
    val cx2 = w * (0.5f - 0.9f * tilt.x) + w * 0.35f
    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.07f * strength), Color.Transparent), Offset(cx2, h * (0.2f - 0.3f * tilt.y)), w * 0.55f), blendMode = BlendMode.Screen)
    // rim light on the edge facing the light
    val lx = -tilt.x; val ly = -0.6f - tilt.y * 0.4f
    drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.22f * strength), Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.25f * strength)),
        start = Offset(w / 2 + lx * w / 2, h / 2 + ly * h / 2), end = Offset(w / 2 - lx * w / 2, h / 2 - ly * h / 2)), style = Stroke(1.4f * u))
}
