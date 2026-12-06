package com.focusflight.core.designsystem.components

import com.focusflight.core.data.tx
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFIcons
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.MetalFinish
import com.focusflight.core.designsystem.PillShape
import com.focusflight.core.designsystem.brushedMetal
import com.focusflight.core.designsystem.liquidGlassSurface
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.liquidGlass
import kotlin.math.abs
import kotlin.math.roundToInt

enum class FlightTab(private val en: String) { Focus("Focus"), Stats("Stats"), Archive("Archive");
    val label: String get() = com.focusflight.core.data.tx(en) }

/** Geometry of the capsule in design units (measured on P1). */
object NavGeometry {
    const val WIDTH = 176f
    const val HEIGHT = 54f
    val SLOT_CENTERS = floatArrayOf(29.8f, 85.7f, 140.8f)
    const val PUCK_W = 51.6f
    const val PUCK_H = 46.6f
    const val SLOT_W = 54f
}

/**
 * Floating frosted-glass tab capsule. The selected tab sits on a raised spun-graphite puck which
 * travels between slots on a spring and stretches with its velocity (squash & stretch), while a slow
 * light sweep runs across the metal.
 */
@Composable
fun FlightNavBar(
    selected: FlightTab,
    onSelect: (FlightTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalDesignScale.current
    val puckX = remember { Animatable(NavGeometry.SLOT_CENTERS[selected.ordinal]) }
    LaunchedEffect(selected) {
        puckX.animateTo(NavGeometry.SLOT_CENTERS[selected.ordinal], FFMotion.puck())
    }
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(
        -18f, 18f, infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Reverse), label = "sw",
    )

    Box(modifier.size(NavGeometry.WIDTH.du, NavGeometry.HEIGHT.du).glass(corner = 27.du, elevation = 22.dp)) {
        // puck
        Box(
            Modifier
                .offset { IntOffset(((puckX.value - NavGeometry.PUCK_W / 2) * s * density).roundToInt(), (((NavGeometry.HEIGHT - NavGeometry.PUCK_H) / 2) * s * density).roundToInt()) }
                .size(NavGeometry.PUCK_W.du, NavGeometry.PUCK_H.du)
                .graphicsLayer {
                    val v = abs(puckX.velocity) // du / s
                    val stretch = (v / 900f).coerceAtMost(0.16f)
                    scaleX = 1f + stretch; scaleY = 1f - stretch * 0.45f
                }
                .shadow(10.dp, PillShape, ambientColor = Color.Black, spotColor = Color.Black)
                .liquidGlassSurface(30.du, null, light = 0.22f, tint = Color(0xFF3A3A40)),
        )
        NavGeometry.SLOT_CENTERS.forEachIndexed { i, cx ->
            val tab = FlightTab.entries[i]
            NavSlot(
                tab = tab,
                icon = when (tab) { FlightTab.Focus -> FFIcons.Tower; FlightTab.Stats -> FFIcons.Stats; FlightTab.Archive -> FFIcons.Archive },
                selected = tab == selected,
                onClick = { if (tab != selected) onSelect(tab) },
                modifier = Modifier.offset((cx - NavGeometry.SLOT_W / 2).du, 0.du),
            )
        }
    }
}

@Composable
private fun NavSlot(tab: FlightTab, icon: ImageVector, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val tint by animateColorAsState(if (selected) FFColors.White else FFColors.Steel300, tween(260), label = "tint")
    val press by animateFloatAsState(if (pressed) 0.9f else 1f, FFMotion.press(), label = "press")
    Column(
        modifier
            .width(NavGeometry.SLOT_W.du)
            .height(NavGeometry.HEIGHT.du)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab, interactionSource = src, indication = null)
            .graphicsLayer { scaleX = press; scaleY = press }
            .liquidGlass(src),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(13.5.du))
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.5.du))
        Spacer(Modifier.height(2.4.du))
        Text(
            tab.label,
            style = FFType.label(7.4.dsp, if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = tint, textAlign = TextAlign.Center,
        )
    }
}
