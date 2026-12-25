package com.musevault.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musevault.app.data.local.AppDatabase
import com.musevault.app.data.local.CollectionEntity
import com.musevault.app.data.local.PhotoEntity
import com.musevault.app.data.local.PhotoTagEntity
import com.musevault.app.data.local.PhotoWithTags
import com.musevault.app.data.media.ExifReader
import com.musevault.app.data.media.ImageStorageHelper
import com.musevault.app.data.media.PaletteExtractor
import com.musevault.app.data.prefs.ThemePrefs
import com.musevault.app.ui.components.MainTab
import com.musevault.app.ui.components.ToastMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ColorFamilyInfo(
    val id: String,
    val name: String,
    val hex: String,
    val desc: String
)

data class GalleryFilterState(
    val activeTag: String = MuseVaultConstants.TAG_ALL,
    val activeColor: String? = null,
    val activeCollection: String? = null,
    val searchQuery: String = "",
    val colorBarOpen: Boolean = false,
    val searchOpen: Boolean = false
)

data class PendingImportItem(
    val sourceUri: Uri,
    val isAnalyzing: Boolean = true,
    val paletteHexes: List<String> = listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC"),
    val colorFamily: String = "mono",
    val exifParams: String = "正在解析参数…",
    val cameraModel: String = "LOCAL",
    val width: Int = 0,
    val height: Int = 0
)

data class PendingImportBatchState(
    val items: List<PendingImportItem>,
    val currentIndex: Int = 0,
    val isSaving: Boolean = false,
    val savedCount: Int = 0
) {
    val currentItem: PendingImportItem
        get() = items[currentIndex.coerceIn(0, items.lastIndex)]
}

object MuseVaultConstants {
    const val TAG_ALL = "全部"
    const val COLLECTION_FAVORITES = "我的收藏"
    const val COLLECTION_UNASSIGNED_LABEL = "未归类"

    val COLOR_FAMILIES = listOf(
        ColorFamilyInfo("amber", "琥珀黄", "#D4A359", "暖光 · 逆光 · 胶片日落"),
        ColorFamilyInfo("morandi", "莫兰迪蓝", "#6B8299", "蓝调时刻 · 冷峻 · 雨夜"),
        ColorFamilyInfo("pine", "墨绿", "#3D5A4C", "静谧 · 森林 · 阴天质感"),
        ColorFamilyInfo("crimson", "赤红", "#A6443E", "情绪 · 戏剧光 · 建筑"),
        ColorFamilyInfo("mono", "黑白灰", "#8A8A8A", "光影 · 留白 · 极简构成")
    )

