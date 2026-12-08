package com.focusflight.feature.archive

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.focusflight.core.data.tx
import com.focusflight.core.designsystem.FFAudio
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.Sfx
import com.focusflight.core.designsystem.components.DetailPage
import com.focusflight.core.designsystem.components.FFBottomSheet
import com.focusflight.core.designsystem.components.GlassButton
import com.focusflight.core.designsystem.components.MetalButton
import com.focusflight.core.designsystem.components.pressable
import com.focusflight.core.designsystem.components.Toast
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.drawBrushedTitanium
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberHaptics
import com.focusflight.core.designsystem.rememberTilt
import com.focusflight.core.network.Membership
import com.focusflight.core.network.MemberState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ----------------------------------------------------------------------------------- paper

/** Procedural laid paper: warm ivory base, cloudy formation, long cellulose fibres and laid lines. */
internal object PaperTexture {
    private var cached: ImageBitmap? = null
    fun get(): ImageBitmap = cached ?: run {
        val n = 384
        val px = IntArray(n * n)
        val rnd = Random(23)
        // value-noise "cloud" (formation of the sheet)
        val g = 12
        val grid = Array(g + 1) { FloatArray(g + 1) { rnd.nextFloat() } }
        for (y in 0 until n) for (x in 0 until n) {
            val fx = x.toFloat() / n * g; val fy = y.toFloat() / n * g
            val ix = fx.toInt().coerceAtMost(g - 1); val iy = fy.toInt().coerceAtMost(g - 1)
            val tx = fx - ix; val ty = fy - iy
            val a = grid[iy][ix] * (1 - tx) + grid[iy][ix + 1] * tx
            val b = grid[iy + 1][ix] * (1 - tx) + grid[iy + 1][ix + 1] * tx
            val cloud = a * (1 - ty) + b * ty
            val grain = rnd.nextFloat()
            val laid = if (y % 6 == 0) 0.035f else 0f
            val v = (0.5f + (cloud - 0.5f) * 0.22f + (grain - 0.5f) * 0.10f - laid).coerceIn(0f, 1f)
            val c = (v * 255).toInt()
            px[y * n + x] = (0xFF shl 24) or (c shl 16) or (c shl 8) or c
        }
        val bmp = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        val cv = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
        repeat(520) {
            val x = rnd.nextFloat() * n; val y = rnd.nextFloat() * n
            val ang = rnd.nextFloat() * PI.toFloat() * 2
            val len = 4f + rnd.nextFloat() * 18f
            val dark = rnd.nextBoolean()
            p.color = if (dark) android.graphics.Color.argb(rnd.nextInt(18, 46), 60, 55, 45) else android.graphics.Color.argb(rnd.nextInt(20, 50), 255, 255, 250)
            p.strokeWidth = 0.4f + rnd.nextFloat() * 0.6f
            val path = android.graphics.Path().apply {
                moveTo(x, y)
                quadTo(x + cos(ang) * len * 0.5f + rnd.nextFloat() * 3f, y + sin(ang) * len * 0.5f + rnd.nextFloat() * 3f, x + cos(ang) * len, y + sin(ang) * len)
            }
            cv.drawPath(path, p)
        }
        bmp.asImageBitmap().also { cached = it }
    }
}

internal fun DrawScope.paperFill(tint: Color, alpha: Float = 0.55f) {
    drawRect(tint)
    val t = PaperTexture.get()
    var y = 0f
    while (y < size.height) {
        var x = 0f
        while (x < size.width) {
            drawImage(t, dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(t.width, t.height), alpha = alpha, blendMode = BlendMode.Multiply)
            x += t.width
        }
        y += t.height
    }
}

// ----------------------------------------------------------------------------------- letter

/*
 * Round 5 · the invitation is a brushed-silver card sleeve (no envelope): fine horizontal brushing on a pearl-grey stock,
 * blind-embossed hairline frame, a minimal four-point star mark, graphite letterpress type in the app's own fonts. A
 * hinged lid covers the top of the sleeve; the member card sits inside.
 *
 * Tap → the sleeve springs up off the page and travels to the centre of the screen while everything behind it dims and
 * blurs (its own full-screen window: window blur-behind on Android 12+, a deeper scrim otherwise); there the lid swings
 * open and the card is drawn out (sounds: tap → lid → card). Tapping the card opens the membership page; tapping the
 * empty space or Back plays it all in reverse.
 */
private val SilverHi = Color(0xFFEEF0F3)
private val Silver = Color(0xFFC9CDD3)
private val SilverMid = Color(0xFFAEB3BA)
private val SilverLo = Color(0xFF8D939B)
private val Graphite = Color(0xFF2B2F35)

