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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    incomingSharedUri: Uri?,
    onConsumedSharedUri: () -> Unit,
    onThemeChanged: (Boolean) -> Unit
) {
    val isDarkTheme by viewModel.isDarkTheme.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val filterState by viewModel.filterState.collectAsStateWithLifecycle()
    val allPhotos by viewModel.allPhotos.collectAsStateWithLifecycle()
    val filteredPhotos by viewModel.filteredPhotos.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val detailPhotoId by viewModel.detailPhotoId.collectAsStateWithLifecycle()
    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()

    LaunchedEffect(isDarkTheme) {
        onThemeChanged(isDarkTheme)
    }

    LaunchedEffect(incomingSharedUri) {
        if (incomingSharedUri != null) {
            viewModel.prepareImportFromUri(incomingSharedUri)
            onConsumedSharedUri()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareImportFromUri(uri)
        }
    }

    val launchPicker = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    MuseVaultTheme(darkTheme = isDarkTheme) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Main Tab Screens
            when (activeTab) {
                MainTab.GALLERY -> {
                    GalleryScreen(
                        photos = filteredPhotos,
                        totalVaultCount = allPhotos.size,
                        availableTags = availableTags,
                        filterState = filterState,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = viewModel::toggleTheme,
                        onToggleColorBar = viewModel::toggleColorBar,
                        onToggleSearchBar = viewModel::toggleSearchBar,
                        onSearchQueryChange = viewModel::setSearchQuery,
                        onSelectColor = viewModel::selectColor,
                        onSelectTag = viewModel::selectTag,
                        onClearCollection = viewModel::clearCollection,
                        onResetFilters = viewModel::resetFilters,
                        onPhotoClick = viewModel::openDetail,
                        onToggleLiked = viewModel::toggleLiked,
                        onEmptyImportClick = launchPicker
                    )
                }

                MainTab.COLLECTIONS -> {
                    CollectionsScreen(
                        allPhotos = allPhotos,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = viewModel::toggleTheme,
                        onOpenCollection = viewModel::openCollection,
                        onOpenColorFamily = viewModel::openColorFromArchive
                    )
                }
            }

            // Floating Frosted Glass Bottom Navigation
            if (detailPhotoId == null) {
                FloatingBottomNav(
                    activeTab = activeTab,
                    onSelectTab = viewModel::selectTab,
                    onImportClick = launchPicker,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            // Fullscreen Immersive Detail Overlay
            AnimatedVisibility(
                visible = detailPhotoId != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                val targetId = detailPhotoId
                if (targetId != null) {
                    val detailList = filteredPhotos.ifEmpty { allPhotos }
                    DetailScreen(
                        photos = detailList,
                        initialPhotoId = targetId,
                        onBack = viewModel::closeDetail,
                        onToggleLiked = viewModel::toggleLiked,
                        onAddTag = viewModel::addTag,
                        onRemoveTag = viewModel::removeTag,
                        onUpdateNote = viewModel::updateNote,
                        onDeletePhoto = viewModel::deletePhoto,
                        onShowToast = { msg, hex -> viewModel.showToast(msg, hex) }
                    )
                }
            }

            // Quick Import Bottom Sheet (PickVisualMedia / ACTION_SEND)
            val currentImport = pendingImport
            if (currentImport != null) {
                QuickImportSheet(
                    pending = currentImport,
                    onDismiss = viewModel::dismissImport,
                    onConfirmImport = { tags, collection, note ->
                        viewModel.confirmImport(tags, collection, note)
                    }
                )
            }

            // Top Actionable Capsule Toast
            ToastOverlay(
                toast = toast,
                onDismiss = viewModel::dismissToast,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}
