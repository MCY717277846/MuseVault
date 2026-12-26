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

    /**
     * 基于 Palette.swatches 的像素占比（population）加权聚合与显著色块保护：
     * 1. 黑白灰（mono）要求中性色占比 >= 78%，且不存在 >= 4% 像素占比的高饱和显著色块（S >= 0.42, V >= 0.25），
     *    防止大面积灰白背景上的明黄路障/红苹果等被误归入「黑白灰」。
     * 2. 有彩色桶按 population × (0.35 + 1.45 × S × V) 加权竞争，避免低占比暗部噪点主导。
     * 3. 若获胜桶为莫兰迪蓝（morandi），额外校验高饱和冷/紫调（H in 185..320, S > 0.58）占比 < 18%，
     *    防止高饱和星空/霓虹蓝/偏紫霞光混入「莫兰迪蓝」。
     */
    internal fun classifySwatches(swatches: List<Palette.Swatch>): String {
        val totalPopulation = swatches.sumOf { it.population.toLong() }
        if (totalPopulation <= 0L) return "mono"

        val hsv = FloatArray(3)
        var neutralShare = 0.0
        var vividAccentShare = 0.0
        var highSatCoolShare = 0.0
        val chromaticScores = mutableMapOf<String, Double>()

        for (swatch in swatches) {
            val share = swatch.population.toDouble() / totalPopulation.toDouble()
            Color.colorToHSV(swatch.rgb, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val value = hsv[2]

            val bucket = classifyHsv(hue, sat, value)
            if (bucket == "mono") {
                neutralShare += share
            } else {
                if (sat >= 0.42f && value >= 0.25f) {
                    vividAccentShare += share
                }
                if (hue in 185f..320f && sat > 0.58f && value >= 0.16f) {
                    highSatCoolShare += share
                }
                val chromaSalience = 0.35 + 1.45 * sat.toDouble() * value.toDouble()
                chromaticScores[bucket] = (chromaticScores[bucket] ?: 0.0) + share * chromaSalience
            }
        }

        val chromaticShare = 1.0 - neutralShare
        if (neutralShare >= 0.78 && vividAccentShare < 0.04 && chromaticShare < 0.22) {
            return "mono"
        }

        val winner = chromaticScores.maxByOrNull { it.value }?.key ?: return "mono"
        if (winner == "morandi" && highSatCoolShare >= 0.18) {
            return "other"
        }
        return winner
    }

    /**
     * 校准后的单色 HSV 分桶规则（无色相重叠，严控中性色与莫兰迪蓝边界）：
     * - mono（黑白灰）：S < 0.14，或极暗 V < 0.10，或极亮近白 V > 0.95 && S < 0.18
     * - crimson（赤红）：H < 18 或 H >= 338，S >= 0.22，V in 0.16..0.92
     * - amber（琥珀黄）：H in 18..62，S >= 0.18，V in 0.22..0.95
     * - pine（墨绿）：H in 75..172，S >= 0.14，V in 0.14..0.85
     * - morandi（莫兰迪蓝）：H in 188..238，S in 0.14..0.52（防高饱和星空/霓虹蓝），V in 0.22..0.78（防极暗/过曝）
     * - other（复合/非精选色系）：其余高饱和冷蓝、偏紫霞光或过渡色相，避免硬塞污染既有色系
     */
    fun classifyColorFamily(colorInt: Int): String {
        val hsv = FloatArray(3)
        Color.colorToHSV(colorInt, hsv)
        return classifyHsv(hsv[0], hsv[1], hsv[2])
    }

    private fun classifyHsv(hue: Float, sat: Float, value: Float): String {
        if (sat < 0.14f || value < 0.10f || (value > 0.95f && sat < 0.18f)) {
            return "mono"
        }
        return when {
            (hue < 18f || hue >= 338f) && sat >= 0.22f && value in 0.16f..0.92f -> "crimson"
            hue in 18f..62f && sat >= 0.18f && value in 0.22f..0.95f -> "amber"
            hue in 75f..172f && sat >= 0.14f && value in 0.14f..0.85f -> "pine"
            hue in 188f..238f && sat in 0.14f..0.52f && value in 0.22f..0.78f -> "morandi"
            else -> "other"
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