private const val LID_FRAC = 0.40f

@Composable
fun MembershipLetter(state: MemberState, modifier: Modifier, onOpen: () -> Unit, freeze: Float? = null) {
    val haptics = rememberHaptics()
    val tilt by rememberTilt()
    val glint by rememberInfiniteTransition(label = "sleeve").animateFloat(0f, 1f, infiniteRepeatable(tween(6400, easing = LinearEasing), RepeatMode.Restart), label = "g")
    var origin by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(freeze) { if (freeze != null && freeze >= 1f) open = true }
    Box(
        modifier
            .onGloballyPositioned { c -> val p = c.positionInWindow(); origin = androidx.compose.ui.geometry.Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height) }
            .graphicsLayer {
                rotationX = -tilt.y * 4f; rotationY = tilt.x * 5f; cameraDistance = 14f * density
                alpha = if (open) 0f else 1f
            }
            .pressable(scaleDown = 0.98f) {
                if (open || freeze != null) return@pressable
                haptics.tick(); FFAudio.play(Sfx.TapSoft)
                open = true
            },
    ) {
        SleeveScene(state, lid = 0f, card = 0f, glint = glint, tilt = Offset(tilt.x, tilt.y), modifier = Modifier.fillMaxSize())
    }
    val o = origin
    val host = androidx.compose.ui.platform.LocalView.current
    if (open && o != null) MemberReveal(state, o, host, freeze, onOpenPage = onOpen, onClosed = { open = false })
}

/** The sleeve at a given lid opening (0 closed … 1 open) and card draw (0 inside … 1 out). Fills its box. */
@Composable
private fun SleeveScene(state: MemberState, lid: Float, card: Float, glint: Float, tilt: Offset, modifier: Modifier, onCard: (() -> Unit)? = null) {
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val dens = androidx.compose.ui.platform.LocalDensity.current.density
        val lidH = h * LID_FRAC
        val angle = -180f * lid
        val lidBehind = angle < -90f
        val cardW = w * 0.9f; val cardH = cardW / 1.586f
        val rise = cardH * 0.80f
        // 1) the lid once it has swung past vertical lies behind the card (we see its pearl inner face)
        if (lidBehind) Lid(lidH, angle, inner = true, glint = glint)
        // 2) the card, starting fully inside the pocket
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = (h * 0.05f / dens).dp).width((cardW / dens).dp).height((cardH / dens).dp)
                .graphicsLayer { translationY = -rise * card; alpha = if (lid > 0.45f) 1f else 0f; rotationZ = -1.2f * (1f - card) * card * 4f }
                .shadow((10 + 14 * card).dp, RoundedCornerShape(14.du)).clip(RoundedCornerShape(14.du))
                .then(if (onCard != null) Modifier.pressable(scaleDown = 0.97f) { onCard() } else Modifier),
        ) { MemberCardFace(state, tilt, compact = true) }
        // 3) the sleeve front (pocket)
        Canvas(Modifier.fillMaxSize()) { drawSleeveFront(glint) }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = (h * 0.075f / dens).dp, start = 26.du, end = 26.du).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val ink = Brush.verticalGradient(listOf(Color(0xFF3A3F46), Graphite))
            Text("FOCUS FLIGHT", style = FFType.brand(21.dsp).copy(brush = ink, letterSpacing = 0.16.em, shadow = androidx.compose.ui.graphics.Shadow(Color.White.copy(alpha = 0.55f), Offset(0f, 1.2f), 0.6f)), maxLines = 1)
            Spacer(Modifier.height(5.du))
            Text(tx("PRIVATE MEMBERSHIP · BY INVITATION"), style = FFType.label(7.4.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.26.em), color = Color(0xFF4A5058), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.height(7.du))
            Text(
                (state.username ?: tx("Passenger")) + "  ·  " + if (state.isMember) tx("Member · unlimited flights") else tx("Free plan") + " · " + (if (!com.focusflight.core.network.FeatureFlags.DAILY_LIMIT) tx("unlimited flights") else if (state.canFly) tx("today's flight is ready") else tx("next flight tomorrow")),
                style = FFType.label(8.8.dsp, FontWeight.Medium), color = Color(0xFF5A6068), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.du))
            Text(tx("Tap to open"), style = FFType.label(7.8.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.16.em), color = Color(0xFF6C727A).copy(alpha = 0.9f * (1f - card)))
        }
        // 4) the lid while closed / opening covers the pocket top
        if (!lidBehind) Lid(lidH, angle, inner = false, glint = glint)
        w.hashCode()
    }
}

