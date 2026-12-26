package com.musevault.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.musevault.app.data.local.AppDatabase
import com.musevault.app.data.local.CollectionEntity
import com.musevault.app.data.local.ColorProfileUpdate
import com.musevault.app.data.local.PhotoEntity
import com.musevault.app.data.local.PhotoTagEntity
import com.musevault.app.data.local.PhotoWithTags
import com.musevault.app.data.media.ExifReader
import com.musevault.app.data.media.ImageStorageHelper
import com.musevault.app.data.media.PaletteExtractor
import com.musevault.app.data.media.PaletteResult
import com.musevault.app.data.media.PeekedImageMetadata
import com.musevault.app.data.prefs.ThemePrefs
import com.musevault.app.ui.components.MainTab
import com.musevault.app.ui.components.ToastMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

data class ColorFamilyInfo(
    val id: String,
    val name: String,
    val hex: String
)

data class GalleryFilterState(
    val activeTag: String = MuseVaultConstants.TAG_ALL,
    val activeColor: String? = null,
    val activeCollection: String? = null,
    val duplicateOnly: Boolean = false,
    val openedFromTab: MainTab? = null,
    val searchQuery: String = "",
    val colorBarOpen: Boolean = false,
    val searchOpen: Boolean = false
)

data class DuplicateAnalysis(
    val duplicateIds: Set<String> = emptySet(),
    val recommendedKeepIds: Set<String> = emptySet(),
    val nonRecommendedDuplicateIds: Set<String> = emptySet()
)

data class PendingImportItem(
    val sourceUri: Uri,
    val isAnalyzing: Boolean = true,
    val paletteHexes: List<String> = listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC"),
    val colorFamily: String = "gray",
    val manualColorFamily: String? = null,
    val dHash: Long? = null,
    val exifParams: String = "正在解析参数…",
    val cameraModel: String = "LOCAL",
    val width: Int = 0,
    val height: Int = 0
) {
    val effectiveColorFamily: String
        get() = manualColorFamily ?: colorFamily
}

