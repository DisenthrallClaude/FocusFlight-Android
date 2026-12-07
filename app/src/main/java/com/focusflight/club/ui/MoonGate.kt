package com.focusflight.club.ui

import com.focusflight.core.designsystem.tapProbe
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.tx
import com.focusflight.core.designsystem.FFAudio
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.Sfx
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/*
 * Launch gate — "the liquid-glass moon".
 *
 * Interaction model referenced from Appllama/liquid-glass-screens (Cookbook 2 "Astro", docs/MOTION_SPEC.md):
 * a huge glass sphere on the bottom edge that the finger carries 1:1 up into a button, radius as a straight
 * function of travel, rubber band at both ends, a release decided by position + 0.18 × velocity, an
 * under-damped landing spring fed with the release velocity, a force-driven caustic, a sky glow that dies as
 * the glass rises, blur-wipe copy and a vortex that swallows the stickers when it falls back.
 * That project is GPL-3.0: no code, shader or artwork is taken from it — this file is an independent Kotlin /
 * AGSL implementation (see NOTICE). The moon surface, the night sky and every aviation sticker are drawn
 * procedurally here.
 */

private const val DESIGN_W = 402f
private const val DESIGN_H = 874f

/** Spring of the landing (spec: damping 15, stiffness 120, mass 1.05 → ζ ≈ 0.67, k/m ≈ 114). */
private fun <T> landSpring(reduce: Boolean) = if (reduce) spring<T>(dampingRatio = 1f, stiffness = 160f) else spring<T>(dampingRatio = 0.668f, stiffness = 114f)

/** One aviation sticker of the plume. */
private class Sticker(val kind: Int, val size: Float, var img: StickerImage? = null) {
    // physics (round 4: per image, see StickerBank)
    val mass: Float get() = img?.mass ?: 1f
    val dragK: Float get() = img?.drag ?: 0.07f
    val springK: Float get() = img?.spring ?: 2.0f
    val bounce: Float get() = img?.bounce ?: 0.4f
    val spinK: Float get() = img?.spin ?: 1.5f
    var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
    var rot = 0f; var spin = 0f; var scale = 0f; var alpha = 0f
    var hx = 0f; var hy = 0f
    var alive = false
    // vortex
    var vortex = false; var vt = 0f; var vDelay = 0f; var vDur = 0f; var r0 = 0f; var th0 = 0f; var wind = 0f
}

/** The sticker set of one gate: rebuilt once the image bank is decoded. */
private class StickerField { var st: List<Sticker> = buildStickers(StickerBank.loaded() ?: emptyList()) }

/** Placeholder (no images in assets/stickers): the 6 vector stickers, each twice at different sizes. */
private val PLACEHOLDER_SIZES = floatArrayOf(98f, 86f, 78f, 92f, 72f, 64f, 58f, 66f, 54f, 60f, 50f, 46f)

/** One slot per image, biggest first (108 → 60 du); which image lands in which slot is shuffled per plume. */
private fun buildStickers(bank: List<StickerImage>): List<Sticker> =
    if (bank.isEmpty()) PLACEHOLDER_SIZES.mapIndexed { i, sz -> Sticker(i % 6, sz) }
    else {
        val chosen = StickerBank.pick(bank, Random(System.nanoTime()))
        val n = chosen.size
        chosen.mapIndexed { i, im -> Sticker(-1, (108f - 48f * (if (n > 1) i / (n - 1f) else 0f)) * (if (n > 16) (16f / n).coerceAtLeast(0.6f) else 1f), im) }
    }

private class Mote(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val max: Float)

private val SLOT_SIZES = floatArrayOf(104f, 82f, 76f, 93f, 87f, 68f, 46f, 58f, 52f, 55f, 98f, 49f, 43f, 54f, 36f, 91f, 47f, 41f, 35f, 62f,
    85f, 32f, 50f, 30f, 39f, 27f, 44f, 24f, 71f, 40f, 33f, 64f, 29f, 57f, 45f, 26f, 79f, 31f, 22f, 37f)

/**
 * @param freeze for screenshots: pin travel p (0 gate … 1 open), or -1 to freeze mid-vortex.
 * @param autopilot demo recordings: carries the moon up by itself, holds, then enters.
 */
