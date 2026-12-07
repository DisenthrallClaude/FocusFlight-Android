package com.focusflight.core.designsystem.components

import com.focusflight.core.designsystem.tapProbe
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.composed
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.liquidGlass
import com.focusflight.core.designsystem.liquidGlassSurface
import com.focusflight.core.designsystem.liquidLens
import com.focusflight.core.designsystem.rememberHaptics
import kotlin.random.Random

/** Springy press-in + haptic tick for any clickable surface. */
fun Modifier.pressable(
    enabled: Boolean = true,
    scaleDown: Float = 0.965f,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier = composed {
    val haptics = rememberHaptics()
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val k by animateFloatAsState(if (pressed) scaleDown else 1f, FFMotion.press(), label = "press")
    LaunchedEffect(src) {
        src.interactions.collect { if (it is PressInteraction.Press) haptics.tick() }
    }
    this
        .graphicsLayer { scaleX = k; scaleY = k }
        .liquidGlass(src, enabled)
        .clickable(src, null, enabled = enabled, role = role) { haptics.select(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Tap); onClick() }
}

/** Status-bar aware top padding: the boards place the first row 16–30 du from the top edge. */
@Composable
fun topInset(min: Dp): Dp = max(min, WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp)

@Composable
fun bottomInset(min: Dp): Dp = max(min, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 8.dp)

/** Round liquid-glass button (back / shuffle / search / pencil / filter …). */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.du,
    iconSize: Dp = 17.du,
    tint: Color = FFColors.Silver100,
    contentDescription: String? = null,
    selected: Boolean = false,
) {
    val haptics = rememberHaptics()
    val src = remember { MutableInteractionSource() }
    val lp = com.focusflight.core.designsystem.rememberLiquidPress(src)
    LaunchedEffect(src) { src.interactions.collect { if (it is PressInteraction.Press) haptics.tick() } }
    val sel by animateFloatAsState(if (selected) 1f else 0f, tween(240), label = "sel")
    Box(
        modifier
            .size(size)
            .shadow(10.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .liquidLens(lp)
            .liquidGlassSurface(size / 2, lp, light = 0.15f + 0.8f * sel, tint = lerpC(Color(0xFF2B2B30), Color(0xFFEDEDF0), sel))
            .clickable(src, null, role = Role.Button) { haptics.select(); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = lerpC(tint, Color(0xFF151517), sel), modifier = Modifier.size(iconSize))
    }
}

/** Horizontally brushed silver (P5 "Start Focus Flight", P6 "Check in"). */
fun Modifier.linearMetal(corner: Dp? = null, sheen: () -> Float = { 0f }, pressed: () -> Float = { 0f }): Modifier = drawWithCache {
    val w = size.width; val h = size.height
    val r = corner?.toPx() ?: (h / 2f)
    val body = Brush.verticalGradient(
        0f to Color(0xFFF4F4F6), 0.18f to Color(0xFFDADADD), 0.55f to Color(0xFFB4B5B8), 0.82f to Color(0xFF9A9B9E), 1f to Color(0xFFC9CACD),
    )
    val rim = Brush.verticalGradient(0f to Color.White, 0.5f to Color.White.copy(alpha = 0.25f), 1f to Color.Black.copy(alpha = 0.45f))
    val path = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(r))) }
    val sw = 1.1.dp.toPx()
    onDrawBehind {
        clipPath(path) {
            drawRect(body)
            // moving specular band
            val c = w * (0.30f + 0.4f * sheen())
            drawRect(Brush.horizontalGradient(
                0f to Color.Transparent, ((c - w * 0.28f) / w).coerceIn(0f, 1f) to Color.Transparent,
                (c / w).coerceIn(0f, 1f) to Color.White.copy(alpha = 0.42f),
                ((c + w * 0.28f) / w).coerceIn(0f, 1f) to Color.Transparent, 1f to Color.Transparent,
            ))
            drawRect(Brush.radialGradient(0f to Color.Transparent, 0.8f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.18f),
                center = Offset(w / 2, h / 2), radius = w * 0.62f))
            val p = pressed()
            if (p > 0f) drawRect(Color.Black.copy(alpha = 0.14f * p))
        }
        drawRoundRect(rim, topLeft = Offset(sw / 2, sw / 2), size = Size(w - sw, h - sw), cornerRadius = CornerRadius(r - sw / 2), style = Stroke(sw))
    }
}

internal object LinearStreaks {
    private var bmp: ImageBitmap? = null
    fun get(): ImageBitmap = bmp ?: run {
        val w = 512; val h = 96
        val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint().apply { strokeWidth = 1f }
        val rnd = Random(11)
        for (y in 0 until h) {
            var x = 0f
            while (x < w) {
                val len = 20f + rnd.nextFloat() * 180f
                val v = 128 + rnd.nextInt(-70, 70)
                p.color = android.graphics.Color.argb(rnd.nextInt(40, 140), v, v, v)
                c.drawLine(x, y + 0.5f, x + len, y + 0.5f, p)
                x += len
            }
        }
        b.asImageBitmap().also { bmp = it }
    }
}

