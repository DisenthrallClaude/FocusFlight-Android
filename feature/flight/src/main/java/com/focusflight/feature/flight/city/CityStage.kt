package com.focusflight.feature.flight.city

import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import com.focusflight.core.designsystem.rememberAsset
import com.focusflight.feature.focus.three.FilamentSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Maps the city camera onto the screen. The plate (a Cycles frame at the layout's aspect) is drawn
 * "cover"-fitted; a camera push is a scale about the frame centre (the camera looks at its target),
 * which is also what the real-time path does by dollying, so overlay points agree in both modes.
 */
class CityFrame(val meta: CityMeta, val wPx: Float, val hPx: Float) {
    private val cover = maxOf(wPx / meta.width, hPx / meta.height)
    val dw = meta.width * cover; val dh = meta.height * cover
    val base = meta.camera(1f)
    /** Screen pixel of a layout-space point for a camera [push] (and a little drift). */
    fun toScreen(p: V3, push: Float, drift: Offset = Offset.Zero): Offset? {
        val n = base.project(p) ?: return null
        val x = (n.x - 0.5f) * push + 0.5f + drift.x
        val y = (n.y - 0.5f) * push + 0.5f + drift.y
        return Offset(wPx / 2 + (x - 0.5f) * dw, hPx / 2 + (y - 0.5f) * dh)
    }
}

/**
 * The P10 city: Filament in real time on capable GPUs, otherwise (CI emulator / SwiftShader / a
 * driver that failed the crash sentinel) the Cycles plate with the same camera push. A slow light
 * drift and a vignette keep the plate alive.
 */
@Composable
fun CityStage(meta: CityMeta, push: () -> Float, drift: () -> Offset, modifier: Modifier = Modifier, alpha: () -> Float = { 1f }) {
    val ctx = LocalContext.current
    val inspection = LocalInspectionMode.current
    var useFilament by remember { mutableStateOf<Boolean?>(if (inspection || FilamentSupport.disabledForTests || com.focusflight.core.designsystem.FFPerf.tier != com.focusflight.core.designsystem.Tier.High) false else FilamentSupport.available) }
    LaunchedEffect(Unit) { if (useFilament == null) useFilament = withContext(Dispatchers.IO) { FilamentSupport.check(ctx) } }
    var filamentReady by remember { mutableStateOf(false) }
    val plate = rememberAsset("cities/${meta.name}.jpg")
    val pushS by rememberUpdatedState(push); val driftS by rememberUpdatedState(drift)
    BoxWithConstraints(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val frame = remember(meta, w, h) { CityFrame(meta, w, h) }
        // plate (always drawn first: it also covers the GPU path while the mesh streams in)
        if (!filamentReady) Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(0xFF0B0C0E))
            val img = plate ?: return@Canvas
            val s = pushS(); val d = driftS()
            val dw = frame.dw * s; val dh = frame.dh * s
            val ox = w / 2 - dw / 2 + d.x * frame.dw; val oy = h / 2 - dh / 2 + d.y * frame.dh
            drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset(ox.toInt(), oy.toInt()), IntSize(dw.toInt(), dh.toInt()), filterQuality = FilterQuality.High)
        }
        if (useFilament == true) {
            var ref by remember { mutableStateOf<CityRenderer?>(null) }
            AndroidView(
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = if (filamentReady) 1f else 0f },
                factory = { c ->
                    TextureView(c).also { tv ->
                        try {
                            ref = CityRenderer(c, tv, meta, {
                                val s = pushS(); val d = driftS()
                                // dolly by the push, drift ≈ a tiny yaw / pitch of the look direction
                                val cam = meta.camera(s, yawDeg = -d.x * meta.fovV * meta.aspect)
                                cam
                            }, onReady = { filamentReady = true }) { t -> FilamentSupport.fail(c, t); useFilament = false; filamentReady = false }.also { it.start() }
                        } catch (t: Throwable) { FilamentSupport.fail(c, t); useFilament = false }
                    }
                },
                onRelease = { ref?.destroy(); ref = null },
            )
        }
        // vignette + top / bottom grade (matches the reference: darker edges, lifted centre)
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.45f)), Offset(w * 0.55f, h * 0.48f), maxOf(w, h) * 0.78f))
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.16f to Color.Transparent, 0.78f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f)))
        }
    }
}
