package com.focusflight.feature.archive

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

private val Ivory = Color(0xFFEDE5D3)
private val IvoryShade = Color(0xFFD9CDB5)
private val Wax = Color(0xFF6E1A1C)
private val WaxLight = Color(0xFFA23A32)

/**
 * Archive top: a sealed airmail envelope (laid paper, brass/ocean airmail border, postmark, stamp and a
 * red wax seal pressed with the FocusFlight wing). Tapping cracks the seal, opens the flap and slides
 * the member card out, then hands over to the membership page.
 */
@Composable
fun MembershipLetter(state: MemberState, modifier: Modifier, onOpen: () -> Unit, freeze: Float? = null) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val seal = remember { Animatable(0f) }      // 0 intact → 1 cracked away
    val flap = remember { Animatable(0f) }      // 0 closed → 1 open
    val card = remember { Animatable(0f) }      // card rising out
    val lift = remember { Animatable(0f) }      // round 4: the letter pops up off the page first
    val tilt by rememberTilt()
    val breathe by rememberInfiniteTransition(label = "env").animateFloat(0f, 1f, infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    var busy by remember { mutableStateOf(false) }
    // freeze (screenshots): 1 = popped up, 2 = flap open, 3 = card drawn out
    LaunchedEffect(freeze) {
        val f = freeze ?: 0f
        lift.snapTo(if (f >= 1f) 1f else 0f); seal.snapTo(if (f >= 2f) 1f else 0f)
        flap.snapTo(if (f >= 2f) 1f else 0f); card.snapTo(if (f >= 3f) 1f else 0f)
    }
    BoxWithConstraints(
        modifier.graphicsLayer {
            rotationX = -tilt.y * 4f; rotationY = tilt.x * 5f; cameraDistance = 14f * density
            // pop: scale up, rise and cast a deeper shadow before it opens
            val l = lift.value
            scaleX = 1f + 0.06f * l; scaleY = scaleX
            translationY = -14f * density * l
            shadowElevation = (4f + 26f * l) * density
            shape = RoundedCornerShape(12.dp); clip = false
        }.pressable(scaleDown = 0.98f) {
            if (busy || freeze != null) return@pressable
            busy = true
            scope.launch {
                // 1) pop up (bouncy spring)
                haptics.tick(); FFAudio.play(Sfx.TapSoft)
                val up = launch { lift.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 420f)) }
                delay(240)
                // 2) break the seal, the flap swings open on a spring
                haptics.pop(); FFAudio.play(Sfx.Stamp, 0.6f, 1.25f)
                seal.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
                FFAudio.play(Sfx.LetterOpen)
                flap.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 170f))
                // 3) the card slides out of the envelope with a little overshoot
                FFAudio.play(Sfx.CardFlip)
                card.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 140f))
                up.join()
                delay(160)
                onOpen()
                delay(600)
                seal.snapTo(0f); flap.snapTo(0f); card.snapTo(0f); lift.snapTo(0f); busy = false
            }
        },
    ) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        // the card behind the flap, rising
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 18.du).aspectRatio(1.586f)
                .graphicsLayer { translationY = h * 0.25f - card.value * h * 0.62f; alpha = if (flap.value > 0.4f) 1f else 0f }
                .shadow(16.dp, RoundedCornerShape(14.du)).clip(RoundedCornerShape(14.du)),
        ) { MemberCardFace(state, Offset(tilt.x, tilt.y), compact = true) }
        Canvas(Modifier.fillMaxSize()) { drawEnvelope(flap.value, seal.value, breathe) }
        // address block
        Column(Modifier.padding(start = 24.du, bottom = 22.du).align(Alignment.BottomStart).fillMaxWidth(0.62f).graphicsLayer { alpha = 1f - card.value }) {
            Text(tx("BY AIR MAIL · PAR AVION"), style = FFType.label(7.6.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.18.em), color = FFColors.OceanLight)
            Spacer(Modifier.height(6.du))
            Text(tx("To the passenger in seat"), style = FFType.label(9.dsp), color = Color(0xFF6B6255))
            Text(state.username ?: tx("Guest"), style = FFType.display(20.dsp), color = Color(0xFF2A2621))
            Spacer(Modifier.height(4.du))
            Text(
                if (state.isMember) tx("Member · unlimited flights") else tx("Free plan") + " · " + (if (state.canFly) tx("today's flight is ready") else tx("next flight tomorrow")),
                style = FFType.label(9.5.dsp, FontWeight.Medium), color = Color(0xFF574E42),
            )
            Spacer(Modifier.height(10.du))
            Text(tx("Tap to break the seal"), style = FFType.label(8.5.dsp, FontWeight.SemiBold), color = Wax.copy(alpha = 0.85f))
        }
        w.hashCode()
    }
}

