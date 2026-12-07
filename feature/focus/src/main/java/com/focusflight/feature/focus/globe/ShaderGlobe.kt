package com.focusflight.feature.focus.globe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Round-3 home globe, drawn by one AGSL fragment program (Android 13+): a ray–sphere hit per pixel at the
 * panel's native resolution, so it is never blurry.
 *
 *  · NASA Blue Marble NG (day, 4096², downsampled from the 500 m GIBS mosaic) and VIIRS Black Marble
 *    (city lights) — public domain; an elevation-derived normal map (AWS Terrarium) gives fine relief by
 *    lighting only (no displacement bumps), Natural Earth borders + coastlines ride in the same texture.
 *  · a soft terminator with city lights on the night side, a Rayleigh-tinted atmosphere (rim on the disc
 *    and a halo off the limb, brighter toward the sun), Blinn ocean glint from the water mask, and a
 *    procedural 3-D fbm cloud deck that drifts slowly on its own.
 *  · styles: Terra (monochrome, default), Graphite, Silver, Satellite (true colour), City (night lights).
 *
 * Framing is GlobeMath's (same camera, FOV and centre), so the pin / routes overlay lines up exactly.
 */
object GlobeTextures {
    @Volatile var day: Bitmap? = null; private set
    @Volatile var night: Bitmap? = null; private set
    @Volatile var normal: Bitmap? = null; private set

    fun load(ctx: Context): Boolean {
        if (day != null && night != null && normal != null) return true
        return runCatching {
            fun dec(name: String, cfg: Bitmap.Config) = ctx.assets.open("earth/$name").use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = cfg; inScaled = false })
            }
            day = day ?: dec("earth_day.jpg", Bitmap.Config.ARGB_8888)
            night = night ?: dec("earth_night.jpg", Bitmap.Config.RGB_565)
            normal = normal ?: dec("earth_normal.png", Bitmap.Config.ARGB_8888)
            day != null && night != null && normal != null
        }.getOrDefault(false)
    }
}

/** View-space key light per style (upper left, terminator on the right third; City sits mostly in the night). */
internal fun globeLightView(mode: Int): FloatArray {
    val v = if (mode == 4) floatArrayOf(0.95f, 0.25f, -0.45f) else floatArrayOf(-0.62f, 0.42f, 0.60f)
    val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); return floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
}

/** World-from-view rotation rows for a globe whose (viewLat, viewLon) faces the camera (inverse of GlobeMath.project). */
internal fun worldFromView(viewLatDeg: Float, viewLonDeg: Float): Array<FloatArray> {
    val a = Math.toRadians(viewLatDeg.toDouble()); val b = Math.toRadians(viewLonDeg.toDouble())
    // Rx(-a)
    val rx = arrayOf(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, cos(a), sin(a)), doubleArrayOf(0.0, -sin(a), cos(a)))
    // Ry(b): x' = x cos b + z sin b ; z' = -x sin b + z cos b
    val ry = arrayOf(doubleArrayOf(cos(b), 0.0, sin(b)), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-sin(b), 0.0, cos(b)))
    return Array(3) { i -> FloatArray(3) { j -> (0..2).sumOf { k -> ry[i][k] * rx[k][j] }.toFloat() } }
}

internal fun mulRows(m: Array<FloatArray>, v: FloatArray) = FloatArray(3) { i -> m[i][0] * v[0] + m[i][1] * v[1] + m[i][2] * v[2] }

