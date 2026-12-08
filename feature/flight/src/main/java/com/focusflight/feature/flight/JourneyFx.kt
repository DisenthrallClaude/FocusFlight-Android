package com.focusflight.feature.flight

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.PortholeView
import com.focusflight.core.data.Weather
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.components.topInset
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberAsset
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================ light & time of day

/** 0 = night, 1 = full day, with dawn / dusk ramps (local clock). */
internal fun daylight(now: Long): Float {
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f
    return (ss(5.2f, 7.4f, h) * (1f - ss(17.6f, 19.6f, h))).coerceIn(0f, 1f)
}
/** Golden-hour weight around sunrise / sunset. */
internal fun golden(now: Long): Float {
    val c = Calendar.getInstance().apply { timeInMillis = now }
    val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f
    return max(exp(-((h - 6.6f) / 0.9f).let { it * it }), exp(-((h - 18.3f) / 0.9f).let { it * it }))
}

/** Grades the live map by the hour: cool night blue, warm low sun at dawn and dusk. */
@Composable
internal fun DayNightGrade(now: Long, modifier: Modifier) {
    val day = daylight(now); val gold = golden(now)
    Canvas(modifier) {
        if (gold > 0.05f) drawRect(Color(0xFFFFB46A).copy(alpha = 0.13f * gold), blendMode = BlendMode.Overlay)
        if (day < 0.95f) drawRect(Color(0xFF0A1424).copy(alpha = 0.38f * (1f - day)), blendMode = BlendMode.Multiply)
    }
}

// ============================================================================ contrails

private fun hash(i: Int): Float { var x = i * 374761393 + 668265263; x = (x xor (x ushr 13)) * 1274126177; return ((x xor (x ushr 16)) and 0xFFFF) / 65535f }

/**
 * Volumetric contrails: per engine a dense condensation core that widens into soft overlapping
 * puffs, wobbling with slow turbulence and fading with age, plus their faint shadow on the ground
 * far below (offset along the light).
 */
@Composable
internal fun Contrails(pos: Offset, heading: Float, spanPx: Float, alpha: Float, now: Long) {
    Canvas(Modifier.fillMaxSize()) {
        val hr = Math.toRadians(heading.toDouble())
        val fwd = Offset(sin(hr).toFloat(), -cos(hr).toFloat())
        val right = Offset(cos(hr).toFloat(), sin(hr).toFloat())
        val len = max(size.width, size.height) * 1.15f
        val tsec = now / 1000.0
        val day = daylight(now)
        val tint = Color(lerpF(0.62f, 1f, day), lerpF(0.66f, 1f, day), lerpF(0.74f, 1f, day))
        val shadowOff = Offset(spanPx * 0.55f, spanPx * 0.75f)
        for (pass in 0..1) {   // 0 = ground shadow, 1 = trail
            for (side in listOf(-1f, 1f)) {
                val start = pos + right * (side * spanPx * 0.17f) - fwd * (spanPx * 0.15f)
                // thin bright core right behind the engine
                if (pass == 1) {
                    val coreEnd = start - fwd * (spanPx * 0.9f)
                    drawLine(Brush.linearGradient(listOf(tint.copy(alpha = 0.85f * alpha), tint.copy(alpha = 0.0f)), start, coreEnd), start, coreEnd, spanPx * 0.012f)
                }
                val n = 56
                for (i in 0 until n) {
                    val f = (i + 0.5f) / n
                    val d = f * f * len + spanPx * 0.05f
                    val wob = (sin(d / spanPx * 1.7 + tsec * 0.35 + side * 2.0) * 0.5 + sin(d / spanPx * 0.6 - tsec * 0.21 + i * 0.3) * 0.5).toFloat()
                    val lateral = wob * spanPx * 0.05f * f
                    val c = start - fwd * d + right * (lateral + side * spanPx * 0.02f * f)
                    val r = spanPx * (0.012f + 0.1f * sqrt(f)) * (0.85f + 0.3f * hash(i * 7 + side.toInt() * 131))
                    val a = alpha * (1f - f).let { it * it } * (if (pass == 0) 0.07f else 0.2f + 0.16f * (1f - f))
                    if (a < 0.004f) continue
                    if (pass == 0) drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = a), Color.Transparent), c + shadowOff, r * 1.4f), r * 1.4f, c + shadowOff)
                    else drawCircle(Brush.radialGradient(0f to tint.copy(alpha = a), 0.55f to tint.copy(alpha = a * 0.55f), 1f to Color.Transparent, center = c, radius = r), r, c)
                }
            }
        }
    }
}