/** Primary CTA: milky liquid glass with a dark label (was brushed silver until round 3). */
@Composable
fun MetalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 60.du, enabled: Boolean = true) {
    // round 3: every bottom CTA grows ~12 % (users asked for bigger buttons on every page)
    @Suppress("NAME_SHADOWING") val height = height * 1.12f
    val haptics = rememberHaptics()
    val src = remember { MutableInteractionSource() }
    val lp = com.focusflight.core.designsystem.rememberLiquidPress(src)
    LaunchedEffect(src) { src.interactions.collect { if (it is PressInteraction.Press) haptics.pressDown() } }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .tapProbe(text)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .shadow(18.dp, RoundedCornerShape(height / 2), ambientColor = Color.Black, spotColor = Color.Black)
            .liquidLens(lp)
            .liquidGlassSurface(height / 2, lp, light = 1f, tint = Color(0xFFE9E9EE))
            .clickable(src, null, enabled = enabled, role = Role.Button) { haptics.engage(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Confirm); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = FFType.label(17.dsp, FontWeight.SemiBold), color = Color(0xFF121214))
    }
}

/** Secondary CTA: smoky liquid glass (P8 "Continue"). */
@Composable
fun GlassButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, height: Dp = 46.du, enabled: Boolean = true) {
    @Suppress("NAME_SHADOWING") val height = height * 1.12f
    val haptics = rememberHaptics()
    val src = remember { MutableInteractionSource() }
    val lp = com.focusflight.core.designsystem.rememberLiquidPress(src)
    LaunchedEffect(src) { src.interactions.collect { if (it is PressInteraction.Press) haptics.tick() } }
    Box(
        modifier.fillMaxWidth().height(height)
            .tapProbe(text)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .shadow(14.dp, RoundedCornerShape(height / 2), ambientColor = Color.Black, spotColor = Color.Black)
            .liquidLens(lp)
            .liquidGlassSurface(height / 2, lp, light = 0.12f, tint = Color(0xFF34343A))
            .clickable(src, null, enabled = enabled, role = Role.Button) { haptics.select(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Tap); onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = FFType.label(15.5.dsp, FontWeight.SemiBold), color = FFColors.White) }
}

@Composable
fun StatusBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xFF3D3D40), Color(0xFF2B2B2E))), RoundedCornerShape(7.du))
            .padding(horizontal = 7.du, vertical = 3.5.du),
    ) { Text(text, style = FFType.label(8.6.dsp, FontWeight.SemiBold).copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.04f, androidx.compose.ui.unit.TextUnitType.Em)), color = Color(0xFFDADADD)) }
}

/** Metal-and-glass toggle. */
@Composable
fun FFSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val t by animateFloatAsState(if (checked) 1f else 0f, FFMotion.puck(), label = "sw")
    Box(
        modifier.size(46.du, 28.du)
            .background(Brush.horizontalGradient(listOf(lerpC(Color(0xFF2A2A2D), FFColors.BrassLight, t), lerpC(Color(0xFF232326), FFColors.Brass, t))), CircleShape)
            .pressable(scaleDown = 0.94f, role = Role.Switch) { com.focusflight.core.designsystem.FFAudio.play(if (checked) com.focusflight.core.designsystem.Sfx.ToggleOff else com.focusflight.core.designsystem.Sfx.ToggleOn); onChange(!checked) },
    ) {
        Box(
            Modifier.offset(x = (3 + 18 * t).du, y = 3.du).size(22.du)
                .shadow(4.dp, CircleShape)
                .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFC8C8CC))), CircleShape),
        )
    }
}

private fun lerpC(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

/** Full-screen detail page: black stage, back button, large title, scrolling content. */
@Composable
fun DetailPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    // edge swipe back: drag from the left edge, the page follows the finger on a spring and pops past 30 %
    val haptics = rememberHaptics()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val drag = remember { androidx.compose.animation.core.Animatable(0f) }
    val armed = remember { booleanArrayOf(false, false) }
    Box(
        modifier.fillMaxSize()
            .graphicsLayer {
                translationX = drag.value
                val k = (drag.value / size.width).coerceIn(0f, 1f)
                scaleX = 1f - 0.04f * k; scaleY = scaleX
                shadowElevation = 30f * k; shape = RoundedCornerShape(24.dp * k); clip = k > 0f
            }
            .background(FFColors.Space)
            .pointerInput(Unit) {
                val edge = 30.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { o -> armed[0] = o.x < edge; armed[1] = false },
                    onDragEnd = {
                        if (!armed[0]) return@detectHorizontalDragGestures
                        val w = size.width.toFloat()
                        scope.launch {
                            if (drag.value > w * 0.3f) { haptics.select(); drag.animateTo(w, androidx.compose.animation.core.tween(220)); onBack() }
                            else drag.animateTo(0f, androidx.compose.animation.core.spring(0.75f, 380f))
                        }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(0f, androidx.compose.animation.core.spring(0.75f, 380f)) } },
                    onHorizontalDrag = { ch, dx ->
                        if (!armed[0]) return@detectHorizontalDragGestures
                        ch.consume()
                        val nv = (drag.value + dx).coerceAtLeast(0f)
                        if (!armed[1] && nv > size.width * 0.3f) { armed[1] = true; haptics.tick() }
                        if (armed[1] && nv < size.width * 0.3f) armed[1] = false
                        scope.launch { drag.snapTo(nv) }
                    },
                )
            }
            .clickable(remember { MutableInteractionSource() }, null) {},
    ) {
        Box(Modifier.fillMaxWidth().height(260.du).background(Brush.verticalGradient(listOf(Color(0xFF151517), Color.Transparent))))
        Column(
            Modifier.fillMaxSize().padding(top = topInset(18.du)).let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
                .padding(horizontal = 18.du).padding(bottom = bottomInset(24.du)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(FFIcons.Back, onBack, contentDescription = "Back")
                Spacer(Modifier.weight(1f))
                trailing()
            }
            Spacer(Modifier.height(18.du))
            Text(title, style = FFType.display(26.dsp), color = FFColors.White, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (subtitle != null) {
                Spacer(Modifier.height(4.du))
                Text(subtitle, style = FFType.label(11.dsp), color = FFColors.Steel300, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.du))
            content()
        }
    }
}