@Composable
private fun Lid(lidH: Float, angle: Float, inner: Boolean, glint: Float) {
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    Canvas(
        Modifier.fillMaxWidth().height((lidH / dens).dp).graphicsLayer {
            rotationX = angle; cameraDistance = 18f * density
            transformOrigin = TransformOrigin(0.5f, 0f)
        },
    ) { if (inner) drawLidInner() else drawLidOuter(glint) }
}

/** Brushed silver: base gradient, fine horizontal brushing, pearl sheen and a travelling glint. */
private fun DrawScope.brushedSilver(glint: Float, base: List<Color>, sheen: Float = 1f) {
    val w = size.width; val h = size.height
    drawRect(Brush.linearGradient(base, Offset(0f, 0f), Offset(w * 0.35f, h)))
    // brushing: hairlines of varying brightness (deterministic)
    val step = 1.1.dp.toPx()
    var y = 0f; var i = 0
    while (y < h) {
        val k = ((i * 7919) % 97) / 97f
        drawLine(if (k > 0.5f) Color.White.copy(alpha = 0.05f + 0.06f * k) else Color.Black.copy(alpha = 0.03f + 0.04f * (1 - k)), Offset(0f, y), Offset(w, y), 0.6f)
        y += step; i++
    }
    // pearl: faint rose / ice tints drifting across the sheet
    drawRect(Brush.linearGradient(listOf(Color(0x14FFD9E6), Color.Transparent, Color(0x14CFE6FF), Color.Transparent), Offset(0f, h), Offset(w, 0f)), blendMode = BlendMode.Screen, alpha = sheen)
    // anisotropic highlight band + slow glint
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.10f))))
    val gx = w * (glint * 1.6f - 0.3f)
    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent), Offset(gx - w * 0.16f, 0f), Offset(gx + w * 0.16f, h)), blendMode = BlendMode.Plus)
}

/** Blind emboss: a lit edge and a shadow edge 0.8 px apart. */
private fun DrawScope.embossRect(o: Offset, s: Size, r: Float) {
    drawRoundRect(Color.White.copy(alpha = 0.55f), o + Offset(0.8f, 0.8f), s, CornerRadius(r), style = Stroke(0.8f))
    drawRoundRect(Color.Black.copy(alpha = 0.28f), o, s, CornerRadius(r), style = Stroke(0.8f))
}

private fun DrawScope.embossStar(c: Offset, r: Float) {
    fun star(cc: Offset) = Path().apply {
        moveTo(cc.x, cc.y - r); quadraticTo(cc.x + r * 0.12f, cc.y - r * 0.12f, cc.x + r, cc.y)
        quadraticTo(cc.x + r * 0.12f, cc.y + r * 0.12f, cc.x, cc.y + r); quadraticTo(cc.x - r * 0.12f, cc.y + r * 0.12f, cc.x - r, cc.y)
        quadraticTo(cc.x - r * 0.12f, cc.y - r * 0.12f, cc.x, cc.y - r); close()
    }
    drawPath(star(c + Offset(0.8f, 0.8f)), Color.White.copy(alpha = 0.6f), style = Stroke(0.9f))
    drawPath(star(c), Color.Black.copy(alpha = 0.32f), style = Stroke(0.9f))
}

private fun DrawScope.drawSleeveFront(glint: Float) {
    val w = size.width; val h = size.height
    val r = CornerRadius(12.dp.toPx())
    // drop shadow, then the sheet
    drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(5f, 12f), Size(w - 10f, h - 4f), r)
    clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, r)) }) {
        brushedSilver(glint, listOf(SilverHi, Silver, SilverMid, Color(0xFFBFC4CA)))
        // embossed frame + an off-axis hairline (the "avant-garde" cut) with a small coordinate line
        val i1 = 10.dp.toPx()
        embossRect(Offset(i1, i1), Size(w - 2 * i1, h - 2 * i1), 6.dp.toPx())
        val vx = w * 0.84f
        drawLine(Color.Black.copy(alpha = 0.18f), Offset(vx, i1 + 2), Offset(vx, h - i1 - 2), 0.7f)
        drawLine(Color.White.copy(alpha = 0.45f), Offset(vx + 0.8f, i1 + 2), Offset(vx + 0.8f, h - i1 - 2), 0.7f)
        // tiny tick scale along the cut
        var ty = h * 0.48f
        while (ty < h - i1 - 6) { drawLine(Color.Black.copy(alpha = 0.22f), Offset(vx, ty), Offset(vx + 4.dp.toPx(), ty), 0.6f); ty += 5.dp.toPx() }
        // edge bevel
        drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.8f), Color.Transparent, Color.Black.copy(alpha = 0.35f)), Offset.Zero, Offset(w, h)), cornerRadius = r, style = Stroke(1.2f))
    }
}

