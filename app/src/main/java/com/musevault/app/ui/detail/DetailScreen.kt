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
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import com.musevault.app.data.local.PhotoEntity
import com.musevault.app.data.local.PhotoWithTags
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    photos: List<PhotoWithTags>,
    initialPhotoId: String,
    onBack: () -> Unit,
    onToggleLiked: (String, Boolean) -> Unit,
    onAddTag: (String, String) -> Unit,
    onRemoveTag: (String, String) -> Unit,
    onUpdateNote: (String, String) -> Unit,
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
    val currentItem = photos[pagerState.currentPage.coerceIn(0, photos.lastIndex)]
    val currentPhoto = currentItem.photo

    var chromeHidden by remember { mutableStateOf(false) }
    var drawerExpanded by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var copiedHex by remember(currentPhoto.id) { mutableStateOf<String?>(null) }
    var tagAdderOpen by remember(currentPhoto.id) { mutableStateOf(false) }
    var newTagInput by remember(currentPhoto.id) { mutableStateOf("") }

    var editingNote by remember(currentPhoto.id) { mutableStateOf(false) }
    var noteDraft by remember(currentPhoto.id, currentPhoto.note) { mutableStateOf(currentPhoto.note) }
    var hadNoteFocus by remember(currentPhoto.id) { mutableStateOf(false) }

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
        // 1. Fullscreen Swipeable Photo Pager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusManager.clearFocus()
                    chromeHidden = !chromeHidden
                    if (chromeHidden) {
                        onShowToast("轻触画面退出全屏", "#F5F5F5")
                    }
                }
        ) { page ->
            val item = photos[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (chromeHidden) 12.dp else 56.dp,
                        bottom = if (chromeHidden) 12.dp else 160.dp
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

        // 2. Subtle Pure Fullscreen Exit Cue
        AnimatedVisibility(
            visible = chromeHidden,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 22.dp)
        ) {
            Text(
                text = "轻触画面退出全屏",
                color = colors.textSecondary.copy(alpha = 0.72f),
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(colors.detailButtonBg)
                    .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        // 3. Floating Top Bar
        AnimatedVisibility(
            visible = !chromeHidden,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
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
                    text = "${pagerState.currentPage + 1} / ${photos.size}",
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
                                    onShowToast("轻触画面退出全屏", "#F5F5F5")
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
                    .navigationBarsPadding()
                    .animateContentSize()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 18.dp)
            ) {
                // Drag Handle Area ONLY responds to vertical drag (avoids scroll conflict)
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
                        Text(
                            text = currentPhoto.title,
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (drawerExpanded) "收起信息 ↓" else "展开参数与笔记 ↑",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }

                // Killer Feature: 5-Color Auto-Extracted Swatch Strip (always visible in peek)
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
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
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
                        }

                        // Inline Tag Adder
                        if (tagAdderOpen) {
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

                                val suggestions = MuseVaultConstants.DEFAULT_TAGS
                                    .filter { it != MuseVaultConstants.TAG_ALL && it !in currentItem.tags }
                                if (suggestions.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        suggestions.forEach { s ->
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

                        // EXIF Monospace Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.subtleBg)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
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
                                fontFamily = FontFamily.Monospace
                            )
                        }

                        // Inspiration Note Box (tap to edit, blur or save button persists)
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
                                Text(
                                    text = "灵感备注",
                                    color = colors.textMuted,
                                    fontSize = 12.sp
                                )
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
                                    Text(
                                        text = "点击编辑",
                                        color = colors.textMuted,
                                        fontSize = 12.sp
                                    )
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
