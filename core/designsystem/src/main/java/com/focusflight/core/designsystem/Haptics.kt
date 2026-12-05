package com.focusflight.core.designsystem

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * Fine-grained haptics. Uses composition primitives (API 30+) when the actuator supports them,
 * falls back to predefined effects, then to View haptic constants.
 */
class FFHaptics(private val view: View, context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private fun primitives(vararg p: Pair<Int, Float>, fallback: () -> Unit) {
        val v = vibrator
        if (Build.VERSION.SDK_INT >= 30 && v != null && v.hasVibrator() &&
            v.areAllPrimitivesSupported(*p.map { it.first }.toIntArray())
        ) {
            val c = VibrationEffect.startComposition()
            p.forEachIndexed { i, (id, scale) -> c.addPrimitive(id, scale, if (i == 0) 0 else 40) }
            v.vibrate(c.compose())
        } else fallback()
    }

    /** Tab switch: crisp, light. */
    fun select() = primitives(VibrationEffect.Composition.PRIMITIVE_TICK to 0.7f) {
        view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Detent while scrubbing / dragging the globe. */
    fun tick() = primitives(VibrationEffect.Composition.PRIMITIVE_LOW_TICK to 0.45f) {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Metal button pressed down. */
    fun pressDown() = primitives(VibrationEffect.Composition.PRIMITIVE_CLICK to 0.55f) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Heavy "engage" — takeoff button release. */
    fun engage() = primitives(
        VibrationEffect.Composition.PRIMITIVE_CLICK to 1f,
        VibrationEffect.Composition.PRIMITIVE_THUD to 0.6f,
    ) {
        val v = vibrator
        if (Build.VERSION.SDK_INT >= 29 && v != null) v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
        else view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Globe settles on the home city. */
    fun settle() = primitives(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL to 0.35f) { }
}

@Composable
fun rememberHaptics(): FFHaptics {
    val view = LocalView.current
    val ctx = LocalContext.current
    return remember(view) { FFHaptics(view, ctx) }
}