private fun DrawScope.drawLidOuter(glint: Float) {
    val w = size.width; val h = size.height
    val r = 12.dp.toPx()
    val shape = Path().apply {
        // straight lid with chamfered lower corners
        moveTo(r, 0f); lineTo(w - r, 0f); quadraticTo(w, 0f, w, r)
        lineTo(w, h - 14.dp.toPx()); lineTo(w - 14.dp.toPx(), h); lineTo(14.dp.toPx(), h); lineTo(0f, h - 14.dp.toPx())
        lineTo(0f, r); quadraticTo(0f, 0f, r, 0f); close()
    }
    drawPath(Path().apply { addPath(shape, Offset(0f, 4f)) }, Color.Black.copy(alpha = 0.22f))
    clipPath(shape) {
        brushedSilver(glint, listOf(Color(0xFFF4F5F7), Color(0xFFD3D6DB), Color(0xFFB9BEC5)), sheen = 1.3f)
        val i1 = 10.dp.toPx()
        drawLine(Color.Black.copy(alpha = 0.25f), Offset(i1, h - 6.dp.toPx()), Offset(w - i1, h - 6.dp.toPx()), 0.8f)
        drawLine(Color.White.copy(alpha = 0.6f), Offset(i1, h - 6.dp.toPx() + 0.8f), Offset(w - i1, h - 6.dp.toPx() + 0.8f), 0.8f)
    }
    drawPath(shape, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Black.copy(alpha = 0.3f)), Offset.Zero, Offset(0f, h)), style = Stroke(1.1f))
    // minimal mark: a hairline ring with the four-point star, blind-embossed, sitting on the lid edge
    val c = Offset(w / 2, h - 2.dp.toPx())
    val rr = 15.dp.toPx()
    drawCircle(Color.Black.copy(alpha = 0.3f), rr, c + Offset(0f, 2.5f))
    drawCircle(Brush.linearGradient(listOf(Color(0xFFF7F8FA), Color(0xFFB3B8BF), Color(0xFFE2E5E9)), c - Offset(rr, rr), c + Offset(rr, rr)), rr, c)
    drawCircle(Color.White.copy(alpha = 0.7f), rr * 0.78f, c + Offset(0.7f, 0.7f), style = Stroke(0.8f))
    drawCircle(Color.Black.copy(alpha = 0.3f), rr * 0.78f, c, style = Stroke(0.8f))
    embossStar(c, rr * 0.48f)
}

private fun DrawScope.drawLidInner() {
    val w = size.width; val h = size.height
    val r = 12.dp.toPx()
    val shape = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(r))) }
    clipPath(shape) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFFE9EBEE), Color(0xFFCDD1D6))))
        // guilloché: fine concentric arcs around the hinge centre (security-print feel)
        val c = Offset(w / 2, 0f)
        var rad = 8.dp.toPx()
        while (rad < w) { drawCircle(Color(0xFF8D939B).copy(alpha = 0.18f), rad, c, style = Stroke(0.6f)); rad += 3.2.dp.toPx() }
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Transparent), 0f, h * 0.4f))
    }
}

/**
 * Full-screen reveal in its own window: the sleeve flies from [origin] (window px) to the centre on a spring while the
 * screen behind dims and blurs, the lid opens and the card is drawn out. Back / tapping outside reverses everything.
 */
