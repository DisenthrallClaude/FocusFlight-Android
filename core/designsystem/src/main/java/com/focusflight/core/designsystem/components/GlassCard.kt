package com.focusflight.core.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass

/** Frosted card used across Stats / Archive (corner 14 du, translucent graphite, hairline rim). */
@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 14.du, tint: Color = Color(0xFF2C2C2F), alpha: Float = 0.76f, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.glass(corner = 15.du, tint = tint, alpha = alpha).padding(padding), content = content)
}
