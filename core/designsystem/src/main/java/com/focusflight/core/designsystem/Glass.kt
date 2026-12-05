package com.focusflight.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Frosted-glass surface: translucent graphite body, soft top sheen, specular hairline on the lit
 * (top) edge fading toward the bottom, fine grain, and a deep ambient shadow.
 * (Backdrop blur of the Filament TextureView is not possible from Compose; the translucency + grain
 * reads as frosted over the black space the capsules sit on.)
 */
fun Modifier.glass(
    corner: Dp,
    elevation: Dp = 18.dp,
    tint: Color = FFColors.Graphite700,
    alpha: Float = 0.78f,
): Modifier = this
    .shadow(elevation, RoundedCornerShape(corner), ambientColor = Color.Black, spotColor = Color.Black)
    .drawWithCache {
        val r = CornerRadius(corner.toPx())
        val body = Brush.verticalGradient(
            0f to tint.copy(alpha = alpha).lighten(0.05f),
            0.5f to tint.copy(alpha = alpha),
            1f to tint.copy(alpha = alpha).darken(0.18f),
        )
        val sheen = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.075f),
            0.45f to Color.White.copy(alpha = 0.015f),
            1f to Color.Transparent,
        )
        val stroke = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.20f),
            0.35f to Color.White.copy(alpha = 0.07f),
            1f to Color.White.copy(alpha = 0.10f),
        )
        val sw = 1.dp.toPx()
        val grain = GrainCache.get(this)
        onDrawBehind {
            drawRoundRect(body, cornerRadius = r)
            drawRoundRect(sheen, cornerRadius = r)
            if (grain != null) {
                drawRoundRect(grain, cornerRadius = r, alpha = 0.05f)
            }
            drawRoundRect(
                stroke, topLeft = Offset(sw / 2, sw / 2), size = Size(size.width - sw, size.height - sw),
                cornerRadius = CornerRadius(r.x - sw / 2), style = Stroke(sw),
            )
        }
    }

@Composable
fun GlassCapsule(
    modifier: Modifier = Modifier,
    corner: Dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(corner), content = content)
}

fun Color.lighten(f: Float) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)
fun Color.darken(f: Float) = Color(red * (1 - f), green * (1 - f), blue * (1 - f), alpha)

val PillShape: Shape = RoundedCornerShape(50)