@Composable
private fun MemberReveal(state: MemberState, origin: androidx.compose.ui.geometry.Rect, hostView: android.view.View, freeze: Float?, onOpenPage: () -> Unit, onClosed: () -> Unit) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val fly = remember { Animatable(0f) }
    val lid = remember { Animatable(0f) }
    val card = remember { Animatable(0f) }
    val scrim = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }
    val tilt by rememberTilt()
    val glint by rememberInfiniteTransition(label = "reveal").animateFloat(0f, 1f, infiniteRepeatable(tween(6400, easing = LinearEasing), RepeatMode.Restart), label = "g")
    fun close(then: () -> Unit = {}) {
        if (closing) return
        closing = true
        scope.launch {
            FFAudio.play(Sfx.CardFlip, 0.6f, 0.9f)
            card.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 420f))
            FFAudio.play(Sfx.FolderClose, 0.7f)
            lid.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 380f))
            haptics.tick()
            launch { scrim.animateTo(0f, tween(300)) }
            fly.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 320f))
            onClosed(); then()
        }
    }
    LaunchedEffect(Unit) {
        if (freeze != null) {
            fly.snapTo(1f); scrim.snapTo(1f); lid.snapTo(if (freeze >= 2f) 1f else 0f); card.snapTo(if (freeze >= 3f) 1f else 0f)
            return@LaunchedEffect
        }
        // 1) spring up and over to the centre, the world behind dims + blurs
        launch { scrim.animateTo(1f, tween(380)) }
        haptics.pop()
        fly.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 210f))
        // 2) lid swings open
        FFAudio.play(Sfx.LetterOpen)
        lid.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 150f))
        // 3) the card is drawn out with a little overshoot
        FFAudio.play(Sfx.CardFlip); haptics.engage()
        card.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 130f))
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { close() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        val view = androidx.compose.ui.platform.LocalView.current
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        // window setup: full screen, transparent, our own scrim; Android 12+ blurs everything behind the window
        val blurOk = remember(window) {
            window != null && android.os.Build.VERSION.SDK_INT >= 31 && runCatching { (view.context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager).isCrossWindowBlurEnabled }.getOrDefault(false)
        }
        LaunchedEffect(window) {
            window ?: return@LaunchedEffect
            window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            if (android.os.Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
            if (blurOk && android.os.Build.VERSION.SDK_INT >= 31) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.setWindowAnimations(0)
        }
        // blur radius follows the scrim in coarse steps (each step is a window relayout)
        val blurStep = (scrim.value * 8).toInt()
        LaunchedEffect(blurStep, window) {
            if (window != null && blurOk && android.os.Build.VERSION.SDK_INT >= 31) runCatching {
                val lp = window.attributes; lp.blurBehindRadius = (blurStep / 8f * 28f * view.resources.displayMetrics.density).toInt(); window.attributes = lp
            }
        }
        var rootPos by remember { mutableStateOf(Offset.Zero) }
        BoxWithConstraints(
            Modifier.fillMaxSize().onGloballyPositioned { rootPos = it.positionInWindow() }
                .pointerInput(Unit) { detectTapGestures { close() } },
        ) {
            val sw = constraints.maxWidth.toFloat(); val sh = constraints.maxHeight.toFloat()
            val dens = androidx.compose.ui.platform.LocalDensity.current.density
            // the Archive is in another window: map its window coordinates into ours via screen positions
            val hostLoc = remember { IntArray(2) }; val myLoc = remember { IntArray(2) }
            hostView.getLocationOnScreen(hostLoc); view.getLocationOnScreen(myLoc)
            val ox = origin.left + hostLoc[0] - myLoc[0] - rootPos.x
            val oy = origin.top + hostLoc[1] - myLoc[1] - rootPos.y
            val tw = minOf(sw * 0.88f, 440f * dens)
            val th = tw * (origin.height / origin.width.coerceAtLeast(1f))
            val cardH = tw * 0.9f / 1.586f
            val lift = cardH * 0.80f * card.value
            val tx0 = (sw - tw) / 2; val ty0 = (sh - th) / 2 + lift / 2
            val k = fly.value
            val x = ox + (tx0 - ox) * k; val y = oy + (ty0 - oy) * k
            val wNow = origin.width + (tw - origin.width) * k
            val sc = wNow / tw
            // scrim (always; deeper where the window blur is unavailable)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (if (blurOk) 0.46f else 0.68f) * scrim.value)))
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt()) }.size((tw / dens).dp, (th / dens).dp)
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0f, 0f); scaleX = sc; scaleY = sc
                        // a pop on the way: rises toward the viewer mid-flight
                        val pop = kotlin.math.sin(k.coerceIn(0f, 1f) * PI.toFloat())
                        rotationX = -tilt.y * 3f - 6f * pop; rotationY = tilt.x * 4f; cameraDistance = 16f * density
                        shadowElevation = (6f + 28f * k) * density; shape = RoundedCornerShape(12.dp); clip = false
                    }
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                SleeveScene(state, lid.value, card.value, glint, Offset(tilt.x, tilt.y), Modifier.fillMaxSize(),
                    onCard = { if (card.value > 0.6f) { FFAudio.play(Sfx.Confirm); onOpenPage(); close() } })
            }
            // hint under the sleeve once the card is out
            Text(tx("Tap the card for details · tap outside to close"), style = FFType.label(9.5.dsp, FontWeight.Medium), color = Color.White.copy(alpha = 0.75f * card.value),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.du))
        }
    }
}



// ----------------------------------------------------------------------------------- card

/**
 * The member card: black brushed titanium, hot-foil brass lettering (gradient foil + emboss), EMV-style
 * chip, holographic sheen that follows the device tilt.
 */
