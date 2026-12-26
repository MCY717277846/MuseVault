package com.musevault.app.ui.detail

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.musevault.app.MuseVaultConstants
import com.musevault.app.data.local.CollectionEntity
import com.musevault.app.data.local.PhotoEntity
import com.musevault.app.data.local.PhotoWithTags
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    photos: List<PhotoWithTags>,
    initialPhotoId: String,
    existingTags: List<String>,
    customCollections: List<CollectionEntity>,
    onBack: () -> Unit,
    onToggleLiked: (String, Boolean) -> Unit,
    onAddTag: (String, String) -> Unit,
    onRemoveTag: (String, String) -> Unit,
    onUpdateNote: (String, String) -> Unit,
    onUpdateTitle: (String, String) -> Unit,
    onUpdateCollection: (String, String) -> Unit,
    onUpdateColorFamily: (String, String) -> Unit,
    onOpenSameColor: (String) -> Unit,
    onDeletePhoto: (PhotoEntity) -> Unit,
    onShowToast: (String, String) -> Unit
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val colors = MuseVaultTheme.colors
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current

    val initialIndex = remember(initialPhotoId) {
        photos.indexOfFirst { it.photo.id == initialPhotoId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { photos.size })
    val safePage = pagerState.currentPage.coerceIn(0, photos.lastIndex)
    val currentItem = photos[safePage]
    val currentPhoto = currentItem.photo

    LaunchedEffect(photos.size) {
        if (photos.isNotEmpty() && pagerState.currentPage > photos.lastIndex) {
            pagerState.scrollToPage(photos.lastIndex)
        }
    }

    var chromeHidden by remember { mutableStateOf(false) }
    var showFullscreenCue by remember { mutableStateOf(false) }
    var drawerExpanded by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showCollectionDialog by remember { mutableStateOf(false) }
    var showColorDialog by remember { mutableStateOf(false) }
    var showExifDialog by remember { mutableStateOf(false) }

    // Editing states decoupled cleanly from HorizontalPager page switches
    var copiedHex by remember { mutableStateOf<String?>(null) }
    var tagAdderOpen by remember { mutableStateOf(false) }
    var newTagInput by remember { mutableStateOf("") }
    var editingNote by remember { mutableStateOf(false) }
    var noteDraft by remember { mutableStateOf(currentPhoto.note) }
    var hadNoteFocus by remember { mutableStateOf(false) }

    LaunchedEffect(currentPhoto.id) {
        copiedHex = null
        tagAdderOpen = false
        newTagInput = ""
        editingNote = false
        hadNoteFocus = false
        noteDraft = currentPhoto.note
        focusManager.clearFocus()
    }

    LaunchedEffect(currentPhoto.note) {
        if (!editingNote) {
            noteDraft = currentPhoto.note
        }
    }

    // Auto-reset swatch highlight & HEX badge 1.8s after copy (BUG-1.2-1)
    LaunchedEffect(copiedHex) {
        if (copiedHex != null) {
            delay(1_800L)
            copiedHex = null
        }
    }

    // Subtle fullscreen edge cue: fades out automatically after 1.8s without Toast spam
    LaunchedEffect(chromeHidden) {
        if (chromeHidden) {
            showFullscreenCue = true
            delay(1_800L)
            showFullscreenCue = false
        } else {
            showFullscreenCue = false
        }
    }

    BackHandler {
        if (chromeHidden) {
            chromeHidden = false
        } else {
            onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.detailBackground)
            .imePadding()
    ) {
        // 1. Fullscreen Swipeable Photo Pager with Safe Insets
        HorizontalPager(
            state = pagerState,
            key = { page -> photos.getOrNull(page)?.photo?.id ?: page },
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusManager.clearFocus()
                    chromeHidden = !chromeHidden
                }
        ) { page ->
            val item = photos.getOrNull(page) ?: return@HorizontalPager
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (chromeHidden) {
                            Modifier.padding(vertical = 8.dp)
                        } else {
                            Modifier
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(top = 64.dp, bottom = 152.dp)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = File(item.photo.filePath),
                    contentDescription = item.photo.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 2. Restrained Auto-Fading Fullscreen Exit Cue (No Toast spam)
        AnimatedVisibility(
            visible = chromeHidden && showFullscreenCue,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
            Text(
                text = "轻触画面退出全屏",
                color = colors.textSecondary.copy(alpha = 0.78f),
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.detailButtonBg)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        // 3. Floating Top Bar with Soft Scrim Gradient
        AnimatedVisibility(
            visible = !chromeHidden,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.detailBackground.copy(alpha = 0.86f),
                                colors.detailBackground.copy(alpha = 0.42f),
                                Color.Transparent
                            )
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DetailCircleButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "返回",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Text(
                        text = "${safePage + 1} / ${photos.size}",
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DetailCircleButton(
                            onClick = { onToggleLiked(currentPhoto.id, currentPhoto.liked) }
                        ) {
                            Icon(
                                imageVector = if (currentPhoto.liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "收藏",
                                tint = if (currentPhoto.liked) colors.heartActive else colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box {
                            DetailCircleButton(onClick = { moreMenuOpen = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "更多",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = moreMenuOpen,
                                onDismissRequest = { moreMenuOpen = false },
                                modifier = Modifier
                                    .background(colors.surface)
                                    .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                            ) {
                                DropdownMenuItem(
                                    text = { Text("修改归属图集", color = colors.textPrimary, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.CollectionsBookmark, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        moreMenuOpen = false
                                        showCollectionDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("重命名作品", color = colors.textPrimary, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Edit, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        moreMenuOpen = false
                                        showRenameDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("复制完整 5 色卡", color = colors.textPrimary, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.ContentCopy, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        moreMenuOpen = false
                                        val paletteList = currentPhoto.paletteList()
                                        clipboardManager.setText(AnnotatedString(paletteList.joinToString(" · ")))
                                        onShowToast("已复制完整 5 色卡方案", paletteList.firstOrNull() ?: "#F5F5F5")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("纯净全屏视图", color = colors.textPrimary, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Fullscreen, null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        moreMenuOpen = false
                                        chromeHidden = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("移出灵感库", color = colors.danger, fontSize = 13.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.DeleteOutline, null, tint = colors.danger, modifier = Modifier.size(16.dp))
                                    },
                                    onClick = {
                                        moreMenuOpen = false
                                        onDeletePhoto(currentPhoto)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Bottom Expandable / Collapsible Info Drawer
        AnimatedVisibility(
            visible = !chromeHidden,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            var handleDragAccum by remember { mutableFloatStateOf(0f) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(colors.drawer)
                    .border(1.dp, colors.border, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .navigationBarsPadding()
                    .animateContentSize()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 18.dp)
            ) {
                // Drag Handle Area ONLY responds to vertical drag
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = { handleDragAccum = 0f },
                                onVerticalDrag = { _, dragAmount -> handleDragAccum += dragAmount },
                                onDragEnd = {
                                    if (handleDragAccum < -28f) drawerExpanded = true
                                    else if (handleDragAccum > 28f) drawerExpanded = false
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { drawerExpanded = !drawerExpanded }
                        .padding(top = 10.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.handle)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showRenameDialog = true }
                        ) {
                            Text(
                                text = currentPhoto.title,
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "重命名",
                                tint = colors.textMuted,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (drawerExpanded) "收起信息 ↓" else "展开参数与笔记 ↑",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                // 5-Color Auto-Extracted Swatch Strip
                val swatches = currentPhoto.paletteList()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    swatches.forEach { hex ->
                        val isCopied = copiedHex == hex
                        Box(
                            modifier = Modifier
                                .weight(if (isCopied) 1.45f else 1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(parseHexColor(hex))
                                .border(
                                    width = if (isCopied) 1.5.dp else 1.dp,
                                    color = if (isCopied) colors.textPrimary else colors.border,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    copiedHex = hex
                                    clipboardManager.setText(AnnotatedString(hex))
                                    onShowToast("已复制色值 $hex", hex)
                                },
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            if (isCopied) {
                                Text(
                                    text = hex,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .padding(bottom = 3.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(Color.Black.copy(alpha = 0.56f))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Expanded Content (independently scrollable)
                if (drawerExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 330.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Collection Assignment Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.subtleBg)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .clickable { showCollectionDialog = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CollectionsBookmark,
                                    contentDescription = null,
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = currentPhoto.collection.ifBlank { MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL },
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "修改图集",
                                color = colors.textSecondary,
                                fontSize = 12.sp
                            )
                        }

                        // Tags Row
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            currentItem.tags.forEach { tag ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.pillBg)
                                        .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                        .padding(start = 10.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = tag,
                                        color = colors.textPrimary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "×",
                                        color = colors.textMuted,
                                        fontSize = 13.sp,
                                        modifier = Modifier.clickable {
                                            onRemoveTag(currentPhoto.id, tag)
                                        }
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .border(1.dp, colors.borderStrong, RoundedCornerShape(999.dp))
                                    .clickable { tagAdderOpen = !tagAdderOpen }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "+ 标签",
                                    color = colors.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            val currentColorInfo = MuseVaultConstants.colorFamilyById(currentPhoto.colorFamily)
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.subtleBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                    .clickable { showColorDialog = true }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(currentColorInfo?.hex ?: "#8A8A8A"))
                                        .border(0.5.dp, colors.borderStrong, CircleShape)
                                )
                                Text(
                                    text = "主色：${currentColorInfo?.name ?: "灰"}",
                                    color = colors.textMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        // Inline Tag Adder (Room existing tags + lightweight local rule suggestions)
                        if (tagAdderOpen) {
                            val localSuggestions = remember(currentPhoto.id, currentItem.tags, existingTags) {
                                val fromRoom = existingTags.filter { it != MuseVaultConstants.TAG_ALL && it !in currentItem.tags }
                                val fromRules = MuseVaultConstants
                                    .suggestLocalTags(currentPhoto.colorFamily, currentPhoto.width, currentPhoto.height)
                                    .filter { it !in currentItem.tags }
                                (fromRoom + fromRules).distinct().take(10)
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.subtleBg)
                                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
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
                                        if (newTagInput.isEmpty()) {
                                            Text("输入新标签（如：胶片颗粒）", color = colors.textMuted, fontSize = 12.sp)
                                        }
                                        BasicTextField(
                                            value = newTagInput,
                                            onValueChange = { if (it.length <= 16) newTagInput = it },
                                            singleLine = true,
                                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 12.sp),
                                            cursorBrush = SolidColor(colors.textPrimary),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                            keyboardActions = KeyboardActions(onDone = {
                                                onAddTag(currentPhoto.id, newTagInput)
                                                newTagInput = ""
                                            }),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(colors.primaryButtonBg)
                                            .clickable {
                                                onAddTag(currentPhoto.id, newTagInput)
                                                newTagInput = ""
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "添加",
                                            color = colors.primaryButtonText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                if (localSuggestions.isNotEmpty()) {
                                    Text(
                                        text = "可选标签 / 本地推荐",
                                        color = colors.textMuted,
                                        fontSize = 11.sp
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        localSuggestions.forEach { s ->
                                            Text(
                                                text = s,
                                                color = colors.textSecondary,
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                                                    .clickable { onAddTag(currentPhoto.id, s) }
                                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // EXIF Monospace Row (tap to inspect full EXIF & resolution)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.subtleBg)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .clickable { showExifDialog = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = currentPhoto.exifParams,
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = currentPhoto.cameraModel,
                                color = colors.textMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(0.55f, fill = false)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "›",
                                color = colors.textMuted,
                                fontSize = 13.sp
                            )
                        }

                        // Inspiration Note Box
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.subtleBg)
                                .border(
                                    1.dp,
                                    if (editingNote) colors.borderStrong else colors.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { editingNote = true }
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = "灵感备注", color = colors.textMuted, fontSize = 12.sp)
                                if (editingNote) {
                                    Text(
                                        text = "保存",
                                        color = colors.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.clickable {
                                            editingNote = false
                                            hadNoteFocus = false
                                            focusManager.clearFocus()
                                            onUpdateNote(currentPhoto.id, noteDraft)
                                        }
                                    )
                                } else {
                                    Text(text = "点击编辑", color = colors.textMuted, fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            if (editingNote) {
                                BasicTextField(
                                    value = noteDraft,
                                    onValueChange = { if (it.length <= 240) noteDraft = it },
                                    textStyle = TextStyle(
                                        color = colors.textPrimary,
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp
                                    ),
                                    cursorBrush = SolidColor(colors.textPrimary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                hadNoteFocus = true
                                            } else if (hadNoteFocus && editingNote) {
                                                editingNote = false
                                                hadNoteFocus = false
                                                onUpdateNote(currentPhoto.id, noteDraft)
                                            }
                                        }
                                )
                            } else {
                                Text(
                                    text = currentPhoto.note.ifBlank { "点击记下一瞬间的光影、构图或情绪参考…" },
                                    color = if (currentPhoto.note.isBlank()) colors.textMuted else colors.textPrimary.copy(alpha = 0.88f),
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Rename Photo Dialog
    if (showRenameDialog) {
        var titleInput by remember(currentPhoto.id, currentPhoto.title) { mutableStateOf(currentPhoto.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            title = { Text("重命名作品", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.background)
                        .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (titleInput.isEmpty()) {
                        Text("输入作品名称", color = colors.textMuted, fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = titleInput,
                        onValueChange = { if (it.length <= 40) titleInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(colors.textPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateTitle(currentPhoto.id, titleInput)
                    showRenameDialog = false
                }) {
                    Text("保存", color = colors.textPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("取消", color = colors.textSecondary)
                }
            }
        )
    }

    // Modify Collection Assignment Dialog
    if (showCollectionDialog) {
        var newColInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCollectionDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            title = { Text("修改归属图集", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val options = listOf("" to MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL) +
                        customCollections.map { it.name to it.name }

                    options.forEach { (value, label) ->
                        val selected = currentPhoto.collection == value
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) colors.navActiveBg else colors.subtleBg)
                                .border(
                                    1.dp,
                                    if (selected) colors.borderStrong else colors.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    onUpdateCollection(currentPhoto.id, value)
                                    showCollectionDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = label,
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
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
                                    if (clean.isNotEmpty() && clean != MuseVaultConstants.COLLECTION_FAVORITES) {
                                        onUpdateCollection(currentPhoto.id, clean)
                                        showCollectionDialog = false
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
                TextButton(onClick = { showCollectionDialog = false }) {
                    Text("关闭", color = colors.textSecondary)
                }
            }
        )
    }

    // Full EXIF & Resolution Detail Dialog (BUG-1.1-1)
    if (showExifDialog) {
        val resolutionText = if (currentPhoto.width > 0 && currentPhoto.height > 0) {
            "${currentPhoto.width} × ${currentPhoto.height} px"
        } else {
            "未知分辨率"
        }
        val copySummary = buildString {
            append(currentPhoto.cameraModel)
            append(" · ")
            append(currentPhoto.exifParams)
            if (currentPhoto.width > 0 && currentPhoto.height > 0) {
                append(" · ${currentPhoto.width}×${currentPhoto.height}")
            }
        }
        AlertDialog(
            onDismissRequest = { showExifDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            title = { Text("拍摄参数（EXIF）", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ExifDetailItem(label = "曝光与焦段", value = currentPhoto.exifParams)
                    ExifDetailItem(label = "相机型号", value = currentPhoto.cameraModel)
                    ExifDetailItem(label = "图片分辨率", value = resolutionText)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboardManager.setText(AnnotatedString(copySummary))
                    showExifDialog = false
                    onShowToast("已复制拍摄参数", "#F5F5F5")
                }) {
                    Text("复制参数", color = colors.textPrimary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExifDialog = false }) {
                    Text("关闭", color = colors.textSecondary)
                }
            }
        )
    }

    // Primary Color Override & Same-Color Jump Dialog (v1.1.5)
    if (showColorDialog) {
        val currentColorInfo = MuseVaultConstants.colorFamilyById(currentPhoto.colorFamily)
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            containerColor = colors.surface,
            titleContentColor = colors.textPrimary,
            title = { Text("主色归属", fontSize = 16.sp, fontWeight = FontWeight.Medium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "点击可手动调整主色（不影响原图与 5 色卡）",
                        color = colors.textMuted,
                        fontSize = 12.sp
                    )
                    MuseVaultConstants.COLOR_FAMILIES.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { family ->
                                val selected = currentPhoto.colorFamily == family.id
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) colors.primaryButtonBg else colors.subtleBg)
                                        .border(
                                            1.dp,
                                            if (selected) colors.primaryButtonBg else colors.border,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            onUpdateColorFamily(currentPhoto.id, family.id)
                                            showColorDialog = false
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(family.hex))
                                            .border(0.5.dp, colors.borderStrong, CircleShape)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = family.name,
                                        color = if (selected) colors.primaryButtonText else colors.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (currentColorInfo != null) {
                    TextButton(onClick = {
                        showColorDialog = false
                        onOpenSameColor(currentColorInfo.id)
                    }) {
                        Text("查看同色照片", color = colors.textPrimary, fontWeight = FontWeight.Medium)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showColorDialog = false }) {
                    Text("关闭", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ExifDetailItem(label: String, value: String) {
    val colors = MuseVaultTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.subtleBg)
            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            color = colors.textMuted,
            fontSize = 11.sp
        )
        Text(
            text = value,
            color = colors.textPrimary,
            fontSize = 13.sp,
            fontFamily = FontFamily.Monospace,
            lineHeight = 19.sp
        )
    }
}

@Composable
private fun DetailCircleButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MuseVaultTheme.colors
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(colors.detailButtonBg)
            .border(1.dp, colors.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
