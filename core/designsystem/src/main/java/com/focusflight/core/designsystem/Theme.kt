package com.focusflight.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Design units. The reference boards are drawn on a 375 pt wide canvas; 1 design unit = 1 pt scaled
 * to the current screen width so the layout keeps the board's proportions on every phone.
 */
val LocalDesignScale = staticCompositionLocalOf { 1f }

const val DESIGN_WIDTH = 375f

val Number.du: Dp
    @Composable @ReadOnlyComposable
    get() = (toFloat() * LocalDesignScale.current).dp

val Number.dsp: TextUnit
    @Composable @ReadOnlyComposable
    get() = (toFloat() * LocalDesignScale.current).sp

@Composable
fun FocusFlightTheme(content: @Composable () -> Unit) {
    val w = LocalConfiguration.current.screenWidthDp.toFloat().coerceAtLeast(320f)
    val scale = (w / DESIGN_WIDTH).coerceIn(0.85f, 1.25f)
    CompositionLocalProvider(LocalDesignScale provides scale, content = content)
}