@Composable
internal fun MemberCardFace(state: MemberState, tilt: Offset, compact: Boolean = false) {
    val member = state.isMember
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val u = size.width / 340f
            onDrawBehind {
                drawRect(Brush.linearGradient(listOf(Color(0xFF26262A), Color(0xFF101012), Color(0xFF1B1B1E)), Offset.Zero, Offset(size.width, size.height)))
                drawBrushedTitanium(tilt, u, 0.9f)
                // holographic foil band, slides with tilt
                val cx = size.width * (0.5f + 0.5f * tilt.x)
                drawRect(Brush.linearGradient(
                    0f to Color.Transparent, 0.45f to Color(0xFFDDE3EA).copy(alpha = 0.05f), 0.5f to Color(0xFFF2F5F8).copy(alpha = if (member) 0.16f else 0.08f),
                    0.55f to FFColors.Cyan.copy(alpha = 0.05f), 1f to Color.Transparent,
                    start = Offset(cx - size.width * 0.5f, 0f), end = Offset(cx + size.width * 0.5f, size.height)), blendMode = BlendMode.Screen)
                // chip
                val chipO = Offset(26f * u, size.height * 0.40f); val chipS = Size(40f * u, 30f * u)
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFFE9ECEF), Color(0xFFB4B9C0), Color(0xFF878D95)), chipO, chipO + Offset(chipS.width, chipS.height)), chipO, chipS, CornerRadius(5f * u))
                for (i in 1..2) drawLine(Color(0x66000000), Offset(chipO.x, chipO.y + chipS.height * i / 3), Offset(chipO.x + chipS.width, chipO.y + chipS.height * i / 3), 0.8f * u)
                drawLine(Color(0x66000000), Offset(chipO.x + chipS.width / 2, chipO.y), Offset(chipO.x + chipS.width / 2, chipO.y + chipS.height), 0.8f * u)
                // edge bevel
                drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.5f)), Offset.Zero, Offset(size.width, size.height)), style = Stroke(1.2f * u), cornerRadius = CornerRadius(14f * u))
            }
        },
    ) {
        // round 5: platinum foil to match the silver sleeve
        val foil = Brush.linearGradient(listOf(Color(0xFFF4F6F8), Color(0xFFB9BEC6), Color(0xFF8E949C), Color(0xFFE6E9ED)))
        Column(Modifier.fillMaxSize().padding(horizontal = 20.du, vertical = 16.du)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FOCUS FLIGHT CLUB", style = FFType.label(10.dsp, FontWeight.Bold).copy(brush = foil, letterSpacing = 0.22.em))
                Spacer(Modifier.weight(1f))
                Text(if (member) tx("MEMBER") else tx("FREE"), style = FFType.label(9.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.2.em), color = if (member) Color(0xFFE6E9ED) else FFColors.Steel300)
            }
            Spacer(Modifier.weight(1f))
            Text(
                (state.username ?: tx("GUEST PASSENGER")).uppercase(),
                style = FFType.mono(if (compact) 13.dsp else 15.dsp, FontWeight.Medium).copy(brush = foil, letterSpacing = 0.12.em),
            )
            Spacer(Modifier.height(4.du))
            Row {
                Text(
                    if (member) tx("VALID THRU") + " " + com.focusflight.core.data.DayMath.fmt("MM/yy", state.planExpiresAt) else tx("TODAY") + " ${state.remaining.coerceAtMost(1)}/1",
                    style = FFType.mono(9.dsp), color = FFColors.Silver100.copy(alpha = 0.8f),
                )
                Spacer(Modifier.weight(1f))
                Text("✈ ${state.month}", style = FFType.mono(9.dsp), color = FFColors.Steel300)
            }
        }
    }
}

// ----------------------------------------------------------------------------------- page