@Composable
fun MoonGate(onEnter: () -> Unit, freeze: Float? = null, autopilot: Boolean = false, reduceMotion: Boolean = false) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val p = remember { Animatable(freeze?.coerceIn(0f, 1f) ?: 0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var touching by remember { mutableStateOf(false) }
    var fingerV by remember { mutableFloatStateOf(0f) }
    var caustic by remember { mutableFloatStateOf(if (freeze != null && freeze in 0.2f..0.8f) 0.75f else 0f) }
    var causticTilt by remember { mutableFloatStateOf(0f) }
    var time by remember { mutableFloatStateOf(0f) }
    var landed by remember { mutableStateOf(freeze != null && freeze >= 0.97f) }
    var leaving by remember { mutableStateOf(false) }
    var frame by remember { mutableLongStateOf(0L) }
    val copyIn = remember { Animatable(if (landed) 1f else 0f) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // 16 small WebPs (≤384 px) decode in well under 100 ms; loading up front keeps screenshots / first plume exact
    val field = remember { StickerBank.load(ctx); StickerField() }
    val motes = remember { ArrayList<Mote>() }
    var feed by remember { mutableFloatStateOf(0f) }
    var vortexAt by remember { mutableLongStateOf(0L) }
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) MoonProgram.create() else null }
    val art = remember { StickerArt() }
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF02030A))) {
        val W = constraints.maxWidth.toFloat(); val H = constraints.maxHeight.toFloat()
        val sx = W / DESIGN_W; val sy = H / DESIGN_H
        val R0 = 245f * sx; val R1 = 44f * sx; val CY0 = H; val CY1 = 0.469f * H
        val travel = CY0 - CY1

        fun radius(pp: Float): Float {
            val r = R0 + (R1 - R0) * pp
            return if (pp > 1f) { val over = (pp - 1f) * travel; 32f * sx + (R1 - 32f * sx) * exp(-over / (40f * sy)) } else r
        }

        // ---- frame loop: caustic easing, sticker plume / vortex, motes ----
        LaunchedEffect(Unit) {
            var last = 0L
            var lastP = p.value; var lastV = 0f
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceIn(0.001f, 0.05f)
                last = t; frame = t
                if (freeze == null) time += dt else time = 12f
                val vP = (p.value - lastP) / dt * travel   // px/s of the sphere
                val acc = (vP - lastV) / dt
                lastP = p.value; lastV = vP
                if (freeze == null) {
                    // caustic answers force: finger push while touching, deceleration in free flight
                    val target = if (touching) min(1f, abs(fingerV) / (430f * sy)) else if (abs(vP) > 1f && acc * vP < 0f) min(1f, abs(acc) / (12000f * sy)) else 0f
                    caustic += (target - caustic) * (if (target > caustic) 0.22f else 0.12f)
                    causticTilt += ((0.42f * tanh(dragX / (150f * sx))) - causticTilt) * 0.15f
                }
                feed *= Math.pow(0.08, dt.toDouble()).toFloat()
                // screenshot of the vortex: hold the frame ~0.28 s into the swallow
                if (freeze != null) return@withFrameNanos   // screenshots: the sticker field is pre-simulated below
                stepStickers(field.st, motes, dt, landed && !leaving, W, H, CY1, R1, sx, onEnter = { feed += it })
            }
        }
        // landed / un-landed are decided from position
        LaunchedEffect(Unit) {
            while (true) {
                withFrameNanos { }
                val pv = p.value
                if (!landed && pv > 0.97f && !touching) {
                    landed = true; leaving = false
                    haptics.pop(); FFAudio.play(Sfx.Chime, 0.7f)
                    launchPlume(field.st, W, CY1, sx)
                    scope.launch { copyIn.animateTo(1f, tween(520, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))) }
                }
                if (landed && pv < 0.78f) {
                    landed = false; leaving = true
                    startVortex(field.st, W, H)
                    FFAudio.play(Sfx.Swipe)
                    scope.launch { copyIn.animateTo(0f, tween(240)) }
                }
            }
        }
        // screenshot of the vortex: plume first, then swallow it, freeze mid-way
        // Screenshots: simulate the sticker field at a fixed 60 Hz step instead of waiting on the (very slow,
        // software-rendered) CI frame clock, so the open state shows the settled plume and the vortex is caught
        // ~0.28 s into the swallow — exactly what a phone shows at those moments.
        LaunchedEffect(freeze) {
            val step = 1f / 60f
            if (freeze != null && freeze >= 0.97f) {
                launchPlume(field.st, W, CY1, sx)
                repeat(150) { stepStickers(field.st, motes, step, true, W, H, CY1, R1, sx, onEnter = { }) }
            }
            if (freeze != null && freeze < 0f) {
                p.snapTo(1f); landed = true; launchPlume(field.st, W, CY1, sx)
                repeat(150) { stepStickers(field.st, motes, step, true, W, H, CY1, R1, sx, onEnter = { }) }
                p.snapTo(0.55f); landed = false; leaving = true; startVortex(field.st, W, H)
                repeat(17) { stepStickers(field.st, motes, step, false, W, H, CY1, R1, sx, onEnter = { feed += it }) }
                vortexAt = frame
            }
        }
        LaunchedEffect(autopilot) {
            if (!autopilot) return@LaunchedEffect
            delay(1600)
            touching = true
            p.animateTo(0.55f, tween(700)) { fingerV = 900f * sy }
            touching = false; fingerV = 0f
            p.animateTo(1f, landSpring(reduceMotion), initialVelocity = 1.2f)
            delay(2600); FFAudio.play(Sfx.Confirm); onEnter()
        }

        val pv = p.value
        val r = radius(pv)
        val cy = CY0 + (CY1 - CY0) * pv.coerceAtMost(1.05f)
        val cx = W / 2f + 150f * sx * tanh(dragX / (150f * sx))
        val glow = 1f - ss(0.04f, 0.70f, pv)
        val causticFade = ss(100f * sx, 190f * sx, r)

        // ---- the sky + moon ----
        // round 4 tiers: High = full-res AGSL, Medium = AGSL at half resolution (¼ of the pixels), Low = no shader
        val perf = com.focusflight.core.designsystem.FFPerf
        val useShader = shader != null && Build.VERSION.SDK_INT >= 33 && perf.moonShader
        val half = useShader && perf.moonHalfRes
        if (half) Canvas(Modifier.fillMaxSize(0.5f).graphicsLayer { scaleX = 2f; scaleY = 2f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }) {
            frame.hashCode()
            if (shader != null && Build.VERSION.SDK_INT >= 33) {
                MoonProgram.bind(shader, size, Offset(cx * 0.5f, cy * 0.5f), r * 0.5f, pv.coerceIn(0f, 1f), time, glow, caustic * causticFade, causticTilt, sx * 0.5f, feed)
                drawRect(ShaderBrush(shader))
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            frame.hashCode()
            if (half) Unit
            else if (useShader && shader != null && Build.VERSION.SDK_INT >= 33) {
                MoonProgram.bind(shader, size, Offset(cx, cy), r, pv.coerceIn(0f, 1f), time, glow, caustic * causticFade, causticTilt, sx, feed)
                drawRect(ShaderBrush(shader))
            } else drawMoonFallback(Offset(cx, cy), r, glow, time)
            // "plane" glyph inside the button once it has shrunk
            val gA = 1f - ss(1.2f * R1, 1.7f * R1, r)
            if (gA > 0.01f) drawPlaneGlyph(Offset(cx, cy), R1 * 0.42f, gA)
            // stickers + motes
            drawStickers(field.st, motes, art, sx)
        }

        // ---- gesture: 1:1 carry, rubber band, velocity-fed spring ----
        if (freeze == null && !autopilot) Box(
            Modifier.fillMaxSize().tapProbe("moon-gate").pointerInput(Unit) {
                val tracker = VelocityTracker()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // the moon / button only: ignore touches far from it (the CTA stays tappable)
                    val pr = radius(p.value); val pcy = CY0 + (CY1 - CY0) * p.value
                    if (hypot(down.position.x - W / 2f, down.position.y - pcy) > pr + 40f * sx && !(p.value < 0.05f && down.position.y > H * 0.55f)) return@awaitEachGesture
                    touching = true
                    tracker.resetTracking(); tracker.addPosition(down.uptimeMillis, down.position)
                    scope.launch { p.stop() }
                    var raw = p.value
                    var shown = raw
                    val x0 = down.position.x
                    val y0 = down.position.y
                    var lastY = down.position.y
                    FFAudio.play(Sfx.TapSoft)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        // Slow devices coalesce a whole flick into one or two events (down … up): always take the
                        // movement first, including the release event's own delta, and decide from our local value
                        // rather than from p (its snapTo runs on a later dispatch).
                        tracker.addPointerInputChange(ch)
                        val dy = ch.position.y - lastY
                        lastY = ch.position.y
                        raw += -dy / travel
                        shown = when { raw > 1f -> 1f + (raw - 1f) * 0.25f; raw < 0f -> raw * 0.25f; else -> raw }
                        dragX = ch.position.x - x0
                        if (!ch.pressed) break
                        fingerV = hypot(tracker.calculateVelocity().x, tracker.calculateVelocity().y)
                        val s0 = shown
                        scope.launch { p.snapTo(s0) }
                        ch.consume()
                    }
                    touching = false
                    val v = tracker.calculateVelocity()
                    var vHat = -v.y / travel
                    // a tracker starved of samples reports 0: fall back to the average speed of the whole stroke
                    val strokeUp = (y0 - lastY) / travel
                    if (abs(vHat) < 0.05f && strokeUp > 0.08f) vHat = 1.2f
                    val target = if (shown + 0.18f * vHat > 0.5f || (strokeUp > 0.22f && vHat > 0.4f)) 1f else 0f
                    fingerV = 0f
                    scope.launch { dragX.let { x -> Animatable(x).animateTo(0f, spring(0.6f, 200f)) { dragX = value } } }
                    if (target == 1f) haptics.engage() else haptics.tick()
                    val s1 = shown
                    scope.launch { p.snapTo(s1); p.animateTo(target, landSpring(reduceMotion), initialVelocity = vHat.coerceIn(-6f, 6f)) }
                }
            },
        )
        // ---- copy ----
        val wordA = 1f - ss(0.08f, 0.62f, pv)
        val wordBlur = 13f * ss(0.05f, 0.60f, pv)
        if (wordA > 0.01f) {
            Column(Modifier.fillMaxWidth().padding(top = 118.du).graphicsLayer { alpha = wordA }.blur(wordBlur.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Focus Flight", style = FFType.brand(34.dsp), color = FFColors.BrassLight)
                Spacer(Modifier.height(10.du))
                Text(tx("Every focus is a flight"), style = FFType.display(30.dsp), color = Color.White, textAlign = TextAlign.Center)
            }
        }
        val hintA = 1f - ss(0.06f, 0.30f, pv)
        if (hintA > 0.01f) {
            Text(
                tx("Swipe up to lift the moon"), style = FFType.label(12.dsp, FontWeight.Medium).copy(letterSpacing = 0.06.em), color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.TopCenter).offset { androidx.compose.ui.unit.IntOffset(0, (H - R0 - 64f * sy).toInt()) }.graphicsLayer { alpha = hintA * (0.6f + 0.4f * sin(time * 2.2f)); translationY = -0.04f * r * caustic }
                    .blur((12f * (1f - hintA)).dp),
            )
        }
        if (copyIn.value > 0.01f) {
            val k = copyIn.value
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 150.du).graphicsLayer { alpha = k }.blur((14f * (1f - k)).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tx("Cleared for departure"), style = FFType.display(26.dsp), color = Color.White, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.du))
                WipeLines(listOf(tx("Pick a destination within reach."), tx("Tear your boarding pass."), tx("Fly until you land — focused.")), reduceMotion)
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 70.du, start = 40.du, end = 40.du).graphicsLayer { alpha = k; translationY = (1f - k) * 24f * density }) {
                MetalButton(tx("Enter FocusFlight"), { FFAudio.play(Sfx.SeatbeltClick); onEnter() }, height = 50.du)
            }
        }

        // tap the button itself once open
        if (landed && freeze == null) Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset((cx - R1).toInt(), (cy - R1).toInt()) }
                .wrapContentSize().padding(0.dp)
                .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); FFAudio.play(Sfx.Confirm); onEnter() } }
                .then(Modifier.graphicsLayer { }),
        ) { Spacer(Modifier.padding(with(androidx.compose.ui.platform.LocalDensity.current) { R1.toDp() })) }
    }
}

