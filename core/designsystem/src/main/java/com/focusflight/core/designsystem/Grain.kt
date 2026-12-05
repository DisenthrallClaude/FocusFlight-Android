package com.focusflight.core.designsystem

import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.random.Random

/** Tiled monochrome film grain used on glass and metal for a physical, non-digital finish. */
internal object GrainCache {
    private var bmp: ImageBitmap? = null

    private fun build(): ImageBitmap {
        val n = 128
        val px = IntArray(n * n)
        val rnd = Random(42)
        for (i in px.indices) {
            val v = rnd.nextInt(256)
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    fun get(@Suppress("UNUSED_PARAMETER") scope: CacheDrawScope): ShaderBrush? = runCatching {
        val b = bmp ?: build().also { bmp = it }
        ShaderBrush(ImageShader(b, TileMode.Repeated, TileMode.Repeated))
    }.getOrNull()
}
