package com.focusflight.club.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.json.JSONObject

/**
 * Round 4: the launch-gate stickers are data, not code. Every PNG / WebP / JPG found in `assets/stickers/`
 * (any number, sorted by file name) becomes one sticker. Images are decoded down-sampled so the longest
 * side is ≤ [MAX_SIDE] px, and each one carries its own physics, derived from the artwork (opaque area →
 * mass, aspect → drag / spin) and optionally overridden by a sidecar `<name>.json`:
 *
 *   { "mass": 1.2, "drag": 0.07, "spring": 2.0, "bounce": 0.4, "spin": 1.5, "scale": 1.0, "weight": 1 }
 *
 * The plume shuffles the bank and gives every image exactly one slot, so no sticker repeats on screen.
 * An empty folder keeps the old vector stickers as the placeholder (see MoonGate.StickerArt).
 * Images go in with `work/tools/import_stickers.py <folder>` (keys out a white / flat background, trims,
 * exports WebP with alpha).
 */
class StickerImage(
    val name: String,
    val bitmap: ImageBitmap,
    /** 0..1 share of opaque pixels — used for mass and the drawn size (sparse art is drawn a bit larger). */
    val coverage: Float,
    val mass: Float,
    val drag: Float,
    val spring: Float,
    val bounce: Float,
    val spin: Float,
    val scale: Float,
    /** Stickers sharing a group (e.g. two near-identical star badges) never appear in the same plume. */
    val group: String? = null,
)

object StickerBank {
    const val DIR = "stickers"
    private const val MAX_SIDE = 384

    @Volatile private var cache: List<StickerImage>? = null

    fun loaded(): List<StickerImage>? = cache

    /** Number of stickers on screen at once: every ungrouped image + one per group. */
    fun slots(bank: List<StickerImage>): Int = bank.count { it.group == null } + bank.mapNotNull { it.group }.distinct().size

    /** One plume's set: all ungrouped images plus one random member of each group, shuffled into random slots. */
    fun pick(bank: List<StickerImage>, rnd: kotlin.random.Random): List<StickerImage> =
        (bank.filter { it.group == null } + bank.filter { it.group != null }.groupBy { it.group }.values.map { it.random(rnd) }).shuffled(rnd)

    /** Decodes every sticker image once (call off the main thread). */
    fun load(context: Context): List<StickerImage> {
        cache?.let { return it }
        val am = context.assets
        val names = runCatching { am.list(DIR)?.toList() ?: emptyList() }.getOrDefault(emptyList())
        val imgs = names.filter { it.substringAfterLast('.').lowercase() in setOf("png", "webp", "jpg", "jpeg") }.sorted()
        val out = ArrayList<StickerImage>()
        for (n in imgs) runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            am.open("$DIR/$n").use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
            val bmp = am.open("$DIR/$n").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@runCatching
            val cov = coverage(bmp)
            val aspect = maxOf(bmp.width, bmp.height) / minOf(bmp.width, bmp.height).coerceAtLeast(1).toFloat()
            val side = names.firstOrNull { it == n.substringBeforeLast('.') + ".json" }
            val js = side?.let { s -> runCatching { JSONObject(am.open("$DIR/$s").bufferedReader().use { it.readText() }) }.getOrNull() }
            fun f(k: String, d: Float) = js?.optDouble(k, d.toDouble())?.toFloat() ?: d
            out += StickerImage(
                name = n.substringBeforeLast('.'),
                bitmap = bmp.asImageBitmap(),
                coverage = cov,
                mass = f("mass", 0.6f + 0.8f * cov),
                drag = f("drag", (0.05f + 0.03f * (aspect - 1f)).coerceIn(0.04f, 0.14f)),
                spring = f("spring", 2.0f),
                bounce = f("bounce", 0.35f + 0.3f * (1f - cov)),
                spin = f("spin", (1.6f - 0.25f * (aspect - 1f)).coerceIn(0.6f, 1.8f)),
                scale = f("scale", (1f + 0.35f * (0.7f - cov)).coerceIn(0.85f, 1.25f)),
                group = js?.optString("group")?.takeIf { it.isNotBlank() },
            )
        }
        cache = out
        return out
    }

    private fun coverage(b: android.graphics.Bitmap): Float {
        if (!b.hasAlpha()) return 1f
        val step = maxOf(1, minOf(b.width, b.height) / 48)
        var n = 0; var on = 0
        var y = 0
        while (y < b.height) { var x = 0; while (x < b.width) { n++; if ((b.getPixel(x, y) ushr 24) > 40) on++; x += step }; y += step }
        return if (n == 0) 1f else on / n.toFloat()
    }
}