/** Membership page: the card (tilting), plan status, benefits, invite code and account actions. */
@Composable
fun MembershipPage(onBack: () -> Unit) {
    val st by Membership.state.collectAsState()
    val tilt by rememberTilt()
    val scope = rememberCoroutineScope()
    var sheet by remember { mutableStateOf<String?>(null) } // "login" | "register" | "code"
    var toast by remember { mutableStateOf<String?>(null) }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(0.72f, 140f)); Membership.refresh() }
    LaunchedEffect(toast) { if (toast != null) { delay(2600); toast = null } }
    Box(Modifier.fillMaxSize()) {
        DetailPage(title = tx("Membership"), onBack = onBack, subtitle = if (st.isMember || !com.focusflight.core.network.FeatureFlags.DAILY_LIMIT) tx("Unlimited flights") else tx("Free plan · 1 flight a day")) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.586f)
                    .graphicsLayer {
                        val e = enter.value
                        translationY = (1f - e) * 160f * density; rotationX = (1f - e) * 28f - tilt.y * 7f; rotationY = tilt.x * 9f
                        cameraDistance = 16f * density; transformOrigin = TransformOrigin(0.5f, 0.6f)
                    }
                    .shadow(30.dp, RoundedCornerShape(16.du), ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(RoundedCornerShape(16.du)),
            ) { MemberCardFace(st, Offset(tilt.x, tilt.y)) }
            Spacer(Modifier.height(18.du))
            // quota meter (only while the daily limit flag is on)
            if (!st.isMember && com.focusflight.core.network.FeatureFlags.DAILY_LIMIT) {
                Column(Modifier.fillMaxWidth().glass(corner = 16.du, tint = Color(0xFF1C1C1F), alpha = 0.95f).padding(16.du)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(tx("Today"), style = FFType.label(12.dsp, FontWeight.SemiBold), color = Color.White, modifier = Modifier.weight(1f))
                        Text("${st.used.coerceAtMost(1)} / 1", style = FFType.mono(12.dsp), color = if (st.canFly) FFColors.Cyan else FFColors.Amber)
                    }
                    Spacer(Modifier.height(10.du))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.du)) {
                        repeat(1) { i ->
                            Box(Modifier.weight(1f).height(6.du).background(if (i < st.used) Brush.horizontalGradient(listOf(FFColors.CyanDeep, FFColors.Cyan)) else SolidColor(Color.White.copy(alpha = 0.08f)), CircleShape))
                        }
                    }
                    Spacer(Modifier.height(8.du))
                    Text(tx("Your free flight comes back every day at midnight (local time)."), style = FFType.label(9.5.dsp), color = FFColors.Steel400)
                }
                Spacer(Modifier.height(16.du))
            }
            Text(tx("MEMBER BENEFITS"), style = FFType.label(11.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.1.em), color = FFColors.Steel300, modifier = Modifier.padding(start = 6.du))
            Spacer(Modifier.height(8.du))
            Column(Modifier.fillMaxWidth().glass(corner = 16.du, tint = Color(0xFF1C1C1F), alpha = 0.95f).padding(vertical = 6.du)) {
                listOf(
                    FFIcons.Plane to tx("Unlimited focus flights every day"),
                    FFIcons.Sparkle to tx("Every cabin, every takeoff city and window view"),
                    FFIcons.Stats to tx("Full statistics history and yearly report"),
                    FFIcons.Archive to tx("Flight log sync across devices with your account"),
                    FFIcons.Tower to tx("Early access to new routes and features"),
                ).forEach { (ic, t) ->
                    Row(Modifier.padding(horizontal = 14.du, vertical = 10.du), verticalAlignment = Alignment.CenterVertically) {
                        Icon(ic, null, tint = FFColors.Brass, modifier = Modifier.size(16.du))
                        Spacer(Modifier.width(12.du))
                        Text(t, style = FFType.label(12.dsp), color = Color.White)
                    }
                }
            }
            Spacer(Modifier.height(18.du))
            if (Membership.ACCOUNTS_ENABLED) {
            MetalButton(tx("Enter invite code"), { sheet = if (st.signedIn) "code" else "login" }, height = 48.du)
            Spacer(Modifier.height(10.du))
            if (st.signedIn) {
                GlassButton(tx("Sign out") + " · ${st.username}", { scope.launch { Membership.logout(); toast = tx("Signed out") } }, height = 42.du)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.du)) {
                    GlassButton(tx("Sign in"), { sheet = "login" }, Modifier.weight(1f), height = 42.du)
                    GlassButton(tx("Create account"), { sheet = "register" }, Modifier.weight(1f), height = 42.du)
                }
            }
            Spacer(Modifier.height(10.du))
            Text(
                tx("Membership is opened only with an invite code. FocusFlight has no in-app payments.") +
                    if (st.online == false) "\n" + tx("Service offline — your flights still count on this phone.") else "",
                style = FFType.label(9.5.dsp), color = FFColors.Steel400, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
            } else {
                // release build: no sign-in, no codes, no purchase — just the plan's announcement
                Column(Modifier.fillMaxWidth().glass(corner = 16.du, tint = Color(0xFF1E1B16), alpha = 0.95f).padding(16.du), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tx("MEMBERSHIP PLAN COMING SOON"), style = FFType.label(10.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.16.em), color = FFColors.Brass)
                    Spacer(Modifier.height(6.du))
                    Text(tx("Everything in FocusFlight works without an account. Members will fly without the daily limit."),
                        style = FFType.label(11.dsp), color = FFColors.Steel200, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.height(40.du))
        }
        FFBottomSheet(sheet != null, { sheet = null }) {
            when (sheet) {
                "code" -> RedeemForm(onDone = { msg -> sheet = null; toast = msg })
                "login", "register" -> AuthForm(register = sheet == "register", onSwitch = { sheet = if (sheet == "login") "register" else "login" }, onDone = { msg -> sheet = null; toast = msg })
                else -> Spacer(Modifier.height(1.dp))
            }
        }
        Toast(toast)
    }
}

