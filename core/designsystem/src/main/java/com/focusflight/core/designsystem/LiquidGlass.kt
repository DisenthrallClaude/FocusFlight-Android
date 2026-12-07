package com.focusflight.core.designsystem

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import kotlin.math.max

/** Springs of the liquid press: quick squeeze in, under-damped wobble out. */
object LiquidSpring {
    fun <T> squeeze() = spring<T>(dampingRatio = 0.55f, stiffness = 900f)
    fun <T> wobble() = spring<T>(dampingRatio = 0.34f, stiffness = 360f)
}

/** Press state shared by a liquid-glass surface and its lens: where, how deep, and the release ripple. */
class LiquidPress {
    var at by mutableStateOf(Offset.Unspecified)
    val depth = Animatable(0f)
    val ripple = Animatable(1f)
    val squash = Animatable(0f)
}

/** Collects press interactions into a [LiquidPress]. */
@androidx.compose.runtime.Composable
fun rememberLiquidPress(source: InteractionSource): LiquidPress {
    val st = remember { LiquidPress() }
    LaunchedEffect(source) {
        source.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> {
                    st.at = i.pressPosition
                    launch { st.depth.animateTo(1f, LiquidSpring.squeeze()) }
                    launch { st.squash.animateTo(1f, LiquidSpring.squeeze()) }
                    st.ripple.snapTo(1f)
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    launch { st.depth.animateTo(0f, LiquidSpring.wobble()) }
                    launch { st.squash.animateTo(0f, LiquidSpring.wobble()) }
                    launch { st.ripple.snapTo(0f); st.ripple.animateTo(1f, tween(760, easing = LinearEasing)) }
                }
            }
        }
    }
    return st
}

/**
 * Liquid glass, round 3. No texture at all (the old brushed streaks are gone): a thick clear slab whose
 * look comes from optics — a rounded-slab height field gives every pixel a surface normal, from which
 * the shader derives Fresnel edge brightening, a specular glint for a top-left key light, a lit top rim
 * and a darker refracted bottom rim (the slab's thickness), and a faint chromatic fringe at the very edge.
 * While pressed, a bright caustic pools under the finger and, on release, a refracted ring flows outward.
 *
 * Android 13+ draws it with an AGSL RuntimeShader; older versions get an equivalent layered gradient
 * drawing. [light] = 0 smoky dark glass (secondary controls), 1 milky clear glass (primary CTA).
 */
fun Modifier.liquidGlassSurface(
    corner: Dp,
    press: LiquidPress? = null,
    light: Float = 0f,
    tint: Color = Color(0xFF2A2A2E),
    accent: Color? = null,
): Modifier = drawWithCache {
    val r = corner.toPx().coerceAtMost(size.minDimension / 2f)
    val shader = if (Build.VERSION.SDK_INT >= 33 && FFPerf.glassShader) GlassShaders.surface() else null
    onDrawBehind {
        val p = press
        val at = p?.at?.takeIf { it != Offset.Unspecified } ?: Offset(size.width * 0.5f, size.height * 0.5f)
        val depth = p?.depth?.value ?: 0f
        val ripple = p?.ripple?.value ?: 1f
        if (shader != null && Build.VERSION.SDK_INT >= 33) {
            GlassShaders.bind(shader, size, r, at, depth, ripple, light, tint, accent)
            drawRoundRect(ShaderBrush(shader), cornerRadius = CornerRadius(r))
        } else {
            drawGlassFallback(r, at, depth, ripple, light, tint, accent)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlassFallback(
    r: Float, at: Offset, depth: Float, ripple: Float, light: Float, tint: Color, accent: Color?,
) {
    val cr = CornerRadius(r)
    val w = size.width; val h = size.height
    val baseA = 0.30f + 0.55f * light
    drawRoundRect(Brush.verticalGradient(0f to tint.copy(alpha = baseA).lighten(0.10f + 0.2f * light), 1f to tint.copy(alpha = baseA * 0.82f).darken(0.15f)), cornerRadius = cr)
    // Fresnel: brighter toward the edge
    val edge = max(2f, size.minDimension * 0.18f)
    for (i in 0..3) {
        val k = i / 3f
        val inset = edge * k
        drawRoundRect(Color.White.copy(alpha = (0.07f + 0.08f * light) * (1f - k)), Offset(inset / 2, inset / 2), Size(w - inset, h - inset),
            CornerRadius((r - inset / 2).coerceAtLeast(0f)), style = Stroke(edge / 3f))
    }
    // specular glint
    drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.34f + 0.2f * light), Color.Transparent), Offset(w * 0.28f, h * 0.12f), max(w, h) * 0.42f), cornerRadius = cr)
    // lit top rim / dark bottom rim
    drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.75f), 0.45f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.22f)),
        Offset(0.5f, 0.5f), Size(w - 1f, h - 1f), CornerRadius(r - 0.5f), style = Stroke(1.2f))
    if (accent != null) drawRoundRect(accent.copy(alpha = 0.5f), Offset(0.5f, 0.5f), Size(w - 1f, h - 1f), CornerRadius(r - 0.5f), style = Stroke(1f))
    if (depth > 0.01f) drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.32f * depth), Color.Transparent), at, max(w, h) * (0.35f + 0.2f * depth)), cornerRadius = cr, blendMode = BlendMode.Screen)
    if (ripple < 0.999f) {
        val rad = max(w, h) * (0.2f + 1.1f * ripple)
        drawRoundRect(Brush.radialGradient(0f to Color.Transparent, 0.75f to Color.Transparent, 0.9f to Color.White.copy(alpha = 0.22f * (1f - ripple)), 1f to Color.Transparent, center = at, radius = rad), cornerRadius = cr)
    }
}