/** Third line of the copy: a positional blur wipe left → right, hold, blur out, next line. */
@Composable
private fun WipeLines(lines: List<String>, reduce: Boolean) {
    var idx by remember { mutableStateOf(0) }
    val wipe = remember { Animatable(0f) }
    val out = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            out.snapTo(0f)
            if (reduce) wipe.snapTo(1f) else { wipe.snapTo(0f); wipe.animateTo(1f, tween(560, easing = CubicBezierEasing(0.16f, 0.42f, 0.40f, 1f))) }
            delay(1950)
            out.animateTo(1f, tween(400))
            delay(460)
            idx = (idx + 1) % lines.size
        }
    }
    val text = lines[idx]
    Box {
        // blurred copy ahead of the wipe front
        Text(text, style = FFType.label(13.dsp), color = FFColors.Silver100, textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = 1f - out.value }
                .blur((26f * (1f - wipe.value) + 19f * out.value).dp)
                .drawWithContent { drawContent(); drawRect(Brush.horizontalGradient(0f to Color.Transparent, (wipe.value * 1.34f - 0.34f).coerceIn(0f, 1f) to Color.Transparent, (wipe.value * 1.34f).coerceIn(0f, 1f) to Color.Black, 1f to Color.Black), blendMode = BlendMode.DstIn) })
        // sharp copy behind the front
        Text(text, style = FFType.label(13.dsp), color = FFColors.Silver100, textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = 1f - out.value }
                .blur((19f * out.value).dp)
                .drawWithContent { drawContent(); drawRect(Brush.horizontalGradient(0f to Color.Black, (wipe.value * 1.34f - 0.34f).coerceIn(0f, 1f) to Color.Black, (wipe.value * 1.34f).coerceIn(0f, 1f) to Color.Transparent, 1f to Color.Transparent), blendMode = BlendMode.DstIn) })
    }
}

private fun Random.rf(a: Float, b: Float): Float = a + nextFloat() * (b - a)