/**
 * Navigation lights: red port / green starboard wingtips (steady), double white strobes every
 * 1.2 s on both tips and the tail, a red anti-collision beacon on the fuselage pulsing at 1 Hz.
 * They bloom more at night.
 */
@Composable
internal fun NavLights(heading: Float, span: Float, clock: () -> Long) {
    Canvas(Modifier.fillMaxSize()) {
        val now = clock()
        val c = Offset(size.width / 2, size.height / 2)
        val hr = Math.toRadians(heading.toDouble())
        val fwd = Offset(sin(hr).toFloat(), -cos(hr).toFloat())
        val right = Offset(cos(hr).toFloat(), sin(hr).toFloat())
        val half = size.width * span * 0.49f
        val back = size.width * span * 0.06f
        val l = c - right * half - fwd * back
        val r = c + right * half - fwd * back
        val tail = c - fwd * (size.width * span * 0.5f)
        val body = c + fwd * (size.width * span * 0.04f)
        val night = 1f - daylight(now)
        val glow = size.width * span * (0.026f + 0.02f * night)
        fun light(p: Offset, col: Color, k: Float, rad: Float = glow) {
            if (k <= 0.01f) return
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.55f * k), col.copy(alpha = 0.12f * k), Color.Transparent), p, rad * 3.2f), rad * 3.2f, p)
            drawCircle(Color.White.copy(alpha = 0.9f * k), rad * 0.28f, p)
        }
        light(l, Color(0xFFFF3B3B), 0.85f + 0.15f * night)
        light(r, Color(0xFF3BFF7A), 0.85f + 0.15f * night)
        val ph = now % 1200
        val strobe = if (ph < 55 || ph in 150..205) 1f else 0f
        light(l, Color.White, strobe, glow * 1.5f); light(r, Color.White, strobe, glow * 1.5f); light(tail, Color.White, strobe * 0.7f, glow)
        val beacon = (sin(now / 1000.0 * 2 * PI).toFloat()).coerceAtLeast(0f).let { it * it * it }
        light(body, Color(0xFFFF2020), beacon, glow * 1.2f)
    }
}

// ============================================================================ round 5 light effects
// All three read the frame clock only inside their draw lambda: per-frame motion costs a redraw, never a recomposition.

/**
 * Light stream along the route ahead: a faint hairline from the aircraft to the horizon with a bright pulse that
 * travels forward along it every 2.6 s (projected route points, so it follows the real great circle on screen).
 */