    /**
     * 轻量本地推荐标签（基于色系桶与画幅比例，仅作可选建议，不强制预置）
     */
    fun suggestLocalTags(colorFamily: String, width: Int, height: Int): List<String> {
        val suggestions = mutableListOf<String>()
        when (colorFamily) {
            "amber" -> {
                suggestions.add("#暖调")
                suggestions.add("#逆光")
            }
            "morandi" -> {
                suggestions.add("#蓝调时刻")
                suggestions.add("#冷色调")
            }
            "pine" -> {
                suggestions.add("#静谧")
                suggestions.add("#自然光")
            }
            "crimson" -> {
                suggestions.add("#情绪")
                suggestions.add("#高对比")
            }
            else -> {
                suggestions.add("#黑白")
                suggestions.add("#留白")
            }
        }
        if (width > 0 && height > 0) {
            val ratio = width.toFloat() / height.toFloat()
            when {
                ratio < 0.8f -> suggestions.add("#竖构图")
                ratio > 1.3f -> suggestions.add("#横构图")
                else -> suggestions.add("#方画幅")
            }
        }
        return suggestions.distinct()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MuseVaultViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val dao = db.photoDao()
    private val themePrefs = ThemePrefs(application)

    val isDarkTheme: StateFlow<Boolean> = themePrefs.isDarkTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _activeTab = MutableStateFlow(MainTab.GALLERY)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _filterState = MutableStateFlow(GalleryFilterState())
    val filterState: StateFlow<GalleryFilterState> = _filterState.asStateFlow()

    val allPhotos: StateFlow<List<PhotoWithTags>> = dao.observeAllPhotos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filteredPhotos: StateFlow<List<PhotoWithTags>> = _filterState
        .flatMapLatest { f ->
            val tagArg = f.activeTag.takeIf { it != MuseVaultConstants.TAG_ALL }
            val likedOnly = f.activeCollection == MuseVaultConstants.COLLECTION_FAVORITES
            val collectionArg = f.activeCollection.takeIf {
                it != null && it != MuseVaultConstants.COLLECTION_FAVORITES
            }
            dao.observeFilteredPhotos(
                tag = tagArg,
                colorFamily = f.activeColor,
                collection = collectionArg,
                likedOnly = likedOnly,
                keyword = f.searchQuery.trim().ifBlank { null }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Gallery filter tags: ONLY "全部" + actual tags stored in Room
    val availableTags: StateFlow<List<String>> = dao.observeAllTags()
        .map { dbTags -> listOf(MuseVaultConstants.TAG_ALL) + dbTags }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            listOf(MuseVaultConstants.TAG_ALL)
        )

    // User-managed custom collections from Room
    val customCollections: StateFlow<List<CollectionEntity>> = dao.observeCollections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _detailPhotoId = MutableStateFlow<String?>(null)
    val detailPhotoId: StateFlow<String?> = _detailPhotoId.asStateFlow()

    private val _pendingImportBatch = MutableStateFlow<PendingImportBatchState?>(null)
    val pendingImportBatch: StateFlow<PendingImportBatchState?> = _pendingImportBatch.asStateFlow()

    private val _toast = MutableStateFlow<ToastMessage?>(null)
    val toast: StateFlow<ToastMessage?> = _toast.asStateFlow()
    private var toastJob: Job? = null

    fun showToast(
        text: String,
        dotHex: String = "#F5F5F5",
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        toastJob?.cancel()
        _toast.value = ToastMessage(
            text = text,
            dotHex = dotHex,
            actionLabel = actionLabel,
            onAction = onAction
        )
        toastJob = viewModelScope.launch {
            delay(if (actionLabel != null) 3_600L else 2_000L)
            _toast.value = null
        }
    }

    fun dismissToast() {
        toastJob?.cancel()
        _toast.value = null
    }

    fun toggleTheme() {
        val nextDark = !isDarkTheme.value
        viewModelScope.launch {
            themePrefs.setDarkTheme(nextDark)
            showToast(if (nextDark) "已切换至暗黑模式" else "已切换至浅色模式")
        }
    }

    fun selectTab(tab: MainTab) {
        _activeTab.value = tab
    }

    fun selectTag(tag: String) {
        _filterState.update { it.copy(activeTag = tag) }
    }

    fun selectColor(colorId: String?) {
        _filterState.update { cur ->
            cur.copy(activeColor = if (cur.activeColor == colorId) null else colorId)
        }
    }

    fun toggleColorBar() {
        _filterState.update { it.copy(colorBarOpen = !it.colorBarOpen) }
    }

    fun toggleSearchBar() {
        _filterState.update { it.copy(searchOpen = !it.searchOpen) }
    }

    fun setSearchQuery(query: String) {
        _filterState.update { it.copy(searchQuery = query) }
    }

    fun openCollection(collectionName: String) {
        _filterState.update {
            it.copy(
                activeCollection = collectionName,
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = null,
                searchQuery = ""
            )
        }
        _activeTab.value = MainTab.GALLERY
    }

    fun openColorFromArchive(colorId: String) {
        _filterState.update {
            it.copy(
                activeCollection = null,
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = colorId,
                colorBarOpen = true
            )
        }
        _activeTab.value = MainTab.GALLERY
    }

    fun clearCollection() {
        _filterState.update { it.copy(activeCollection = null) }
    }

    fun resetFilters() {
        _filterState.update {
            it.copy(
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = null,
                activeCollection = null,
                searchQuery = ""
            )
        }
    }

    fun openDetail(photoId: String) {
        _detailPhotoId.value = photoId
    }

    fun closeDetail() {
        _detailPhotoId.value = null
    }

    fun toggleLiked(photoId: String, currentlyLiked: Boolean) {
        val next = !currentlyLiked
        viewModelScope.launch {
            dao.updateLiked(photoId, next)
            showToast(
                text = if (next) "已加入收藏" else "已取消收藏",
                dotHex = if (next) "#E05252" else "#888888"
            )
        }
    }

    fun addTag(photoId: String, rawTag: String) {
        val trimmed = rawTag.trim().take(16)
        if (trimmed.isBlank()) return
        val normalized = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        viewModelScope.launch {
            dao.insertTag(PhotoTagEntity(photoId = photoId, tag = normalized))
            showToast("已添加标签 $normalized")
        }
    }

    fun removeTag(photoId: String, tag: String) {
        viewModelScope.launch {
            dao.deleteTag(photoId, tag)
            if (_filterState.value.activeTag == tag) {
                val remainingHasTag = allPhotos.value.any { it.photo.id != photoId && tag in it.tags }
                if (!remainingHasTag) {
                    _filterState.update { it.copy(activeTag = MuseVaultConstants.TAG_ALL) }
                }
            }
        }
    }

    fun deleteTagGlobally(tag: String) {
        if (tag == MuseVaultConstants.TAG_ALL) return
        viewModelScope.launch {
            dao.deleteTagGlobally(tag)
            if (_filterState.value.activeTag == tag) {
                _filterState.update { it.copy(activeTag = MuseVaultConstants.TAG_ALL) }
            }
            showToast("已删除标签 $tag")
        }
    }

    fun updateNote(photoId: String, note: String) {
        viewModelScope.launch {
            dao.updateNote(photoId, note.trim())
            showToast("灵感备注已保存")
        }
    }

    fun updateTitle(photoId: String, rawTitle: String) {
        val clean = rawTitle.trim().take(40).ifBlank { ImageStorageHelper.DEFAULT_UNTITLED }
        viewModelScope.launch {
            dao.updateTitle(photoId, clean)
            showToast("已重命名为「$clean」")
        }
    }

    fun updateCollection(photoId: String, collectionName: String) {
        val clean = collectionName.trim()
        viewModelScope.launch {
            if (clean.isNotEmpty()) {
                dao.insertCollection(CollectionEntity(name = clean))
            }
            dao.updateCollection(photoId, clean)
            val label = clean.ifEmpty { MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL }
            showToast("已归入「$label」")
        }
    }

    fun createCollection(rawName: String) {
        val clean = rawName.trim().take(20)
        if (clean.isBlank() || clean == MuseVaultConstants.COLLECTION_FAVORITES) {
            showToast("图集名称无效或为系统保留名", dotHex = "#E06666")
            return
        }
        viewModelScope.launch {
            dao.insertCollection(CollectionEntity(name = clean))
            showToast("已新建图集「$clean」")
        }
    }

    fun renameCollection(oldName: String, rawNewName: String) {
        val cleanNew = rawNewName.trim().take(20)
        if (cleanNew.isBlank() || cleanNew == MuseVaultConstants.COLLECTION_FAVORITES) {
            showToast("图集名称无效或为系统保留名", dotHex = "#E06666")
            return
        }
        if (oldName == cleanNew) return
        viewModelScope.launch {
            dao.renameCollection(oldName, cleanNew)
            if (_filterState.value.activeCollection == oldName) {
                _filterState.update { it.copy(activeCollection = cleanNew) }
            }
            showToast("已重命名为「$cleanNew」")
        }
    }

    fun deleteCollection(name: String) {
        viewModelScope.launch {
            dao.deleteCollection(name)
            if (_filterState.value.activeCollection == name) {
                _filterState.update { it.copy(activeCollection = null) }
            }
            showToast("已删除图集「$name」（照片已保留在画廊）")
        }
    }

    fun deletePhoto(photo: PhotoEntity) {
        viewModelScope.launch {
            dao.deletePhotoById(photo.id)
            ImageStorageHelper.deleteFileQuietly(photo.filePath)
            if (_detailPhotoId.value == photo.id) {
                _detailPhotoId.value = null
            }
            showToast("已移出灵感库", dotHex = "#E06666")
        }
    }

    // ==================== Queue-Based Batch Import ====================

    fun prepareImportFromUris(uris: List<Uri>) {
        val distinctUris = uris.distinct()
        if (distinctUris.isEmpty()) return

        val initialItems = distinctUris.map { PendingImportItem(sourceUri = it, isAnalyzing = true) }
        _pendingImportBatch.value = PendingImportBatchState(items = initialItems, currentIndex = 0)

        val context = getApplication<Application>()
        distinctUris.forEach { uri ->
            viewModelScope.launch {
                val paletteDeferred = async { PaletteExtractor.extractFromUri(context, uri) }
                val exifDeferred = async { ExifReader.readFromUri(context, uri) }
                val dimDeferred = async { ImageStorageHelper.peekDimensions(context, uri) }

                val paletteRes = paletteDeferred.await()
                val exifRes = exifDeferred.await()
                val (w, h) = dimDeferred.await()

                _pendingImportBatch.update { batch ->
                    if (batch == null) return@update null
                    val updated = batch.items.map { item ->
                        if (item.sourceUri == uri) {
                            item.copy(
                                isAnalyzing = false,
                                paletteHexes = paletteRes.hexes,
                                colorFamily = paletteRes.colorFamily,
                                exifParams = exifRes.exifParams,
                                cameraModel = exifRes.cameraModel,
                                width = w,
                                height = h
                            )
                        } else item
                    }
                    batch.copy(items = updated)
                }
            }
        }
    }

    fun selectImportIndex(index: Int) {
        _pendingImportBatch.update { batch ->
            if (batch == null) null
            else batch.copy(currentIndex = index.coerceIn(0, batch.items.lastIndex))
        }
    }

    fun dismissImport() {
        _pendingImportBatch.value = null
    }

    fun confirmBatchImport(
        applyToAll: Boolean,
        perUriTags: Map<Uri, Set<String>>,
        perUriCollection: Map<Uri, String>,
        perUriNote: Map<Uri, String>,
        sharedTags: Set<String>,
        sharedCollection: String,
        sharedNote: String
    ) {
        val batch = _pendingImportBatch.value ?: return
        if (batch.isSaving) return
        _pendingImportBatch.update { it?.copy(isSaving = true, savedCount = 0) }

        val context = getApplication<Application>()
        viewModelScope.launch {
            var successCount = 0
            var lastDotHex = "#F5F5F5"
            var lastEntity: PhotoEntity? = null
            val allUsedTags = mutableSetOf<String>()

            val itemsSnapshot = _pendingImportBatch.value?.items ?: batch.items
            for (item in itemsSnapshot) {
                val latestItem = _pendingImportBatch.value?.items
                    ?.find { it.sourceUri == item.sourceUri }
                    ?: item

                val tagsForItem = if (applyToAll) sharedTags else (perUriTags[item.sourceUri] ?: emptySet())
                val colForItem = (if (applyToAll) sharedCollection else (perUriCollection[item.sourceUri] ?: "")).trim()
                val noteForItem = (if (applyToAll) sharedNote else (perUriNote[item.sourceUri] ?: "")).trim()

                runCatching {
                    val stored = ImageStorageHelper.copyUriToVault(context, latestItem.sourceUri)

                    // Reuse already-completed analysis results to avoid duplicate decoding
                    val finalHexes: List<String>
                    val finalColorFamily: String
                    val finalExif: String
                    val finalCamera: String

                    if (!latestItem.isAnalyzing) {
                        finalHexes = latestItem.paletteHexes
                        finalColorFamily = latestItem.colorFamily
                        finalExif = latestItem.exifParams
                        finalCamera = latestItem.cameraModel
                    } else {
                        val paletteRes = PaletteExtractor.extractFromFile(stored.filePath)
                        val exifRes = ExifReader.readFromFile(stored.filePath)
                        finalHexes = paletteRes.hexes
                        finalColorFamily = paletteRes.colorFamily
                        finalExif = exifRes.exifParams
                        finalCamera = exifRes.cameraModel
                    }

                    if (colForItem.isNotEmpty()) {
                        dao.insertCollection(CollectionEntity(name = colForItem))
                    }

                    val entity = PhotoEntity(
                        id = stored.id,
                        title = stored.title,
                        filePath = stored.filePath,
                        width = stored.width,
                        height = stored.height,
                        colorFamily = finalColorFamily,
                        paletteHexes = finalHexes.joinToString(","),
                        collection = colForItem,
                        exifParams = finalExif,
                        cameraModel = finalCamera,
                        note = noteForItem,
                        liked = false,
                        createdAt = System.currentTimeMillis()
                    )
                    dao.insertPhotoWithTags(entity, tagsForItem.toList())
                    allUsedTags.addAll(tagsForItem)
                    lastEntity = entity
                    lastDotHex = finalHexes.firstOrNull().orEmpty().ifBlank { "#F5F5F5" }
                    successCount++
                    _pendingImportBatch.update { it?.copy(savedCount = successCount) }
                }
            }

            _pendingImportBatch.value = null

            if (successCount == 0) {
                showToast("入库失败，请重试", dotHex = "#E06666")
                return@launch
            }

            val f = _filterState.value
            val entity = lastEntity
            val hiddenByCurrentView = _activeTab.value != MainTab.GALLERY ||
                (entity != null && f.activeCollection != null && f.activeCollection != entity.collection) ||
                (f.activeTag != MuseVaultConstants.TAG_ALL && f.activeTag !in allUsedTags) ||
                (entity != null && f.activeColor != null && f.activeColor != entity.colorFamily) ||
                f.searchQuery.isNotBlank()

            val msg = if (successCount > 1) "已批量存入 $successCount 张灵感" else "已存入灵感库"
            if (hiddenByCurrentView) {
                showToast(
                    text = msg,
                    dotHex = lastDotHex,
                    actionLabel = "点击查看",
                    onAction = {
                        resetFilters()
                        selectTab(MainTab.GALLERY)
                    }
                )
            } else {
                showToast(text = msg, dotHex = lastDotHex)
            }
        }
    }
}
