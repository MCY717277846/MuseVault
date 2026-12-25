package com.musevault.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musevault.app.data.local.AppDatabase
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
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

data class PendingImportState(
    val sourceUri: Uri,
    val isAnalyzing: Boolean = true,
    val isSaving: Boolean = false,
    val paletteHexes: List<String> = listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC"),
    val colorFamily: String = "mono",
    val exifParams: String = "正在解析参数…",
    val cameraModel: String = "LOCAL"
)

object MuseVaultConstants {
    const val TAG_ALL = "全部"
    const val COLLECTION_FAVORITES = "我的收藏"
    const val COLLECTION_DEFAULT = "默认画廊"

    val DEFAULT_TAGS = listOf(
        TAG_ALL, "#电影感", "#逆光", "#留白", "#街头", "#人像", "#冷色调", "#建筑", "#蓝调时刻"
    )

    val DEFAULT_COLLECTIONS = listOf(
        COLLECTION_DEFAULT, "电影感参考", "人像布光", "光影与留白"
    )

    val COLOR_FAMILIES = listOf(
        ColorFamilyInfo("amber", "琥珀黄", "#D4A359", "暖光 · 逆光 · 胶片日落"),
        ColorFamilyInfo("morandi", "莫兰迪蓝", "#6B8299", "蓝调时刻 · 冷峻 · 雨夜"),
        ColorFamilyInfo("pine", "墨绿", "#3D5A4C", "静谧 · 森林 · 阴天质感"),
        ColorFamilyInfo("crimson", "赤红", "#A6443E", "情绪 · 戏剧光 · 建筑"),
        ColorFamilyInfo("mono", "黑白灰", "#8A8A8A", "光影 · 留白 · 极简构成")
    )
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

    val availableTags: StateFlow<List<String>> = dao.observeAllTags()
        .combine(_filterState) { dbTags, _ ->
            (MuseVaultConstants.DEFAULT_TAGS + dbTags).distinct()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MuseVaultConstants.DEFAULT_TAGS)

    private val _detailPhotoId = MutableStateFlow<String?>(null)
    val detailPhotoId: StateFlow<String?> = _detailPhotoId.asStateFlow()

    private val _pendingImport = MutableStateFlow<PendingImportState?>(null)
    val pendingImport: StateFlow<PendingImportState?> = _pendingImport.asStateFlow()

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
            delay(if (actionLabel != null) 3_600L else 2_100L)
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
        }
    }

    fun updateNote(photoId: String, note: String) {
        viewModelScope.launch {
            dao.updateNote(photoId, note.trim())
            showToast("灵感备注已保存")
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

    fun prepareImportFromUri(uri: Uri) {
        _pendingImport.value = PendingImportState(sourceUri = uri, isAnalyzing = true)
        val context = getApplication<Application>()

        viewModelScope.launch {
            val paletteDeferred = async { PaletteExtractor.extractFromUri(context, uri) }
            val exifDeferred = async { ExifReader.readFromUri(context, uri) }
            val paletteRes = paletteDeferred.await()
            val exifRes = exifDeferred.await()

            _pendingImport.update { cur ->
                if (cur?.sourceUri != uri) cur
                else cur.copy(
                    isAnalyzing = false,
                    paletteHexes = paletteRes.hexes,
                    colorFamily = paletteRes.colorFamily,
                    exifParams = exifRes.exifParams,
                    cameraModel = exifRes.cameraModel
                )
            }
        }
    }

    fun dismissImport() {
        _pendingImport.value = null
    }

    fun confirmImport(
        selectedTags: Set<String>,
        collection: String,
        note: String
    ) {
        val pending = _pendingImport.value ?: return
        if (pending.isSaving) return
        _pendingImport.update { it?.copy(isSaving = true) }

        val context = getApplication<Application>()
        viewModelScope.launch {
            runCatching {
                val stored = ImageStorageHelper.copyUriToVault(context, pending.sourceUri)
                val paletteRes = if (pending.isAnalyzing) {
                    PaletteExtractor.extractFromFile(stored.filePath)
                } else null
                val exifRes = if (pending.isAnalyzing) {
                    ExifReader.readFromFile(stored.filePath)
                } else null

                val finalHexes = paletteRes?.hexes ?: pending.paletteHexes
                val finalColorFamily = paletteRes?.colorFamily ?: pending.colorFamily
                val finalExif = exifRes?.exifParams ?: pending.exifParams
                val finalCamera = exifRes?.cameraModel ?: pending.cameraModel

                val entity = PhotoEntity(
                    id = stored.id,
                    title = stored.title,
                    filePath = stored.filePath,
                    width = stored.width,
                    height = stored.height,
                    colorFamily = finalColorFamily,
                    paletteHexes = finalHexes.joinToString(","),
                    collection = collection,
                    exifParams = finalExif,
                    cameraModel = finalCamera,
                    note = note.trim(),
                    liked = false,
                    createdAt = System.currentTimeMillis()
                )
                dao.insertPhotoWithTags(entity, selectedTags.toList())
                entity to finalHexes.firstOrNull().orEmpty().ifBlank { "#F5F5F5" }
            }.onSuccess { (entity, dotHex) ->
                _pendingImport.value = null
                val f = _filterState.value
                val hiddenByCurrentView = _activeTab.value != MainTab.GALLERY ||
                    (f.activeCollection != null && f.activeCollection != entity.collection) ||
                    (f.activeTag != MuseVaultConstants.TAG_ALL && f.activeTag !in selectedTags) ||
                    (f.activeColor != null && f.activeColor != entity.colorFamily) ||
                    f.searchQuery.isNotBlank()

                if (hiddenByCurrentView) {
                    showToast(
                        text = "已存入「${entity.collection}」",
                        dotHex = dotHex,
                        actionLabel = "点击查看",
                        onAction = {
                            resetFilters()
                            selectTab(MainTab.GALLERY)
                        }
                    )
                } else {
                    showToast(text = "已存入「${entity.collection}」", dotHex = dotHex)
                }
            }.onFailure { err ->
                _pendingImport.update { it?.copy(isSaving = false) }
                showToast("入库失败：${err.message ?: "无法读取图片"}", dotHex = "#E06666")
            }
        }
    }
}
