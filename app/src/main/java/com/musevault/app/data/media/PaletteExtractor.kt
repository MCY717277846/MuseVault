package com.musevault.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

data class PaletteResult(
    val hexes: List<String>,
    val colorFamily: String,
    val dHash: Long? = null
)

object PaletteExtractor {

    private val FALLBACK_PALETTE = listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC")

    private const val DHASH_MIN_LUMA_STD_DEV = 12.0
    private const val DHASH_MIN_STRONG_GRAD_DIFF = 6
    private const val DHASH_MIN_STRONG_GRAD_COUNT = 10
    private const val DHASH_MIN_BIT_ONES = 6
    private const val DHASH_MAX_BIT_ONES = 58

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * 低纹理 / 退化指纹保护：拦截全 0、全 1 或单调渐变产生的极端 bit 分布（ones 不在 6..58）。
     */
    fun isDiscriminativeDHash(dHash: Long?): Boolean =
        dHash != null && java.lang.Long.bitCount(dHash) in DHASH_MIN_BIT_ONES..DHASH_MAX_BIT_ONES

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
     * 增加低纹理保护：若亮度标准差 < 12、有效横向梯度数 < 10 或位平衡超出 [6, 58]，
     * 返回 null（不参与模糊 dHash 疑似重复聚类，仍保留精确 SHA-256 去重）。
     */
    private fun computeDHash64(source: Bitmap): Long? {
        val scaled = Bitmap.createScaledBitmap(source, 9, 8, true)
        return try {
            val pixels = IntArray(9 * 8)
            scaled.getPixels(pixels, 0, 9, 0, 0, 9, 8)
            val lum = IntArray(9 * 8) { idx -> luminance(pixels[idx]) }
            computeDHashFromLuminance(lum)
        } finally {
            if (scaled !== source && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    internal fun computeDHashFromLuminance(lum: IntArray): Long? {
        if (lum.size != 9 * 8) return null
        var sum = 0.0
        for (v in lum) sum += v
        val mean = sum / lum.size
        var varSum = 0.0
        for (v in lum) {
            val d = v - mean
            varSum += d * d
        }
        val stdDev = sqrt(varSum / lum.size)
        if (stdDev < DHASH_MIN_LUMA_STD_DEV) return null

        var hash = 0L
        var bit = 0
        var strongGradCount = 0
        for (y in 0 until 8) {
            val rowOffset = y * 9
            for (x in 0 until 8) {
                val left = lum[rowOffset + x]
                val right = lum[rowOffset + x + 1]
                if (abs(left - right) >= DHASH_MIN_STRONG_GRAD_DIFF) {
                    strongGradCount++
                }
                if (left > right) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        if (strongGradCount < DHASH_MIN_STRONG_GRAD_COUNT) return null
        if (!isDiscriminativeDHash(hash)) return null
        return hash
    }

    private fun luminance(pixel: Int): Int {
        val r = (pixel ushr 16) and 0xFF
        val g = (pixel ushr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 77 + g * 150 + b * 29) ushr 8
    }

    // ==================== OKLab Perceptual 12-Color Classification ====================

    private val NEUTRAL_BUCKETS = setOf("white", "gray", "black")
    private const val OKLAB_BLACK_L_THRESHOLD = 0.16
    private const val OKLAB_NEUTRAL_CHROMA_THRESHOLD = 0.026
    private const val OKLAB_CHROMA_DIST_WEIGHT = 2.5

    internal data class OkLab(val l: Double, val a: Double, val b: Double) {
        val chroma: Double get() = hypot(a, b)
    }

    internal data class RgbSample(val rgb: Int, val population: Int)

    private data class OkLabPrototype(val id: String, val lab: OkLab)

    /**
     * 12 色 OKLab 标准多原型锚点（由典型 sRGB 色值转换至 OKLab 空间）：
     * - 覆盖宽色域子态（如深咖/胡桃/焦糖棕、堇紫/暗梅紫/红紫/薰衣草紫、浅/中/深灰与纯黑/炭黑），
     *   消除 HSV 区间硬切导致的交界跳变与盲区。
     */
    private val CHROMATIC_PROTOTYPES: List<OkLabPrototype> = listOf(
        // Red
        "red" to 0xD62828, "red" to 0xB83232, "red" to 0x7A1620,
        // Orange
        "orange" to 0xE67E22, "orange" to 0xF2994A, "orange" to 0xD96B27,
        // Yellow
        "yellow" to 0xE8C547, "yellow" to 0xF2DA5E, "yellow" to 0xF7E6A1,
        // Green
        "green" to 0x3D8B4E, "green" to 0x1A3B24, "green" to 0x6EA864,
        // Cyan
        "cyan" to 0x2FA4A9, "cyan" to 0x133B3D, "cyan" to 0x6CC4C4,
        // Blue
        "blue" to 0x356AC3, "blue" to 0x142645, "blue" to 0x638EC9,
        // Purple (violet / dark plum / reddish-purple / lavender)
        "purple" to 0x7B52AB, "purple" to 0x4E224A, "purple" to 0x6B2D5C, "purple" to 0xB894C9,
        // Pink (dusty rose / blush / rose pink)
        "pink" to 0xD988A6, "pink" to 0xF4B6C4, "pink" to 0xE86DA4,
        // Brown (espresso / walnut / caramel / warm taupe)
        "brown" to 0x3B2314, "brown" to 0x6B4423, "brown" to 0x9E6E47, "brown" to 0x5C4033
    ).map { (id, rgb) -> OkLabPrototype(id, rgbToOkLab(rgb)) }

    private val NEUTRAL_PROTOTYPES: List<OkLabPrototype> = listOf(
        "white" to 0xFAFAFA, "white" to 0xEAEAEA,
        "gray" to 0xB8B8B8, "gray" to 0x808080, "gray" to 0x4C4C4C,
        "black" to 0x121212, "black" to 0x262628
    ).map { (id, rgb) -> OkLabPrototype(id, rgbToOkLab(rgb)) }

    internal fun rgbToOkLab(colorInt: Int): OkLab {
        val r = srgbToLinear(((colorInt ushr 16) and 0xFF) / 255.0)
        val g = srgbToLinear(((colorInt ushr 8) and 0xFF) / 255.0)
        val b = srgbToLinear((colorInt and 0xFF) / 255.0)

        val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
        val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
        val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b

        val lRoot = cbrt(l)
        val mRoot = cbrt(m)
        val sRoot = cbrt(s)

        return OkLab(
            l = 0.2104542553 * lRoot + 0.7936177850 * mRoot - 0.0040720468 * sRoot,
            a = 1.9779984951 * lRoot - 2.4285922050 * mRoot + 0.4505937099 * sRoot,
            b = 0.0259040371 * lRoot + 0.7827717662 * mRoot - 0.8086757660 * sRoot
        )
    }

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun okLabDistance(a: OkLab, b: OkLab): Double {
        val dl = a.l - b.l
        val da = a.a - b.a
        val db = a.b - b.b
        return sqrt(dl * dl + OKLAB_CHROMA_DIST_WEIGHT * (da * da + db * db))
    }

    internal fun classifyOkLab(lab: OkLab): Pair<String, Double> {
        if (lab.l < OKLAB_BLACK_L_THRESHOLD) {
            return "black" to abs(lab.l - 0.12)
        }
        val pool = if (lab.chroma < OKLAB_NEUTRAL_CHROMA_THRESHOLD) {
            NEUTRAL_PROTOTYPES
        } else {
            CHROMATIC_PROTOTYPES
        }
        var bestId = "gray"
        var bestDist = Double.MAX_VALUE
        for (proto in pool) {
            val d = okLabDistance(lab, proto.lab)
            if (d < bestDist) {
                bestDist = d
                bestId = proto.id
            }
        }
        return bestId to bestDist
    }

    fun classifyColorFamily(colorInt: Int): String = classifyOkLab(rgbToOkLab(colorInt)).first

    /**
     * 基于 OKLab 感知距离的互斥多色块聚合：
     * 1. 每个色块转 OKLab 匹配唯一 12 色原型并计算贴合度 affinity = 1 / (1 + 3.2 * dist)；
     * 2. 结合像素占比（population）、小占比角落衰减（areaFactor）与 OKLab 彩度权重累计得分；
     * 3. 中性色门控保留高饱和显著色块防污染与暖棕/紫调防洗灰保护。
     */
    internal fun classifySwatches(swatches: List<Palette.Swatch>): String {
        if (swatches.isEmpty()) return "gray"
        return classifyRgbSamples(swatches.map { RgbSample(it.rgb, it.population) })
    }

    internal fun classifyRgbSamples(samples: List<RgbSample>): String {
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
            val lab = rgbToOkLab(sample.rgb)
            val (bucket, minDist) = classifyOkLab(lab)
            val affinity = 1.0 / (1.0 + 3.2 * minDist)

            if (bucket in NEUTRAL_BUCKETS) {
                neutralShare += share
                neutralScores[bucket] = (neutralScores[bucket] ?: 0.0) + share * affinity
            } else {
                val chroma = lab.chroma
                if (share >= 0.025 && chroma >= 0.11 && lab.l >= 0.30) {
                    vividAccentShare += share
                }
                if ((bucket == "brown" || bucket == "purple") && chroma >= 0.032 && lab.l >= 0.20) {
                    warmBrownOrPurpleShare += share
                }
                val areaFactor = when {
                    share < 0.03 -> 0.55
                    share < 0.06 -> 0.80
                    else -> 1.0
                }
                val chromaWeight = 0.55 + 1.35 * sqrt(chroma)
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
