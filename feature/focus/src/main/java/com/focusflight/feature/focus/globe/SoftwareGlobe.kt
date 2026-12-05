package com.focusflight.feature.focus.globe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.focusflight.core.designsystem.AssetImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Equirectangular monochrome earth texture (luminance only). */
class EarthTexture(val w: Int, val h: Int, val lum: ByteArray) {
    companion object {
        @Volatile private var lo: EarthTexture? = null
        @Volatile private var hi: EarthTexture? = null
        fun cachedBest(): EarthTexture? = hi ?: lo

        fun load(context: Context, hiRes: Boolean): EarthTexture? {
            (if (hiRes) hi else lo)?.let { return it }
            val name = if (hiRes) "earth_hi.jpg" else "earth_lo.jpg"
            val bmp = runCatching { context.assets.open(name).use { BitmapFactory.decodeStream(it) } }.getOrNull() ?: return null
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            val l = ByteArray(px.size) { i -> val c = px[i]; (((c shr 16 and 255) * 3 + (c shr 8 and 255) * 4 + (c and 255)) shr 3).toByte() }
            val t = EarthTexture(bmp.width, bmp.height, l)
            bmp.recycle()
            if (hiRes) hi = t else lo = t
            return t
        }
    }
}

/**
 * CPU ray-cast globe — the fallback when Filament cannot run (software GL, broken drivers, tests).
 * Same framing, light direction and texture as the Filament renderer. A per-pixel lookup table
 * (sphere hit → latitude row, longitude offset, lambert + specular) is rebuilt only when the pitch or
 * viewport changes; spinning in longitude is then a cheap texture offset per pixel.
 */
class SoftwareGlobeRenderer {
    private var key = ""
    private var idx = IntArray(0)      // output pixel index
    private var rowBase = IntArray(0)  // texture row
    private var lonDeg = FloatArray(0) // longitude relative to view, degrees
    private var shade = FloatArray(0)
    private var spec = FloatArray(0)
    private var cover = FloatArray(0)
    private var count = 0
    private var lutTexH = 0

    private val lightTo = floatArrayOf(-0.38f, 0.46f, 0.80f).let { val l = sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2]); floatArrayOf(it[0] / l, it[1] / l, it[2] / l) }

    /**
     * @param camDist camera distance in sphere radii; 0 = orthographic.
     * @param tex texture to sample; [out] receives ARGB (transparent outside the disc).
     */
    @Synchronized
    fun render(
        out: IntArray, w: Int, h: Int, cx: Float, cy: Float, radius: Float, camDist: Double,
        viewLat: Float, viewLon: Float, tex: EarthTexture, brightness: Float = 1f,
    ) {
        // pitch quantised to 1° so the intro sweep rebuilds the lookup table rarely (each rebuild is a full ray cast)
        val q = Math.round(viewLat) * 2
        val k = "$w|$h|$cx|$cy|$radius|$camDist|$q|${tex.h}|${tex.w}"
        if (k != key) { buildLut(w, h, cx, cy, radius, camDist, q / 2f, tex); key = k }
        java.util.Arrays.fill(out, 0)
        val tw = tex.w
        val lum = tex.lum
        val off = viewLon
        val scale = tw / 360f
        val outSize = out.size; val lumSize = lum.size
        for (n in 0 until count) {
            val o = idx[n]
            if (o >= outSize) continue
            var lon = lonDeg[n] + off + 180f
            lon %= 360f; if (lon < 0) lon += 360f
            val col = min(tw - 1, (lon * scale).toInt())
            val li = rowBase[n] + col
            val a = if (li < lumSize) lum[li].toInt() and 255 else 0
            val ocean = if (a < 70) 1f else 0f
            var v = (a * shade[n] + spec[n] * ocean * 255f) * brightness
            if (v > 255f) v = 255f
            val c = v.toInt()
            val al = (cover[n] * 255f).toInt()
            out[o] = (al shl 24) or (c shl 16) or (c shl 8) or c
        }
    }

    private fun buildLut(w: Int, h: Int, cx: Float, cy: Float, radius: Float, camDist: Double, viewLat: Float, tex: EarthTexture) {
        val x0 = max(0, (cx - radius - 1).toInt()); val x1 = min(w - 1, (cx + radius + 1).toInt())
        val y0 = max(0, (cy - radius - 1).toInt()); val y1 = min(h - 1, (cy + radius + 1).toInt())
        val cap = max(0, (x1 - x0 + 1)) * max(0, (y1 - y0 + 1))
        if (idx.size < cap) { idx = IntArray(cap); rowBase = IntArray(cap); lonDeg = FloatArray(cap); shade = FloatArray(cap); spec = FloatArray(cap); cover = FloatArray(cap) }
        val a = Math.toRadians(viewLat.toDouble())
        val ca = kotlin.math.cos(a); val sa = kotlin.math.sin(a)
        val tanA = if (camDist > 1.0) 1.0 / sqrt(camDist * camDist - 1.0) else 0.0
        val hx = lightTo[0]; val hy = lightTo[1]; val hz0 = lightTo[2] + 1f
        val hl = sqrt(hx * hx + hy * hy + hz0 * hz0)
        var n = 0
        for (y in y0..y1) for (x in x0..x1) {
            val u = (x + 0.5 - cx) / radius; val v = (y + 0.5 - cy) / radius
            val r2 = u * u + v * v
            if (r2 > 1.0 + 2.0 / radius) continue
            var px: Double; var py: Double; var pz: Double
            if (camDist > 1.0) {
                var dx = u * tanA; var dy = -v * tanA; var dz = -1.0
                val l = sqrt(dx * dx + dy * dy + 1.0); dx /= l; dy /= l; dz /= l
                val b = camDist * dz; val c = camDist * camDist - 1.0
                val disc = max(0.0, b * b - c)
                val t = -b - sqrt(disc)
                px = dx * t; py = dy * t; pz = camDist + dz * t
            } else {
                px = u; py = -v; pz = sqrt(max(0.0, 1.0 - r2))
            }
            val ln = sqrt(px * px + py * py + pz * pz); px /= ln; py /= ln; pz /= ln
            // object space: Ry(lon) · Rx(-lat) · P
            val oy = py * ca + pz * sa
            val oz = -py * sa + pz * ca
            val lat = Math.toDegrees(asin(oy.coerceIn(-1.0, 1.0)))
            val lonRel = Math.toDegrees(atan2(px, oz))
            val row = ((90.0 - lat) / 180.0 * tex.h).toInt().coerceIn(0, tex.h - 1)
            val nl = (px * lightTo[0] + py * lightTo[1] + pz * lightTo[2]).toFloat()
            val diff = max(0f, nl)
            val lin = 0.07f + 1.12f * diff
            val nh = ((px * hx + py * hy + pz * hz0) / hl).toFloat()
            idx[n] = y * w + x
            rowBase[n] = row * tex.w
            lonDeg[n] = lonRel.toFloat()
            shade[n] = (lin.pow(1f / 2.2f) / 255f * 255f).coerceAtMost(1.15f)
            spec[n] = if (nh > 0f) (nh.pow(48f) * 0.22f) else 0f
            cover[n] = ((1.0 - sqrt(r2)) * radius + 0.5).toFloat().coerceIn(0f, 1f)
            n++
        }
        count = n
        lutTexH = tex.h
    }
}

