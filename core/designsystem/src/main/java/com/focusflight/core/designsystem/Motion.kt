package com.focusflight.core.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/** Shared motion language: physical springs, slow cinematic eases. */
object FFMotion {
    /** Selection puck travelling between tabs: lively but settles without wobble. */
    fun <T> puck() = spring<T>(dampingRatio = 0.74f, stiffness = 420f)
    /** Large layout moves (nav capsule recentering, takeoff button). */
    fun <T> layout() = spring<T>(dampingRatio = 0.86f, stiffness = 260f)
    /** Press-in on metal controls. */
    fun <T> press() = spring<T>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
    /** Globe returning to the home city. */
    fun <T> globeHome() = spring<T>(dampingRatio = 0.92f, stiffness = 18f)

    val Cinematic = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)      // expo-out
    val Gentle = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
}

/** Wall clock that recomposes every [periodMs] (aligned to the period), for live counters. */
@androidx.compose.runtime.Composable
fun rememberTicker(periodMs: Long): Long {
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(periodMs) {
        while (true) {
            val t = System.currentTimeMillis()
            kotlinx.coroutines.delay((periodMs - t % periodMs).coerceAtLeast(250))
            now = System.currentTimeMillis()
        }
    }
    return now
}
