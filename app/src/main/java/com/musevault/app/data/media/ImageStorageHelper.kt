package com.musevault.app.data.media

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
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

object ImageStorageHelper {

    private const val VAULT_DIR_NAME = "vault_images"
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

    suspend fun peekDimensions(context: Context, uri: Uri): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
            }
            var w = bounds.outWidth.coerceAtLeast(1)
            var h = bounds.outHeight.coerceAtLeast(1)
            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

            if (isRotated90(orientation)) {
                val tmp = w
                w = h
                h = tmp
            }
            w to h
        }

    suspend fun copyUriToVault(context: Context, uri: Uri): StoredImageResult =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val displayName = resolveDisplayName(context, uri)
            val ext = resolveExtension(context, uri, displayName)
            val targetFile = File(getVaultDir(context), "$id.$ext")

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
