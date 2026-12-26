package com.musevault.app.ui.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.musevault.app.GalleryFilterState
import com.musevault.app.MuseVaultConstants
import com.musevault.app.data.local.PhotoWithTags
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryScreen(
    photos: List<PhotoWithTags>,
    allPhotos: List<PhotoWithTags>,
    availableTags: List<String>,
    filterState: GalleryFilterState,
    isDarkTheme: Boolean,
    isSelectionMode: Boolean,
    selectedPhotoIds: Set<String>,
    recommendedKeepIds: Set<String>,
    hasNonRecommendedDuplicates: Boolean,
    onToggleTheme: () -> Unit,
    onToggleColorBar: () -> Unit,
    onToggleSearchBar: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectColor: (String?) -> Unit,
    onSelectTag: (String) -> Unit,
    onDeleteTagGlobally: (String) -> Unit,
    onBackFromDrilldown: () -> Unit,
    onResetFilters: () -> Unit,
    onPhotoClick: (String) -> Unit,
    onToggleLiked: (String, Boolean) -> Unit,
    onEnterSelectionMode: (String) -> Unit,
    onTogglePhotoSelection: (String) -> Unit,
    onToggleSelectAll: () -> Unit,
    onExitSelectionMode: () -> Unit,
    onSelectNonRecommendedDuplicates: () -> Unit,
    onAddPhotosToCollection: (List<String>, String) -> Unit,
    onEmptyImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors
    val haptic = LocalHapticFeedback.current
    var tagPendingDelete by remember { mutableStateOf<String?>(null) }
    var showAddPhotosSheet by remember { mutableStateOf(false) }

    val activeCustomCollection = filterState.activeCollection
        ?.takeIf { it != MuseVaultConstants.COLLECTION_FAVORITES }
    val activeColorObj = MuseVaultConstants.COLOR_FAMILIES.find { it.id == filterState.activeColor }
    val isDrilldown = filterState.activeCollection != null ||
        filterState.duplicateOnly ||
        filterState.openedFromTab != null

    val headerTitle = when {
        filterState.duplicateOnly -> "疑似重复"
        filterState.activeCollection != null -> filterState.activeCollection
        filterState.openedFromTab != null && activeColorObj != null -> "色系 · ${activeColorObj.name}"
        else -> "MuseVault"
    }
    val headerSubtitle = if (isDrilldown) "${photos.size} 张" else "瞬境"

    val colorCounts = remember(allPhotos) {
        allPhotos.groupingBy { it.photo.colorFamily }.eachCount()
    }
    val activeColorFamilies = remember(colorCounts, filterState.activeColor) {
        MuseVaultConstants.COLOR_FAMILIES.filter { family ->
            (colorCounts[family.id] ?: 0) > 0 || filterState.activeColor == family.id
        }
    }

    val allVisibleSelected = remember(photos, selectedPhotoIds) {
        photos.isNotEmpty() && photos.all { it.photo.id in selectedPhotoIds }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // 1. Top Header (Selection Mode Bar OR Normal Minimalist Header)
        if (isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "已选 ${selectedPhotoIds.size} 张",
                    color = colors.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (allVisibleSelected) "取消全选" else "全选",
                        color = colors.textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onToggleSelectAll)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        text = "取消",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.pillBg)
                            .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                            .clickable(onClick = onExitSelectionMode)
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isDrilldown) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onBackFromDrilldown),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "返回",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(2.dp))
                    }
                    Text(
                        text = headerTitle,
                        color = colors.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = headerSubtitle,
                        color = colors.textMuted,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when {
                        filterState.duplicateOnly && hasNonRecommendedDuplicates -> {
                            Text(
                                text = "选中其余副本",
                                color = colors.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.pillBg)
                                    .border(1.dp, colors.borderStrong, RoundedCornerShape(999.dp))
                                    .clickable(onClick = onSelectNonRecommendedDuplicates)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }

                        activeCustomCollection != null -> {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.pillBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                    .clickable { showAddPhotosSheet = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "添加照片",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "添加照片",
                                    color = colors.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        else -> {
                            HeaderIconButton(active = false, onClick = onToggleTheme) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = "切换主题",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    HeaderIconButton(
                        active = filterState.colorBarOpen || activeColorObj != null,
                        onClick = onToggleColorBar
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.sweepGradient(
                                        listOf(
                                            Color(0xFFD4A359),
                                            Color(0xFF6B8299),
                                            Color(0xFF3D5A4C),
                                            Color(0xFFA6443E),
                                            Color(0xFF8A8A8A),
                                            Color(0xFFD4A359)
                                        )
                                    )
                                )
                                .padding(2.5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(
                                        if (activeColorObj != null) parseHexColor(activeColorObj.hex)
                                        else colors.background
                                    )
                            )
                        }
                    }

                    HeaderIconButton(
                        active = filterState.searchOpen || filterState.searchQuery.isNotBlank(),
                        onClick = onToggleSearchBar
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "搜索",
                            tint = if (filterState.searchOpen) colors.textPrimary else colors.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // 2. Expandable Search Bar (preserved across Detail open/close; no extra collapse X)
        AnimatedVisibility(
            visible = filterState.searchOpen && !isSelectionMode,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (filterState.searchQuery.isEmpty()) {
                        Text(
                            text = "搜索标题、标签、色值或笔记",
                            color = colors.textMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = filterState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(colors.textPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (filterState.searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "清空搜索",
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onSearchQueryChange("") }
                    )
                }
            }
        }

        // 3. Dynamic 12-Color Filter Bar (preserved across Detail open/close; no extra collapse X)
        AnimatedVisibility(
            visible = filterState.colorBarOpen && !isSelectionMode,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeColorFamilies.isEmpty()) {
                    Text(
                        text = "导入图片后，将自动按主色归类筛选",
                        color = colors.textMuted,
                        fontSize = 12.sp
                    )
                } else {
                    Text(
                        text = if (activeColorObj != null) {
                            "${activeColorObj.name} (${colorCounts[activeColorObj.id] ?: 0})"
                        } else {
                            "按主色筛选"
                        },
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        items(activeColorFamilies, key = { it.id }) { family ->
                            val isSelected = filterState.activeColor == family.id
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 24.dp else 20.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier
                                                .border(2.dp, colors.textPrimary, CircleShape)
                                                .padding(2.dp)
                                                .clip(CircleShape)
                                                .background(parseHexColor(family.hex))
                                                .border(0.5.dp, colors.borderStrong, CircleShape)
                                        } else {
                                            Modifier
                                                .background(parseHexColor(family.hex))
                                                .border(0.5.dp, colors.borderStrong, CircleShape)
                                        }
                                    )
                                    .clickable { onSelectColor(family.id) }
                            )
                        }
                    }
                    if (filterState.activeColor != null) {
                        Text(
                            text = "清除",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { onSelectColor(null) }
                        )
                    }
                }
            }
        }

        // 4. Horizontal Scrollable Tag Pills
        if (!isSelectionMode && (availableTags.size > 1 || filterState.activeTag != MuseVaultConstants.TAG_ALL)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                items(availableTags, key = { it }) { tag ->
                    val selected = filterState.activeTag == tag
                    val isCustom = tag != MuseVaultConstants.TAG_ALL
                    Box(
                        modifier = Modifier
                            .widthIn(max = 148.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) colors.primaryButtonBg else colors.pillBg)
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.primaryButtonBg else colors.border,
                                shape = RoundedCornerShape(999.dp)
                            )
                            .combinedClickable(
                                onClick = { onSelectTag(tag) },
                                onLongClick = if (isCustom) {
                                    { tagPendingDelete = tag }
                                } else null
                            )
                            .padding(horizontal = 13.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = tag,
                            color = if (selected) colors.primaryButtonText else colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 5. Subtle Active Filter Summary
        val hasExtraFilter = filterState.activeTag != MuseVaultConstants.TAG_ALL ||
            filterState.activeColor != null ||
            filterState.searchQuery.isNotBlank()
        if (!isSelectionMode && hasExtraFilter) {
            val parts = buildList {
                if (filterState.activeTag != MuseVaultConstants.TAG_ALL) add(filterState.activeTag)
                filterState.activeColor?.let { cid ->
                    MuseVaultConstants.COLOR_FAMILIES.find { it.id == cid }?.let { add(it.name) }
                }
                if (filterState.searchQuery.isNotBlank()) add("“${filterState.searchQuery.trim()}”")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${parts.joinToString(" · ")}  (${photos.size})",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "重置筛选",
                    color = colors.textPrimary,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onResetFilters)
                )
            }
        }

        // 6. Dual-Column Borderless Masonry Grid or Empty State
        if (photos.isEmpty()) {
            val isEmptyCustomCollection = activeCustomCollection != null && !hasExtraFilter && allPhotos.isNotEmpty()
            val isEmptyDuplicates = filterState.duplicateOnly && !hasExtraFilter
            val primaryAction = allPhotos.isEmpty() || isEmptyCustomCollection

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 32.dp, vertical = 64.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = when {
                            allPhotos.isEmpty() -> "你的灵感库还是空的\n点击下方 + 批量导入摄影参考"
                            isEmptyDuplicates -> "当前已无疑似重复照片"
                            isEmptyCustomCollection -> "图集「$activeCustomCollection」暂无照片\n可直接从画廊挑选照片批量加入"
                            filterState.activeCollection != null && !hasExtraFilter -> "「${filterState.activeCollection}」暂无照片"
                            else -> "当前筛选条件下暂无灵感画面"
                        },
                        color = colors.textSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (primaryAction) colors.primaryButtonBg else Color.Transparent)
                            .border(
                                1.dp,
                                if (primaryAction) colors.primaryButtonBg else colors.borderStrong,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable(
                                onClick = when {
                                    allPhotos.isEmpty() -> onEmptyImportClick
                                    isEmptyDuplicates -> onBackFromDrilldown
                                    isEmptyCustomCollection -> { { showAddPhotosSheet = true } }
                                    else -> onResetFilters
                                }
                            )
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = when {
                                allPhotos.isEmpty() -> "导入本地图片"
                                isEmptyDuplicates -> "返回策展"
                                isEmptyCustomCollection -> "+ 添加照片"
                                else -> "查看全部画廊"
                            },
                            color = if (primaryAction) colors.primaryButtonText else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        } else {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(2),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 112.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalItemSpacing = 8.dp,
                modifier = Modifier.fillMaxSize()
            ) {
                items(photos, key = { it.photo.id }) { item ->
                    val id = item.photo.id
                    GalleryPhotoCard(
                        item = item,
                        isSelectionMode = isSelectionMode,
                        isSelected = id in selectedPhotoIds,
                        showRecommendedKeepBadge = filterState.duplicateOnly && id in recommendedKeepIds,
                        onClick = {
                            if (isSelectionMode) onTogglePhotoSelection(id)
                            else onPhotoClick(id)
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (isSelectionMode) onTogglePhotoSelection(id)
                            else onEnterSelectionMode(id)
                        },
                        onToggleLiked = { onToggleLiked(id, item.photo.liked) }
                    )
                }
            }
        }
    }

    // Batch Add Existing Photos to Custom Collection Sheet
    if (showAddPhotosSheet && activeCustomCollection != null) {
        AddPhotosToCollectionSheet(
            collectionName = activeCustomCollection,
            allPhotos = allPhotos,
            onDismiss = { showAddPhotosSheet = false },
            onConfirm = { selectedIds ->
                onAddPhotosToCollection(selectedIds, activeCustomCollection)
                showAddPhotosSheet = false
            }
        )
    }

    // Confirm Global Tag Delete Dialog
    val pendingTag = tagPendingDelete
    if (pendingTag != null) {
        AlertDialog(
            onDismissRequest = { tagPendingDelete = null },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text("删除标签 $pendingTag", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = { Text("将从所有已关联的照片中移除该标签，照片本身不会被删除。", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteTagGlobally(pendingTag)
                    tagPendingDelete = null
                }) {
                    Text("删除", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { tagPendingDelete = null }) {
                    Text("取消", color = colors.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPhotosToCollectionSheet(
    collectionName: String,
    allPhotos: List<PhotoWithTags>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    val colors = MuseVaultTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val candidates = remember(allPhotos, collectionName) {
        allPhotos.filter { it.photo.collection != collectionName }
    }
    var selectedIds by remember(collectionName) { mutableStateOf(emptySet<String>()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.drawer,
        contentColor = colors.textPrimary,
        scrimColor = colors.background.copy(alpha = 0.65f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.handle)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "添加照片到「$collectionName」",
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "已选 ${selectedIds.size} 张",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
            }

            Spacer(Modifier.height(14.dp))

            if (candidates.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (allPhotos.isEmpty()) "画廊暂无照片，请先导入图片" else "画廊中的照片已全部在此图集中",
                        color = colors.textMuted,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(candidates, key = { it.photo.id }) { item ->
                        val id = item.photo.id
                        val isSelected = id in selectedIds
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.elevated)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(2.dp, colors.primaryButtonBg, RoundedCornerShape(4.dp))
                                    } else {
                                        Modifier.border(0.5.dp, colors.border, RoundedCornerShape(4.dp))
                                    }
                                )
                                .clickable {
                                    selectedIds = if (isSelected) selectedIds - id else selectedIds + id
                                }
                        ) {
                            AsyncImage(
                                model = File(item.photo.filePath),
                                contentDescription = item.photo.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) colors.primaryButtonBg else Color.Black.copy(alpha = 0.42f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isSelected) colors.primaryButtonBg else Color.White.copy(alpha = 0.7f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "已选中",
                                        tint = colors.primaryButtonText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .alpha(if (selectedIds.isNotEmpty()) 1f else 0.42f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primaryButtonBg)
                        .clickable(enabled = selectedIds.isNotEmpty()) {
                            onConfirm(selectedIds.toList())
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (selectedIds.isNotEmpty()) "加入图集（已选 ${selectedIds.size} 张）" else "请选择要加入的照片",
                        color = colors.primaryButtonText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryPhotoCard(
    item: PhotoWithTags,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showRecommendedKeepBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleLiked: () -> Unit
) {
    val colors = MuseVaultTheme.colors
    val photo = item.photo

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(colors.surface)
            .then(
                if (isSelectionMode && isSelected) {
                    Modifier.border(2.dp, colors.primaryButtonBg, RoundedCornerShape(4.dp))
                } else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        AsyncImage(
            model = File(photo.filePath),
            contentDescription = photo.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(photo.aspectRatio())
        )

        // Subtle "建议保留" micro-badge only inside duplicateOnly drilldown (UX-1.3-3)
        if (showRecommendedKeepBadge) {
            Text(
                text = "建议保留",
                color = colors.toastText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.toastBg)
                    .border(0.5.dp, colors.toastBorder, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) colors.primaryButtonBg else Color.Black.copy(alpha = 0.42f)
                    )
                    .border(
                        1.dp,
                        if (isSelected) colors.primaryButtonBg else Color.White.copy(alpha = 0.72f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已选中",
                        tint = colors.primaryButtonText,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(28.dp)
                    .alpha(if (photo.liked) 1f else 0.48f)
                    .clip(CircleShape)
                    .background(if (photo.liked) colors.cardHeartLikedBg else colors.cardHeartBg)
                    .clickable(onClick = onToggleLiked),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (photo.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = if (photo.liked) "取消收藏" else "收藏",
                    tint = if (photo.liked) colors.heartActive else colors.cardHeartIcon,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun HeaderIconButton(
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MuseVaultTheme.colors
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) colors.pillBg else Color.Transparent)
            .then(if (active) Modifier.border(1.dp, colors.border, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