@RequiresApi(33)
private object GlobeProgram {
    const val SRC = """
uniform shader dayTex;
uniform shader nightTex;
uniform shader normTex;
uniform float2 res;
uniform float cy;
uniform float camD;
uniform float tanHalf;
uniform float3 r0;
uniform float3 r1;
uniform float3 r2;
uniform float3 lightV;
uniform float3 lightW;
uniform float mode;
uniform float bright;
uniform float time;
uniform float appear;
uniform float2 daySize;
uniform float2 nightSize;
uniform float2 normSize;

float hash(float3 p) {
    p = fract(p * 0.3183099 + float3(0.1, 0.2, 0.3));
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float vnoise(float3 x) {
    float3 i = floor(x); float3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i), b = hash(i + float3(1,0,0)), c = hash(i + float3(0,1,0)), d = hash(i + float3(1,1,0));
    float e = hash(i + float3(0,0,1)), g = hash(i + float3(1,0,1)), h = hash(i + float3(0,1,1)), k = hash(i + float3(1,1,1));
    return mix(mix(mix(a, b, f.x), mix(c, d, f.x), f.y), mix(mix(e, g, f.x), mix(h, k, f.x), f.y), f.z);
}
float fbm(float3 p) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < 5; i++) { s += a * vnoise(p); p = p * 2.03 + float3(1.7, 9.2, 3.1); a *= 0.5; }
    return s;
}

half4 main(float2 fc) {
    float aspect = res.x / res.y;
    float nx = (fc.x - res.x * 0.5) / (res.x * 0.5);
    float ny = (cy - fc.y) / (res.y * 0.5);
    float3 dir = normalize(float3(nx * tanHalf * aspect, ny * tanHalf, -1.0));
    float3 o = float3(0.0, 0.0, camD);
    float b = dot(o, dir);
    float c = dot(o, o) - 1.0;
    float disc = b * b - c;
    float3 atmoCol = float3(0.38, 0.60, 1.00);
    if (disc < 0.0) {
        // off the limb: atmosphere halo, brighter on the sun side
        float dmin = sqrt(max(dot(o, o) - b * b, 0.0));
        float hgt = dmin - 1.0;
        float3 limbN = normalize(o + dir * (-b));
        float sunSide = smoothstep(-0.55, 0.75, dot(limbN, lightV));
        float g = exp(-hgt * 34.0) * 0.55 + exp(-hgt * 9.0) * 0.10;
        float3 col = atmoCol * g * (0.18 + 0.82 * sunSide) * appear;
        float a = clamp(g * (0.25 + 0.75 * sunSide), 0.0, 1.0) * appear;
        return half4(col * bright, a);
    }
    float t = -b - sqrt(disc);
    float3 pv = o + dir * t;                         // view space hit
    float3 pw = float3(dot(r0, pv), dot(r1, pv), dot(r2, pv)); // world space
    float3 dw = float3(dot(r0, dir), dot(r1, dir), dot(r2, dir));
    float3 V = -dw;
    float lat = asin(clamp(pw.y, -1.0, 1.0));
    float lon = atan(pw.x, pw.z);
    float2 uv = float2(lon / 6.2831853 + 0.5, 0.5 - lat / 3.1415927);

    float3 dayC = float3(dayTex.eval(uv * daySize).rgb);
    float3 nightC = float3(nightTex.eval(uv * nightSize).rgb);
    float3 nm = float3(normTex.eval(uv * normSize).rgb);
    float water = step(0.5, nm.b);
    float lines = clamp((nm.b - water * 0.502) * 2.008, 0.0, 1.0);

    // relief normal from the normal map (tangent frame: east, north)
    float3 east = float3(cos(lon), 0.0, -sin(lon));
    float3 north = float3(-sin(lat) * sin(lon), cos(lat), -sin(lat) * cos(lon));
    float2 tn = (nm.rg - 0.5) * 2.0;
    float3 n = normalize(pw + (east * tn.x + north * tn.y) * (1.0 - water) * 0.9);

    float sunGeo = dot(pw, lightW);
    float dayK = smoothstep(-0.10, 0.22, sunGeo);
    float diff = clamp(dot(n, lightW), 0.0, 1.0);
    float lum = dot(dayC, float3(0.30, 0.55, 0.15));

    float3 alb;
    float nightK = 1.0;
    float cloudK = 0.55;
    if (mode < 0.5) {            // Terra: monochrome relief
        float land = pow(lum, 0.85) * 1.25 + 0.04;
        float3 ocean = float3(0.030, 0.040, 0.055) + lum * 0.18;
        alb = mix(float3(land) * float3(0.98, 0.99, 1.02), ocean, water);
    } else if (mode < 1.5) {     // Graphite: darker
        float land = pow(lum, 0.9) * 0.85 + 0.025;
        alb = mix(float3(land), float3(0.018, 0.022, 0.03) + lum * 0.10, water);
        cloudK = 0.4;
    } else if (mode < 2.5) {     // Silver: bright polished
        float land = pow(lum, 0.75) * 1.45 + 0.10;
        alb = mix(float3(land), float3(0.16, 0.17, 0.19) + lum * 0.35, water);
        cloudK = 0.45;
    } else if (mode < 3.5) {     // Satellite: true colour, a touch more contrast
        float3 sc = pow(dayC, float3(1.08)) * 1.18;
        alb = mix(float3(lum), sc, 0.92);
        cloudK = 0.85;
    } else {                     // City: night lights
        alb = mix(float3(lum * 0.55), float3(0.02, 0.03, 0.05) + lum * 0.1, water);
        nightK = 1.9;
        cloudK = 0.25;
    }

    float3 col = alb * (0.035 + 1.08 * diff * dayK) + alb * 0.04 * (1.0 - dayK);
    // ocean glint
    float3 H = normalize(lightW + V);
    float sp = pow(max(dot(pw, H), 0.0), 160.0) * 1.1 + pow(max(dot(pw, H), 0.0), 24.0) * 0.06;
    col += float3(1.0, 0.97, 0.92) * sp * water * dayK * (mode > 3.5 ? 0.3 : 1.0);
    // city lights on the night side (warm), lines faint
    float nightSide = 1.0 - smoothstep(-0.18, 0.08, sunGeo);
    col += nightC * float3(1.0, 0.86, 0.62) * nightSide * 1.25 * nightK;
    col += float3(0.85, 0.86, 0.9) * lines * (0.16 * dayK + 0.06) * (1.0 - water * 0.4);

    // drifting cloud deck (3-D fbm so there is no seam), lit by the sun, slowly rotating
    float ca = time * 0.0035;
    float3 cp = float3(pw.x * cos(ca) - pw.z * sin(ca), pw.y, pw.x * sin(ca) + pw.z * cos(ca));
    float cf = fbm(cp * 3.2 + float3(0.0, 0.0, time * 0.002));
    float band = 0.75 + 0.25 * cos(lat * 6.0);
    float cloud = smoothstep(0.52, 0.78, cf * band) * cloudK;
    float cDiff = clamp(dot(pw, lightW) * 0.9 + 0.1, 0.0, 1.0);
    col = mix(col, float3(0.92, 0.94, 0.97) * (0.05 + 0.95 * cDiff * dayK), cloud);

    // atmospheric rim scattering on the disc
    float mu = clamp(dot(pw, V), 0.0, 1.0);
    float fres = pow(1.0 - mu, 3.2);
    col += atmoCol * fres * (0.10 + 0.55 * smoothstep(-0.3, 0.7, sunGeo)) * appear;
    // limb darkening toward the very edge, then a soft filmic shoulder
    col *= 0.78 + 0.22 * pow(mu, 0.35);
    col = col * bright;
    col = col / (1.0 + col * 0.35) * 1.18;
    // anti-aliased silhouette
    float edge = smoothstep(0.0, 0.03, sqrt(disc));
    return half4(clamp(col, 0.0, 1.0) * edge, edge);
}
"""

