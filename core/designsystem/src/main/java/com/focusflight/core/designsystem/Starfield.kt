package com.focusflight.core.designsystem

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private class Star(val x: Float, val y: Float, val r: Float, val a: Float, val phase: Float, val speed: Float)

/** Sparse, faint deep-space starfield with slow individual twinkle. */
@Composable
fun Starfield(modifier: Modifier = Modifier, count: Int = 140, animate: Boolean = true) {
    val stars = remember(count) {
        val rnd = Random(2026)
        List(count) {
            val big = rnd.nextFloat() < 0.08f
            Star(rnd.nextFloat(), rnd.nextFloat(), if (big) 1.3f else 0.55f + rnd.nextFloat() * 0.5f,
                if (big) 0.55f else 0.12f + rnd.nextFloat() * 0.32f, rnd.nextFloat() * 2f * PI.toFloat(), 0.5f + rnd.nextFloat())
        }
    }
    val tState = rememberInfiniteTransition(label = "stars").animateFloat(
        0f, 2f * PI.toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Canvas(modifier) {
        val t = if (animate) tState.value else 0f
        val d = density
        for (s in stars) {
            val tw = 0.7f + 0.3f * sin(t * s.speed + s.phase)
            drawCircle(Color.White.copy(alpha = s.a * tw), radius = s.r * d * 0.9f, center = Offset(s.x * size.width, s.y * size.height))
        }
    }
}
