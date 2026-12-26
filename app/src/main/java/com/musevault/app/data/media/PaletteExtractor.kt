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
import kotlin.math.max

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
        } ?: return PaletteResult(FALLBACK_PALETTE, "gray", dHash = null)

        return try {
            withContext(Dispatchers.Default) {
                runCatching { extractFromBitmap(bitmap) }
                    .getOrDefault(PaletteResult(FALLBACK_PALETTE, "gray", dHash = null))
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
        } ?: return PaletteResult(FALLBACK_PALETTE, "gray", dHash = null)

        return try {
            withContext(Dispatchers.Default) {
                runCatching { extractFromBitmap(bitmap) }
                    .getOrDefault(PaletteResult(FALLBACK_PALETTE, "gray", dHash = null))
            }
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private const val EDGE_CROP_RATIO = 0.08f
    private const val MIN_CROP_SOURCE_DIM = 40
    private const val MIN_CROP_RESULT_DIM = 24

    private fun extractFromBitmap(bitmap: Bitmap): PaletteResult {
        val dHash = runCatching { computeDHash64(bitmap) }.getOrNull()

        val analysisBitmap = cropCenterMargin(bitmap, EDGE_CROP_RATIO)
        return try {
            val palette = Palette.from(analysisBitmap)
                .maximumColorCount(16)
                .generate()

            val sortedSwatches = palette.swatches.sortedByDescending { it.population }

            val candidates = linkedSetOf<Int>()
            sortedSwatches.take(3).forEach { candidates.add(it.rgb) }
            listOfNotNull(
                palette.dominantSwatch,
                palette.vibrantSwatch,
                palette.mutedSwatch,
                palette.darkVibrantSwatch,
                palette.darkMutedSwatch,
                palette.lightVibrantSwatch,
                palette.lightMutedSwatch
            ).forEach { candidates.add(it.rgb) }
            sortedSwatches.forEach { swatch ->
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

            val colorFamily = classifySwatches(sortedSwatches)
            PaletteResult(hexes = hexes, colorFamily = colorFamily, dHash = dHash)
        } finally {
            if (analysisBitmap !== bitmap && !analysisBitmap.isRecycled) {
                analysisBitmap.recycle()
            }
        }
    }

    /**
     * 在已降采样的小图上裁掉四周 8% 边缘（防白边/黑边/相框/角标水印干扰），不额外开流。
     */
    private fun cropCenterMargin(source: Bitmap, ratio: Float): Bitmap {
        if (source.width < MIN_CROP_SOURCE_DIM || source.height < MIN_CROP_SOURCE_DIM) {
            return source
        }
        val insetX = (source.width * ratio).toInt()
        val insetY = (source.height * ratio).toInt()
        val croppedW = source.width - insetX * 2
        val croppedH = source.height - insetY * 2
        if (croppedW < MIN_CROP_RESULT_DIM || croppedH < MIN_CROP_RESULT_DIM) {
            return source
        }
        return runCatching {
            Bitmap.createBitmap(source, insetX, insetY, croppedW, croppedH)
        }.getOrDefault(source)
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

    private val NEUTRAL_BUCKETS = setOf("white", "gray", "black")

    /**
     * 基于 Palette.swatches 的像素占比（population）加权聚合与显著色块保护（12 色客观检索）：
     * 1. 中性色（white/gray/black）要求中性色总占比 >= 78%、有彩色总占比 < 22%，且不存在 >= 4% 像素占比的
     *    高饱和显著色块（S >= 0.42, V >= 0.25），避免灰白背景上的明黄路障/红苹果被误归入中性色；
     *    满足时按白/灰/黑各自占比选出主导中性色。
     * 2. 有彩色（red/orange/yellow/green/cyan/blue/purple/pink/brown）按 population × (0.35 + 1.45 × S × V)
     *    加权竞争，返回得分最高者（无 "other" 兜底）。
     */
    internal fun classifySwatches(swatches: List<Palette.Swatch>): String {
        val totalPopulation = swatches.sumOf { it.population.toLong() }
        if (totalPopulation <= 0L) return "gray"

        val hsv = FloatArray(3)
        var neutralShare = 0.0
        var vividAccentShare = 0.0
        val neutralScores = mutableMapOf<String, Double>()
        val chromaticScores = mutableMapOf<String, Double>()

        for (swatch in swatches) {
            val share = swatch.population.toDouble() / totalPopulation.toDouble()
            Color.colorToHSV(swatch.rgb, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]

            val bucket = classifyHsv(hue, sat, value)
            if (bucket in NEUTRAL_BUCKETS) {
                neutralShare += share
                neutralScores[bucket] = (neutralScores[bucket] ?: 0.0) + share
            } else {
                if (sat >= 0.42f && value >= 0.25f) {
                    vividAccentShare += share
                }
                val chromaSalience = 0.35 + 1.45 * sat.toDouble() * value.toDouble()
                chromaticScores[bucket] = (chromaticScores[bucket] ?: 0.0) + share * chromaSalience
            }
        }

        val chromaticShare = 1.0 - neutralShare
        if (neutralShare >= 0.78 && vividAccentShare < 0.04 && chromaticShare < 0.22) {
            return neutralScores.maxByOrNull { it.value }?.key ?: "gray"
        }

        return chromaticScores.maxByOrNull { it.value }?.key
            ?: neutralScores.maxByOrNull { it.value }?.key
            ?: "gray"
    }

    /**
     * 12 色客观 HSV 无重叠分桶规则（覆盖全 [0,360) × [0,1] × [0,1]，无 "other" 兜底）：
     * - 中性色（3）：
     *   - black（黑）：V < 0.16，或 (S < 0.14 && V < 0.28)
     *   - white（白）：(S < 0.14 && V >= 0.80)，或 (S < 0.18 && V >= 0.92)
     *   - gray（灰）：S < 0.14 && V in [0.28, 0.80)
     * - 有彩色（9，S >= 0.14 && V >= 0.16）：
     *   - brown（棕）：H in [12, 50) && V < 0.58（橙/黄色相低明度区间）
     *   - pink（粉）：(H < 15 || H >= 305) && V >= 0.68 && S <= 0.58，或 H in [315, 345) && V >= 0.58 && S <= 0.68
     *   - red（红）：H < 15 || H >= 330
     *   - orange（橙）：H in [15, 42)
     *   - yellow（黄）：H in [42, 70)
     *   - green（绿）：H in [70, 162)
     *   - cyan（青）：H in [162, 200)
     *   - blue（蓝）：H in [200, 258)
     *   - purple（紫）：H in [258, 330)
     */
    fun classifyColorFamily(colorInt: Int): String {
        val hsv = FloatArray(3)
        Color.colorToHSV(colorInt, hsv)
        return classifyHsv(hsv[0], hsv[1], hsv[2])
    }

    internal fun classifyHsv(hue: Float, sat: Float, value: Float): String {
        val h = ((hue % 360f) + 360f) % 360f
        if (value < 0.16f) return "black"
        if (sat < 0.14f) {
            return when {
                value < 0.28f -> "black"
                value >= 0.80f -> "white"
                else -> "gray"
            }
        }
        if (value >= 0.92f && sat < 0.18f) return "white"

        if (h >= 12f && h < 50f && value < 0.58f) return "brown"
        if (((h < 15f || h >= 305f) && value >= 0.68f && sat <= 0.58f) ||
            (h >= 315f && h < 345f && value >= 0.58f && sat <= 0.68f)
        ) {
            return "pink"
        }

        return when {
            h < 15f || h >= 330f -> "red"
            h < 42f -> "orange"
            h < 70f -> "yellow"
            h < 162f -> "green"
            h < 200f -> "cyan"
            h < 258f -> "blue"
            else -> "purple"
        }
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
