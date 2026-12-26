package com.musevault.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musevault.app.ui.collections.CollectionsScreen
import com.musevault.app.ui.components.BatchActionBar
import com.musevault.app.ui.components.FloatingBottomNav
import com.musevault.app.ui.components.MainTab
import com.musevault.app.ui.components.ToastOverlay
import com.musevault.app.ui.detail.DetailScreen
import com.musevault.app.ui.gallery.GalleryScreen
import com.musevault.app.ui.importsheet.QuickImportSheet
import com.musevault.app.ui.theme.MuseVaultTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MuseVaultApp(
    viewModel: MuseVaultViewModel,
    incomingSharedUris: List<Uri>,
    onConsumedSharedUris: () -> Unit,
    onThemeChanged: (Boolean) -> Unit
) {
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val filteredPhotos by viewModel.filteredPhotos.collectAsStateWithLifecycle()
    val duplicateAnalysis by viewModel.duplicateAnalysis.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val customCollections by viewModel.customCollections.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedPhotoIds by viewModel.selectedPhotoIds.collectAsStateWithLifecycle()
    val detailPhotoId by viewModel.detailPhotoId.collectAsStateWithLifecycle()
    val pendingImportBatch by viewModel.pendingImportBatch.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    var isPickerLaunching by remember { mutableStateOf(false) }
    var detailPhotoIdsSnapshot by remember { mutableStateOf<List<String>>(emptyList()) }

    var showBatchCollectionDialog by remember { mutableStateOf(false) }
    var showBatchTagDialog by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isDarkTheme) {
        onThemeChanged(isDarkTheme)
    }

    LaunchedEffect(incomingSharedUris) {
        if (incomingSharedUris.isNotEmpty()) {
            viewModel.prepareImportFromUris(incomingSharedUris)
            onConsumedSharedUris()
        }
    }

    // Global Hierarchical BackHandler (UX-1.3-5):
    // 1. Exit multi-select -> 2. Close detail (DetailScreen inner BackHandler handles fullscreen first)
    // -> 3. Exit drilldown (return to Collections if opened from Collections)
    // -> 4. Collapse filter/search bar -> 5. Non-Gallery tab back to Gallery -> 6. Root Gallery exits to launcher
    val isDrilldown = filterState.activeCollection != null ||
        filterState.duplicateOnly ||
        filterState.openedFromTab == MainTab.COLLECTIONS
    val hasFilterBarOpen = filterState.colorBarOpen || filterState.searchOpen
    val shouldInterceptBack = isSelectionMode ||
        detailPhotoId != null ||
        isDrilldown ||
        hasFilterBarOpen ||
        activeTab != MainTab.GALLERY

    BackHandler(enabled = shouldInterceptBack) {
        when {
            isSelectionMode -> viewModel.exitSelectionMode()
            detailPhotoId != null -> {
                detailPhotoIdsSnapshot = emptyList()
                viewModel.closeDetail()
            }
            isDrilldown -> viewModel.backFromDrilldown()
            hasFilterBarOpen -> viewModel.collapseFilterBars()
            activeTab != MainTab.GALLERY -> viewModel.selectTab(MainTab.GALLERY)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        isPickerLaunching = false
        if (uris.isNotEmpty()) {
            viewModel.prepareImportFromUris(uris)
        }
    }

    val launchPicker: () -> Unit = {
        if (!isPickerLaunching && pendingImportBatch?.isSaving != true) {
            isPickerLaunching = true
            runCatching {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }.onFailure {
                isPickerLaunching = false
            }
        }
    }

    MuseVaultTheme(darkTheme = isDarkTheme) {
        val colors = MuseVaultTheme.colors
        val hasVisibleNonRecommended = remember(filteredPhotos, duplicateAnalysis) {
            filteredPhotos.any { it.photo.id in duplicateAnalysis.nonRecommendedDuplicateIds }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            when (activeTab) {
                MainTab.GALLERY -> {
                    GalleryScreen(
                        photos = filteredPhotos,
                        allPhotos = allPhotos,
                        availableTags = availableTags,
                        filterState = filterState,
                        isDarkTheme = isDarkTheme,
                        isSelectionMode = isSelectionMode,
                        selectedPhotoIds = selectedPhotoIds,
                        recommendedKeepIds = duplicateAnalysis.recommendedKeepIds,
                        hasNonRecommendedDuplicates = hasVisibleNonRecommended,
                        onToggleTheme = viewModel::toggleTheme,
                        onToggleColorBar = viewModel::toggleColorBar,
                        onToggleSearchBar = viewModel::toggleSearchBar,
                        onSearchQueryChange = viewModel::setSearchQuery,
                        onSelectColor = viewModel::selectColor,
                        onSelectTag = viewModel::selectTag,
                        onDeleteTagGlobally = viewModel::deleteTagGlobally,
                        onBackFromDrilldown = viewModel::backFromDrilldown,
                        onResetFilters = viewModel::resetFilters,
                        onPhotoClick = { id ->
                            detailPhotoIdsSnapshot = filteredPhotos
                                .map { it.photo.id }
                                .ifEmpty { listOf(id) }
                            viewModel.openDetail(id)
                        },
                        onToggleLiked = viewModel::toggleLiked,
                        onEnterSelectionMode = viewModel::enterSelectionMode,
                        onTogglePhotoSelection = viewModel::togglePhotoSelection,
                        onToggleSelectAll = {
                            viewModel.toggleSelectAll(filteredPhotos.map { it.photo.id })
                        },
                        onExitSelectionMode = viewModel::exitSelectionMode,
                        onSelectNonRecommendedDuplicates = viewModel::selectNonRecommendedDuplicates,
                        onAddPhotosToCollection = viewModel::addPhotosToCollection,
                        onEmptyImportClick = launchPicker
                    )
                }

                MainTab.COLLECTIONS -> {
                    CollectionsScreen(
                        allPhotos = allPhotos,
                        customCollections = customCollections,
                        duplicateCount = duplicateAnalysis.duplicateIds.size,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = viewModel::toggleTheme,
                        onOpenCollection = viewModel::openCollection,
                        onOpenColorFamily = viewModel::openColorFromArchive,
                        onOpenDuplicates = viewModel::openDuplicatesFromCollections,
                        onCreateCollection = viewModel::createCollection,
                        onRenameCollection = viewModel::renameCollection,
                        onDeleteCollection = viewModel::deleteCollection
                    )
                }
            }

            // Bottom Dock: BatchActionBar in selection mode, otherwise FloatingBottomNav
            if (detailPhotoId == null) {
                if (isSelectionMode) {
                    BatchActionBar(
                        selectedCount = selectedPhotoIds.size,
                        onAssignCollection = { showBatchCollectionDialog = true },
                        onAddTag = { showBatchTagDialog = true },
                        onDelete = { showBatchDeleteDialog = true },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                } else {
                    FloatingBottomNav(
                        activeTab = activeTab,
                        onSelectTab = viewModel::selectTab,
                        onImportClick = launchPicker,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }

            AnimatedVisibility(
                visible = detailPhotoId != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val targetId = detailPhotoId
                if (targetId != null) {
                    val photoById = remember(allPhotos) { allPhotos.associateBy { it.photo.id } }
                    val detailList = remember(detailPhotoIdsSnapshot, photoById) {
                        detailPhotoIdsSnapshot.mapNotNull { photoById[it] }
                    }
                    DetailScreen(
                        photos = detailList,
                        initialPhotoId = targetId,
                        existingTags = availableTags,
                        customCollections = customCollections,
                        onBack = {
                            detailPhotoIdsSnapshot = emptyList()
                            viewModel.closeDetail()
                        },
                        onToggleLiked = viewModel::toggleLiked,
                        onAddTag = viewModel::addTag,
                        onRemoveTag = viewModel::removeTag,
                        onUpdateNote = viewModel::updateNote,
                        onUpdateTitle = viewModel::updateTitle,
                        onUpdateCollection = viewModel::updateCollection,
                        onDeletePhoto = { photo ->
                            detailPhotoIdsSnapshot = detailPhotoIdsSnapshot.filterNot { it == photo.id }
                            viewModel.deletePhoto(photo)
                        },
                        onShowToast = { msg, hex -> viewModel.showToast(msg, hex) }
                    )
                }
            }

            val currentBatch = pendingImportBatch
            if (currentBatch != null) {
                QuickImportSheet(
                    batch = currentBatch,
                    existingTags = availableTags,
                    customCollections = customCollections,
                    onSelectIndex = viewModel::selectImportIndex,
                    onCreateCollection = viewModel::createCollection,
                    onDismiss = viewModel::dismissImport,
                    onConfirmBatchImport = viewModel::confirmBatchImport
                )
            }

            ToastOverlay(
                toast = toast,
                onDismiss = viewModel::dismissToast,
                bottomPadding = if (detailPhotoId != null) 28.dp else 86.dp,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        // Batch Assign Collection Dialog (UX-1.3-2)
        if (showBatchCollectionDialog && selectedPhotoIds.isNotEmpty()) {
            var newColInput by remember { mutableStateOf("") }
            val ids = selectedPhotoIds.toList()
            AlertDialog(
                onDismissRequest = { showBatchCollectionDialog = false },
                containerColor = colors.surface,
                titleContentColor = colors.textPrimary,
                title = { Text("批量归入图集（${ids.size} 张）", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val options = listOf("" to MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL) +
                            customCollections.map { it.name to it.name }
                        options.forEach { (value, label) ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.subtleBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .clickable {
                                        viewModel.batchAddToCollection(ids, value)
                                        showBatchCollectionDialog = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = colors.textPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(colors.background)
                                    .border(1.dp, colors.border, RoundedCornerShape(7.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                if (newColInput.isEmpty()) {
                                    Text("或新建图集并归入…", color = colors.textMuted, fontSize = 12.sp)
                                }
                                BasicTextField(
                                    value = newColInput,
                                    onValueChange = { if (it.length <= 20) newColInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 12.sp),
                                    cursorBrush = SolidColor(colors.textPrimary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(colors.primaryButtonBg)
                                    .clickable {
                                        val clean = newColInput.trim()
                                        if (clean.isNotEmpty()) {
                                            viewModel.batchAddToCollection(ids, clean)
                                            showBatchCollectionDialog = false
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text("归入", color = colors.primaryButtonText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showBatchCollectionDialog = false }) {
                        Text("关闭", color = colors.textSecondary)
                    }
                }
            )
        }

        // Batch Add Tag Dialog (UX-1.3-2)
        if (showBatchTagDialog && selectedPhotoIds.isNotEmpty()) {
            var tagInput by remember { mutableStateOf("") }
            val ids = selectedPhotoIds.toList()
            val existingChoices = availableTags.filter { it != MuseVaultConstants.TAG_ALL }
            AlertDialog(
                onDismissRequest = { showBatchTagDialog = false },
                containerColor = colors.surface,
                titleContentColor = colors.textPrimary,
                title = { Text("批量加标签（${ids.size} 张）", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.background)
                                .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (tagInput.isEmpty()) {
                                Text("输入标签名（如：胶片参考）", color = colors.textMuted, fontSize = 13.sp)
                            }
                            BasicTextField(
                                value = tagInput,
                                onValueChange = { if (it.length <= 16) tagInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = colors.textPrimary, fontSize = 13.sp),
                                cursorBrush = SolidColor(colors.textPrimary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (existingChoices.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                existingChoices.take(12).forEach { tag ->
                                    Text(
                                        text = tag,
                                        color = colors.textSecondary,
                                        fontSize = 11.sp,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                            .clickable {
                                                viewModel.batchAddTag(ids, tag)
                                                showBatchTagDialog = false
                                            }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (tagInput.isNotBlank()) {
                                viewModel.batchAddTag(ids, tagInput)
                                showBatchTagDialog = false
                            }
                        },
                        enabled = tagInput.isNotBlank()
                    ) {
                        Text("添加", color = if (tagInput.isNotBlank()) colors.textPrimary else colors.textMuted)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBatchTagDialog = false }) {
                        Text("取消", color = colors.textSecondary)
                    }
                }
            )
        }

        // Batch Delete Confirmation Dialog (UX-1.3-2 / UX-1.3-3)
        if (showBatchDeleteDialog && selectedPhotoIds.isNotEmpty()) {
            val ids = selectedPhotoIds.toList()
            val confirmText = if (filterState.duplicateOnly) {
                "将移出 ${ids.size} 张重复副本（未选中的建议保留项将保持完好），本地原图文件也会一并清理。"
            } else {
                "将移出已选的 ${ids.size} 张照片，本地私有原图与标签关联也会一并清理。"
            }
            AlertDialog(
                onDismissRequest = { showBatchDeleteDialog = false },
                containerColor = colors.surface,
                titleContentColor = colors.textPrimary,
                textContentColor = colors.textSecondary,
                title = { Text("确认移出 ${ids.size} 张照片", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
                text = { Text(confirmText, fontSize = 13.sp, lineHeight = 20.sp) },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.batchDeletePhotos(ids)
                        showBatchDeleteDialog = false
                    }) {
                        Text("确认移出", color = colors.danger, fontWeight = FontWeight.Medium)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBatchDeleteDialog = false }) {
                        Text("取消", color = colors.textSecondary)
                    }
                }
            )
        }
    }
}