@Composable
internal fun RouteStream(pts: () -> List<Offset>, frame: () -> Long, alpha: Float, reduceMotion: Boolean) {
    if (alpha <= 0.01f) return
    Canvas(Modifier.fillMaxSize()) {
        val p = pts()
        if (p.size < 2) return@Canvas
        val cum = FloatArray(p.size)
        for (i in 1 until p.size) cum[i] = cum[i - 1] + (p[i] - p[i - 1]).getDistance()
        val len = cum.last()
        if (len < 8f) return@Canvas
        val wBase = 1.6.dp.toPx()
        for (i in 1 until p.size) {
            val fade = 1f - cum[i] / len
            drawLine(Color.White.copy(alpha = 0.22f * alpha * (0.35f + 0.65f * fade)), p[i - 1], p[i], wBase, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        if (reduceMotion) return@Canvas
        val head = ((frame() % 2600L) / 2600f) * len * 1.15f
        val tail = len * 0.22f
        for (i in 1 until p.size) {
            val mid = (cum[i - 1] + cum[i]) / 2f
            val d = head - mid
            if (d < 0f || d > tail) continue
            val k = (1f - d / tail).let { it * it } * (1f - mid / len * 0.6f)
            drawLine(Color(0xFFE9F6FF).copy(alpha = 0.10f * alpha * k), p[i - 1], p[i], wBase * 5f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.85f * alpha * k), p[i - 1], p[i], wBase * 1.4f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

/** Fading wake: two thin engine streaks that thin out and fade behind the aircraft, with a slow shimmer. */
@Composable
internal fun LightWake(pos: Offset, heading: Float, spanPx: Float, alpha: Float, clock: () -> Long) {
    Canvas(Modifier.fillMaxSize()) {
        val t = clock() / 1000.0
        val hr = Math.toRadians(heading.toDouble())
        val fwd = Offset(sin(hr).toFloat(), -cos(hr).toFloat())
        val right = Offset(cos(hr).toFloat(), sin(hr).toFloat())
        val len = max(size.width, size.height) * 0.55f
        val shimmer = 0.85f + 0.15f * sin(t * 1.7).toFloat()
        for (side in listOf(-1f, 1f)) {
            val start = pos + right * (side * spanPx * 0.17f) - fwd * (spanPx * 0.12f)
            val end = start - fwd * len + right * (side * spanPx * 0.05f)
            drawLine(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f * alpha * shimmer), Color.White.copy(alpha = 0f)), start, end), start, end, spanPx * 0.016f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f * alpha), Color.White.copy(alpha = 0f)), start, end), start, end, spanPx * 0.07f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

/** Soft glow under the aircraft that breathes very slowly (lifts it off the map). */
@Composable
internal fun PlaneHalo(pos: Offset, spanPx: Float, clock: () -> Long) {
    Canvas(Modifier.fillMaxSize()) {
        val k = 0.85f + 0.15f * sin(clock() / 1000.0 * 2 * PI / 6.0).toFloat()
        val r = spanPx * 0.62f * k
        drawCircle(Brush.radialGradient(listOf(Color(0x33DCEBFF), Color(0x14DCEBFF), Color.Transparent), pos, r), r, pos)
    }
}

// ============================================================================ clouds passing

/**
 * Every 40–70 s the aircraft flies through a bank of cloud: [below] draws the wisps (and their
 * shadows on the ground) under the aircraft, the other call the ones that sweep past the camera.
 */
@Composable
internal fun CloudPass(now: Long, below: Boolean, modifier: Modifier, reduceMotion: Boolean) {
    val wa = rememberAsset("img/cloud_wisp_a.png")
    val wb = rememberAsset("img/cloud_wisp_b.png")
    if (wa == null || wb == null) return
    val period = 55_000L
    val k = now / period
    val dur = 9_000f + 3_000f * hash(k.toInt())
    val start = (hash(k.toInt() * 3 + 1) * (period - dur - 1000)).toLong()
    val ph = ((now % period) - start) / dur
    if (ph !in 0f..1f) return
    val env = sin(ph * PI).toFloat().let { if (reduceMotion) it * 0.6f else it }
    val day = daylight(now)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun cloud(cx: Float, cy: Float, sw: Float, a: Float, img: androidx.compose.ui.graphics.ImageBitmap, flip: Boolean, shadow: Boolean) {
            if (a <= 0.01f) return
            val sh = sw * img.height / img.width
            val draw: DrawScope.() -> Unit = {
                if (shadow) drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((cx - sw / 2 + sw * 0.12f).toInt(), (cy - sh / 2 + sh * 0.5f).toInt()), IntSize(sw.toInt(), sh.toInt()),
                    alpha = a * 0.35f, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.Black), filterQuality = FilterQuality.Medium)
                drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((cx - sw / 2).toInt(), (cy - sh / 2).toInt()), IntSize(sw.toInt(), sh.toInt()),
                    alpha = a * (0.55f + 0.45f * day), filterQuality = FilterQuality.Medium)
            }
            if (flip) scale(-1f, 1f, Offset(cx, cy)) { draw() } else draw()
        }
        // clouds drift towards the lower-left (the aircraft heads up-right on the follow camera)
        val travel = ph * 1.6f - 0.3f
        if (below) {
            cloud(w * (1.1f - travel * 0.9f), h * (0.22f + travel * 0.55f), w * 1.1f, env * 0.75f, wa, false, true)
            cloud(w * (0.75f - travel * 0.8f), h * (0.05f + travel * 0.6f), w * 0.8f, env * 0.6f, wb, true, true)
            cloud(w * (1.3f - travel * 1.0f), h * (0.45f + travel * 0.4f), w * 0.9f, env * 0.5f, wb, false, true)
        } else {
            // a near layer sweeps past the lens a little faster
            val t2 = ph * 2.1f - 0.55f
            cloud(w * (1.25f - t2 * 1.1f), h * (0.15f + t2 * 0.7f), w * 1.9f, env * 0.55f, wb, true, false)
            cloud(w * (0.6f - t2 * 0.9f), h * (0.5f + t2 * 0.45f), w * 1.5f, env * 0.4f, wa, false, false)
        }
    }
}

