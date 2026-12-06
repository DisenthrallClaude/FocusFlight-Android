package com.focusflight.feature.flight

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

/*
 * Round 3 cabin-window optics (Android 13+, AGSL; older devices keep the Compose layers in CabinWindow):
 *  · [acrylicRefraction] — the outside view is seen through a thick stretched-acrylic pane: the image bends
 *    near the rounded rim (thickness) with a slight per-channel split (dispersion), like an A350/787 window.
 *  · [PaneOverlay] — what sits on the glass itself: dendritic ice crystals growing from the cold lower corners,
 *    breathing condensation at the edge, fine directional micro-scratches that catch the light, and a faint
 *    reflection of the cabin (seat-back silhouettes and reading lights) that drifts with the head.
 *  · [ProcCityWindow] — a dense procedural city seen obliquely from cruise: hundreds of extruded blocks by
 *    heightfield parallax, roads with moving car lights, lit windows and light pollution at night.
 */

@RequiresApi(33)
private object Prog {
    const val REFRACT = """
uniform shader content;
uniform float2 size;
uniform float radius;
half4 main(float2 fc) {
    if (fc.x < 0.0 || fc.y < 0.0 || fc.x > size.x || fc.y > size.y) return half4(0.0);
    float2 c = size * 0.5;
    float2 q = abs(fc - c) - (c - radius);
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius; // <0 inside the rounded pane
    float rim = smoothstep(-radius * 0.55, 0.0, d);                   // 0 centre … 1 at the rim
    float2 dir = normalize(fc - c + 1e-3);
    float k = rim * rim * radius * 0.06;
    half4 g = content.eval(fc - dir * k);
    half r = content.eval(fc - dir * k * 1.22).r;
    half b = content.eval(fc - dir * k * 0.80).b;
    return half4(r, g.g, b, g.a);
}
"""
    const val PANE = """
uniform float2 size;
uniform float radius;
uniform float time;
uniform float day;
uniform float2 head;
uniform float cold;
float h21(float2 p) { p = fract(p * float2(127.1, 311.7)); p += dot(p, p + 19.19); return fract(p.x * p.y); }
float vn(float2 x) { float2 i = floor(x); float2 f = fract(x); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h21(i), h21(i + float2(1, 0)), f.x), mix(h21(i + float2(0, 1)), h21(i + float2(1, 1)), f.x), f.y); }
float fbm(float2 p) { float s = 0.0, a = 0.5; for (int i = 0; i < 5; i++) { s += a * vn(p); p = p * 2.07 + 3.1; a *= 0.5; } return s; }
half4 main(float2 fc) {
    float2 c = size * 0.5;
    float2 q = abs(fc - c) - (c - radius);
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    if (d > 0.0) return half4(0.0);
    float edge = -d;
    float2 uv = fc / size.x;
    // condensation: a soft milky band hugging the rim, breathing
    float fog = exp(-edge / (size.x * 0.06)) * (0.16 + 0.06 * sin(time * 0.33));
    // ice: ridged noise (dendrites) grown from the two lower corners, sharper toward the rim
    float2 cL = float2(0.0, size.y); float2 cR = float2(size.x, size.y);
    float corner = max(exp(-length(fc - cL) / (size.x * 0.42)), exp(-length(fc - cR) / (size.x * 0.42)));
    float n = fbm(uv * 26.0);
    float ridge = 1.0 - abs(n * 2.0 - 1.0);
    ridge = pow(ridge, 6.0);
    float fern = 1.0 - abs(fbm(uv * 60.0 + float2(n * 3.0)) * 2.0 - 1.0);
    float ice = (ridge * 0.8 + pow(fern, 9.0) * 0.6) * smoothstep(0.15, 0.9, corner) * cold * smoothstep(size.x * 0.25, 0.0, edge - size.x * 0.02);
    // micro scratches: long thin anisotropic streaks (polishing marks), visible mostly where light grazes
    float2 sd = float2(0.94, 0.34);
    float along = dot(uv, sd); float across = dot(uv, float2(-sd.y, sd.x));
    float s1 = smoothstep(0.996, 1.0, vn(float2(across * 900.0, along * 6.0))) * 0.6;
    float s2 = smoothstep(0.997, 1.0, vn(float2(dot(uv, float2(0.3, 0.95)) * 1200.0, dot(uv, float2(-0.95, 0.3)) * 4.0))) * 0.4;
    float grazing = 0.35 + 0.65 * smoothstep(0.2, 0.0, abs(along - 0.55 - head.x * 0.002));
    float scr = (s1 + s2) * grazing;
    // cabin reflection: dim seat-back silhouettes + two warm reading lights, drifting with the head
    float2 rp = (fc + head * 3.0) / size;
    float seats = smoothstep(0.62, 0.60, rp.y + 0.03 * sin(rp.x * 18.0)) * smoothstep(0.30, 0.36, rp.y) * 0.05;
    float lamp = exp(-length(rp - float2(0.28, 0.16)) * 22.0) * 0.35 + exp(-length(rp - float2(0.74, 0.12)) * 30.0) * 0.18;
    float nightK = 1.0 - day;
    float3 col = float3(0.92, 0.95, 1.0) * (fog + ice * 0.85 + scr * 0.5) + float3(1.0, 0.88, 0.70) * lamp * (0.25 + 0.75 * nightK) + float3(0.6, 0.62, 0.66) * seats * (0.3 + 0.7 * nightK);
    float a = clamp(fog + ice * 0.8 + scr * 0.45 + lamp * 0.5 + seats, 0.0, 0.9);
    return half4(col * a, a);
}
"""
    const val CITY = """
uniform float2 size;
uniform float time;
uniform float day;
uniform float heading;
float h21(float2 p) { p = fract(p * float2(127.1, 311.7)); p += dot(p, p + 19.19); return fract(p.x * p.y); }
// height of the block at ground point g (in block units); 0 = street
float bh(float2 g) {
    float2 cell = floor(g);
    float2 f = fract(g);
    // streets every cell + avenues every 5
    float street = step(f.x, 0.16) + step(f.y, 0.16);
    float ave = step(fract(g.x / 5.0), 0.05) + step(fract(g.y / 5.0), 0.05);
    if (street + ave > 0.0) return 0.0;
    float r = h21(cell);
    // CBD bump toward a district centre that slowly passes under the aircraft
    float2 cbd = float2(14.0, 6.0);
    float dist = length(cell - cbd) / 14.0;
    float tall = exp(-dist * dist * 1.6);
    // sub-lots: some cells split into two buildings
    float split = step(0.6, h21(cell + 9.0));
    float sub = split * step(0.5, f.x);
    float rr = h21(cell + sub * 3.7);
    return (0.15 + rr * rr * 1.1 + tall * (0.6 + 2.6 * pow(r, 3.0))) * step(0.08, rr);
}
half4 main(float2 fc) {
    float2 uv = fc / size;
    // oblique view from cruise: ground coords; screen up = further away (perspective squash)
    float persp = 1.0 / (0.55 + 0.9 * (1.0 - uv.y));
    float2 g = float2((uv.x - 0.5) * 9.0 * persp, (1.0 - uv.y) * 11.0 * persp);
    float ch = cos(heading), sh = sin(heading);
    g = float2(g.x * ch - g.y * sh, g.x * sh + g.y * ch) + float2(time * 0.22, time * 0.05);
    // heightfield parallax: march back toward the viewer, a building of height h covers k*h of ground
    float2 stepDir = float2(-sh, -ch) * 0.06;
    float hit = -1.0; float wallSide = 0.0; float hitH = 0.0;
    float2 gp = g;
    for (int i = 0; i < 24; i++) {
        float2 p = g + stepDir * float(i);
        float h = bh(p);
        if (h * 0.9 > float(i) * 0.06) { hit = float(i); hitH = h; gp = p; wallSide = (float(i) * 0.06 < h * 0.9 - 0.06) ? 1.0 : 0.0; break; }
    }
    float nightK = 1.0 - day;
    float3 ground = mix(float3(0.24, 0.26, 0.25), float3(0.02, 0.025, 0.035), nightK);
    float3 col = ground;
    float2 f = fract(g);
    // streets with moving car light streaks at night
    if (hit < 0.0) {
        float onAve = step(fract(g.x / 5.0), 0.05) + step(fract(g.y / 5.0), 0.05);
        float lane = fract(g.x * 0.5 + time * 0.6 + floor(g.y) * 0.37);
        float cars = smoothstep(0.93, 1.0, lane) * (0.4 + onAve);
        col = mix(float3(0.30, 0.31, 0.32), float3(0.05, 0.05, 0.06), nightK) + float3(1.0, 0.72, 0.35) * cars * nightK * 1.2 + float3(0.9, 0.95, 1.0) * cars * 0.15 * day;
        col += float3(0.95, 0.6, 0.25) * (onAve * 0.10) * nightK;
    } else {
        float shade = wallSide > 0.5 ? 0.55 : 1.0;
        float r = h21(floor(gp));
        float3 roof = mix(float3(0.62, 0.63, 0.66), float3(0.80, 0.79, 0.76), r) * (0.85 + 0.15 * hitH / 3.0);
        float3 wall = float3(0.42, 0.44, 0.48) * (0.8 + 0.3 * r);
        col = (wallSide > 0.5 ? wall : roof) * day * shade + float3(0.03, 0.035, 0.05) * nightK;
        // windows: grid on walls, lit at night by hash
        float2 w = fract(gp * float2(9.0, 9.0) + float2(0.0, hit * 0.9));
        float win = step(0.25, w.x) * step(w.x, 0.75) * step(0.3, w.y) * step(w.y, 0.8);
        float lit = step(0.55, h21(floor(gp * 9.0) + floor(hit)));
        col += float3(1.0, 0.82, 0.55) * win * lit * nightK * (wallSide > 0.5 ? 0.9 : 0.25);
        col += float3(0.6, 0.75, 0.9) * win * day * 0.08 * (wallSide > 0.5 ? 1.0 : 0.0);
        // rooftop aircraft-warning lights on the tall ones
        col += float3(1.0, 0.15, 0.1) * step(2.0, hitH) * smoothstep(0.93, 1.0, sin(time * 3.0 + r * 30.0)) * nightK * step(wallSide, 0.5) * 0.8;
    }
    // aerial perspective + light pollution glow at night
    float haze = smoothstep(0.0, 1.0, uv.y < 0.5 ? (0.5 - uv.y) * 2.0 : 0.0);
    float3 hz = mix(float3(0.70, 0.76, 0.85), float3(0.12, 0.09, 0.08), nightK);
    col = mix(col, hz, haze * 0.75 + 0.12);
    col += float3(0.9, 0.55, 0.25) * nightK * 0.10 * (1.0 - uv.y * 0.5);
    return half4(clamp(col, 0.0, 1.0), 1.0);
}
"""
}