private fun ss(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

// ------------------------------------------------------------------------------------------------ plume

private fun launchPlume(st: List<Sticker>, w: Float, cy1: Float, sx: Float) {
    val rnd = Random(System.nanoTime())
    // every image exactly once, in a fresh random slot each time the plume launches
    val bank = StickerBank.loaded()
    if (bank != null && bank.isNotEmpty() && st.all { it.img != null }) {
        val imgs = StickerBank.pick(bank, rnd)
        if (imgs.size == st.size) st.forEachIndexed { i, s -> s.img = imgs[i] }
    }
    val homes = stickerHomes(st, w, cy1, sx, rnd)
    st.forEachIndexed { i, s ->
        val t = i / st.size.toFloat()
        val speck = rnd.nextInt(5) == 0
        s.alive = true; s.vortex = false
        s.x = w / 2 + rnd.rf(-26f, 26f) * sx; s.y = cy1 + (if (speck) -60f else rnd.rf(-26f, 26f)) * sx
        s.scale = if (speck) 0.16f else 0.34f
        val ang = Math.toRadians((rnd.rf(-34f, 34f) - 90f).toDouble())
        val sp = rnd.rf(90f, 290f) * sx
        s.vx = (cos(ang) * sp).toFloat(); s.vy = (sin(ang) * sp).toFloat()
        s.hx = homes[i].x; s.hy = homes[i].y
        s.rot = rnd.rf(-0.31f, 0.31f); s.spin = rnd.rf(-s.spinK, s.spinK); s.alpha = 0f
        s.vt = -(0.35f + t * 40 * 0.03f) // emission delay: 350 ms + 30 ms per sticker
    }
}

/**
 * Where each sticker settles once the moon has become the button: a loose, non-overlapping constellation in the
 * band between the "Cleared for departure" copy and the Enter button, biggest pieces placed first and kept out of
 * the button's halo — so nothing ever sits on the text or the CTA.
 */
private fun stickerHomes(st: List<Sticker>, w: Float, cy1: Float, sx: Float, rnd: Random): List<Offset> {
    val du = sx
    val top = 262f * du; val bottom = 690f * du; val left = 26f * du; val right = w - 26f * du
    val bx = w / 2f; val by = cy1
    val order = st.indices.sortedByDescending { st[it].size }
    val out = arrayOfNulls<Offset>(st.size)
    val placed = ArrayList<Pair<Offset, Float>>()
    for (i in order) {
        val r = st[i].size * du * 0.40f
        var best: Offset? = null
        for (k in 0 until 60) {
            val c = Offset(rnd.rf(left + r, right - r), rnd.rf(top + r, bottom - r))
            if (hypot(c.x - bx, c.y - by) < 58f * du + r) continue
            val slack = if (k < 40) 1f else 0.7f
            if (placed.any { (p, pr) -> hypot(c.x - p.x, c.y - p.y) < (r + pr) * slack }) continue
            best = c; break
        }
        val c = best ?: Offset(rnd.rf(left, right), rnd.rf(top, bottom))
        out[i] = c; placed += c to r
    }
    return out.map { it!! }
}

private fun startVortex(st: List<Sticker>, w: Float, h: Float) {
    val rnd = Random(System.nanoTime())
    val sign = if (rnd.nextBoolean()) 1f else -1f
    st.forEach { s ->
        if (!s.alive) return@forEach
        val dx = s.x - w / 2; val dy = s.y - h
        s.r0 = hypot(dx, dy).coerceAtLeast(1f); s.th0 = atan2(dy, dx)
        val far = min(1f, s.r0 / 900f)
        s.vDelay = 0.02f + 0.12f * far + rnd.rf(0f, 0.05f)
        s.vDur = 0.30f + 0.28f * far + rnd.rf(0f, 0.08f)
        s.wind = sign * rnd.rf(0.42f, 0.72f)
        s.vortex = true; s.vt = 0f
    }
}

private fun stepStickers(st: List<Sticker>, motes: ArrayList<Mote>, dt: Float, open: Boolean, w: Float, h: Float, cy1: Float, r1: Float, sx: Float, onEnter: (Float) -> Unit) {
    val rnd = Random.Default
    for (s in st) {
        if (!s.alive) continue
        if (s.vortex) {
            s.vt += dt
            val u = ((s.vt - s.vDelay) / s.vDur).coerceIn(0f, 1f)
            if (s.vt < s.vDelay) continue
            val r = s.r0 * (1f - u * u)
            val th = s.th0 + s.wind * ln(s.r0 / max(r, 1f))
            val nx = w / 2 + cos(th) * r; val ny = h + sin(th) * r
            val sp = hypot(nx - s.x, ny - s.y) / dt
            if (sp > 200f * sx) repeat(2 + rnd.nextInt(3)) { motes += Mote(s.x, s.y, (nx - s.x) / dt * 0.3f + rnd.rf(-40f, 40f), (ny - s.y) / dt * 0.3f + rnd.rf(-40f, 40f), 0f, rnd.rf(0.45f, 0.85f)) }
            s.vx = (nx - s.x) / dt; s.vy = (ny - s.y) / dt
            s.x = nx; s.y = ny
            s.spin += 26f * u * u * dt; s.rot += s.spin * dt
            if (r < 260f * sx) s.scale = (s.scale * (0.12f + 0.88f * (r / (260f * sx)))).coerceAtLeast(0.02f)
            if (u >= 1f) {
                s.alive = false
                onEnter(0.16f * (0.6f + 0.4f * s.size / 104f))
                repeat(5) { motes += Mote(w / 2, h, rnd.rf(-160f, 160f), rnd.rf(-260f, -60f), 0f, rnd.rf(0.4f, 0.7f)) }
            }
            continue
        }
        if (s.vt < 0f) { s.vt += dt; continue }
        if (!open) continue
        s.alpha = (s.alpha + dt * 3f).coerceAtMost(1f)
        s.scale = (s.scale + 3.6f * dt).coerceAtMost(1f)
        // buoyancy, wander, spring home, drag
        val t = (System.nanoTime() % 100_000_000_000L) / 1e9f
        // per-sticker physics: light pieces float and wander more, heavy ones settle faster
        val m = s.mass.coerceIn(0.3f, 3f)
        s.vy -= 16f * sx * dt / m
        s.vx += sin(t * 1.3f + s.size) * 11f * sx * dt / m; s.vy += cos(t * 0.9f + s.size * 0.7f) * 7f * sx * dt / m
        s.vx += (s.hx - s.x) * s.springK / m * dt; s.vy += (s.hy - s.y) * s.springK / m * dt
        val drag = Math.pow(s.dragK.toDouble().coerceIn(0.01, 0.5), dt.toDouble()).toFloat()
        s.vx *= drag; s.vy *= drag
        s.x += s.vx * dt; s.y += s.vy * dt
        // soft walls: bounce off the screen edges with the sticker's own restitution
        val half = s.size * sx * 0.45f
        if (s.x < half) { s.x = half; s.vx = abs(s.vx) * s.bounce } else if (s.x > w - half) { s.x = w - half; s.vx = -abs(s.vx) * s.bounce }
        s.spin *= Math.pow(0.25, dt.toDouble()).toFloat(); s.rot += (s.spin + 0.09f * sin(t * 0.7f + s.size)) * dt
    }
    // neighbour repulsion (cheap O(n²) over 40)
    for (i in st.indices) for (j in i + 1 until st.size) {
        val a = st[i]; val b = st[j]
        if (!a.alive || !b.alive || a.vortex || b.vortex) continue
        val dx = b.x - a.x; val dy = b.y - a.y; val d = hypot(dx, dy)
        val min = 0.86f * (a.size + b.size) * 0.5f * sx * 0.62f
        if (d in 0.01f..min) { val k = (min - d) / d * 0.5f; a.x -= dx * k * 0.2f; a.y -= dy * k * 0.2f; b.x += dx * k * 0.2f; b.y += dy * k * 0.2f }
    }
    val it = motes.iterator()
    while (it.hasNext()) {
        val m = it.next(); m.life += dt
        if (m.life > m.max) { it.remove(); continue }
        val dx = w / 2 - m.x; val dy = h - m.y; val d = hypot(dx, dy).coerceAtLeast(1f)
        m.vx += dx / d * 900f * dt; m.vy += dy / d * 900f * dt
        m.x += m.vx * dt; m.y += m.vy * dt
    }
    if (motes.size > 600) motes.subList(0, motes.size - 600).clear()
    r1.hashCode(); cy1.hashCode()
}

private fun DrawScope.drawStickers(st: List<Sticker>, motes: List<Mote>, art: StickerArt, sx: Float) {
    for (m in motes) {
        val a = (1f - m.life / m.max).coerceIn(0f, 1f)
        drawCircle(FFColors.BrassLight.copy(alpha = 0.7f * a), (1.2f + 1.6f * a) * sx, Offset(m.x, m.y))
    }
    for (s in st) {
        if (!s.alive || s.scale <= 0.01f || (s.vt < 0f && !s.vortex)) continue
        val px = s.size * sx * s.scale
        val sp = hypot(s.vx, s.vy)
        val smear = if (s.vortex && sp > 450f * sx) min(1.9f, 1f + (sp - 450f * sx) / (900f * sx)) else 1f
        val heading = atan2(s.vy, s.vx)
        translate(s.x, s.y) {
            val im = s.img
            if (smear > 1f) rotate(Math.toDegrees(heading.toDouble()).toFloat(), Offset.Zero) { scale(smear, 1f / sqrt(smear).coerceAtLeast(0.58f), Offset.Zero) { rotate(-Math.toDegrees(heading.toDouble()).toFloat(), Offset.Zero) { if (im != null) drawStickerImage(im, px, s.rot, 1f) else art.draw(this, s.kind, px, s.rot, if (s.vortex) 1f else s.alpha) } } }
            else if (im != null) drawStickerImage(im, px, s.rot, s.alpha) else art.draw(this, s.kind, px, s.rot, s.alpha)
        }
    }
}

/** A bitmap sticker: longest side = [size] px, centred, with a soft drop shadow. */
private fun DrawScope.drawStickerImage(im: StickerImage, size: Float, rot: Float, alpha: Float) {
    val b = im.bitmap
    val k = size / maxOf(b.width, b.height)
    val w = (b.width * k).toInt().coerceAtLeast(1); val h = (b.height * k).toInt().coerceAtLeast(1)
    val a = alpha.coerceIn(0f, 1f)
    rotate(Math.toDegrees(rot.toDouble()).toFloat(), Offset.Zero) {
        drawImage(b, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(b.width, b.height),
            androidx.compose.ui.unit.IntOffset(-w / 2 + (2f * density).toInt(), -h / 2 + (4f * density).toInt()), androidx.compose.ui.unit.IntSize(w, h),
            alpha = 0.32f * a, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.Black))
        drawImage(b, androidx.compose.ui.unit.IntOffset.Zero, androidx.compose.ui.unit.IntSize(b.width, b.height),
            androidx.compose.ui.unit.IntOffset(-w / 2, -h / 2), androidx.compose.ui.unit.IntSize(w, h), alpha = a,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
    }
}

/** Original aviation stickers, drawn as vectors: boarding pass, airliner, airport code tag, cloud, compass, luggage tag. */
private class StickerArt {
    private val codes = listOf("PEK", "SHA", "HND", "SFO", "CDG", "LHR", "SIN", "DXB", "JFK", "HKG")
    fun draw(d: DrawScope, kind: Int, size: Float, rot: Float, alpha: Float) = with(d) {
        rotate(Math.toDegrees(rot.toDouble()).toFloat(), Offset.Zero) {
            val a = alpha.coerceIn(0f, 1f)
            val shadow = Color.Black.copy(alpha = 0.35f * a)
            when (kind) {
                0 -> { // boarding pass
                    val w = size; val h = size * 0.46f
                    drawRoundRect(shadow, Offset(-w / 2 + 2f, -h / 2 + 4f), Size(w, h), CornerRadius(h * 0.14f))
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF3EEE2), Color(0xFFD9D1BF)), -h / 2, h / 2), Offset(-w / 2, -h / 2), Size(w, h), CornerRadius(h * 0.14f), alpha = a)
                    drawLine(Color(0xFF9C9480).copy(alpha = a), Offset(w * 0.22f, -h / 2 + 3f), Offset(w * 0.22f, h / 2 - 3f), 1f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f, 3f)))
                    drawRect(FFColors.Ocean.copy(alpha = a), Offset(-w / 2, -h / 2 + h * 0.0f), Size(w * 0.72f, h * 0.24f))
                    for (i in 0..7) drawRect(Color(0xFF2A2621).copy(alpha = a), Offset(w * 0.26f + i * w * 0.028f, -h * 0.25f), Size(if (i % 3 == 0) 2.2f else 1.2f, h * 0.5f))
                    drawCircle(FFColors.Brass.copy(alpha = a), h * 0.09f, Offset(-w * 0.32f, h * 0.18f))
                    drawLine(Color(0xFF5A5448).copy(alpha = a), Offset(-w * 0.2f, h * 0.18f), Offset(w * 0.1f, h * 0.18f), h * 0.06f)
                }
                1 -> { // airliner, top view
                    val s = size * 0.5f
                    val body = Path().apply {
                        moveTo(0f, -s); cubicTo(s * 0.1f, -s * 0.9f, s * 0.1f, -s * 0.5f, s * 0.1f, -s * 0.2f)
                        lineTo(s * 0.95f, s * 0.12f); lineTo(s * 0.95f, s * 0.24f); lineTo(s * 0.1f, s * 0.08f)
                        lineTo(s * 0.08f, s * 0.62f); lineTo(s * 0.38f, s * 0.82f); lineTo(s * 0.38f, s * 0.92f); lineTo(0f, s * 0.84f)
                        lineTo(-s * 0.38f, s * 0.92f); lineTo(-s * 0.38f, s * 0.82f); lineTo(-s * 0.08f, s * 0.62f); lineTo(-s * 0.1f, s * 0.08f)
                        lineTo(-s * 0.95f, s * 0.24f); lineTo(-s * 0.95f, s * 0.12f); lineTo(-s * 0.1f, -s * 0.2f)
                        cubicTo(-s * 0.1f, -s * 0.5f, -s * 0.1f, -s * 0.9f, 0f, -s); close()
                    }
                    translate(2f, 4f) { drawPath(body, shadow) }
                    drawPath(body, Brush.linearGradient(listOf(Color.White, Color(0xFFBFC3CA)), Offset(-s, -s), Offset(s, s)), alpha = a)
                    drawLine(FFColors.Brass.copy(alpha = a), Offset(-s * 0.35f, s * 0.86f), Offset(s * 0.35f, s * 0.86f), s * 0.04f)
                }
                2 -> { // airport code tag
                    val w = size; val h = size * 0.5f
                    drawRoundRect(shadow, Offset(-w / 2 + 2f, -h / 2 + 4f), Size(w, h), CornerRadius(h / 2))
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2B2E36), Color(0xFF16181D)), -h / 2, h / 2), Offset(-w / 2, -h / 2), Size(w, h), CornerRadius(h / 2), alpha = a)
                    drawRoundRect(FFColors.Brass.copy(alpha = 0.8f * a), Offset(-w / 2, -h / 2), Size(w, h), CornerRadius(h / 2), style = Stroke(1.4f))
                    val code = codes[(size.toInt() / 7) % codes.size]
                    // simple stroke font for the 3 letters (keeps stickers self-contained)
                    drawCode(code, Offset(-w * 0.27f, 0f), h * 0.46f, FFColors.BrassLight.copy(alpha = a))
                }
                3 -> { // cloud puff
                    val s = size * 0.5f
                    val c = Color.White.copy(alpha = 0.92f * a)
                    translate(2f, 4f) { drawCloud(s, shadow) }
                    drawCloud(s, c)
                }
                4 -> { // compass rose
                    val s = size * 0.42f
                    drawCircle(shadow, s, Offset(2f, 4f))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF1F3A5A), Color(0xFF0E1B2B)), Offset.Zero, s), s, Offset.Zero, alpha = a)
                    drawCircle(FFColors.Brass.copy(alpha = a), s, Offset.Zero, style = Stroke(1.6f))
                    val star = Path().apply { moveTo(0f, -s * 0.85f); lineTo(s * 0.14f, -s * 0.14f); lineTo(s * 0.85f, 0f); lineTo(s * 0.14f, s * 0.14f); lineTo(0f, s * 0.85f); lineTo(-s * 0.14f, s * 0.14f); lineTo(-s * 0.85f, 0f); lineTo(-s * 0.14f, -s * 0.14f); close() }
                    drawPath(star, FFColors.BrassLight.copy(alpha = a))
                }
                else -> { // luggage tag
                    val w = size * 0.5f; val h = size * 0.8f
                    val tag = Path().apply { moveTo(-w / 2, -h / 2 + w * 0.3f); lineTo(0f, -h / 2); lineTo(w / 2, -h / 2 + w * 0.3f); lineTo(w / 2, h / 2); lineTo(-w / 2, h / 2); close() }
                    translate(2f, 4f) { drawPath(tag, shadow) }
                    drawPath(tag, Brush.verticalGradient(listOf(FFColors.Amber, Color(0xFFB8741F)), -h / 2, h / 2), alpha = a)
                    drawCircle(Color(0xFF02030A).copy(alpha = a), w * 0.1f, Offset(0f, -h / 2 + w * 0.32f))
                    drawRect(Color.White.copy(alpha = 0.85f * a), Offset(-w * 0.34f, -h * 0.05f), Size(w * 0.68f, h * 0.16f))
                    drawRect(Color.White.copy(alpha = 0.55f * a), Offset(-w * 0.34f, h * 0.18f), Size(w * 0.68f, h * 0.06f))
                }
            }
        }
    }

    private fun DrawScope.drawCloud(s: Float, c: Color) {
        drawCircle(c, s * 0.42f, Offset(-s * 0.35f, s * 0.08f))
        drawCircle(c, s * 0.55f, Offset(0f, -s * 0.12f))
        drawCircle(c, s * 0.40f, Offset(s * 0.42f, s * 0.06f))
        drawRoundRect(c, Offset(-s * 0.75f, s * 0.02f), Size(s * 1.55f, s * 0.42f), CornerRadius(s * 0.21f))
    }

    /** Tiny stroke alphabet (only the letters our codes use). */
    private fun DrawScope.drawCode(code: String, o: Offset, h: Float, c: Color) {
        val w = h * 0.62f; val gap = h * 0.22f
        code.forEachIndexed { i, ch ->
            val x = o.x + i * (w + gap); val t = -h / 2; val b = h / 2
            val segs: List<Pair<Offset, Offset>> = when (ch) {
                'A' -> listOf(Offset(0f, b) to Offset(w / 2, t), Offset(w / 2, t) to Offset(w, b), Offset(w * 0.2f, h * 0.1f) to Offset(w * 0.8f, h * 0.1f))
                'B' -> listOf(Offset(0f, t) to Offset(0f, b), Offset(0f, t) to Offset(w * 0.8f, t * 0.6f), Offset(w * 0.8f, t * 0.6f) to Offset(0f, 0f), Offset(0f, 0f) to Offset(w, b * 0.5f), Offset(w, b * 0.5f) to Offset(0f, b))
                'C' -> listOf(Offset(w, t) to Offset(0f, t), Offset(0f, t) to Offset(0f, b), Offset(0f, b) to Offset(w, b))
                'D' -> listOf(Offset(0f, t) to Offset(0f, b), Offset(0f, t) to Offset(w, 0f), Offset(w, 0f) to Offset(0f, b))
                'E' -> listOf(Offset(w, t) to Offset(0f, t), Offset(0f, t) to Offset(0f, b), Offset(0f, b) to Offset(w, b), Offset(0f, 0f) to Offset(w * 0.7f, 0f))
                'F' -> listOf(Offset(w, t) to Offset(0f, t), Offset(0f, t) to Offset(0f, b), Offset(0f, 0f) to Offset(w * 0.7f, 0f))
                'G' -> listOf(Offset(w, t) to Offset(0f, t), Offset(0f, t) to Offset(0f, b), Offset(0f, b) to Offset(w, b), Offset(w, b) to Offset(w, 0f), Offset(w, 0f) to Offset(w * 0.5f, 0f))
                'H' -> listOf(Offset(0f, t) to Offset(0f, b), Offset(w, t) to Offset(w, b), Offset(0f, 0f) to Offset(w, 0f))
                'I' -> listOf(Offset(w / 2, t) to Offset(w / 2, b), Offset(0f, t) to Offset(w, t), Offset(0f, b) to Offset(w, b))
                'J' -> listOf(Offset(w, t) to Offset(w, b), Offset(w, b) to Offset(0f, b), Offset(0f, b) to Offset(0f, h * 0.15f))
                'K' -> listOf(Offset(0f, t) to Offset(0f, b), Offset(w, t) to Offset(0f, 0f), Offset(0f, 0f) to Offset(w, b))
                'L' -> listOf(Offset(0f, t) to Offset(0f, b), Offset(0f, b) to Offset(w, b))
                'N' -> listOf(Offset(0f, b) to Offset(0f, t), Offset(0f, t) to Offset(w, b), Offset(w, b) to Offset(w, t))
                'O' -> listOf(Offset(0f, t) to Offset(w, t), Offset(w, t) to Offset(w, b), Offset(w, b) to Offset(0f, b), Offset(0f, b) to Offset(0f, t))
                'P' -> listOf(Offset(0f, b) to Offset(0f, t), Offset(0f, t) to Offset(w, t), Offset(w, t) to Offset(w, 0f), Offset(w, 0f) to Offset(0f, 0f))
                'R' -> listOf(Offset(0f, b) to Offset(0f, t), Offset(0f, t) to Offset(w, t), Offset(w, t) to Offset(w, 0f), Offset(w, 0f) to Offset(0f, 0f), Offset(0f, 0f) to Offset(w, b))
                'S' -> listOf(Offset(w, t) to Offset(0f, t), Offset(0f, t) to Offset(0f, 0f), Offset(0f, 0f) to Offset(w, 0f), Offset(w, 0f) to Offset(w, b), Offset(w, b) to Offset(0f, b))
                'X' -> listOf(Offset(0f, t) to Offset(w, b), Offset(w, t) to Offset(0f, b))
                else -> emptyList()
            }
            segs.forEach { (a, bb) -> drawLine(c, Offset(x + a.x, o.y + a.y), Offset(x + bb.x, o.y + bb.y), h * 0.16f, cap = androidx.compose.ui.graphics.StrokeCap.Round) }
        }
    }
}