// ============================================================================ cabin window

private const val CLOUD_SKSL = """
uniform float2 res;
uniform float time;
uniform float day;
uniform float gold;
uniform float heading;

// Round 4 sea of clouds: two lit height-field decks (relief normals, sun self-shadowing, forward-scattering
// silver lining), domain-warped so the tops slowly boil and drift; sky with a sun / sunset band; aerial haze.
float h21(float2 p) { p = fract(p * float2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
float vnoise(float2 p) {
    float2 i = floor(p); float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(h21(i), h21(i + float2(1.0, 0.0)), u.x), mix(h21(i + float2(0.0, 1.0)), h21(i + float2(1.0, 1.0)), u.x), u.y);
}
float fbm4(float2 p) { float v = 0.0; float a = 0.5; for (int k = 0; k < 4; k++) { v += a * vnoise(p); p = p * 2.07 + float2(17.1, 9.2); a *= 0.5; } return v; }
float fbm5(float2 p) { float v = 0.0; float a = 0.5; for (int k = 0; k < 5; k++) { v += a * vnoise(p); p = p * 2.03 + float2(11.7, 3.9); a *= 0.5; } return v; }
float tops(float2 p, float t) {
    float2 w = float2(fbm4(p * 0.55 + float2(t * 0.012, 0.0)), fbm4(p * 0.55 + float2(5.2, 1.3) - t * 0.009));
    float h = fbm5(p * 1.1 + w * 1.15 + float2(0.0, t * 0.018));
    return smoothstep(0.30, 0.74, h);
}
half4 main(float2 fc) {
    float2 uv = fc / res;
    float horizon = 0.36;
    // sun: low and warm at golden hour, higher and white by day, a pale moon at night
    float elev = mix(0.03, 0.26, clamp(day - gold * 0.7, 0.0, 1.0));
    float2 sunUv = float2(0.70, horizon - elev);
    float3 zen = mix(float3(0.015, 0.02, 0.05), float3(0.16, 0.33, 0.62), day);
    float3 hz = mix(float3(0.06, 0.07, 0.11), float3(0.76, 0.84, 0.94), day);
    float3 dusk = float3(1.0, 0.56, 0.32);
    hz = mix(hz, dusk, gold * 0.75);
    zen = mix(zen, float3(0.22, 0.20, 0.42), gold * 0.45);
    float sd = distance(uv * float2(res.x / res.y, 1.0), sunUv * float2(res.x / res.y, 1.0));
    float3 sunCol = mix(float3(1.0, 0.97, 0.9), float3(1.0, 0.66, 0.36), gold);
    if (uv.y < horizon) {
        float sy = clamp(uv.y / horizon, 0.0, 1.0);
        float3 sky = mix(zen, hz, pow(sy, 2.2));
        // sunset band hugging the horizon
        sky += dusk * gold * 0.35 * exp(-pow((horizon - uv.y) * 9.0, 2.0));
        // high cirrus, lit from the sun side
        float ci = fbm4(float2(uv.x * 2.4 + time * 0.003, uv.y * 11.0 - time * 0.001));
        float cir = smoothstep(0.55, 0.88, ci) * sy * 0.55;
        sky = mix(sky, mix(hz, sunCol, 0.35 + 0.4 * gold) * 1.05, cir * (0.35 + 0.65 * day + gold * 0.3));
        // sun disc + glow (moon at night)
        float glowK = exp(-sd * 7.0) * 0.55 + exp(-sd * 26.0) * 0.6;
        sky += sunCol * glowK * (0.25 + 0.75 * max(day, gold));
        sky += sunCol * 1.4 * smoothstep(0.028, 0.02, sd) * max(day, 0.35);
        return half4(half3(sky), 1.0);
    }
    // perspective plane below the aircraft
    float dy = uv.y - horizon;
    float depth = 0.2 / (dy + 0.004);
    float2 p = float2((uv.x - 0.5) * depth * 1.9, depth) * 2.2;
    float c = cos(heading); float s = sin(heading);
    p = float2(p.x * c - p.y * s, p.x * s + p.y * c) + float2(0.0, time * 0.045);
    float t = time;
    // upper deck (towering tops) and a lower, slower deck seen through the gaps
    float h = tops(p, t);
    float e = 0.05;
    float hx = tops(p + float2(e, 0.0), t);
    float hz2 = tops(p + float2(0.0, e), t);
    float3 n = normalize(float3((h - hx) * 2.6, 1.0, (h - hz2) * 2.6));
    float3 L = normalize(float3(0.45, 0.28 + elev * 2.2, 1.0));
    float hs = tops(p + L.xz * 0.28, t);
    float shadow = clamp(1.0 - (hs - h) * 2.4, 0.32, 1.0);
    float diff = clamp(dot(n, L) * 0.75 + 0.25, 0.0, 1.0);
    float3 lit = mix(float3(0.42, 0.45, 0.55), float3(1.0, 0.99, 0.97), day);
    lit = mix(lit, float3(1.0, 0.78, 0.56), gold * 0.7);
    float3 shade = mix(float3(0.05, 0.06, 0.10), float3(0.48, 0.55, 0.68), day);
    shade = mix(shade, float3(0.42, 0.33, 0.50), gold * 0.55);
    float3 cloud = mix(shade, lit, diff * shadow);
    // silver lining: thin edges glow when looking towards the sun
    float toward = exp(-abs(uv.x - sunUv.x) * 3.0) * (1.0 - smoothstep(0.0, 0.45, dy));
    cloud += sunCol * pow(1.0 - h, 3.0) * h * 3.0 * toward * (0.35 + 0.65 * max(day, gold));
    // ambient occlusion in the folds
    cloud *= 0.78 + 0.22 * smoothstep(0.0, 0.6, h);
    float low = smoothstep(0.30, 0.75, fbm4(p * 0.45 + float2(3.0, 7.0) + float2(0.0, t * 0.008)));
    float3 deck = mix(shade * 0.7, mix(shade, lit, 0.45) * 0.9, low);
    float3 col = mix(deck, cloud, smoothstep(0.02, 0.35, h));
    // aerial perspective: distant tops melt into the horizon haze
    float fogK = smoothstep(1.5, 12.0, depth);
    col = mix(col, hz * (1.0 + gold * 0.2), fogK * 0.88);
    col += sunCol * exp(-sd * 5.0) * 0.18 * max(day, gold);
    return half4(half3(col), 1.0);
}
"""