private val refractCache = HashMap<Int, RuntimeShader>()

/** Outside view through thick acrylic: rim refraction + dispersion (no-op before Android 13). */
fun Modifier.acrylicRefraction(radiusPx: Float): Modifier = this.graphicsLayer {
    if (Build.VERSION.SDK_INT >= 33 && size.minDimension > 4f) {
        renderEffect = runCatching {
            val s = refractCache.getOrPut(0) { RuntimeShader(Prog.REFRACT) }
            s.setFloatUniform("size", size.width, size.height)
            s.setFloatUniform("radius", radiusPx.coerceAtMost(size.minDimension / 2f))
            RenderEffect.createRuntimeShaderEffect(s, "content").asComposeRenderEffect()
        }.getOrNull()
    }
}

/** Ice, fog, scratches and cabin reflection on the pane (Android 13+). */
@Composable
fun PaneOverlay(modifier: Modifier, radiusPx: Float, timeSec: Float, day: Float, head: Offset, cold: Float = 1f) {
    if (Build.VERSION.SDK_INT < 33) return
    val shader = remember { runCatching { RuntimeShader(Prog.PANE) }.getOrNull() } ?: return
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(modifier.fillMaxSize()) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("radius", radiusPx.coerceAtMost(size.minDimension / 2f))
        shader.setFloatUniform("time", timeSec)
        shader.setFloatUniform("day", day)
        shader.setFloatUniform("head", head.x, head.y)
        shader.setFloatUniform("cold", cold)
        drawRect(brush)
    }
}

/** Dense procedural city from cruise altitude (Android 13+); returns false when unavailable. */
@Composable
fun ProcCityWindow(timeSec: Float, day: Float, headingRad: Float): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    val shader = remember { runCatching { RuntimeShader(Prog.CITY) }.getOrNull() } ?: return false
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(Modifier.fillMaxSize()) {
        shader.setFloatUniform("size", size.width, size.height)
        shader.setFloatUniform("time", timeSec)
        shader.setFloatUniform("day", day)
        shader.setFloatUniform("heading", headingRad)
        drawRect(brush)
    }
    return true
}