/**
 * Press feedback for any surface (rows, chips, glass buttons): the pressed spot bulges like a drop of
 * water (AGSL lens displacement of the control's own pixels on Android 13+), the shape squashes and
 * wobbles back on an under-damped spring, and a refracted ring flows out on release.
 */
fun Modifier.liquidGlass(source: InteractionSource, enabled: Boolean = true, strength: Float = 1f): Modifier = composed {
    if (!enabled) return@composed this
    val st = rememberLiquidPress(source)
    this.liquidLens(st, strength)
}

/** Lens + squash + ripple for a [LiquidPress] (used by [liquidGlass] and the glass controls). */
fun Modifier.liquidLens(st: LiquidPress, strength: Float = 1f): Modifier = this
    .graphicsLayer {
        val s = st.squash.value * strength
        // a drop pressed from above: wider, flatter; wobbles back through the spring overshoot
        scaleX = 1f + 0.018f * s
        scaleY = 1f - 0.045f * s
        val d = st.depth.value * strength
        renderEffect = if (Build.VERSION.SDK_INT >= 33 && FFPerf.glassLens && d > 0.02f && size.minDimension > 1f) {
            val at = st.at.takeIf { it != Offset.Unspecified } ?: Offset(size.width / 2, size.height / 2)
            GlassShaders.lensEffect(size, at, d)
        } else null
    }
    .drawWithContent {
        drawContent()
        val at = st.at.takeIf { it != Offset.Unspecified } ?: center
        val rr = st.ripple.value
        if (rr < 0.999f) clipRect {
            val rad = max(size.width, size.height) * (0.2f + 1.05f * rr)
            drawCircle(
                Brush.radialGradient(0f to Color.Transparent, 0.74f to Color.Transparent, 0.9f to Color.White.copy(alpha = 0.13f * (1f - rr) * strength), 1f to Color.Transparent, center = at, radius = rad),
                radius = rad, center = at, blendMode = BlendMode.Screen,
            )
        }
    }

