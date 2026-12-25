package com.musevault.app.ui.gallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun GalleryScreen(
    photos: List<PhotoWithTags>,
    totalVaultCount: Int,
    availableTags: List<String>,
    filterState: GalleryFilterState,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onToggleColorBar: () -> Unit,
    onToggleSearchBar: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectColor: (String?) -> Unit,
    onSelectTag: (String) -> Unit,
    onClearCollection: () -> Unit,
    onResetFilters: () -> Unit,
    onPhotoClick: (String) -> Unit,
    onToggleLiked: (String, Boolean) -> Unit,
    onEmptyImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // 1. Minimalist Top Header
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
                if (filterState.activeCollection != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClearCollection),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "返回画廊",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    text = filterState.activeCollection ?: "MuseVault",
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
                    text = if (filterState.activeCollection != null) "${photos.size} 张" else "瞬境",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                HeaderIconButton(
                    active = false,
                    onClick = onToggleTheme
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "切换主题",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Color Spectrum Ring Trigger
                val activeColorObj = MuseVaultConstants.COLOR_FAMILIES.find { it.id == filterState.activeColor }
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

        // 2. Expandable Search Bar
        AnimatedVisibility(
            visible = filterState.searchOpen,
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
                            text = "搜索标签、光影笔记、镜头参数…",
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
                        textStyle = TextStyle(
                            color = colors.textPrimary,
                            fontSize = 13.sp
                        ),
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

        // 3. Expandable 5-Color Dot Filter Bar
        AnimatedVisibility(
            visible = filterState.colorBarOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            val activeColorObj = MuseVaultConstants.COLOR_FAMILIES.find { it.id == filterState.activeColor }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (activeColorObj != null) "色系 · ${activeColorObj.name}" else "按色系筛选",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MuseVaultConstants.COLOR_FAMILIES.forEach { family ->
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
                                    } else {
                                        Modifier.border(1.dp, colors.borderStrong, CircleShape)
                                    }
                                )
                                .clip(CircleShape)
                                .background(parseHexColor(family.hex))
                                .clickable { onSelectColor(family.id) }
                        )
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
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp)
        ) {
            items(availableTags, key = { it }) { tag ->
                val selected = filterState.activeTag == tag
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
                        .clickable { onSelectTag(tag) }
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

        // 5. Subtle Active Filter Summary
        val hasExtraFilter = filterState.activeTag != MuseVaultConstants.TAG_ALL ||
            filterState.activeColor != null ||
            filterState.searchQuery.isNotBlank()
        if (hasExtraFilter) {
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
                        text = if (totalVaultCount == 0) {
                            "你的灵感库还是空的\n点击下方 + 导入第一张摄影参考"
                        } else {
                            "当前筛选条件下暂无灵感画面"
                        },
                        color = colors.textSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (totalVaultCount == 0) colors.primaryButtonBg else Color.Transparent)
                            .border(
                                1.dp,
                                if (totalVaultCount == 0) colors.primaryButtonBg else colors.borderStrong,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable(
                                onClick = if (totalVaultCount == 0) onEmptyImportClick else onResetFilters
                            )
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (totalVaultCount == 0) "导入本地图片" else "查看全部画廊",
                            color = if (totalVaultCount == 0) colors.primaryButtonText else colors.textPrimary,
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
                    GalleryPhotoCard(
                        item = item,
                        onClick = { onPhotoClick(item.photo.id) },
                        onToggleLiked = { onToggleLiked(item.photo.id, item.photo.liked) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GalleryPhotoCard(
    item: PhotoWithTags,
    onClick: () -> Unit,
    onToggleLiked: () -> Unit
) {
    val colors = MuseVaultTheme.colors
    val photo = item.photo

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(colors.surface)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = File(photo.filePath),
            contentDescription = photo.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(photo.aspectRatio())
        )

        // Subtle always-clickable heart in bottom-right corner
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