@Composable
private fun FormField(value: String, onChange: (String) -> Unit, hint: String, password: Boolean = false, caps: Boolean = false) {
    Box(Modifier.fillMaxWidth().glass(corner = 14.du, tint = Color(0xFF2A2A2D), alpha = 0.95f, elevation = 2.dp).padding(horizontal = 14.du, vertical = 13.du)) {
        if (value.isEmpty()) Text(hint, style = FFType.label(13.dsp), color = FFColors.Steel400)
        BasicTextField(
            value, onChange, singleLine = true, textStyle = FFType.label(13.dsp).copy(color = Color.White), cursorBrush = SolidColor(FFColors.Brass),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Ascii,
                capitalization = if (caps) androidx.compose.ui.text.input.KeyboardCapitalization.Characters else androidx.compose.ui.text.input.KeyboardCapitalization.None),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.AuthForm(register: Boolean, onSwitch: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    Text(if (register) tx("Create account") else tx("Sign in"), style = FFType.display(20.dsp), color = Color.White)
    Spacer(Modifier.height(4.du))
    Text(tx("Just a username and a password."), style = FFType.label(10.5.dsp), color = FFColors.Steel300)
    Spacer(Modifier.height(14.du))
    FormField(user, { user = it.filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) }, tx("Username"))
    Spacer(Modifier.height(10.du))
    FormField(pass, { pass = it.take(64) }, tx("Password"), password = true)
    err?.let { Spacer(Modifier.height(8.du)); Text(it, style = FFType.label(10.5.dsp), color = FFColors.Amber) }
    Spacer(Modifier.height(16.du))
    MetalButton(if (busy) tx("Please wait…") else if (register) tx("Create account") else tx("Sign in"), {
        if (busy) return@MetalButton
        if (user.length < 3) { err = tx("Use 3–24 letters, digits or _"); return@MetalButton }
        if (pass.length < 8) { err = tx("Password needs at least 8 characters"); return@MetalButton }
        busy = true; err = null
        scope.launch {
            val r = if (register) Membership.register(user, pass) else Membership.login(user, pass)
            busy = false
            r.onSuccess { FFAudio.play(Sfx.Success); onDone(if (register) tx("Welcome aboard") + ", $user" else tx("Signed in") + " · $user") }
                .onFailure { FFAudio.play(Sfx.Error); err = it.message }
        }
    }, height = 46.du)
    Spacer(Modifier.height(10.du))
    Text(if (register) tx("Already have an account? Sign in") else tx("New here? Create an account"), style = FFType.label(11.dsp, FontWeight.SemiBold), color = FFColors.Brass,
        modifier = Modifier.align(Alignment.CenterHorizontally).pressable(onClick = onSwitch).padding(6.du))
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.RedeemForm(onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    Text(tx("Invite code"), style = FFType.display(20.dsp), color = Color.White)
    Spacer(Modifier.height(4.du))
    Text(tx("Codes look like FF-XXXX-XXXX. Each one opens membership for a set number of days."), style = FFType.label(10.5.dsp), color = FFColors.Steel300)
    Spacer(Modifier.height(14.du))
    FormField(code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() || c == '-' }.take(24) }, "FF-XXXX-XXXX", caps = true)
    err?.let { Spacer(Modifier.height(8.du)); Text(it, style = FFType.label(10.5.dsp), color = FFColors.Amber) }
    Spacer(Modifier.height(16.du))
    MetalButton(if (busy) tx("Checking…") else tx("Redeem"), {
        if (busy || code.length < 6) return@MetalButton
        busy = true; err = null
        scope.launch {
            val r = Membership.redeem(code)
            busy = false
            r.onSuccess { d -> FFAudio.play(Sfx.Unlock); onDone(tx("Membership opened") + " · +$d " + tx("days")) }.onFailure { FFAudio.play(Sfx.Error); err = it.message }
        }
    }, height = 46.du)
}

@Suppress("unused") private val unusedDp: Dp = 0.dp