private fun DrawScope.drawPlaneGlyph(c: Offset, s: Float, a: Float) {
    val p = Path().apply {
        moveTo(c.x, c.y - s); lineTo(c.x + s * 0.12f, c.y - s * 0.2f); lineTo(c.x + s, c.y + s * 0.15f); lineTo(c.x + s, c.y + s * 0.3f)
        lineTo(c.x + s * 0.12f, c.y + s * 0.12f); lineTo(c.x + s * 0.1f, c.y + s * 0.62f); lineTo(c.x + s * 0.38f, c.y + s * 0.84f); lineTo(c.x + s * 0.38f, c.y + s * 0.95f)
        lineTo(c.x, c.y + s * 0.86f); lineTo(c.x - s * 0.38f, c.y + s * 0.95f); lineTo(c.x - s * 0.38f, c.y + s * 0.84f); lineTo(c.x - s * 0.1f, c.y + s * 0.62f)
        lineTo(c.x - s * 0.12f, c.y + s * 0.12f); lineTo(c.x - s, c.y + s * 0.3f); lineTo(c.x - s, c.y + s * 0.15f); lineTo(c.x - s * 0.12f, c.y - s * 0.2f); close()
    }
    drawPath(p, Color.White.copy(alpha = 0.92f * a))
}

/** Android 12 and older: the same scene without refraction (gradient moon, Canvas stars). */
private fun DrawScope.drawMoonFallback(c: Offset, r: Float, glow: Float, time: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF02030A), Color(0xFF060A1C), Color(0xFF0B1430))))
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.65f to Color.Transparent, 1f to Color(0xFFE2A55A).copy(alpha = 0.35f * glow)))
    val rnd = Random(5)
    repeat(160) {
        val x = rnd.nextFloat() * size.width; val y = rnd.nextFloat() * size.height
        val b = rnd.nextFloat() * (0.6f + 0.4f * sin(time * (1f + rnd.nextFloat()) + it))
        drawCircle(Color.White.copy(alpha = b.coerceIn(0f, 1f) * 0.8f), 0.6f + rnd.nextFloat() * 1.2f, Offset(x, y))
    }
    drawCircle(Brush.radialGradient(listOf(Color(0x55BFD4FF), Color.Transparent), c, r * 1.35f), r * 1.35f, c)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFE6E4DC), Color(0xFF9C9A93), Color(0xFF2A2A2E)), c + Offset(-r * 0.35f, -r * 0.4f), r * 1.4f), r, c)
    // low tier: a still, hand-placed set of maria / craters and a soft terminator (no shader, no per-pixel work)
    val cr = Random(11)
    repeat(14) {
        val ang = cr.nextFloat() * 6.283f; val d = kotlin.math.sqrt(cr.nextFloat()) * r * 0.78f
        val cc = c + Offset(cos(ang) * d, sin(ang) * d); val rr = r * (0.04f + cr.nextFloat() * (if (it < 4) 0.22f else 0.08f))
        drawCircle(Color(0xFF6E6C66).copy(alpha = if (it < 4) 0.22f else 0.32f), rr, cc)
        if (it >= 4) drawCircle(Color.White.copy(alpha = 0.18f), rr, cc + Offset(-rr * 0.18f, -rr * 0.18f), style = Stroke(rr * 0.18f))
    }
    drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent, Color(0xAA05060C)), c + Offset(-r * 0.3f, -r * 0.35f), r * 1.5f), r, c)
    drawCircle(Color.White.copy(alpha = 0.5f), r, c, style = Stroke(1.5f))
}

