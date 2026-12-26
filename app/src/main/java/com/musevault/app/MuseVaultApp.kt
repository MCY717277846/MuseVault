package com.musevault.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musevault.app.ui.collections.CollectionsScreen
import com.musevault.app.ui.components.FloatingBottomNav
import com.musevault.app.ui.components.MainTab
import com.musevault.app.ui.components.ToastOverlay
import com.musevault.app.ui.detail.DetailScreen
import com.musevault.app.ui.gallery.GalleryScreen
import com.musevault.app.ui.importsheet.QuickImportSheet
import com.musevault.app.ui.theme.MuseVaultTheme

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
    val duplicatePhotoIds by viewModel.duplicatePhotoIds.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val customCollections by viewModel.customCollections.collectAsStateWithLifecycle()
    val detailPhotoId by viewModel.detailPhotoId.collectAsStateWithLifecycle()
    val pendingImportBatch by viewModel.pendingImportBatch.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    var isPickerLaunching by remember { mutableStateOf(false) }
    var detailPhotoIdsSnapshot by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(isDarkTheme) {
        onThemeChanged(isDarkTheme)
    }

    LaunchedEffect(incomingSharedUris) {
        if (incomingSharedUris.isNotEmpty()) {
            viewModel.prepareImportFromUris(incomingSharedUris)
            onConsumedSharedUris()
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
        Box(modifier = Modifier.fillMaxSize()) {
            when (activeTab) {
                MainTab.GALLERY -> {
                    GalleryScreen(
                        photos = filteredPhotos,
                        allPhotos = allPhotos,
                        availableTags = availableTags,
                        filterState = filterState,
                        isDarkTheme = isDarkTheme,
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
                        onAddPhotosToCollection = viewModel::addPhotosToCollection,
                        onEmptyImportClick = launchPicker
                    )
                }

                MainTab.COLLECTIONS -> {
                    CollectionsScreen(
                        allPhotos = allPhotos,
                        customCollections = customCollections,
                        duplicateCount = duplicatePhotoIds.size,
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

            if (detailPhotoId == null) {
                FloatingBottomNav(
                    activeTab = activeTab,
                    onSelectTab = viewModel::selectTab,
                    onImportClick = launchPicker,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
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
    }
}