private fun DrawScope.drawEnvelope(flapOpen: Float, seal: Float, breathe: Float) {
    val w = size.width; val h = size.height
    val r = CornerRadius(10.dp.toPx())
    val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, r)) }
    // shadow under the envelope
    drawRoundRect(Color.Black.copy(alpha = 0.45f), Offset(6f, 14f), Size(w - 12f, h - 4f), r)
    clipPath(body) {
        paperFill(Ivory, 0.32f)
        // gentle top light + vignette = a sheet lit from above
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color(0x33000000))))
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0x2A2D2010)), Offset(w * 0.5f, h * 0.45f), w * 0.75f))
        // airmail border: brass / ocean chevrons
        val band = 7.dp.toPx()
        val step = 18.dp.toPx()
        var x = -h
        var i = 0
        while (x < w + h) {
            val c = if (i % 2 == 0) FFColors.BrassDeep.copy(alpha = 0.85f) else FFColors.Ocean.copy(alpha = 0.85f)
            val p = Path().apply { moveTo(x, 0f); lineTo(x + step * 0.5f, 0f); lineTo(x + step * 0.5f + band, band); lineTo(x + band, band); close() }
            drawPath(p, c)
            val q = Path().apply { moveTo(x, h); lineTo(x + step * 0.5f, h); lineTo(x + step * 0.5f + band, h - band); lineTo(x + band, h - band); close() }
            drawPath(q, c)
            x += step * 0.5f; i++
        }
        // back seams (diagonals from the corners) — the envelope's construction
        val seam = Color(0x22000000)
        drawLine(seam, Offset(0f, h), Offset(w * 0.5f, h * 0.56f), 1.2f)
        drawLine(seam, Offset(w, h), Offset(w * 0.5f, h * 0.56f), 1.2f)
        // stamp (perforated) top right
        val sw = 46.dp.toPx(); val sh = 56.dp.toPx(); val sx = w - sw - 20.dp.toPx(); val sy = 20.dp.toPx()
        drawRect(Color.White.copy(alpha = 0.9f), Offset(sx, sy), Size(sw, sh))
        var px = sx; while (px <= sx + sw) { drawCircle(Ivory, 2.2f, Offset(px, sy)); drawCircle(Ivory, 2.2f, Offset(px, sy + sh)); px += 6f }
        var py = sy; while (py <= sy + sh) { drawCircle(Ivory, 2.2f, Offset(sx, py)); drawCircle(Ivory, 2.2f, Offset(sx + sw, py)); py += 6f }
        drawRect(Brush.verticalGradient(listOf(FFColors.Ocean, Color(0xFF0C1A2B))), Offset(sx + 5f, sy + 5f), Size(sw - 10f, sh - 10f))
        drawCircle(FFColors.Brass.copy(alpha = 0.9f), sw * 0.16f, Offset(sx + sw * 0.62f, sy + sh * 0.34f))
        val plane = Path().apply {
            val cx = sx + sw * 0.42f; val cy = sy + sh * 0.62f; val s = sw * 0.3f
            moveTo(cx - s, cy + s * 0.15f); lineTo(cx + s, cy - s * 0.35f); lineTo(cx - s * 0.2f, cy + s * 0.3f); close()
        }
        drawPath(plane, Color.White.copy(alpha = 0.85f))
        // postmark: two rings + wavy cancellation lines crossing the stamp
        val pc = Offset(sx - 6.dp.toPx(), sy + sh * 0.55f)
        val ink = Color(0x553A3530)
        drawCircle(ink, 26.dp.toPx(), pc, style = Stroke(1.4f))
        drawCircle(ink, 19.dp.toPx(), pc, style = Stroke(1f))
        for (k in 0..3) {
            val wy = sy + sh * 0.3f + k * 7.dp.toPx()
            val wp = Path(); var xx = pc.x + 20.dp.toPx(); wp.moveTo(xx, wy)
            while (xx < sx + sw + 8f) { wp.lineTo(xx, wy + sin(xx / 9f + breathe * 0.4f) * 2.2f); xx += 3f }
            drawPath(wp, ink, style = Stroke(1.2f))
        }
    }
    // flap (folds open around the top edge: projected height shrinks, then flips to show the inside)
    val flapH = h * 0.56f
    val k = cos(flapOpen * PI).toFloat() // 1 closed … -1 open
    val tip = flapH * k
    val flap = Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w * 0.5f, tip); close() }
    if (k > 0f) {
        drawPath(flap, Brush.verticalGradient(listOf(IvoryShade, Ivory), 0f, tip.coerceAtLeast(1f)))
        clipPath(flap) { paperFill(Color.Transparent, 0.35f) }
        drawPath(flap, Color(0x22000000), style = Stroke(1.2f))
        // flap's soft shadow onto the body
        drawPath(Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w * 0.5f, tip + 6f); close() }, Color(0x14000000))
    } else {
        // open: the lining (darker, ocean-tinted) above the envelope
        drawPath(flap, Brush.verticalGradient(listOf(Color(0xFF233A52), Color(0xFF15263A)), tip, 0f))
    }
    // wax seal at the flap tip
    if (seal < 1f && k > 0f) {
        val c = Offset(w * 0.5f, tip - 4f)
        val rad = 24.dp.toPx() * (1f + 0.25f * seal)
        val a = 1f - seal
        // irregular wax blob
        val blob = Path()
        for (i in 0..36) {
            val t = i / 36f * 2 * PI
            val rr = rad * (1f + 0.07f * sin(t * 5 + 1.3).toFloat() + 0.04f * sin(t * 11).toFloat())
            val pt = Offset(c.x + cos(t).toFloat() * rr, c.y + sin(t).toFloat() * rr)
            if (i == 0) blob.moveTo(pt.x, pt.y) else blob.lineTo(pt.x, pt.y)
        }
        blob.close()
        drawPath(blob, Color.Black.copy(alpha = 0.28f * a), style = Stroke(5f))
        drawPath(blob, Brush.radialGradient(listOf(WaxLight, Wax, Color(0xFF3E0C0E)), c + Offset(-rad * 0.3f, -rad * 0.35f), rad * 1.4f), alpha = a)
        // pressed die: inner ring + wing emblem, lit from top-left
        drawCircle(Color(0xFF4A0F11).copy(alpha = a), rad * 0.66f, c, style = Stroke(2.2f))
        drawCircle(Color(0xFFC45A4E).copy(alpha = 0.6f * a), rad * 0.66f, c + Offset(-0.8f, -0.8f), style = Stroke(0.8f))
        val wing = Path().apply {
            moveTo(c.x - rad * 0.42f, c.y + rad * 0.08f); lineTo(c.x + rad * 0.44f, c.y - rad * 0.2f)
            lineTo(c.x + rad * 0.05f, c.y + rad * 0.06f); lineTo(c.x + rad * 0.2f, c.y + rad * 0.3f); lineTo(c.x - rad * 0.1f, c.y + rad * 0.1f); close()
        }
        drawPath(wing, Color(0xFF3E0C0E).copy(alpha = a))
        translate(-0.8f, -0.8f) { drawPath(wing, Color(0xFFC45A4E).copy(alpha = 0.45f * a), style = Stroke(0.8f)) }
        drawCircle(Color.White.copy(alpha = 0.32f * a), rad * 0.18f, c + Offset(-rad * 0.42f, -rad * 0.45f))
        // crack lines as it breaks
        if (seal > 0.05f) for (j in 0..4) {
            val ang = j * 1.26f + 0.4f
            drawLine(Color(0xFF240607).copy(alpha = a), c, c + Offset(cos(ang) * rad * seal * 1.2f, sin(ang) * rad * seal * 1.2f), 1.6f)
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
                    0f to Color.Transparent, 0.45f to FFColors.Brass.copy(alpha = 0.05f), 0.5f to FFColors.BrassLight.copy(alpha = if (member) 0.16f else 0.08f),
                    0.55f to FFColors.Cyan.copy(alpha = 0.05f), 1f to Color.Transparent,
                    start = Offset(cx - size.width * 0.5f, 0f), end = Offset(cx + size.width * 0.5f, size.height)), blendMode = BlendMode.Screen)
                // chip
                val chipO = Offset(26f * u, size.height * 0.40f); val chipS = Size(40f * u, 30f * u)
                drawRoundRect(Brush.linearGradient(listOf(FFColors.BrassLight, FFColors.Brass, FFColors.BrassDeep), chipO, chipO + Offset(chipS.width, chipS.height)), chipO, chipS, CornerRadius(5f * u))
                for (i in 1..2) drawLine(Color(0x66000000), Offset(chipO.x, chipO.y + chipS.height * i / 3), Offset(chipO.x + chipS.width, chipO.y + chipS.height * i / 3), 0.8f * u)
                drawLine(Color(0x66000000), Offset(chipO.x + chipS.width / 2, chipO.y), Offset(chipO.x + chipS.width / 2, chipO.y + chipS.height), 0.8f * u)
                // edge bevel
                drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.5f)), Offset.Zero, Offset(size.width, size.height)), style = Stroke(1.2f * u), cornerRadius = CornerRadius(14f * u))
            }
        },
    ) {
        val foil = Brush.linearGradient(listOf(FFColors.BrassLight, FFColors.Brass, FFColors.BrassDeep, FFColors.BrassLight))
        Column(Modifier.fillMaxSize().padding(horizontal = 20.du, vertical = 16.du)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("FOCUS FLIGHT CLUB", style = FFType.label(10.dsp, FontWeight.Bold).copy(brush = foil, letterSpacing = 0.22.em))
                Spacer(Modifier.weight(1f))
                Text(if (member) tx("MEMBER") else tx("FREE"), style = FFType.label(9.dsp, FontWeight.SemiBold).copy(letterSpacing = 0.2.em), color = if (member) FFColors.BrassLight else FFColors.Steel300)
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
        DetailPage(title = tx("Membership"), onBack = onBack, subtitle = if (st.isMember) tx("Unlimited flights") else tx("Free plan · 1 flight a day")) {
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
            // quota meter
            if (!st.isMember) {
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