/** AGSL programs (Android 13+). Compiled once, uniforms rebound per draw. */
internal object GlassShaders {
    private const val SURFACE = """
uniform float2 size;
uniform float radius;
uniform float2 press;
uniform float depth;
uniform float ripple;
uniform float light;
layout(color) uniform half4 tint;
layout(color) uniform half4 accent;

float sdRound(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fc) {
    float2 c = size * 0.5;
    float2 p = fc - c;
    float d = sdRound(p, c, radius);
    float cov = clamp(0.5 - d, 0.0, 1.0);
    if (cov <= 0.0) return half4(0.0);
    float inside = -d;
    float bevel = max(min(size.x, size.y) * 0.42, 6.0);
    float e = clamp(inside / bevel, 0.0, 1.0);
    // rounded slab: height rises steeply at the rim and is flat in the middle
    float hgt = sqrt(1.0 - (1.0 - e) * (1.0 - e));
    float2 g = float2(sdRound(p + float2(0.75, 0.0), c, radius) - sdRound(p - float2(0.75, 0.0), c, radius),
                      sdRound(p + float2(0.0, 0.75), c, radius) - sdRound(p - float2(0.0, 0.75), c, radius));
    g = g / max(length(g), 1e-4);
    // press: the slab dents under the finger
    float2 dp = fc - press;
    float pr = length(dp);
    float R = max(size.x, size.y) * 0.55;
    float dent = depth * exp(-(pr * pr) / (R * R));
    float slope = (1.0 - hgt) * 1.7;
    float3 n = normalize(float3(g * slope - (dp / max(pr, 1.0)) * dent * 0.35, hgt + 0.06));
    float fres = pow(1.0 - n.z, 2.6);
    float3 L = normalize(float3(-0.42, -0.78, 0.62));
    float3 V = float3(0.0, 0.0, 1.0);
    float3 H = normalize(L + V);
    float spec = pow(max(dot(n, H), 0.0), 60.0);
    float spec2 = pow(max(dot(n, normalize(float3(0.5, 0.7, 0.55) + V)), 0.0), 18.0) * 0.25;
    // rims: lit top edge, refracted (darker, then bright) bottom edge — reads as glass thickness
    float rimLine = smoothstep(2.2, 0.0, inside);
    float top = clamp(-g.y * 0.8 - g.x * 0.3, 0.0, 1.0);
    float bottom = clamp(g.y, 0.0, 1.0);
    float innerBand = smoothstep(bevel * 0.55, bevel * 0.12, inside) * smoothstep(0.0, 3.0, inside);
    // body: clear slab tinted, a touch milkier toward the centre for light glass
    float3 body = float3(tint.rgb) * (0.85 + 0.25 * (1.0 - fc.y / size.y));
    float alpha = mix(0.26, 0.86, light) * (0.82 + 0.18 * hgt);
    float3 col = body;
    col += float3(1.0) * fres * mix(0.55, 0.42, light);
    col += float3(1.0) * spec * 0.95 + spec2;
    col += float3(1.0) * rimLine * (0.25 + 0.7 * top);
    col -= float3(0.10) * innerBand * bottom * (1.0 - light * 0.5);
    col += float3(1.0) * innerBand * bottom * 0.06;
    // chromatic fringe right at the rim (dispersion)
    float fr = smoothstep(4.0, 0.5, inside) * 0.08;
    col += float3(fr * 0.6, -fr * 0.1, fr) * (0.4 + top);
    // accent hairline (selection / brass)
    col = mix(col, float3(accent.rgb), float(accent.a) * rimLine * 0.85);
    // caustic pooled under the finger + outgoing ring
    float caustic = depth * exp(-(pr * pr) / (R * R * 0.35)) * 0.38;
    float ringR = ripple * max(size.x, size.y) * 1.15;
    float ring = (1.0 - ripple) * exp(-((pr - ringR) * (pr - ringR)) / (max(6.0, R * 0.18) * max(6.0, R * 0.18))) * 0.30;
    col += float3(1.0) * (caustic + ring);
    alpha = clamp(alpha + fres * 0.5 + spec * 0.6 + rimLine * 0.35 + caustic + ring, 0.0, 1.0);
    return half4(clamp(col, 0.0, 1.0) * alpha * cov, alpha * cov);
}
"""

    private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float2 press;
uniform float depth;
half4 main(float2 fc) {
    // the effect's output is unbounded and `content` clamps at its edges: stay inside the control
    if (fc.x < 0.0 || fc.y < 0.0 || fc.x > size.x || fc.y > size.y) return half4(0.0);
    float2 d = fc - press;
    float R = max(size.x, size.y) * 0.5;
    float k = depth * exp(-dot(d, d) / (R * R));
    // magnify toward the press point (a drop of water acting as a lens)
    return content.eval(clamp(press + d * (1.0 - 0.10 * k), float2(0.5), size - 0.5));
}
"""

    private var surfaceShader: Any? = null
    private var lensShader: Any? = null

    @RequiresApi(33)
    fun surface(): RuntimeShader? = runCatching { RuntimeShader(SURFACE) }.getOrNull()

    @RequiresApi(33)
    fun bind(sh: RuntimeShader, size: Size, r: Float, at: Offset, depth: Float, ripple: Float, light: Float, tint: Color, accent: Color?) {
        sh.setFloatUniform("size", size.width, size.height)
        sh.setFloatUniform("radius", r)
        sh.setFloatUniform("press", at.x, at.y)
        sh.setFloatUniform("depth", depth)
        sh.setFloatUniform("ripple", ripple)
        sh.setFloatUniform("light", light)
        sh.setColorUniform("tint", tint.toArgb())
        sh.setColorUniform("accent", (accent ?: Color.Transparent).toArgb())
    }

    @RequiresApi(33)
    fun lensEffect(size: Size, at: Offset, depth: Float): androidx.compose.ui.graphics.RenderEffect? = runCatching {
        val sh = (lensShader as? RuntimeShader) ?: RuntimeShader(LENS).also { lensShader = it }
        sh.setFloatUniform("size", size.width, size.height)
        sh.setFloatUniform("press", at.x, at.y)
        sh.setFloatUniform("depth", depth)
        RenderEffect.createRuntimeShaderEffect(sh, "content").asComposeRenderEffect()
    }.getOrNull()
}

/** Screenshot helper: a primary glass surface driven by an externally frozen [LiquidPress]. */
object LiquidPreview {
    fun Modifier.pressedSurface(p: LiquidPress): Modifier = this
        .liquidLens(p)
        .liquidGlassSurface(androidx.compose.ui.unit.Dp(28f), p, light = 1f, tint = Color(0xFFE9E9EE))
}
