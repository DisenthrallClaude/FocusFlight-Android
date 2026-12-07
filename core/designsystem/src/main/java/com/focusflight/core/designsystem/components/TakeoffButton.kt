package com.focusflight.core.designsystem.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.MetalFinish
import com.focusflight.core.designsystem.brushedMetal
import com.focusflight.core.designsystem.liquidGlassSurface
import com.focusflight.core.designsystem.liquidLens
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberHaptics
import com.focusflight.core.designsystem.tapProbe

/** Round milky liquid-glass "Start Focus Flight" control (P1, bottom-right). */
@Composable
fun TakeoffButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    val src = remember { MutableInteractionSource() }
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(src) {
        src.interactions.collect {
            when (it) {
                is PressInteraction.Press -> { pressed = true; haptics.pressDown() }
                is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
            }
        }
    }
    val lp = com.focusflight.core.designsystem.rememberLiquidPress(src)
    val p by animateFloatAsState(if (pressed) 1f else 0f, FFMotion.press(), label = "p")
    val sweep by rememberInfiniteTransition(label = "metal").animateFloat(
        -25f, 25f, infiniteRepeatable(tween(6400, easing = LinearEasing), RepeatMode.Reverse), label = "a",
    )
    Box(
        modifier
            .size(53.7.du)
            .tapProbe("Start focus flight")
            .graphicsLayer { val k = 1f - 0.06f * p; scaleX = k; scaleY = k }
            .shadow((20 - 12 * p).dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .liquidLens(lp, 0.8f)
            .liquidGlassSurface(27.du, lp, light = 1f, tint = Color(0xFFEDEDF1))
            .clickable(interactionSource = src, indication = null, role = Role.Button) { haptics.engage(); com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Confirm); onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            FFIcons.Takeoff, contentDescription = "Start focus flight", tint = Color(0xFF1C1C1E),
            modifier = Modifier.size(21.du).graphicsLayer { scaleY = 0.88f },
        )
    }
}