/** Grouped list container used by settings-like pages. */
@Composable
fun GlassGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glass(corner = 16.du, tint = FFColors.Graphite800, alpha = 0.9f).padding(vertical = 4.du), content = content)
}

@Composable
fun GroupRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    destructive: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().let { if (onClick != null) it.pressable(scaleDown = 0.985f, onClick = onClick) else it }
            .padding(horizontal = 14.du, vertical = 12.du),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.du),
    ) {
        if (icon != null) Icon(icon, null, tint = if (destructive) Color(0xFFE5484D) else FFColors.Steel200, modifier = Modifier.size(17.du))
        // round 4: the title keeps its width (wraps to 2 lines at most); a long value ellipsizes instead of crushing it
        Text(title, style = FFType.label(12.5.dsp), color = if (destructive) Color(0xFFE5484D) else FFColors.White, maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(min = 64.du, max = 190.du))
        // the value takes the rest of the row, right-aligned (full text when it fits, ellipsis only when it really can't)
        if (value != null) Text(value, style = FFType.label(11.5.dsp), color = FFColors.Steel300, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f, fill = true))
        else Spacer(Modifier.weight(1f))
        if (trailing != null) trailing()
        else if (onClick != null) Icon(FFIcons.ChevronRight, null, tint = FFColors.Steel400, modifier = Modifier.size(13.du))
    }
}

@Composable
fun GroupDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 14.du).height(0.6.dp).background(Color.White.copy(alpha = 0.07f)))
}

/** Modal bottom sheet over a dimmed stage. */
@Composable
fun FFBottomSheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val t by animateFloatAsState(if (visible) 1f else 0f, FFMotion.layout(), label = "sheet")
    if (t <= 0.001f && !visible) return
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = t }.background(Color.Black.copy(alpha = 0.6f))
            .clickable(remember { MutableInteractionSource() }, null) { onDismiss() })
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .graphicsLayer { translationY = (1f - t) * size.height }
                .glass(corner = 26.du, tint = Color(0xFF1C1C1F), alpha = 0.97f, elevation = 30.dp)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(horizontal = 18.du).padding(top = 10.du, bottom = bottomInset(22.du)),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(36.du, 4.du).background(Color.White.copy(alpha = 0.22f), CircleShape))
            Spacer(Modifier.height(14.du))
            content()
        }
    }
}

@Composable
fun ChipToggle(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val t by animateFloatAsState(if (selected) 1f else 0f, tween(220), label = "chip")
    Row(
        modifier
            .shadow(6.dp, RoundedCornerShape(18.du), ambientColor = Color.Black, spotColor = Color.Black)
            .liquidGlassSurface(18.du, null, light = 0.1f + 0.85f * t, tint = lerpC(Color(0xFF2E2E33), Color(0xFFEDEDF0), t), accent = if (selected) FFColors.Brass else null)
            .pressable(onClick = onClick)
            .padding(horizontal = 12.du, vertical = 8.du),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = lerpC(Color(0xFFE6E6E9), Color(0xFF151517), t)
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(14.du)); Spacer(Modifier.width(6.du)) }
        Text(text, style = FFType.label(12.dsp), color = c)
    }
}

@Composable
fun BoxScope.Toast(text: String?) {
    val t by animateFloatAsState(if (text != null) 1f else 0f, FFMotion.layout(), label = "toast")
    if (t > 0.01f) {
        Box(
            Modifier.align(Alignment.TopCenter).padding(top = topInset(40.du))
                .graphicsLayer { alpha = t; translationY = (t - 1f) * 40f * density }
                .glass(corner = 18.du).padding(horizontal = 16.du, vertical = 10.du),
        ) { Text(text ?: "", style = FFType.label(10.dsp), color = FFColors.Silver100) }
    }
}