/**
 * The cabin window (舷窗): bezelled porthole. Views (tap to cycle, remembered):
 *  · Clouds — a volumetric-looking sea of cloud rendered by an AGSL shader (Android 13+; layered
 *    sprites below), lit by the local time of day;
 *  · Rainbow — the same with a soft rainbow / glory arc in the spray;
 *  · City — the stylised city below from altitude (Cycles frame), panning with the heading.
 */
@Composable
internal fun BoxScope.Porthole(view: PortholeView, scene: String, course: Double, now: Long, weather: Weather?, alpha: Float, onCenter: (Offset) -> Unit = {}, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(60.du)
    Box(
        Modifier.padding(top = topInset(326.du), start = 12.du).size(104.du, 146.du)
            .onGloballyPositioned { c -> val b = c.boundsInRoot(); onCenter(b.center) }
            .graphicsLayer { this.alpha = alpha; shadowElevation = 24f; this.shape = shape; clip = false }
            .background(Brush.linearGradient(listOf(Color(0xFFEDEDF0), Color(0xFF8C8C91), Color(0xFFD6D6DA))), shape)
            .padding(7.du)
            .clip(RoundedCornerShape(54.du))
            .background(Color(0xFF0C0C0D))
            .clickable(remember { MutableInteractionSource() }, null) { onToggle() },
    ) {
        val day = if (weather != null) (if (weather.isDay) daylight(now).coerceAtLeast(0.6f) else daylight(now).coerceAtMost(0.25f)) else daylight(now)
        view.hashCode(); scene.hashCode(); CloudWindow(now, day, golden(now), course)
        // window glass: inner shadow, curved reflection, faint scratches
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.05f)), Offset.Zero, Offset(size.width, size.height)))
            drawArc(Color.White.copy(alpha = 0.10f), 200f, 60f, false, Offset(size.width * 0.12f, size.height * 0.06f), Size(size.width * 0.76f, size.height * 0.5f), style = Stroke(2.2f * density))
            drawRoundRect(Color.Black.copy(alpha = 0.55f), cornerRadius = CornerRadius(size.width / 2), style = Stroke(6f * density))
            drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Transparent)), cornerRadius = CornerRadius(size.width / 2))
        }
        Text(view.name.uppercase(), style = FFType.label(7.dsp, FontWeight.Bold).copy(letterSpacing = 0.2.em), color = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.du))
    }
}