    fun create(): RuntimeShader? = runCatching { RuntimeShader(SRC) }.getOrNull()
}

/** True when this device can draw the AGSL globe (API 33+, shader compiled, textures decodable). */
object ShaderGlobeSupport {
    @Volatile var failed = false
    val possible: Boolean get() = Build.VERSION.SDK_INT >= 33 && !failed
}

/**
 * @param mode 0 Terra · 1 Graphite · 2 Silver · 3 Satellite · 4 City
 */
@Composable
fun ShaderGlobe(
    orientation: () -> Pair<Float, Float>,
    mode: Int,
    brightness: () -> Float,
    appear: () -> Float = { 1f },
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    onReady: () -> Unit = {},
    onFail: () -> Unit = {},
    /** Round 4: width the camera is framed for (the canvas may be wider while the globe is zoomed out). */
    camW: Float? = null,
) {
    if (Build.VERSION.SDK_INT < 33) { LaunchedEffect(Unit) { onFail() }; return }
    val ctx = LocalContext.current
    var ready by remember { mutableStateOf(GlobeTextures.day != null) }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val ok = withContext(Dispatchers.IO) { GlobeTextures.load(ctx) }
        if (ok) { ready = true; onReady() } else { ShaderGlobeSupport.failed = true; onFail() }
    }
    LaunchedEffect(animate) {
        val t0 = System.nanoTime()
        while (animate) withFrameNanos { time = (it - t0) / 1e9f + 40f }
    }
    if (!ready) return
    val program = remember { GlobeProgram.create() }
    if (program == null) { LaunchedEffect(Unit) { ShaderGlobeSupport.failed = true; onFail() }; return }
    val inputs = remember {
        val d = GlobeTextures.day!!; val n = GlobeTextures.night!!; val m = GlobeTextures.normal!!
        fun bs(b: Bitmap) = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
            if (Build.VERSION.SDK_INT >= 34) maxAnisotropy = 4
        }
        program.setInputShader("dayTex", bs(d)); program.setInputShader("nightTex", bs(n)); program.setInputShader("normTex", bs(m))
        program.setFloatUniform("daySize", d.width.toFloat(), d.height.toFloat())
        program.setFloatUniform("nightSize", n.width.toFloat(), n.height.toFloat())
        program.setFloatUniform("normSize", m.width.toFloat(), m.height.toFloat())
        true
    }
    inputs.hashCode()
    val brush = remember(program) { ShaderBrush(program) }
    val tanHalf = remember { tan(Math.toRadians(GlobeMath.FOV_V_DEG / 2)).toFloat() }
    Canvas(modifier.fillMaxSize()) {
        val (vLat, vLon) = orientation()
        val m = worldFromView(vLat, vLon)
        val lv = globeLightView(mode)
        val lw = mulRows(m, lv)
        program.setFloatUniform("res", size.width, size.height)
        program.setFloatUniform("cy", size.height * GlobeMath.CENTER_Y)
        program.setFloatUniform("camD", GlobeMath.cameraDistance(camW ?: size.width, size.height).toFloat())
        program.setFloatUniform("tanHalf", tanHalf)
        program.setFloatUniform("r0", m[0][0], m[0][1], m[0][2])
        program.setFloatUniform("r1", m[1][0], m[1][1], m[1][2])
        program.setFloatUniform("r2", m[2][0], m[2][1], m[2][2])
        program.setFloatUniform("lightV", lv[0], lv[1], lv[2])
        program.setFloatUniform("lightW", lw[0], lw[1], lw[2])
        program.setFloatUniform("mode", mode.toFloat())
        program.setFloatUniform("bright", brightness())
        program.setFloatUniform("time", time)
        program.setFloatUniform("appear", appear())
        drawRect(brush)
    }
}