data class PendingImportBatchState(
    val batchId: Long = System.nanoTime(),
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
    const val DHASH_SIMILAR_THRESHOLD = 5

    val COLOR_FAMILIES = listOf(
        // Chromatic (9)
        ColorFamilyInfo("red", "红", "#C94A4A"),
        ColorFamilyInfo("orange", "橙", "#D9823B"),
        ColorFamilyInfo("yellow", "黄", "#D9B84A"),
        ColorFamilyInfo("green", "绿", "#4E8A5E"),
        ColorFamilyInfo("cyan", "青", "#4A9E9E"),
        ColorFamilyInfo("blue", "蓝", "#4B74B5"),
        ColorFamilyInfo("purple", "紫", "#7E5FA8"),
        ColorFamilyInfo("pink", "粉", "#D88BA6"),
        ColorFamilyInfo("brown", "棕", "#8B5E3C"),
        // Neutral (3)
        ColorFamilyInfo("white", "白", "#F5F5F5"),
        ColorFamilyInfo("gray", "灰", "#8A8A8A"),
        ColorFamilyInfo("black", "黑", "#1E1E1E")
    )

    fun colorFamilyById(id: String): ColorFamilyInfo? = COLOR_FAMILIES.find { it.id == id }

    fun colorName(id: String): String = colorFamilyById(id)?.name ?: "灰"

    fun suggestLocalTags(colorFamily: String, width: Int, height: Int): List<String> {
        val suggestions = mutableListOf<String>()
        when (colorFamily) {
            "red" -> {
                suggestions.add("#情绪")
                suggestions.add("#高对比")
            }
            "orange", "yellow", "brown" -> {
                suggestions.add("#暖调")
                suggestions.add("#逆光")
            }
            "green" -> {
                suggestions.add("#自然光")
                suggestions.add("#静谧")
            }
            "cyan", "blue" -> {
                suggestions.add("#冷色调")
                suggestions.add("#蓝调时刻")
            }
            "purple", "pink" -> {
                suggestions.add("#氛围感")
                suggestions.add("#霞光")
            }
            "white" -> {
                suggestions.add("#留白")
                suggestions.add("#极简")
            }
            "gray" -> {
                suggestions.add("#黑白")
                suggestions.add("#极简")
            }
            "black" -> {
                suggestions.add("#暗调")
                suggestions.add("#光影")
            }
            else -> Unit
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

    private val initialDarkTheme: Boolean = runBlocking { themePrefs.isDarkTheme.first() }

    val isDarkTheme: StateFlow<Boolean> = themePrefs.isDarkTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialDarkTheme)

    private val _activeTab = MutableStateFlow(MainTab.GALLERY)
    val activeTab: StateFlow<MainTab> = _activeTab.asStateFlow()

    private val _filterState = MutableStateFlow(GalleryFilterState())
    val filterState: StateFlow<GalleryFilterState> = _filterState.asStateFlow()

    val allPhotos: StateFlow<List<PhotoWithTags>> = dao.observeAllPhotos()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Duplicate group analysis with per-group "建议保留" winner (UX-1.3-3)
    val duplicateAnalysis: StateFlow<DuplicateAnalysis> = allPhotos
        .map { list -> analyzeDuplicates(list) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DuplicateAnalysis())

    private val daoFilteredPhotos = _filterState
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

    val filteredPhotos: StateFlow<List<PhotoWithTags>> = combine(
        daoFilteredPhotos,
        duplicateAnalysis,
        _filterState
    ) { list, analysis, f ->
        if (!f.duplicateOnly) {
            list
        } else {
            list.filter { it.photo.id in analysis.duplicateIds }
                .sortedWith(
                    compareBy<PhotoWithTags> {
                        it.photo.contentHash.ifBlank { it.photo.dHash?.toString() ?: it.photo.id }
                    }.thenByDescending { it.photo.id in analysis.recommendedKeepIds }
                )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val availableTags: StateFlow<List<String>> = dao.observeAllTags()
        .map { dbTags -> listOf(MuseVaultConstants.TAG_ALL) + dbTags }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            listOf(MuseVaultConstants.TAG_ALL)
        )

    val customCollections: StateFlow<List<CollectionEntity>> = dao.observeCollections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Multi-selection mode state (UX-1.3-2 / UX-1.3-3)
    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode.asStateFlow()

    private val _selectedPhotoIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedPhotoIds: StateFlow<Set<String>> = _selectedPhotoIds.asStateFlow()

    private val _detailPhotoId = MutableStateFlow<String?>(null)
    val detailPhotoId: StateFlow<String?> = _detailPhotoId.asStateFlow()

    private val _pendingImportBatch = MutableStateFlow<PendingImportBatchState?>(null)
    val pendingImportBatch: StateFlow<PendingImportBatchState?> = _pendingImportBatch.asStateFlow()

    private var importAnalyzeJob: Job? = null
    private var importSaveJob: Job? = null
    private var backfillJob: Job? = null
    private var colorRecalibrationJob: Job? = null

    private val _isRecalibratingColors = MutableStateFlow(false)
    val isRecalibratingColors: StateFlow<Boolean> = _isRecalibratingColors.asStateFlow()

    private val _toast = MutableStateFlow<ToastMessage?>(null)
    val toast: StateFlow<ToastMessage?> = _toast.asStateFlow()
    private var toastJob: Job? = null

    companion object {
        private const val SINGLE_ITEM_TIMEOUT_MS = 8_000L
        private const val ANALYZE_MAX_CONCURRENCY = 2
        private const val RECALIBRATE_BATCH_SIZE = 50
        private val FALLBACK_PALETTE = listOf("#1C1C1E", "#3A3A3C", "#636366", "#8E8E93", "#C7C7CC")
    }

    init {
        startLazyFingerprintBackfill()
    }

    private fun startLazyFingerprintBackfill() {
        backfillJob = viewModelScope.launch(Dispatchers.IO) {
            delay(1_500L)
            val missing = runCatching { dao.getPhotosMissingFingerprint() }.getOrDefault(emptyList())
            for (photo in missing) {
                if (importSaveJob?.isActive == true) {
                    delay(1_000L)
                }
                val sha256 = ImageStorageHelper.computeFileSha256(photo.filePath)
                if (sha256.isNotEmpty()) {
                    val dHash = photo.dHash ?: PaletteExtractor.extractFromFile(photo.filePath).dHash
                    runCatching { dao.updateFingerprint(photo.id, sha256, dHash) }
                }
            }
        }
    }

    /**
     * 基于 filesDir/vault_images/ 本地私有原图（不走 ContentProvider）限流重算存量照片色卡与色系并批量回写 Room。
     */
    fun recalibrateAllColors() {
        if (_isRecalibratingColors.value || colorRecalibrationJob?.isActive == true) {
            showToast("正在重新校准色系，请稍候")
            return
        }
        if (importSaveJob?.isActive == true) {
            showToast("正在导入照片，请完成后再校准色系")
            return
        }
        val targets = allPhotos.value.map { it.photo }
        if (targets.isEmpty()) {
            showToast("暂无可校准的照片")
            return
        }

        _isRecalibratingColors.value = true
        colorRecalibrationJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val semaphore = Semaphore(permits = ANALYZE_MAX_CONCURRENCY)
                val updates = coroutineScope {
                    targets.map { photo ->
                        async {
                            semaphore.withPermit {
                                val file = File(photo.filePath)
                                if (!file.exists()) return@withPermit null
                                val result = withTimeoutOrNull(SINGLE_ITEM_TIMEOUT_MS) {
                                    PaletteExtractor.extractFromFile(photo.filePath)
                                } ?: return@withPermit null
                                ColorProfileUpdate(
                                    photoId = photo.id,
                                    colorFamily = result.colorFamily,
                                    paletteHexes = result.hexes.joinToString(","),
                                    dHash = result.dHash
                                )
                            }
                        }
                    }.awaitAll().filterNotNull()
                }

                updates.chunked(RECALIBRATE_BATCH_SIZE).forEach { chunk ->
                    dao.updateColorProfilesBatch(chunk)
                }

                withContext(Dispatchers.Main) {
                    if (updates.isEmpty()) {
                        showToast("未找到可读取的本地原图", dotHex = "#E06666")
                    } else {
                        showToast("已重新校准 ${updates.size} 张照片的色系")
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    showToast("色系重新校准失败，请稍后重试", dotHex = "#E06666")
                }
            } finally {
                withContext(Dispatchers.Main) {
                    _isRecalibratingColors.value = false
                }
            }
        }
    }

    /**
     * 使用并查集将精确 SHA-256 与视觉 dHash (<= 5) 聚类为重复组，
     * 每组按「像素面积最大 > 文件体积最大 > 创建时间最新」标出 1 张建议保留，绝不自动删除。
     * 低纹理保护：跳过非区分性/退化 dHash，避免纯色或低纹理素材被误判为疑似重复。
     */
    private fun analyzeDuplicates(photos: List<PhotoWithTags>): DuplicateAnalysis {
        val n = photos.size
        if (n < 2) return DuplicateAnalysis()

        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[ra] = rb
        }

        // Layer 1: Exact contentHash grouping
        val byHash = HashMap<String, Int>()
        for (i in 0 until n) {
            val h = photos[i].photo.contentHash
            if (h.isNotBlank()) {
                val first = byHash.putIfAbsent(h, i)
                if (first != null) union(first, i)
            }
        }

        // Layer 2: 64-bit dHash Hamming distance <= 5 (with low-texture / degenerate guard)
        for (i in 0 until n) {
            val h1 = photos[i].photo.dHash
            if (h1 == null || !PaletteExtractor.isDiscriminativeDHash(h1)) continue
            for (j in i + 1 until n) {
                val h2 = photos[j].photo.dHash
                if (h2 == null || !PaletteExtractor.isDiscriminativeDHash(h2)) continue
                if (PaletteExtractor.hammingDistance(h1, h2) <= MuseVaultConstants.DHASH_SIMILAR_THRESHOLD) {
                    union(i, j)
                }
            }
        }

        val groups = HashMap<Int, MutableList<PhotoEntity>>()
        for (i in 0 until n) {
            groups.getOrPut(find(i)) { mutableListOf() }.add(photos[i].photo)
        }

        val dupIds = mutableSetOf<String>()
        val keepIds = mutableSetOf<String>()
        val nonKeepIds = mutableSetOf<String>()

        groups.values.filter { it.size >= 2 }.forEach { group ->
            val winner = group.maxWith(
                compareBy<PhotoEntity> { it.width.toLong() * it.height.toLong() }
                    .thenBy { runCatching { File(it.filePath).length() }.getOrDefault(0L) }
                    .thenBy { it.createdAt }
            )
            keepIds.add(winner.id)
            group.forEach { p ->
                dupIds.add(p.id)
                if (p.id != winner.id) {
                    nonKeepIds.add(p.id)
                }
            }
        }

        return DuplicateAnalysis(
            duplicateIds = dupIds,
            recommendedKeepIds = keepIds,
            nonRecommendedDuplicateIds = nonKeepIds
        )
    }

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

    /**
     * UX-1.3-4, UX-1.3-6 & EDGE-04：
     * - 离开画廊切 Tab 时：清理一次性钻取态（activeCollection / duplicateOnly / openedFromTab，以及来自策展的色系钻取）；
     * - 仅当保留的主画廊无生效条件（activeColor == null && searchQuery.isBlank()）时自动折叠色环/搜索栏，
     *   避免“从策展钻取图集 -> 切回策展 -> 再切画廊”残留旧图集或失去返回路径。
     */
    fun selectTab(tab: MainTab) {
        if (tab == _activeTab.value) return
        exitSelectionMode()
        if (_activeTab.value == MainTab.GALLERY && tab != MainTab.GALLERY) {
            _filterState.update { cur ->
                val wasColorFromCollections = cur.openedFromTab == MainTab.COLLECTIONS &&
                    cur.activeCollection == null && !cur.duplicateOnly
                val nextActiveColor = if (wasColorFromCollections) null else cur.activeColor
                val hasActiveCriteria = nextActiveColor != null || cur.searchQuery.isNotBlank()
                cur.copy(
                    activeCollection = null,
                    activeColor = nextActiveColor,
                    duplicateOnly = false,
                    openedFromTab = null,
                    colorBarOpen = if (hasActiveCriteria) cur.colorBarOpen else false,
                    searchOpen = if (hasActiveCriteria) cur.searchOpen else false
                )
            }
        }
        _activeTab.value = tab
    }

    fun collapseFilterBars() {
        _filterState.update { it.copy(colorBarOpen = false, searchOpen = false) }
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
        exitSelectionMode()
        _filterState.update {
            it.copy(
                activeCollection = collectionName,
                duplicateOnly = false,
                openedFromTab = MainTab.COLLECTIONS,
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = null,
                searchQuery = ""
            )
        }
        _activeTab.value = MainTab.GALLERY
    }

    fun openColorFromArchive(colorId: String) {
        exitSelectionMode()
        _filterState.update {
            it.copy(
                activeCollection = null,
                duplicateOnly = false,
                openedFromTab = MainTab.COLLECTIONS,
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = colorId,
                colorBarOpen = true,
                searchQuery = ""
            )
        }
        _activeTab.value = MainTab.GALLERY
    }

    fun openDuplicatesFromCollections() {
        exitSelectionMode()
        _filterState.update {
            it.copy(
                activeCollection = null,
                duplicateOnly = true,
                openedFromTab = MainTab.COLLECTIONS,
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = null,
                colorBarOpen = false,
                searchQuery = ""
            )
        }
        _activeTab.value = MainTab.GALLERY
    }

    fun backFromDrilldown() {
        exitSelectionMode()
        val fromCollections = _filterState.value.openedFromTab == MainTab.COLLECTIONS
        _filterState.update {
            if (fromCollections) {
                it.copy(
                    activeCollection = null,
                    activeColor = null,
                    duplicateOnly = false,
                    openedFromTab = null,
                    activeTag = MuseVaultConstants.TAG_ALL,
                    searchQuery = "",
                    colorBarOpen = false,
                    searchOpen = false
                )
            } else {
                it.copy(
                    activeCollection = null,
                    duplicateOnly = false,
                    openedFromTab = null
                )
            }
        }
        if (fromCollections) {
            _activeTab.value = MainTab.COLLECTIONS
        }
    }

    fun resetFilters() {
        exitSelectionMode()
        _filterState.update {
            it.copy(
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = null,
                activeCollection = null,
                duplicateOnly = false,
                openedFromTab = null,
                searchQuery = ""
            )
        }
    }

    // ==================== Multi-Select & Batch Operations (UX-1.3-2 / UX-1.3-3) ====================

    fun enterSelectionMode(initialPhotoId: String) {
        _isSelectionMode.value = true
        _selectedPhotoIds.value = setOf(initialPhotoId)
    }

    fun togglePhotoSelection(photoId: String) {
        _selectedPhotoIds.update { cur ->
            if (photoId in cur) cur - photoId else cur + photoId
        }
    }

    fun toggleSelectAll(visibleIds: List<String>) {
        if (visibleIds.isEmpty()) return
        val visibleSet = visibleIds.toSet()
        _selectedPhotoIds.update { cur ->
            if (cur.containsAll(visibleSet)) emptySet() else visibleSet
        }
    }

    fun selectNonRecommendedDuplicates() {
        val visibleIds = filteredPhotos.value.map { it.photo.id }.toSet()
        val targetIds = duplicateAnalysis.value.nonRecommendedDuplicateIds.intersect(visibleIds)
        if (targetIds.isEmpty()) {
            showToast("当前没有可勾选的重复副本")
            return
        }
        _isSelectionMode.value = true
        _selectedPhotoIds.value = targetIds
        showToast("已选中 ${targetIds.size} 张重复副本，请确认后移出")
    }

    fun exitSelectionMode() {
        _isSelectionMode.value = false
        _selectedPhotoIds.value = emptySet()
    }

    private fun validateCollectionName(rawName: String, allowEmpty: Boolean = false): String? {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            if (allowEmpty) return ""
            showToast("图集名称不能为空", dotHex = "#E06666")
            return null
        }
        if (trimmed == MuseVaultConstants.COLLECTION_FAVORITES) {
            showToast("「${MuseVaultConstants.COLLECTION_FAVORITES}」为系统保留图集名", dotHex = "#E06666")
            return null
        }
        if (trimmed.length > 20) {
            showToast("图集名称不能超过 20 字", dotHex = "#E06666")
            return null
        }
        return trimmed
    }

    /**
     * EDGE-01：多选集合交集保护，确保批量操作仅作用于当前可见列表中的合法项。
     */
    private fun resolveVisibleTargetIds(photoIds: List<String>): List<String> {
        val visibleIds = filteredPhotos.value.map { it.photo.id }.toSet()
        val validIds = photoIds.distinct().filter { it in visibleIds }
        if (validIds.isEmpty()) {
            exitSelectionMode()
            showToast("所选照片已不在当前列表中")
        }
        return validIds
    }

    private fun assignPhotosToCollectionInternal(
        rawPhotoIds: List<String>,
        rawCollectionName: String,
        allowEmpty: Boolean,
        restrictToVisible: Boolean,
        exitSelectionAfter: Boolean,
        actionVerb: String
    ) {
        val trimmed = validateCollectionName(rawCollectionName, allowEmpty = allowEmpty) ?: return
        val validIds = if (restrictToVisible) {
            resolveVisibleTargetIds(rawPhotoIds)
        } else {
            val allIds = allPhotos.value.map { it.photo.id }.toSet()
            rawPhotoIds.distinct().filter { it in allIds }
        }
        if (validIds.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            if (trimmed.isNotEmpty()) {
                dao.insertCollection(CollectionEntity(name = trimmed))
            }
            dao.updatePhotosCollection(validIds, trimmed)
            withContext(Dispatchers.Main) {
                if (exitSelectionAfter) {
                    exitSelectionMode()
                }
                val label = trimmed.ifEmpty { MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL }
                showToast("已将 ${validIds.size} 张照片${actionVerb}「$label」")
            }
        }
    }

    fun batchAddToCollection(photoIds: List<String>, collectionName: String) {
        assignPhotosToCollectionInternal(
            rawPhotoIds = photoIds,
            rawCollectionName = collectionName,
            allowEmpty = true,
            restrictToVisible = true,
            exitSelectionAfter = true,
            actionVerb = "归入"
        )
    }

    fun batchRemoveFromCollection(photoIds: List<String>) {
        val validIds = resolveVisibleTargetIds(photoIds)
        if (validIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearPhotosCollection(validIds)
            withContext(Dispatchers.Main) {
                exitSelectionMode()
                showToast("已将 ${validIds.size} 张照片移出当前图集（原图保留在画廊）")
            }
        }
    }

    fun batchSetLiked(photoIds: List<String>, liked: Boolean = false) {
        val validIds = resolveVisibleTargetIds(photoIds)
        if (validIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.updatePhotosLiked(validIds, liked)
            withContext(Dispatchers.Main) {
                exitSelectionMode()
                showToast(
                    text = if (liked) "已收藏 ${validIds.size} 张照片" else "已取消收藏 ${validIds.size} 张照片",
                    dotHex = if (liked) "#E05252" else "#888888"
                )
            }
        }
    }

    fun batchAddTag(photoIds: List<String>, rawTag: String) {
        val trimmed = rawTag.trim().take(16)
        if (trimmed.isBlank()) return
        val validIds = resolveVisibleTargetIds(photoIds)
        if (validIds.isEmpty()) return
        val normalized = if (trimmed.startsWith("#")) trimmed else "#$trimmed"
        viewModelScope.launch(Dispatchers.IO) {
            val entities = validIds.map { PhotoTagEntity(photoId = it, tag = normalized) }
            dao.insertTags(entities)
            withContext(Dispatchers.Main) {
                exitSelectionMode()
                showToast("已为 ${validIds.size} 张照片添加标签 $normalized")
            }
        }
    }

    fun batchDeletePhotos(photoIds: List<String>) {
        val validIds = resolveVisibleTargetIds(photoIds)
        if (validIds.isEmpty()) return
        val idSet = validIds.toSet()
        val filesToDelete = allPhotos.value
            .filter { it.photo.id in idSet }
            .map { it.photo.filePath }

        viewModelScope.launch(Dispatchers.IO) {
            dao.deletePhotosByIds(validIds)
            filesToDelete.forEach { ImageStorageHelper.deleteFileQuietly(it) }
            withContext(Dispatchers.Main) {
                exitSelectionMode()
                showToast("已永久移出 ${validIds.size} 张照片", dotHex = "#E06666")
            }
        }
    }

    // ==================== Detail & Single Photo Actions ====================

    fun openDetail(photoId: String) {
        _detailPhotoId.value = photoId
    }

    fun closeDetail() {
        _detailPhotoId.value = null
    }

    fun updateColorFamily(photoId: String, colorFamily: String) {
        val info = MuseVaultConstants.colorFamilyById(colorFamily) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateColorFamily(photoId, info.id)
            withContext(Dispatchers.Main) {
                showToast("主色已调整为「${info.name}」", dotHex = info.hex)
            }
        }
    }

    fun openColorFromDetail(colorId: String) {
        if (MuseVaultConstants.colorFamilyById(colorId) == null) return
        exitSelectionMode()
        _detailPhotoId.value = null
        _filterState.update {
            it.copy(
                activeCollection = null,
                duplicateOnly = false,
                openedFromTab = null,
                activeTag = MuseVaultConstants.TAG_ALL,
                activeColor = colorId,
                colorBarOpen = true,
                searchQuery = ""
            )
        }
        _activeTab.value = MainTab.GALLERY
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
        val trimmed = validateCollectionName(collectionName, allowEmpty = true) ?: return
        viewModelScope.launch {
            if (trimmed.isNotEmpty()) {
                dao.insertCollection(CollectionEntity(name = trimmed))
            }
            dao.updateCollection(photoId, trimmed)
            val label = trimmed.ifEmpty { MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL }
            showToast("已归入「$label」")
        }
    }

    fun createCollection(rawName: String) {
        val trimmed = validateCollectionName(rawName, allowEmpty = false) ?: return
        viewModelScope.launch {
            val rowId = dao.insertCollection(CollectionEntity(name = trimmed))
            if (rowId == -1L) {
                showToast("图集「$trimmed」已存在", dotHex = "#E06666")
            } else {
                showToast("已新建图集「$trimmed」")
            }
        }
    }

    fun addPhotosToCollection(photoIds: List<String>, collectionName: String) {
        assignPhotosToCollectionInternal(
            rawPhotoIds = photoIds,
            rawCollectionName = collectionName,
            allowEmpty = false,
            restrictToVisible = false,
            exitSelectionAfter = false,
            actionVerb = "加入"
        )
    }

    fun renameCollection(oldName: String, rawNewName: String) {
        val cleanNew = validateCollectionName(rawNewName, allowEmpty = false) ?: return
        if (oldName == cleanNew) return
        viewModelScope.launch {
            val renamed = dao.renameCollection(oldName, cleanNew)
            if (!renamed) {
                showToast("图集「$cleanNew」已存在", dotHex = "#E06666")
                return@launch
            }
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
            showToast("已移出灵感库", dotHex = "#E06666")
        }
    }

    // ==================== Queue-Based Batch Import (with Two-Layer Duplicate Sensing) ====================

    fun prepareImportFromUris(uris: List<Uri>) {
        if (importSaveJob?.isActive == true) {
            showToast("正在存入上一批图片，请稍候")
            return
        }
        val distinctUris = uris.distinct()
        if (distinctUris.isEmpty()) return

        importAnalyzeJob?.cancel()

        val batchId = System.nanoTime()
        val initialItems = distinctUris.map { PendingImportItem(sourceUri = it, isAnalyzing = true) }
        _pendingImportBatch.value = PendingImportBatchState(
            batchId = batchId,
            items = initialItems,
            currentIndex = 0
        )

        val context = getApplication<Application>()
        val semaphore = Semaphore(permits = ANALYZE_MAX_CONCURRENCY)

        importAnalyzeJob = viewModelScope.launch {
            distinctUris.forEach { uri ->
                launch {
                    semaphore.withPermit {
                        val meta = withTimeoutOrNull(SINGLE_ITEM_TIMEOUT_MS) {
                            ImageStorageHelper.peekMetadataAndExif(context, uri)
                        } ?: PeekedImageMetadata(0, 0, ExifReader.NO_EXIF_LABEL, "LOCAL")

                        val paletteRes = withTimeoutOrNull(SINGLE_ITEM_TIMEOUT_MS) {
                            PaletteExtractor.extractFromUri(context, uri)
                        } ?: PaletteResult(FALLBACK_PALETTE, "gray", dHash = null)

                        _pendingImportBatch.update { batch ->
                            if (batch == null || batch.batchId != batchId) return@update batch
                            val updated = batch.items.map { item ->
                                if (item.sourceUri == uri) {
                                    item.copy(
                                        isAnalyzing = false,
                                        paletteHexes = paletteRes.hexes,
                                        colorFamily = paletteRes.colorFamily,
                                        dHash = paletteRes.dHash,
                                        exifParams = meta.exifParams,
                                        cameraModel = meta.cameraModel,
                                        width = meta.width,
                                        height = meta.height
                                    )
                                } else item
                            }
                            batch.copy(items = updated)
                        }
                    }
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

    fun overridePendingImportColor(uri: Uri, colorFamily: String) {
        if (MuseVaultConstants.colorFamilyById(colorFamily) == null) return
        _pendingImportBatch.update { batch ->
            if (batch == null) null
            else batch.copy(
                items = batch.items.map { item ->
                    if (item.sourceUri == uri) item.copy(manualColorFamily = colorFamily) else item
                }
            )
        }
    }

    fun dismissImport() {
        importAnalyzeJob?.cancel()
        importAnalyzeJob = null
        if (importSaveJob?.isActive != true) {
            _pendingImportBatch.value = null
        }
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
        if (batch.isSaving || importSaveJob?.isActive == true) return

        val context = getApplication<Application>()
        if (!ImageStorageHelper.hasEnoughStorageSpace(context)) {
            showToast("本机存储空间不足，请清理后重试", dotHex = "#E06666")
            return
        }

        importAnalyzeJob?.cancel()
        importAnalyzeJob = null

        val batchId = batch.batchId
        val itemsSnapshot = batch.items
        _pendingImportBatch.update { it?.copy(isSaving = true, savedCount = 0) }

        importSaveJob = viewModelScope.launch {
            var successCount = 0
            var skippedCount = 0
            var duplicateCount = 0
            var dbWriteFailed = false
            var lastDotHex = "#F5F5F5"
            var lastEntity: PhotoEntity? = null
            val allUsedTags = mutableSetOf<String>()

            withContext(Dispatchers.IO) {
                val existingFingerprints = runCatching { dao.getAllFingerprints() }.getOrDefault(emptyList())
                val seenHashes = existingFingerprints
                    .mapNotNull { it.contentHash.takeIf(String::isNotBlank) }
                    .toMutableSet()
                val seenDHashes = existingFingerprints
                    .mapNotNull { it.dHash?.takeIf(PaletteExtractor::isDiscriminativeDHash) }
                    .toMutableList()

                val readyBatch = mutableListOf<Pair<PhotoEntity, List<String>>>()
                val collectionsToInsert = mutableListOf<String>()
                val copiedFilePaths = mutableListOf<String>()
                val baseTime = System.currentTimeMillis()

                for ((index, item) in itemsSnapshot.withIndex()) {
                    val tagsForItem = if (applyToAll) sharedTags else (perUriTags[item.sourceUri] ?: emptySet())
                    val colForItem = (if (applyToAll) sharedCollection else (perUriCollection[item.sourceUri] ?: "")).trim()
                    val noteForItem = (if (applyToAll) sharedNote else (perUriNote[item.sourceUri] ?: "")).trim()

                    val processed = withTimeoutOrNull(SINGLE_ITEM_TIMEOUT_MS) {
                        runCatching {
                            val stored = ImageStorageHelper.copyUriToVault(context, item.sourceUri)
                            try {
                                val finalHexes: List<String>
                                val finalColorFamily: String
                                val finalDHash: Long?
                                val finalExif: String
                                val finalCamera: String

                                if (!item.isAnalyzing) {
                                    finalHexes = item.paletteHexes
                                    finalColorFamily = item.effectiveColorFamily
                                    finalDHash = item.dHash
                                    finalExif = item.exifParams
                                    finalCamera = item.cameraModel
                                } else {
                                    val paletteRes = PaletteExtractor.extractFromFile(stored.filePath)
                                    val exifRes = ExifReader.readFromFile(stored.filePath)
                                    finalHexes = paletteRes.hexes
                                    finalColorFamily = item.manualColorFamily ?: paletteRes.colorFamily
                                    finalDHash = paletteRes.dHash
                                    finalExif = exifRes.exifParams
                                    finalCamera = exifRes.cameraModel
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
                                    createdAt = baseTime + index,
                                    contentHash = stored.contentHash,
                                    dHash = finalDHash
                                )
                                Triple(entity, finalHexes.firstOrNull().orEmpty().ifBlank { "#F5F5F5" }, stored.filePath)
                            } catch (e: Throwable) {
                                ImageStorageHelper.deleteFileQuietly(stored.filePath)
                                throw e
                            }
                        }.getOrNull()
                    }

                    if (processed == null) {
                        skippedCount++
                    } else {
                        val (entity, dotHex, filePath) = processed
                        val isExactDup = entity.contentHash.isNotEmpty() && entity.contentHash in seenHashes
                        val entityDHash = entity.dHash?.takeIf(PaletteExtractor::isDiscriminativeDHash)
                        val isVisualDup = !isExactDup && entityDHash != null &&
                            seenDHashes.any {
                                PaletteExtractor.hammingDistance(it, entityDHash) <= MuseVaultConstants.DHASH_SIMILAR_THRESHOLD
                            }
                        if (isExactDup || isVisualDup) {
                            duplicateCount++
                        }
                        if (entity.contentHash.isNotEmpty()) seenHashes.add(entity.contentHash)
                        if (entityDHash != null) seenDHashes.add(entityDHash)

                        copiedFilePaths.add(filePath)
                        if (colForItem.isNotEmpty()) collectionsToInsert.add(colForItem)
                        readyBatch.add(entity to tagsForItem.toList())
                        allUsedTags.addAll(tagsForItem)
                        lastEntity = entity
                        lastDotHex = dotHex
                        successCount++
                        _pendingImportBatch.update { cur ->
                            if (cur?.batchId == batchId) cur.copy(savedCount = successCount) else cur
                        }
                    }
                }

                if (readyBatch.isNotEmpty()) {
                    try {
                        dao.insertBatchPhotosWithTags(collectionsToInsert, readyBatch)
                    } catch (e: Throwable) {
                        if (e is CancellationException) {
                            copiedFilePaths.forEach { ImageStorageHelper.deleteFileQuietly(it) }
                            throw e
                        }
                        copiedFilePaths.forEach { ImageStorageHelper.deleteFileQuietly(it) }
                        successCount = 0
                        dbWriteFailed = true
                    }
                }
            }

            _pendingImportBatch.update { cur ->
                if (cur?.batchId == batchId) null else cur
            }
            importSaveJob = null

            if (dbWriteFailed) {
                showToast("写入数据库失败，已清理临时文件", dotHex = "#E06666")
                return@launch
            }

            if (successCount == 0) {
                val failMsg = if (skippedCount > 0) "入库失败（跳过 $skippedCount 张异常图片）" else "入库失败，请重试"
                showToast(failMsg, dotHex = "#E06666")
                return@launch
            }

            val f = _filterState.value
            val entity = lastEntity
            val hiddenByCurrentView = _activeTab.value != MainTab.GALLERY ||
                f.duplicateOnly ||
                (entity != null && f.activeCollection != null && f.activeCollection != entity.collection) ||
                (f.activeTag != MuseVaultConstants.TAG_ALL && f.activeTag !in allUsedTags) ||
                (entity != null && f.activeColor != null && f.activeColor != entity.colorFamily) ||
                f.searchQuery.isNotBlank()

            val msg = when {
                skippedCount > 0 && duplicateCount > 0 ->
                    "成功 $successCount 张（跳过 $skippedCount 张，发现 $duplicateCount 张重复）"
                skippedCount > 0 ->
                    "成功 $successCount 张（跳过 $skippedCount 张异常图片）"
                duplicateCount > 0 && successCount > 1 ->
                    "已存入 $successCount 张，发现 $duplicateCount 张疑似重复"
                duplicateCount > 0 ->
                    "已存入灵感库（发现疑似重复图片）"
                successCount > 1 ->
                    "已批量存入 $successCount 张灵感"
                else ->
                    "已存入灵感库"
            }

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

    override fun onCleared() {
        super.onCleared()
        importAnalyzeJob?.cancel()
        importSaveJob?.cancel()
        backfillJob?.cancel()
    }
}