@Composable
internal fun CloudWindow(now: Long, day: Float, gold: Float, course: Double) {
    val perf = com.focusflight.core.designsystem.FFPerf
    val useShader = Build.VERSION.SDK_INT >= 33 && perf.windowShader
    val shader = remember(useShader) { if (useShader) runCatching { RuntimeShader(CLOUD_SKSL) }.getOrNull() else null }
    val sprite = rememberAsset("img/clouds.png")
    val tsec = (now % 3_600_000L) / 1000f
    val half = shader != null && perf.tier != com.focusflight.core.designsystem.Tier.High
    if (shader != null && Build.VERSION.SDK_INT >= 33) {
        // Medium tier renders the clouds at half resolution and lets the GPU upscale (a quarter of the pixels)
        Box(Modifier.fillMaxSize()) {
            Canvas(if (half) Modifier.fillMaxSize(0.5f).graphicsLayer { scaleX = 2f; scaleY = 2f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) } else Modifier.fillMaxSize()) {
                shader.setFloatUniform("res", size.width, size.height)
                shader.setFloatUniform("time", tsec)
                shader.setFloatUniform("day", day)
                shader.setFloatUniform("gold", gold)
                shader.setFloatUniform("heading", Math.toRadians(course).toFloat() * 0.15f)
                drawRect(ShaderBrush(shader))
            }
            Canvas(Modifier.fillMaxSize()) { drawSkyExtras(tsec, day, 0f) }
        }
        return
    }
    // low tier / Android < 13: layered photo clouds drifting at three parallax speeds
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(0f to Color(0xFF3C5F92), 0.30f to Color(0xFF9FB6D2), 0.36f to Color(0xFFE6D8C8).copy(alpha = 1f), 1f to Color(0xFFE9EAEC)))
        if (gold > 0.05f) drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.30f to Color(0xFFFF9A55).copy(alpha = 0.35f * gold), 0.5f to Color.Transparent))
        val i = sprite
        if (i != null) for (layer in 0..2) {
            val speed = 0.012f + layer * 0.016f
            val y = size.height * (0.46f + layer * 0.17f)
            val sw = size.width * (1.6f + layer * 0.6f); val sh = sw * 0.45f
            val off = ((tsec * speed) % 1f) * sw
            for (k in -1..1) drawImage(i, IntOffset.Zero, IntSize(i.width, i.height), IntOffset((-off + k * sw).toInt(), (y - sh / 2).toInt()), IntSize(sw.toInt(), sh.toInt()),
                alpha = 0.92f - layer * 0.12f, filterQuality = FilterQuality.Medium)
        }
        if (day < 0.9f) drawRect(Color(0xFF06080D).copy(alpha = 0.72f * (1f - day)))
        drawSkyExtras(tsec, day, gold)
    }
}