/**
 * Compose host for [SoftwareGlobeRenderer]. Renders at [resolution] of the layout size on a background
 * dispatcher, double-buffered, upscaled with bilinear filtering. Low-res texture first, then high-res.
 *
 * @param framing returns (centreX, centreY, radius) in layout px for a given (w, h).
 * @param camDist perspective camera distance in radii, 0 for orthographic.
 */
@Composable
fun SoftwareGlobe(
    orientation: () -> Pair<Float, Float>,
    modifier: Modifier = Modifier,
    framing: (Float, Float) -> Triple<Float, Float, Float>,
    camDist: (Float, Float) -> Double = { _, _ -> 0.0 },
    resolution: Float = 0.5f,
    brightness: () -> Float = { 1f },
    animate: Boolean = true,
    onFirstFrame: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var tex by remember { mutableStateOf(EarthTexture.cachedBest() ?: if (AssetImages.synchronous) EarthTexture.load(ctx, false) else null) }
    LaunchedEffect(Unit) {
        if (tex == null) tex = withContext(Dispatchers.IO) { EarthTexture.load(ctx, false) }
        if (!AssetImages.synchronous) {
            val hi = withContext(Dispatchers.IO) { EarthTexture.load(ctx, true) }
            if (hi != null) tex = hi
        }
    }
    val orient by rememberUpdatedState(orientation)
    val bright by rememberUpdatedState(brightness)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val lw = constraints.maxWidth.toFloat(); val lh = constraints.maxHeight.toFloat()
        val bw = max(1, (lw * resolution).toInt()); val bh = max(1, (lh * resolution).toInt())
        val renderer = remember { SoftwareGlobeRenderer() }
        val buffers = remember(bw, bh) { Array(2) { Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) } }
        val pixels = remember(bw, bh) { IntArray(bw * bh) }
        var front by remember(bw, bh) { mutableStateOf<ImageBitmap?>(null) }
        val t = tex
        fun draw(target: Bitmap) {
            val (vLat, vLon) = orient()
            val (cx, cy, r) = framing(lw, lh)
            synchronized(renderer) {
                renderer.render(pixels, bw, bh, cx * resolution, cy * resolution, r * resolution, camDist(lw, lh), vLat, vLon, t!!, bright())
                target.setPixels(pixels, 0, bw, 0, 0, bw, bh)
            }
        }
        if (t != null && AssetImages.synchronous && front == null) {
            draw(buffers[0]); front = buffers[0].asImageBitmap()
        }
        LaunchedEffect(t, bw, bh, animate) {
            if (t == null) return@LaunchedEffect
            var which = 0
            var first = true
            while (isActive) {
                val target = buffers[which]
                withContext(Dispatchers.Default) { draw(target) }
                front = target.asImageBitmap()
                which = 1 - which
                if (first) { first = false; onFirstFrame() }
                if (!animate) break
                withFrameNanos { }
                withFrameNanos { } // ~30 fps
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val f = front ?: return@Canvas
            drawImage(f, srcOffset = IntOffset.Zero, srcSize = IntSize(bw, bh), dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
        }
    }
}
