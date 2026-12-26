package com.musevault.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class PaletteResult(
    val hexes: List<String>,
    val colorFamily: String,
    val dHash: Long? = null
)

object PaletteExtractor {

    private val FALLBACK_PALETTE = listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC")

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    suspend fun extractFromUri(context: Context, uri: Uri): PaletteResult {
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { decodeSampledFromUri(context, uri, maxDim = 320) }.getOrNull()
        } ?: return PaletteResult(FALLBACK_PALETTE, "mono", dHash = null)

        return try {
            withContext(Dispatchers.Default) {
                runCatching { extractFromBitmap(bitmap) }
                    .getOrDefault(PaletteResult(FALLBACK_PALETTE, "mono", dHash = null))
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun extractFromFile(filePath: String): PaletteResult {
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (!file.exists()) null else decodeSampledFromFile(file, maxDim = 320)
            }.getOrNull()
        } ?: return PaletteResult(FALLBACK_PALETTE, "mono", dHash = null)

        return try {
            withContext(Dispatchers.Default) {
                runCatching { extractFromBitmap(bitmap) }
                    .getOrDefault(PaletteResult(FALLBACK_PALETTE, "mono", dHash = null))
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun extractFromBitmap(bitmap: Bitmap): PaletteResult {
        val dHash = runCatching { computeDHash64(bitmap) }.getOrNull()

        val palette = Palette.from(bitmap)
            .maximumColorCount(16)
            .generate()

        val candidates = linkedSetOf<Int>()
        listOfNotNull(
            palette.dominantSwatch,
            palette.vibrantSwatch,
            palette.mutedSwatch,
            palette.darkVibrantSwatch,
            palette.darkMutedSwatch,
            palette.lightVibrantSwatch,
            palette.lightMutedSwatch
        ).forEach { candidates.add(it.rgb) }

        palette.swatches
            .sortedByDescending { it.population }
            .forEach { swatch ->
                if (candidates.size < 5) {
                    candidates.add(swatch.rgb)
                }
            }

        val hexes = candidates
            .take(5)
            .map { colorIntToHex(it) }
            .toMutableList()

        var padIndex = 0
        while (hexes.size < 5) {
            val fallback = FALLBACK_PALETTE[padIndex % FALLBACK_PALETTE.size]
            if (fallback !in hexes) hexes.add(fallback) else hexes.add("#555555")
            padIndex++
        }

        val dominantRgb = palette.dominantSwatch?.rgb
            ?: palette.swatches.maxByOrNull { it.population }?.rgb
            ?: Color.DKGRAY

        val colorFamily = classifyColorFamily(dominantRgb)
        return PaletteResult(hexes = hexes, colorFamily = colorFamily, dHash = dHash)
    }

    /**
     * 复用降采样小图计算 64-bit 差异感知哈希（9×8 灰度图横向梯度比较，耗时 < 1ms）。
     */
    private fun computeDHash64(source: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(source, 9, 8, true)
        return try {
            val pixels = IntArray(9 * 8)
            scaled.getPixels(pixels, 0, 9, 0, 0, 9, 8)
            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                val rowOffset = y * 9
                for (x in 0 until 8) {
                    val left = luminance(pixels[rowOffset + x])
                    val right = luminance(pixels[rowOffset + x + 1])
                    if (left > right) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            hash
        } finally {
            if (scaled !== source && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    private fun luminance(pixel: Int): Int {
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 77 + g * 150 + b * 29) ushr 8
    }

    /**
     * HSV 色系桶映射规则：
     * - S < 0.16f -> mono (黑白灰)
     * - H in 25..68 -> amber (琥珀黄)
     * - H in 180..255 -> morandi (莫兰迪蓝)
     * - H in 80..175 -> pine (墨绿)
     * - H in 0..24 or 330..360 -> crimson (赤红)
     * - 其余邻近区间按圆周色相距离最近桶兜底
     */
    fun classifyColorFamily(colorInt: Int): String {
        val hsv = FloatArray(3)
        Color.colorToHSV(colorInt, hsv)
        val hue = hsv[0]
        val sat = hsv[1]
        val value = hsv[2]

        if (sat < 0.16f || value < 0.08f) return "mono"

        return when {
            hue in 25f..68f -> "amber"
            hue in 180f..255f -> "morandi"
            hue in 80f..175f -> "pine"
            hue <= 24f || hue >= 330f -> "crimson"
            else -> nearestHueBucket(hue)
        }
    }

    private fun nearestHueBucket(hue: Float): String {
        val bucketCenters = listOf(
            "crimson" to 0f,
            "amber" to 46f,
            "pine" to 128f,
            "morandi" to 218f
        )
        return bucketCenters.minBy { (_, center) -> circularHueDistance(hue, center) }.first
    }

    private fun circularHueDistance(a: Float, b: Float): Float {
        val diff = abs(a - b)
        return min(diff, 360f - diff)
    }

    private fun colorIntToHex(colorInt: Int): String {
        return String.format("#%06X", 0xFFFFFF and colorInt)
    }

    private fun decodeSampledFromUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
        }
        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    private fun decodeSampledFromFile(file: File, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        val largest = max(width, height)
        while (largest / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }
}
