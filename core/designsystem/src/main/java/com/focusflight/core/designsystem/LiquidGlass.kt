package com.focusflight.core.designsystem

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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.sin

/** Bouncy press spring used by the liquid-glass press (overshoots a little on release). */
object LiquidSpring {
    fun <T> squeeze() = spring<T>(dampingRatio = 0.42f, stiffness = 700f)
    fun <T> wobble() = spring<T>(dampingRatio = 0.32f, stiffness = 380f)
}

/**
 * "Liquid glass" press: a caustic highlight blob appears where the finger lands, follows it, swells
 * while held and flows outward as a soft refracted ring on release; the surface squashes on a bouncy
 * spring (wider than tall, like a drop being pressed) and wobbles back with a slight overshoot.
 * Pure Compose draw, cheap enough for every control.
 */
fun Modifier.liquidGlass(source: InteractionSource, enabled: Boolean = true, strength: Float = 1f): Modifier = composed {
    if (!enabled) return@composed this
    var at by remember { mutableStateOf(Offset.Unspecified) }
    val held = remember { Animatable(0f) }
    val ring = remember { Animatable(1f) }
    val squash = remember { Animatable(0f) }
    val flow = remember { Animatable(0f) }
    LaunchedEffect(source) {
        source.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> {
                    at = i.pressPosition
                    launch { held.animateTo(1f, LiquidSpring.squeeze()) }
                    launch { squash.animateTo(1f, LiquidSpring.squeeze()) }
                    launch { flow.snapTo(0f); flow.animateTo(1f, tween(1400, easing = LinearEasing)) }
                    ring.snapTo(1f)
                }
                is PressInteraction.Release, is PressInteraction.Cancel -> {
                    launch { held.animateTo(0f, tween(520)) }
                    launch { squash.animateTo(0f, LiquidSpring.wobble()) }
                    launch { ring.snapTo(0f); ring.animateTo(1f, tween(620)) }
                }
            }
        }
    }
    this
        .graphicsLayer {
            val s = squash.value * strength
            scaleX = 1f - 0.028f * s + 0.012f * s * s
            scaleY = 1f - 0.05f * s
            // offscreen so the highlight only lands on the control's own pixels (SrcAtop), never spills past its shape
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
        }
        .drawWithContent {
            drawContent()
            val p = if (at == Offset.Unspecified) center else at
            val r = max(size.width, size.height)
            val h = held.value * strength
            if (h > 0.01f) {
                // flowing caustic: the blob drifts and breathes while held
                val wob = sin(flow.value * 6.28f * 1.3f) * 0.08f
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.White.copy(alpha = 0.30f * h), 0.45f to Color.White.copy(alpha = 0.10f * h), 1f to Color.Transparent,
                        center = p, radius = r * (0.35f + 0.25f * h + wob),
                    ),
                    radius = r * (0.35f + 0.25f * h + wob), center = p, blendMode = BlendMode.SrcAtop,
                )
                // refraction rim on the far side (light bending through the "lens")
                drawRect(
                    Brush.linearGradient(
                        0f to Color.Transparent, 0.82f to Color.Transparent, 1f to Color.White.copy(alpha = 0.10f * h),
                        start = p, end = Offset(size.width - p.x, size.height - p.y) * 1.0f,
                    ), blendMode = BlendMode.SrcAtop,
                )
            }
            val rr = ring.value
            if (rr < 0.999f) {
                val rad = r * (0.25f + 1.1f * rr)
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.Transparent, 0.72f to Color.Transparent, 0.9f to Color.White.copy(alpha = 0.16f * (1f - rr) * strength), 1f to Color.Transparent,
                        center = p, radius = rad,
                    ),
                    radius = rad, center = p, blendMode = BlendMode.SrcAtop,
                )
            }
        }
}
