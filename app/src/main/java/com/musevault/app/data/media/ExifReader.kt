package com.musevault.app.data.media

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

data class ExifMetadata(
    val exifParams: String,
    val cameraModel: String
)

object ExifReader {

    const val NO_EXIF_LABEL = "无 EXIF 参数"

    suspend fun readFromUri(context: Context, uri: Uri): ExifMetadata =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    parseExif(ExifInterface(input))
                }
            }.getOrNull() ?: ExifMetadata(NO_EXIF_LABEL, "LOCAL")
        }

    suspend fun readFromFile(filePath: String): ExifMetadata =
        withContext(Dispatchers.IO) {
            runCatching {
                parseExif(ExifInterface(filePath))
            }.getOrNull() ?: ExifMetadata(NO_EXIF_LABEL, "LOCAL")
        }

    internal fun parseExif(exif: ExifInterface): ExifMetadata {
        val parts = mutableListOf<String>()

        // Focal length (prefer 35mm equivalent, fallback to raw focal length)
        val focal35 = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
        if (focal35 > 0) {
            parts.add("${focal35}mm")
        } else {
            val focalRaw = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
            if (focalRaw > 0.0) {
                parts.add("${focalRaw.roundToInt()}mm")
            }
        }

        // Aperture
        val fNumber = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0)
        if (fNumber > 0.0) {
            val formatted = if (fNumber % 1.0 == 0.0) {
                fNumber.toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", fNumber)
            }
            parts.add("f/$formatted")
        }

        // Shutter speed
        val exposureTime = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0)
        if (exposureTime > 0.0) {
            val shutter = if (exposureTime < 1.0) {
                val denom = (1.0 / exposureTime).roundToInt().coerceAtLeast(1)
                "1/${denom}s"
            } else {
                String.format(Locale.US, "%.1fs", exposureTime).removeSuffix(".0s") +
                    if (exposureTime % 1.0 == 0.0) "s" else ""
            }
            parts.add(shutter)
        }

        // ISO
        val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
            ?.split(",")
            ?.firstOrNull()
            ?.trim()
        if (!iso.isNullOrBlank()) {
            parts.add("ISO $iso")
        }

        // Camera model
        val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
        val camera = when {
            model.isNotBlank() && make.isNotBlank() && model.startsWith(make, ignoreCase = true) -> model.uppercase()
            model.isNotBlank() && make.isNotBlank() -> "$make $model".uppercase()
            model.isNotBlank() -> model.uppercase()
            make.isNotBlank() -> make.uppercase()
            else -> "LOCAL"
        }

        val paramsStr = if (parts.isNotEmpty()) parts.joinToString(" · ") else NO_EXIF_LABEL
        return ExifMetadata(exifParams = paramsStr, cameraModel = camera)
    }
}
