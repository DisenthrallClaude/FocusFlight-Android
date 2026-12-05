package com.focusflight.core.designsystem

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import kotlin.math.PI
import kotlin.math.sin

/** Settings → Reduce motion: no tilt parallax, no camera breathing, shorter cinematic takes. */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * Device tilt for light-reactive materials: x = roll, y = pitch, each about −1…1 (≈ ±25°), measured
 * relative to how the phone was held when the screen opened and low-pass filtered so highlights glide.
 * Uses the game rotation vector (gyro fused, no magnetometer jumps), then the accelerometer. Devices
 * without either (and the CI emulator) get a slow automatic sway so the metal still catches light.
 */
@Composable
fun rememberTilt(enabled: Boolean = true): State<Offset> {
    val ctx = LocalContext.current
    val reduce = LocalReduceMotion.current
    val state = remember { mutableStateOf(Offset.Zero) }
    val target = remember { floatArrayOf(0f, 0f, 0f) } // x, y, hasSensor
    DisposableEffect(enabled, reduce) {
        if (!enabled || reduce) return@DisposableEffect onDispose { }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rv = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var base: FloatArray? = null
        val rot = FloatArray(9); val ori = FloatArray(3)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val pitch: Float; val roll: Float
                if (e.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(rot, e.values)
                    SensorManager.getOrientation(rot, ori)
                    pitch = ori[1]; roll = ori[2]
                } else {
                    val (ax, ay, az) = Triple(e.values[0], e.values[1], e.values[2])
                    pitch = kotlin.math.atan2(ay.toDouble(), az.toDouble()).toFloat(); roll = kotlin.math.atan2(-ax.toDouble(), az.toDouble()).toFloat()
                }
                val b = base ?: floatArrayOf(pitch, roll).also { base = it }
                target[0] = ((roll - b[1]) / 0.45f).coerceIn(-1f, 1f)
                target[1] = ((pitch - b[0]) / 0.45f).coerceIn(-1f, 1f)
                target[2] = 1f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        val s = rv ?: acc
        if (s != null) sm?.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(l) }
    }
    LaunchedEffect(enabled, reduce) {
        if (!enabled || reduce) { state.value = Offset.Zero; return@LaunchedEffect }
        var last = 0L; var x = 0f; var y = 0f; var t = 0.0
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now; t += dt
                val tx: Float; val ty: Float
                if (target[2] > 0f) { tx = target[0]; ty = target[1] }
                else { tx = 0.55f * sin(t * 2 * PI / 7.0).toFloat(); ty = 0.3f * sin(t * 2 * PI / 11.0 + 1.0).toFloat() }
                val k = 1f - kotlin.math.exp(-dt * 6f)
                x += (tx - x) * k; y += (ty - y) * k
                state.value = Offset(x, y)
            }
        }
    }
    return state
}