@Composable
internal fun CityWindow(scene: String, course: Double, now: Long, day: Float) {
    // round 3: a dense procedural city (hundreds of blocks, car lights, lit windows) on Android 13+
    if (ProcCityWindow((now % 3_600_000L) / 1000f, day, Math.toRadians(course).toFloat() * 0.2f)) return
    val img = rememberAsset("cities/${scene}_window.jpg")
    val wisp = rememberAsset("img/cloud_wisp_a.png")
    val tsec = (now % 3_600_000L) / 1000f
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF101114))
        img?.let { i ->
            // slow pan as if the ground slides under the wing, rotated by the course
            val s = size.height / i.height * 1.7f
            val dw = i.width * s; val dh = i.height * s
            val ph = (tsec / 90f) % 1f
            val tri = if (ph < 0.5f) ph * 2 else 2 - ph * 2
            val ox = -(dw - size.width) * tri; val oy = -(dh - size.height) * (0.35f + 0.3f * tri)
            rotate(((course % 30) - 15).toFloat() * 0.3f, Offset(size.width / 2, size.height / 2)) {
                drawImage(i, IntOffset.Zero, IntSize(i.width, i.height), IntOffset(ox.toInt(), oy.toInt()), IntSize(dw.toInt(), dh.toInt()), filterQuality = FilterQuality.High)
            }
        }
        // haze + passing wisps below the aircraft
        drawRect(Brush.verticalGradient(listOf(Color(0xFFB8C0CC).copy(alpha = 0.35f * day + 0.05f), Color.Transparent, Color.Transparent)))
        wisp?.let { w ->
            val sw = size.width * 2.2f; val sh = sw * w.height / w.width
            val x = size.width - ((tsec * 18f) % (sw + size.width * 2))
            drawImage(w, IntOffset.Zero, IntSize(w.width, w.height), IntOffset(x.toInt(), (size.height * 0.35f).toInt()), IntSize(sw.toInt(), sh.toInt()), alpha = 0.55f, filterQuality = FilterQuality.Medium)
        }
        if (day < 0.9f) drawRect(Color(0xFF050912).copy(alpha = 0.6f * (1f - day)))
    }
}

@Suppress("unused") private fun keep(x: Float) = abs(x)


/** Stars above the cloud deck at night, and a low sun with bloom and soft rays at golden hour. */
private val starSeeds = List(90) { i -> kotlin.random.Random(i * 7919 + 3).let { r -> floatArrayOf(r.nextFloat(), r.nextFloat() * 0.42f, r.nextFloat(), r.nextFloat() * 6.28f) } }

private fun DrawScope.drawSkyExtras(tsec: Float, day: Float, gold: Float) {
    val night = (1f - day * 1.6f).coerceIn(0f, 1f)
    if (night > 0.02f) for (s in starSeeds) {
        val tw = 0.6f + 0.4f * sin(tsec * (0.8f + s[2] * 2f) + s[3])
        val a = night * (0.25f + 0.75f * s[2] * s[2]) * tw * (1f - s[1] / 0.42f * 0.6f)
        drawCircle(Color(0xFFE9EEFF).copy(alpha = a.coerceIn(0f, 1f)), (0.5f + 1.3f * s[2] * s[2]) * density, Offset(size.width * s[0], size.height * s[1]))
    }
    if (gold > 0.05f) {
        val sun = Offset(size.width * 0.72f, size.height * 0.30f)
        val rr = size.width * 0.06f
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD9A0).copy(alpha = 0.55f * gold), Color(0xFFFF9A4A).copy(alpha = 0.18f * gold), Color.Transparent), sun, size.width * 0.75f), size.width * 0.75f, sun, blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
        for (i in 0 until 9) {
            val ang = i * 0.7f + sin(tsec * 0.05f + i) * 0.05f
            val end = sun + Offset(kotlin.math.cos(ang) * size.width, kotlin.math.sin(ang) * size.width)
            drawLine(Brush.linearGradient(listOf(Color(0xFFFFE2B8).copy(alpha = 0.07f * gold), Color.Transparent), sun, end), sun, end, rr * 0.9f, blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
        }
        drawCircle(Color(0xFFFFF4DC).copy(alpha = 0.95f * gold), rr, sun)
    }
}
