package com.focusflight.core.designsystem

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decoded asset images (assets/img/…), memory-cached; decoded off the main thread. */
object AssetImages {
    /** Screenshot tests flip this so images are present on the first frame. */
    @Volatile var synchronous = false
    private val cache = object : LruCache<String, ImageBitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun peek(path: String): ImageBitmap? = cache.get(path)

    fun load(context: Context, path: String): ImageBitmap? = cache.get(path) ?: runCatching {
        context.assets.open(path).use { s ->
            val o = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
            BitmapFactory.decodeStream(s, null, o)?.asImageBitmap()
        }
    }.getOrNull()?.also { cache.put(path, it) }
}

@Composable
fun rememberAsset(path: String): ImageBitmap? {
    val ctx = LocalContext.current
    var img by remember(path) { mutableStateOf(AssetImages.peek(path) ?: if (AssetImages.synchronous) AssetImages.load(ctx, path) else null) }
    LaunchedEffect(path) {
        if (img == null) img = withContext(Dispatchers.IO) { AssetImages.load(ctx, path) }
    }
    return img
}
