package com.musevault.app.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "photos",
    indices = [
        Index(value = ["collection"]),
        Index(value = ["colorFamily"]),
        Index(value = ["createdAt"]),
        Index(value = ["liked"]),
        Index(value = ["contentHash"])
    ]
)
data class PhotoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val filePath: String,
    val width: Int,
    val height: Int,
    val colorFamily: String,
    val paletteHexes: String,
    val collection: String,
    val exifParams: String,
    val cameraModel: String,
    val note: String,
    val liked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val contentHash: String = "",
    val dHash: Long? = null
) {
    fun paletteList(): List<String> =
        paletteHexes.split(",")
            .map { it.trim() }
            .filter { it.startsWith("#") && it.length == 7 }
            .ifEmpty { listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC") }

    fun aspectRatio(): Float {
        if (width <= 0 || height <= 0) return 0.75f
        return (width.toFloat() / height.toFloat()).coerceIn(0.45f, 2.2f)
    }
}

data class PhotoWithTags(
    @Embedded val photo: PhotoEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "photoId"
    )
    val tagEntities: List<PhotoTagEntity>
) {
    val tags: List<String>
        get() = tagEntities.map { it.tag }
}
