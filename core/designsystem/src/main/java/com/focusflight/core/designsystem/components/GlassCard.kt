package com.focusflight.core.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass

/** Rounded frosted card used across Stats / Archive (corner 16 du, hairline inner stroke). */
@Composable
fun GlassCard(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.glass(corner = 16.du, tint = FFColors.Graphite800, alpha = 0.82f).padding(14.du), content = content)
}