@RequiresApi(33)
private object MoonProgram {
    // Original program: procedural night sky + horizon glow; the moon is a thick glass lens that refracts that
    // sky (per-channel offsets = dispersion) over a cratered lunar surface with a soft terminator and moonlight
    // rim, plus a force-driven caustic crescent on its crown.
    private const val SRC = """
uniform float2 res;
uniform float2 c;
uniform float R;
uniform float p;
uniform float time;
uniform float glow;
uniform float caustic;
uniform float tilt;
uniform float sx;
uniform float feed;

float h21(float2 q) { q = fract(q * float2(123.34, 456.21)); q += dot(q, q + 45.32); return fract(q.x * q.y); }
float h31(float3 q) { q = fract(q * 0.3183099 + 0.1); q *= 17.0; return fract(q.x * q.y * q.z * (q.x + q.y + q.z)); }
float vn3(float3 x) {
    float3 i = floor(x); float3 f = fract(x); f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(h31(i), h31(i + float3(1,0,0)), f.x), mix(h31(i + float3(0,1,0)), h31(i + float3(1,1,0)), f.x), f.y),
               mix(mix(h31(i + float3(0,0,1)), h31(i + float3(1,0,1)), f.x), mix(h31(i + float3(0,1,1)), h31(i + float3(1,1,1)), f.x), f.y), f.z);
}

float3 sky(float2 q) {
    float2 uv = q / res;
    float3 col = mix(float3(0.006, 0.010, 0.032), float3(0.018, 0.030, 0.080), smoothstep(0.0, 1.0, uv.y));
    // horizon glow: warm brass core, cool haze above
    float hz = exp(-(1.0 - uv.y) * 7.5);
    col += (float3(0.95, 0.62, 0.30) * hz * 0.85 + float3(0.20, 0.42, 0.80) * exp(-(1.0 - uv.y) * 3.0) * 0.18) * glow;
    // stars: two jittered grids, twinkling
    for (int L = 0; L < 2; L++) {
        float cell = (L == 0 ? 26.0 : 11.0) * sx;
        float2 g = floor(q / cell);
        float2 f = q / cell - g;
        float rnd = h21(g + float(L) * 17.0);
        float2 sp = float2(h21(g + 3.1), h21(g + 7.7));
        float d = length(f - sp);
        float br = pow(rnd, L == 0 ? 6.0 : 14.0);
        float tw = 0.65 + 0.35 * sin(time * (1.0 + rnd * 3.0) + rnd * 40.0);
        float core = smoothstep(L == 0 ? 0.09 : 0.06, 0.0, d);
        col += float3(0.85, 0.90, 1.0) * core * br * tw * (L == 0 ? 2.6 : 1.4);
    }
    return col;
}

half4 main(float2 fc) {
    float2 d = (fc - c) / R;
    float r = length(d);
    float3 bg = sky(fc);
    // moonlight halo around the glass
    float halo = exp(-max(r - 1.0, 0.0) * 6.0) * 0.20 + exp(-max(r - 1.0, 0.0) * 22.0) * 0.18;
    if (r > 1.0) {
        return half4(bg + float3(0.70, 0.80, 1.0) * halo * (0.5 + 0.5 * (1.0 - p)) + float3(0.9, 0.7, 0.4) * feed * 0.4 * exp(-length(fc - float2(res.x * 0.5, res.y)) / (240.0 * sx)), 1.0);
    }
    // glass optics (thickness / bevel / dispersion interpolate from dome to button)
    float amount = mix(0.42, 0.62, p);
    float bezel = mix(0.25, 0.42, p);
    float disp = mix(0.0, 0.12, smoothstep(0.4, 1.0, p));
    float z = sqrt(max(1.0 - r * r, 0.0));
    float3 n = float3(d.x, -d.y, z);
    float bev = smoothstep(1.0 - bezel, 1.0, r);
    float mag = 1.0 - amount * (0.42 + 0.58 * bev * bev) * 0.45;
    float2 shear = d * bev * amount * R * 0.55;
    float2 base = c + (fc - c) * mag - shear;
    float3 refr = float3(sky(base - shear * disp).r, sky(base).g, sky(base + shear * disp).b);

    // lunar surface: maria (low-freq), craters (cellular), regolith grain; rotates very slowly
    float a = time * 0.02;
    float3 sp = float3(n.x * cos(a) + n.z * sin(a), n.y, -n.x * sin(a) + n.z * cos(a));
    float maria = smoothstep(0.42, 0.62, vn3(sp * 2.3 + 4.0)) * 0.55;
    float grain = vn3(sp * 38.0) * 0.12 + vn3(sp * 90.0) * 0.06;
    float crater = 0.0;
    float rimL = 0.0;
    for (int k = 0; k < 3; k++) {
        float sc = k == 0 ? 4.0 : (k == 1 ? 9.0 : 19.0);
        float3 g = floor(sp * sc);
        float3 f = sp * sc - g;
        float3 jit = float3(h31(g), h31(g + 11.0), h31(g + 23.0));
        float rr = 0.18 + 0.22 * h31(g + 5.0);
        float dd = length(f - jit) / rr;
        float has = step(0.45, h31(g + 31.0));
        float bowl = smoothstep(1.0, 0.0, dd) * has;
        float ring = smoothstep(0.75, 1.0, dd) * smoothstep(1.25, 1.0, dd) * has;
        float wgt = k == 0 ? 0.9 : (k == 1 ? 0.6 : 0.35);
        crater += bowl * wgt * 0.28;
        rimL += ring * wgt * 0.30;
    }
    float alb = 0.72 - maria * 0.45 - crater * 0.35 + rimL * 0.25 + grain;
    float3 L = normalize(float3(-0.55, 0.50, 0.67));
    float ndl = dot(n, L);
    float lit = smoothstep(-0.06, 0.38, ndl);
    float3 moon = float3(0.92, 0.91, 0.87) * alb * (0.04 + 0.96 * lit) + float3(0.10, 0.13, 0.20) * alb * 0.18 * (1.0 - lit); // earthshine
    // glass body: the moon sits inside a clear lens; the dark side lets the sky refract through
    float moonA = mix(0.70, 0.55, p) * (0.35 + 0.65 * lit);
    float3 col = mix(refr, moon, moonA);
    // fresnel + moonlight rim + specular
    float fres = pow(1.0 - z, 3.0);
    col += float3(0.78, 0.86, 1.0) * fres * 0.55;
    float3 H = normalize(L + float3(0.0, 0.0, 1.0));
    col += float3(1.0) * pow(max(dot(n, H), 0.0), 40.0) * 0.16;
    col += float3(0.9, 0.95, 1.0) * smoothstep(0.965, 1.0, r) * 0.35;
    // force-driven caustic crescent on the crown, split into spectral fringes
    float2 cd = normalize(float2(tilt, -1.0));
    float ang = dot(normalize(d + 1e-4), cd);
    float hole = mix(0.06, 0.245, caustic);
    float g = caustic;
    float focus = mix(0.20, 0.05, smoothstep(0.10, 0.80, g));
    float q0 = (r - (1.0 - hole)) / focus; float band = exp(-q0 * q0);
    float crown = smoothstep(0.2, 0.95, ang);
    float q1 = (r - (1.0 - hole) + 0.03) / focus; float q2 = (r - (1.0 - hole) - 0.03) / focus;
    float3 spec3 = float3(exp(-q1 * q1), band, exp(-q2 * q2));
    col += spec3 * crown * g * float3(1.0, 0.95, 1.1) * 0.9;
    // inner soft shadow at the very rim (thickness)
    col *= 1.0 - 0.18 * smoothstep(0.90, 1.0, r) * (1.0 - fres);
    float aa = smoothstep(1.0, 1.0 - 1.5 / R, r);
    float3 outC = bg + float3(0.70, 0.80, 1.0) * halo;
    return half4(mix(outC, col, aa), 1.0);
}
"""
    fun create(): RuntimeShader? = runCatching { RuntimeShader(SRC) }.getOrNull()
    fun bind(s: RuntimeShader, size: Size, c: Offset, r: Float, p: Float, time: Float, glow: Float, caustic: Float, tilt: Float, sx: Float, feed: Float) {
        s.setFloatUniform("res", size.width, size.height)
        s.setFloatUniform("c", c.x, c.y)
        s.setFloatUniform("R", r)
        s.setFloatUniform("p", p)
        s.setFloatUniform("time", time)
        s.setFloatUniform("glow", glow)
        s.setFloatUniform("caustic", caustic)
        s.setFloatUniform("tilt", tilt)
        s.setFloatUniform("sx", sx)
        s.setFloatUniform("feed", feed.coerceAtMost(0.85f))
    }
}
