package com.musevault.app.ui.collections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.musevault.app.MuseVaultConstants
import com.musevault.app.data.local.CollectionEntity
import com.musevault.app.data.local.PhotoWithTags
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor
import java.io.File

private data class CollectionCardItem(
    val name: String,
    val isSystem: Boolean,
    val photos: List<PhotoWithTags>
)

@Composable
fun CollectionsScreen(
    allPhotos: List<PhotoWithTags>,
    customCollections: List<CollectionEntity>,
    duplicateCount: Int,
    isRecalibratingColors: Boolean,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenColorFamily: (String) -> Unit,
    onOpenDuplicates: () -> Unit,
    onRecalibrateColors: () -> Unit,
    onCreateCollection: (String) -> Unit,
    onRenameCollection: (String, String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors

    var showCreateDialog by remember { mutableStateOf(false) }
    var renamingTarget by remember { mutableStateOf<String?>(null) }
    var deletingTarget by remember { mutableStateOf<String?>(null) }

    val cards = remember(allPhotos, customCollections) {
        buildList {
            add(
                CollectionCardItem(
                    name = MuseVaultConstants.COLLECTION_FAVORITES,
                    isSystem = true,
                    photos = allPhotos.filter { it.photo.liked }
                )
            )
            customCollections.forEach { col ->
                add(
                    CollectionCardItem(
                        name = col.name,
                        isSystem = false,
                        photos = allPhotos.filter { it.photo.collection == col.name }
                    )
                )
            }
        }
    }

    val nonEmptyColorFamilies = remember(allPhotos) {
        MuseVaultConstants.COLOR_FAMILIES
            .map { family -> family to allPhotos.count { it.photo.colorFamily == family.id } }
            .filter { (_, count) -> count > 0 }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "策展",
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.6.sp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "COLLECTIONS",
                    color = colors.textMuted,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "${allPhotos.size} FRAMES",
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleTheme),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "切换主题",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 112.dp)
        ) {
            // Section 1: Curated Collections + Create New
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "图集策展",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.pillBg)
                        .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                        .clickable { showCreateDialog = true }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "新建图集",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "新建图集",
                        color = colors.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val rows = cards.chunked(2)
                rows.forEachIndexed { rowIdx, rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { card ->
                            CollectionMosaicCard(
                                card = card,
                                onClick = { onOpenCollection(card.name) },
                                onRename = { renamingTarget = card.name },
                                onDelete = { deletingTarget = card.name },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) {
                            if (rowIdx == rows.lastIndex) {
                                NewCollectionPlaceholderCard(
                                    onClick = { showCreateDialog = true },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Section 2: Dynamic Chromatic Index (only non-empty color families)
            SectionHeader(title = "色系谱系", trailing = "CHROMATIC INDEX")

            if (nonEmptyColorFamilies.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "导入图片后，将自动提取主色并生成色系谱系",
                        color = colors.textMuted,
                        fontSize = 12.sp
                    )
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    nonEmptyColorFamilies.forEach { (family, count) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .clickable { onOpenColorFamily(family.id) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(parseHexColor(family.hex))
                                        .border(1.dp, colors.borderStrong, RoundedCornerShape(4.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = family.name,
                                        color = colors.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = family.desc,
                                        color = colors.textMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = count.toString(),
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Section 3: Minimalist Local Storage & Conditional Duplicate Cleanup Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "纯本地离线存储 · ${if (isDarkTheme) "暗黑模式" else "浅色模式"}",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "图片与 Room 索引均保存于本机私有目录，无云端上传",
                        color = colors.textMuted,
                        fontSize = 11.sp
                    )
                }

                if (allPhotos.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.border)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isRecalibratingColors, onClick = onRecalibrateColors)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (isRecalibratingColors) "正在重新校准色系…" else "重新校准色系",
                            color = if (isRecalibratingColors) colors.textMuted else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "重新校准色系",
                            tint = colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (duplicateCount > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.border)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenDuplicates)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "发现 $duplicateCount 张疑似重复 · 点击整理",
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "整理疑似重复",
                            tint = colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    // Create Collection Dialog
    if (showCreateDialog) {
        CollectionNameDialog(
            title = "新建图集",
            initialValue = "",
            confirmLabel = "创建",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                onCreateCollection(name)
                showCreateDialog = false
            }
        )
    }

    // Rename Collection Dialog
    val targetRename = renamingTarget
    if (targetRename != null) {
        CollectionNameDialog(
            title = "重命名图集",
            initialValue = targetRename,
            confirmLabel = "保存",
            onDismiss = { renamingTarget = null },
            onConfirm = { newName ->
                onRenameCollection(targetRename, newName)
                renamingTarget = null
            }
        )
    }

    // Delete Collection Confirm Dialog
    val targetDelete = deletingTarget
    if (targetDelete != null) {
        AlertDialog(
            onDismissRequest = { deletingTarget = null },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text("删除图集「$targetDelete」", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = { Text("仅删除图集分组，该图集内的照片将保留在画廊中。", fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteCollection(targetDelete)
                    deletingTarget = null
                }) {
                    Text("删除", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTarget = null }) {
                    Text("取消", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun CollectionNameDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val colors = MuseVaultTheme.colors
    var input by remember(initialValue) { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.textPrimary,
        title = { Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium) },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.background)
                    .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (input.isEmpty()) {
                    Text("输入图集名称（如：胶片色调参考）", color = colors.textMuted, fontSize = 13.sp)
                }
                BasicTextField(
                    value = input,
                    onValueChange = { if (it.length <= 20) input = it },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(colors.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (input.isNotBlank()) onConfirm(input) },
                enabled = input.isNotBlank()
            ) {
                Text(confirmLabel, color = if (input.isNotBlank()) colors.textPrimary else colors.textMuted)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun SectionHeader(title: String, trailing: String) {
    val colors = MuseVaultTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = colors.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.8.sp
        )
        Text(
            text = trailing,
            color = colors.textMuted,
            fontSize = 11.sp,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
private fun CollectionMosaicCard(
    card: CollectionCardItem,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors
    val p0 = card.photos.getOrNull(0)?.photo?.filePath
    val p1 = card.photos.getOrNull(1)?.photo?.filePath ?: p0
    val p2 = card.photos.getOrNull(2)?.photo?.filePath ?: p0
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface)
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(114.dp)
                .background(colors.elevated),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MosaicTile(
                filePath = p0,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                MosaicTile(
                    filePath = p1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
                MosaicTile(
                    filePath = p2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = if (card.isSystem) 12.dp else 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = card.name,
                color = colors.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = card.photos.size.toString(),
                color = colors.textMuted,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
            if (!card.isSystem) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable { menuExpanded = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "管理图集",
                            tint = colors.textMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier
                            .background(colors.surface)
                            .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名", color = colors.textPrimary, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = colors.textSecondary, modifier = Modifier.size(15.dp)) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除图集", color = colors.danger, fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = colors.danger, modifier = Modifier.size(15.dp)) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NewCollectionPlaceholderCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors
    Box(
        modifier = modifier
            .height(152.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.subtleBg)
            .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "新建图集",
                tint = colors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = "新建图集",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun MosaicTile(filePath: String?, modifier: Modifier = Modifier) {
    val colors = MuseVaultTheme.colors
    if (filePath != null) {
        AsyncImage(
            model = File(filePath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(colors.elevated)
        )
    } else {
        Box(modifier = modifier.background(colors.elevated))
    }
}
