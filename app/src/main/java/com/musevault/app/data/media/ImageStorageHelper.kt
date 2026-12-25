package com.musevault.app.data.media

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class StoredImageResult(
    val id: String,
    val title: String,
    val filePath: String,
    val width: Int,
    val height: Int
)

data class PeekedImageMetadata(
    val width: Int,
    val height: Int,
    val exifParams: String,
    val cameraModel: String
)

object ImageStorageHelper {

    private const val VAULT_DIR_NAME = "vault_images"
    private const val MIN_REQUIRED_BYTES = 20L * 1024 * 1024 // 20 MB safety floor
    const val DEFAULT_UNTITLED = "未命名瞬境"

    private val GENERIC_FILENAME_REGEX = Regex(
        pattern = "^(\\d+|msf[:_-]?\\d+|image[:_-]?\\d*|img[_-]?\\d+.*|pxl[_-]?\\d+.*|dsc[_-]?\\d+.*|mmexport\\d+.*|wx_camera_\\d+.*|screenshot[_-]?\\d+.*)$",
        option = RegexOption.IGNORE_CASE
    )

    fun getVaultDir(context: Context): File {
        return File(context.filesDir, VAULT_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun hasEnoughStorageSpace(context: Context, minBytes: Long = MIN_REQUIRED_BYTES): Boolean {
        return runCatching {
            val dir = getVaultDir(context)
            StatFs(dir.absolutePath).availableBytes >= minBytes
        }.getOrDefault(true)
    }

    /**
     * 合并读取 EXIF（含旋转方向与拍摄参数）及真实像素宽高，避免重复打开 EXIF 流。
     */
    suspend fun peekMetadataAndExif(context: Context, uri: Uri): PeekedImageMetadata =
        withContext(Dispatchers.IO) {
            var orientation = ExifInterface.ORIENTATION_NORMAL
            var exifMeta = ExifMetadata(ExifReader.NO_EXIF_LABEL, "LOCAL")

            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val exif = ExifInterface(input)
                    orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                    exifMeta = ExifReader.parseExif(exif)
                }
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                }
            }
            var w = bounds.outWidth.coerceAtLeast(1)
            var h = bounds.outHeight.coerceAtLeast(1)
            if (isRotated90(orientation)) {
                val tmp = w
                w = h
                h = tmp
            }

            PeekedImageMetadata(
                width = w,
                height = h,
                exifParams = exifMeta.exifParams,
                cameraModel = exifMeta.cameraModel
            )
        }

    suspend fun copyUriToVault(context: Context, uri: Uri): StoredImageResult =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val displayName = resolveDisplayName(context, uri)
            val ext = resolveExtension(context, uri, displayName)
            val targetFile = File(getVaultDir(context), "$id.$ext")

            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("无法读取所选图片内容")

                val (w, h) = readRealDimensions(targetFile)
                val cleanTitle = sanitizeTitle(displayName)

                StoredImageResult(
                    id = id,
                    title = cleanTitle,
                    filePath = targetFile.absolutePath,
                    width = w,
                    height = h
                )
            } catch (t: Throwable) {
                deleteFileQuietly(targetFile.absolutePath)
                throw t
            }
        }

    fun sanitizeTitle(rawDisplayName: String?): String {
        val base = rawDisplayName
            ?.substringAfterLast('/')
            ?.substringBeforeLast('.')
            ?.trim()
            .orEmpty()

        if (base.isBlank() || GENERIC_FILENAME_REGEX.matches(base)) {
            return DEFAULT_UNTITLED
        }
        return base.take(40)
    }

    fun deleteFileQuietly(filePath: String) {
        runCatching {
            val file = File(filePath)
            if (file.exists()) file.delete()
        }
    }

    private fun isRotated90(orientation: Int): Boolean {
        return orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
    }

    private fun readRealDimensions(file: File): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        var width = options.outWidth.coerceAtLeast(1)
        var height = options.outHeight.coerceAtLeast(1)

        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        if (isRotated90(orientation)) {
            val tmp = width
            width = height
            height = tmp
        }
        return width to height
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx) ?: ""
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/').orEmpty()
    }

    private fun resolveExtension(context: Context, uri: Uri, displayName: String): String {
        val mime = context.contentResolver.getType(uri)?.lowercase()
        return when {
            mime == "image/png" -> "png"
            mime == "image/webp" -> "webp"
            mime == "image/heic" || mime == "image/heif" -> "heic"
            displayName.contains('.') -> displayName.substringAfterLast('.').lowercase().take(5).ifBlank { "jpg" }
            else -> "jpg"
        }
    }
}
