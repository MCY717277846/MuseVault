package com.musevault.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {

    @Transaction
    @Query("SELECT * FROM photos ORDER BY createdAt DESC")
    fun observeAllPhotos(): Flow<List<PhotoWithTags>>

    @Transaction
    @Query(
        """
        SELECT DISTINCT p.* FROM photos p
        LEFT JOIN photo_tags t ON p.id = t.photoId
        WHERE (:tag IS NULL OR EXISTS (
            SELECT 1 FROM photo_tags pt WHERE pt.photoId = p.id AND pt.tag = :tag
        ))
          AND (:colorFamily IS NULL OR p.colorFamily = :colorFamily)
          AND (:collection IS NULL OR p.collection = :collection)
          AND (:likedOnly = 0 OR p.liked = 1)
          AND (:keyword IS NULL OR :keyword = ''
               OR p.title LIKE '%' || :keyword || '%'
               OR p.note LIKE '%' || :keyword || '%'
               OR p.exifParams LIKE '%' || :keyword || '%'
               OR p.cameraModel LIKE '%' || :keyword || '%'
               OR p.collection LIKE '%' || :keyword || '%'
               OR p.paletteHexes LIKE '%' || :keyword || '%'
               OR t.tag LIKE '%' || :keyword || '%')
        ORDER BY p.createdAt DESC
        """
    )
    fun observeFilteredPhotos(
        tag: String?,
        colorFamily: String?,
        collection: String?,
        likedOnly: Boolean,
        keyword: String?
    ): Flow<List<PhotoWithTags>>

    @Query("SELECT DISTINCT tag FROM photo_tags ORDER BY tag ASC")
    fun observeAllTags(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: PhotoEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTags(tags: List<PhotoTagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: PhotoTagEntity)

    @Transaction
    suspend fun insertBatchPhotosWithTags(
        collections: List<String>,
        items: List<Pair<PhotoEntity, List<String>>>
    ) {
        collections
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .forEach { insertCollection(CollectionEntity(name = it)) }

        items.forEach { (photo, tags) ->
            insertPhoto(photo)
            if (tags.isNotEmpty()) {
                insertTags(tags.distinct().map { PhotoTagEntity(photo.id, it) })
            }
        }
    }

    @Query("UPDATE photos SET liked = :liked WHERE id = :photoId")
    suspend fun updateLiked(photoId: String, liked: Boolean)

    @Query("UPDATE photos SET note = :note WHERE id = :photoId")
    suspend fun updateNote(photoId: String, note: String)

    @Query("UPDATE photos SET title = :title WHERE id = :photoId")
    suspend fun updateTitle(photoId: String, title: String)

    @Query("UPDATE photos SET collection = :collection WHERE id = :photoId")
    suspend fun updateCollection(photoId: String, collection: String)

    @Query("DELETE FROM photo_tags WHERE photoId = :photoId AND tag = :tag")
    suspend fun deleteTag(photoId: String, tag: String)

    @Query("DELETE FROM photo_tags WHERE tag = :tag")
    suspend fun deleteTagGlobally(tag: String)

    @Query("DELETE FROM photos WHERE id = :photoId")
    suspend fun deletePhotoById(photoId: String)

    @Query("DELETE FROM photos WHERE id IN (:photoIds)")
    suspend fun deletePhotosByIds(photoIds: List<String>)

    // ==================== Custom Collections ====================

    @Query("SELECT * FROM collections ORDER BY createdAt ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE name = :name LIMIT 1")
    suspend fun getCollectionByName(name: String): CollectionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Query("DELETE FROM collections WHERE name = :name")
    suspend fun deleteCollectionRow(name: String)

    @Query("UPDATE photos SET collection = :newName WHERE collection = :oldName")
    suspend fun updatePhotosCollectionName(oldName: String, newName: String)

    @Query("UPDATE photos SET collection = :collection WHERE id IN (:photoIds)")
    suspend fun updatePhotosCollection(photoIds: List<String>, collection: String)

    @Query("UPDATE photos SET collection = '' WHERE id IN (:photoIds)")
    suspend fun clearPhotosCollection(photoIds: List<String>)

    @Query("UPDATE photos SET liked = :liked WHERE id IN (:photoIds)")
    suspend fun updatePhotosLiked(photoIds: List<String>, liked: Boolean)

    @Transaction
    suspend fun renameCollection(oldName: String, newName: String): Boolean {
        if (oldName == newName || newName.isBlank()) return false
        if (getCollectionByName(newName) != null) return false
        val preservedCreatedAt = getCollectionByName(oldName)?.createdAt ?: System.currentTimeMillis()
        insertCollection(CollectionEntity(name = newName, createdAt = preservedCreatedAt))
        updatePhotosCollectionName(oldName = oldName, newName = newName)
        deleteCollectionRow(name = oldName)
        return true
    }

    @Transaction
    suspend fun deleteCollection(name: String) {
        updatePhotosCollectionName(oldName = name, newName = "")
        deleteCollectionRow(name = name)
    }

    // ==================== Duplicate Fingerprints ====================

    @Query("SELECT id, contentHash, dHash FROM photos")
    suspend fun getAllFingerprints(): List<PhotoFingerprint>

    @Query("SELECT * FROM photos WHERE contentHash = '' ORDER BY createdAt DESC")
    suspend fun getPhotosMissingFingerprint(): List<PhotoEntity>

    @Query("UPDATE photos SET contentHash = :contentHash, dHash = :dHash WHERE id = :photoId")
    suspend fun updateFingerprint(photoId: String, contentHash: String, dHash: Long?)

    @Query("UPDATE photos SET colorFamily = :colorFamily WHERE id = :photoId")
    suspend fun updateColorFamily(photoId: String, colorFamily: String)

    @Query("UPDATE photos SET colorFamily = :colorFamily, paletteHexes = :paletteHexes, dHash = :dHash WHERE id = :photoId")
    suspend fun updateColorProfile(photoId: String, colorFamily: String, paletteHexes: String, dHash: Long?)

    @Transaction
    suspend fun updateColorProfilesBatch(updates: List<ColorProfileUpdate>) {
        updates.forEach { item ->
            updateColorProfile(
                photoId = item.photoId,
                colorFamily = item.colorFamily,
                paletteHexes = item.paletteHexes,
                dHash = item.dHash
            )
        }
    }
}

data class PhotoFingerprint(
    val id: String,
    val contentHash: String,
    val dHash: Long?
)

data class ColorProfileUpdate(
    val photoId: String,
    val colorFamily: String,
    val paletteHexes: String,
    val dHash: Long?
)
