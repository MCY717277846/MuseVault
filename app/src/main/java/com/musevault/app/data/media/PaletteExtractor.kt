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
import kotlin.math.sqrt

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

    internal data class ColorSample(
        val hue: Float,
        val sat: Float,
        val value: Float,
        val population: Int
    )

    private data class ColorAnchor(
        val id: String,
        val hue: Float,
        val sat: Float,
        val value: Float,
        val isNeutral: Boolean = false
    )

    /**
     * 12 色标准参考锚点（HSV），用于在多色块聚合时结合像素占比计算锚点贴合度权重。
     */
    private val COLOR_ANCHORS: Map<String, ColorAnchor> = mapOf(
        "red" to ColorAnchor("red", 2f, 0.72f, 0.76f),
        "orange" to ColorAnchor("orange", 27f, 0.74f, 0.85f),
        "yellow" to ColorAnchor("yellow", 50f, 0.68f, 0.86f),
        "green" to ColorAnchor("green", 136f, 0.48f, 0.56f),
        "cyan" to ColorAnchor("cyan", 180f, 0.54f, 0.62f),
        "blue" to ColorAnchor("blue", 218f, 0.60f, 0.70f),
        "purple" to ColorAnchor("purple", 276f, 0.48f, 0.64f),
        "pink" to ColorAnchor("pink", 334f, 0.38f, 0.84f),
        "brown" to ColorAnchor("brown", 26f, 0.55f, 0.44f),
        "white" to ColorAnchor("white", 0f, 0.02f, 0.96f, isNeutral = true),
        "gray" to ColorAnchor("gray", 0f, 0.02f, 0.54f, isNeutral = true),
        "black" to ColorAnchor("black", 0f, 0.02f, 0.12f, isNeutral = true)
    )

    /**
     * 基于 Palette.swatches 的锚点距离 + 互斥聚合（12 色客观检索）：
     * 1. 每个色块先经互斥规则 classifyHsv 落入唯一桶，再按 population × areaFactor × chromaWeight × anchorAffinity 累计得分；
     *    小占比角落高饱和色块（share < 3% / < 6%）施加面积衰减，防止抢票。
     * 2. 中性色门控同时保留高饱和显著色块防污染（vividAccentShare < 4.5%）及暖褐/紫调主导保护
     *    （warmBrownOrPurpleShare < 14%），避免暖棕/紫调摄影或拼贴被洗成 gray。
     */
    internal fun classifySwatches(swatches: List<Palette.Swatch>): String {
        if (swatches.isEmpty()) return "gray"
        val hsv = FloatArray(3)
        val samples = swatches.map { swatch ->
            Color.colorToHSV(swatch.rgb, hsv)
            ColorSample(
                hue = hsv[0],
                sat = hsv[1],
                value = hsv[2],
                population = swatch.population
            )
        }
        return classifyWeightedSamples(samples)
    }

    internal fun classifyWeightedSamples(samples: List<ColorSample>): String {
        val totalPopulation = samples.sumOf { it.population.toLong() }
        if (totalPopulation <= 0L) return "gray"

        var neutralShare = 0.0
        var vividAccentShare = 0.0
        var warmBrownOrPurpleShare = 0.0
        val neutralScores = mutableMapOf<String, Double>()
        val chromaticScores = mutableMapOf<String, Double>()

        for (sample in samples) {
            if (sample.population <= 0) continue
            val share = sample.population.toDouble() / totalPopulation.toDouble()
            val bucket = classifyHsv(sample.hue, sample.sat, sample.value)
            val affinity = anchorAffinity(bucket, sample.hue, sample.sat, sample.value)

            if (bucket in NEUTRAL_BUCKETS) {
                neutralShare += share
                neutralScores[bucket] = (neutralScores[bucket] ?: 0.0) + share * affinity
            } else {
                // 仅面积 >= 2.5% 的高饱和色块计入显著色块，过滤角落极小噪点
                if (share >= 0.025 && sample.sat >= 0.42f && sample.value >= 0.25f) {
                    vividAccentShare += share
                }
                if ((bucket == "brown" || bucket == "purple") && sample.sat >= 0.16f && sample.value >= 0.14f) {
                    warmBrownOrPurpleShare += share
                }
                val areaFactor = when {
                    share < 0.03 -> 0.55
                    share < 0.06 -> 0.80
                    else -> 1.0
                }
                val chromaWeight = 0.55 + 0.75 * sqrt((sample.sat * sample.value).toDouble().coerceAtLeast(0.0))
                val score = share * areaFactor * chromaWeight * affinity
                chromaticScores[bucket] = (chromaticScores[bucket] ?: 0.0) + score
            }
        }

        val chromaticShare = 1.0 - neutralShare
        if (neutralShare >= 0.78 &&
            vividAccentShare < 0.045 &&
            warmBrownOrPurpleShare < 0.14 &&
            chromaticShare < 0.22
        ) {
            return neutralScores.maxByOrNull { it.value }?.key ?: "gray"
        }

        return chromaticScores.maxByOrNull { it.value }?.key
            ?: neutralScores.maxByOrNull { it.value }?.key
            ?: "gray"
    }

    private fun anchorAffinity(bucket: String, hue: Float, sat: Float, value: Float): Double {
        val anchor = COLOR_ANCHORS[bucket] ?: return 1.0
        val dist = if (anchor.isNeutral) {
            val dv = (value - anchor.value).toDouble() / 0.35
            val ds = (sat - anchor.sat).toDouble() / 0.15
            sqrt(dv * dv + ds * ds)
        } else {
            val dh = circularHueDistance(hue, anchor.hue).toDouble() / 45.0
            val ds = (sat - anchor.sat).toDouble() / 0.60
            val dv = (value - anchor.value).toDouble() / 0.55
            sqrt(dh * dh + 0.6 * ds * ds + 0.6 * dv * dv)
        }
        return 1.0 / (1.0 + 0.45 * dist)
    }

    private fun circularHueDistance(a: Float, b: Float): Float {
        val diff = abs(((a % 360f) + 360f) % 360f - ((b % 360f) + 360f) % 360f)
        return min(diff, 360f - diff)
    }

    /**
     * 12 色客观 HSV 互斥无重叠分桶规则（覆盖全 [0,360) × [0,1] × [0,1]，无盲区、无 "other" 兜底）：
     * 1. 纯暗黑/暗浊保护：V < 0.10，或 (V < 0.16 && S < 0.30) -> black（保护深棕/深绿/深青/深蓝夜景不被吞黑）
     * 2. 中性色严格门控：
     *    - white（白）：(S < 0.08 && V >= 0.85)，或 (S < 0.11 && V >= 0.95)（防止奶油/象牙白高光被洗白）
     *    - black（黑）：S < 0.12 && V < 0.24
     *    - gray（灰）：S < 0.12 && V >= 0.24（排除上方 white）
     * 3. 棕（brown，优先于 orange/yellow）：H in [12, 48) 且 (V < 0.58 || (V < 0.68 && S < 0.55))
     * 4. 粉 / 紫 / 红互斥拆分：
     *    - pink（粉）：H in [318, 346) && V >= 0.48，或 (H >= 346 || H < 12) && V >= 0.72 && S <= 0.45（防误吃正红）
     *    - purple（紫）：H in [258, 318)，或 H in [318, 334) && V < 0.48
     *    - red（红）：(H >= 346 || H < 12) 其余部分，或 H in [334, 346) && V < 0.48
     * 5. 其余色相环严格连续互斥：
     *    - orange（橙）：H in [12, 42)
     *    - yellow（黄）：H in [42, 70)
     *    - green（绿）：H in [70, 162)
     *    - cyan（青）：H in [162, 200)
     *    - blue（蓝）：H in [200, 258)
     */
    fun classifyColorFamily(colorInt: Int): String {
        val hsv = FloatArray(3)
        Color.colorToHSV(colorInt, hsv)
        return classifyHsv(hsv[0], hsv[1], hsv[2])
    }

    internal fun classifyHsv(hue: Float, sat: Float, value: Float): String {
        val h = ((hue % 360f) + 360f) % 360f

        // 1. Pure dark / dark-muddy gate (preserves deep brown/green/cyan/blue with S >= 0.30 & V >= 0.10)
        if (value < 0.10f) return "black"
        if (value < 0.16f && sat < 0.30f) return "black"

        // 2. Strict neutral gate (tight white saturation cap avoids washing cream/ivory highlights)
        if (sat < 0.08f && value >= 0.85f) return "white"
        if (sat < 0.11f && value >= 0.95f) return "white"
        if (sat < 0.12f) {
            return if (value < 0.24f) "black" else "gray"
        }

        // 3. Brown (prioritized over orange/yellow; covers deep espresso & caramel brown)
        if (h >= 12f && h < 48f && (value < 0.58f || (value < 0.68f && sat < 0.55f))) {
            return "brown"
        }

        // 4. Pink / Purple / Red mutually exclusive split
        if ((h >= 318f && h < 346f && value >= 0.48f) ||
            ((h >= 346f || h < 12f) && value >= 0.72f && sat <= 0.45f)
        ) {
            return "pink"
        }
        if (h >= 318f && h < 334f && value < 0.48f) return "purple"
        if (h >= 334f || h < 12f) return "red"

        // 5. Remaining contiguous hue wheel
        return when {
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
