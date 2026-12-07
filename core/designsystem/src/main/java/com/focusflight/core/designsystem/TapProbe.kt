package com.focusflight.core.designsystem

import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs

/**
 * Debug builds only: logs where a key control sits on screen (`FFTAP name|x|y`, `name|gone` when it leaves),
 * so the CI tap-through can find it and send a *real* `adb input tap` without depending on uiautomator, which
 * never reaches an idle state while the globe / moon / cabin keep animating. Release builds do nothing.
 */
fun Modifier.tapProbe(name: String): Modifier = composed {
    val ctx = LocalContext.current
    val debug = remember { (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }
    if (!debug) return@composed this
    val last = remember { FloatArray(2) { -1f } }
    DisposableEffect(name) { onDispose { Log.i("FFTAP", "$name|gone") } }
    onGloballyPositioned { c ->
        val b = c.boundsInWindow()
        if (b.width < 2f || b.height < 2f) return@onGloballyPositioned
        val x = b.center.x; val y = b.center.y
        if (abs(x - last[0]) > 3f || abs(y - last[1]) > 3f) {
            last[0] = x; last[1] = y
            Log.i("FFTAP", "$name|${x.toInt()}|${y.toInt()}")
        }
    }
}
