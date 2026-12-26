package com.musevault.app.ui.importsheet

import android.net.Uri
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.musevault.app.MuseVaultConstants
import com.musevault.app.PendingImportBatchState
import com.musevault.app.data.local.CollectionEntity
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickImportSheet(
    batch: PendingImportBatchState,
    existingTags: List<String>,
    customCollections: List<CollectionEntity>,
    onSelectIndex: (Int) -> Unit,
    onOverrideColorFamily: (Uri, String) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirmBatchImport: (
        applyToAll: Boolean,
        perUriTags: Map<Uri, Set<String>>,
        perUriCollection: Map<Uri, String>,
        perUriNote: Map<Uri, String>,
        sharedTags: Set<String>,
        sharedCollection: String,
        sharedNote: String
    ) -> Unit
) {
    val colors = MuseVaultTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val current = batch.currentItem
    val isBatch = batch.items.size > 1

    var applyToAll by remember(batch.batchId) { mutableStateOf(true) }

    // Shared batch metadata (no forced default tags)
    var sharedTags by remember(batch.batchId) { mutableStateOf(emptySet<String>()) }
    var sharedCollection by remember(batch.batchId) { mutableStateOf("") }
    var sharedNote by remember(batch.batchId) { mutableStateOf("") }

    // Per-URI metadata when user turns off "applyToAll"
    val perUriTags = remember(batch.batchId) { mutableStateMapOf<Uri, Set<String>>() }
    val perUriCollection = remember(batch.batchId) { mutableStateMapOf<Uri, String>() }
    val perUriNote = remember(batch.batchId) { mutableStateMapOf<Uri, String>() }

    var customTagInput by remember(batch.batchId) { mutableStateOf("") }
    var showNewCollectionInput by remember(batch.batchId) { mutableStateOf(false) }
    var newCollectionInput by remember(batch.batchId) { mutableStateOf("") }
    var showColorPicker by remember(batch.batchId, current.sourceUri) { mutableStateOf(false) }

    val activeTags = if (applyToAll) sharedTags else (perUriTags[current.sourceUri] ?: emptySet())
    val activeCollection = if (applyToAll) sharedCollection else (perUriCollection[current.sourceUri] ?: "")
    val activeNote = if (applyToAll) sharedNote else (perUriNote[current.sourceUri] ?: "")

    fun updateActiveTags(next: Set<String>) {
        if (applyToAll) sharedTags = next else perUriTags[current.sourceUri] = next
    }

    fun updateActiveCollection(next: String) {
        if (applyToAll) sharedCollection = next else perUriCollection[current.sourceUri] = next
    }

    fun updateActiveNote(next: String) {
        if (applyToAll) sharedNote = next else perUriNote[current.sourceUri] = next
    }

    // Optional tag chips: existing Room tags + lightweight local suggestions + user-typed tags
    val suggestedTags = remember(current.effectiveColorFamily, current.width, current.height, existingTags, activeTags) {
        val fromRoom = existingTags.filter { it != MuseVaultConstants.TAG_ALL }
        val fromRules = if (!current.isAnalyzing) {
            MuseVaultConstants.suggestLocalTags(current.effectiveColorFamily, current.width, current.height)
        } else emptyList()
        (activeTags.toList() + fromRoom + fromRules).distinct()
    }

    ModalBottomSheet(
        onDismissRequest = { if (!batch.isSaving) onDismiss() },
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "快速入库",
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (isBatch) "${batch.currentIndex + 1} / ${batch.items.size}" else "本地离线解析",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = if (isBatch) FontFamily.Monospace else FontFamily.Default,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.pillBg)
                            .border(1.dp, colors.border, RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                if (isBatch) {
                    Text(
                        text = if (applyToAll) "批量应用：开" else "逐张设置",
                        color = if (applyToAll) colors.primaryButtonText else colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (applyToAll) colors.primaryButtonBg else colors.pillBg)
                            .border(
                                1.dp,
                                if (applyToAll) colors.primaryButtonBg else colors.border,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { applyToAll = !applyToAll }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Batch Thumbnail Queue Strip
            if (isBatch) {
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(batch.items) { idx, item ->
                        val selected = idx == batch.currentIndex
                        AsyncImage(
                            model = item.sourceUri,
                            contentDescription = "第 ${idx + 1} 张",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) colors.textPrimary else colors.border,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable { onSelectIndex(idx) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Preview Card: Thumbnail + EXIF + 4 Auto-Extracted Color Dots
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.subtleBg)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AsyncImage(
                    model = current.sourceUri,
                    contentDescription = "待入库缩略图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 68.dp, height = 84.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.elevated)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val activeColorInfo = MuseVaultConstants.colorFamilyById(current.effectiveColorFamily)
                    val colorFamilyName = activeColorInfo?.name ?: "灰"
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !current.isAnalyzing && !batch.isSaving) {
                                showColorPicker = !showColorPicker
                            }
                            .padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!current.isAnalyzing && activeColorInfo != null) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(activeColorInfo.hex))
                                    .border(0.5.dp, colors.borderStrong, CircleShape)
                            )
                        }
                        Text(
                            text = if (current.isAnalyzing) "正在识别色彩与 EXIF…" else "主色 · $colorFamilyName",
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!current.isAnalyzing) {
                            Text(
                                text = if (showColorPicker) "收起" else "改选",
                                color = colors.textMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Text(
                        text = "${current.cameraModel} · ${current.exifParams}",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "自动提取主色", color = colors.textSecondary, fontSize = 11.sp)
                        if (current.isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.6.dp,
                                color = colors.textSecondary
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                current.paletteHexes.take(4).forEach { hex ->
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(parseHexColor(hex))
                                            .border(1.dp, colors.borderStrong, CircleShape)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Inline 12-Color Manual Override Picker
            if (showColorPicker && !current.isAnalyzing) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.subtleBg)
                        .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    MuseVaultConstants.COLOR_FAMILIES.forEach { family ->
                        val selected = current.effectiveColorFamily == family.id
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) colors.primaryButtonBg else colors.surface)
                                .border(
                                    1.dp,
                                    if (selected) colors.primaryButtonBg else colors.border,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    onOverrideColorFamily(current.sourceUri, family.id)
                                    showColorPicker = false
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColor(family.hex))
                                    .border(0.5.dp, colors.borderStrong, CircleShape)
                            )
                            Text(
                                text = family.name,
                                color = if (selected) colors.primaryButtonText else colors.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Optional Tags + Inline Custom Tag Creator
            Text(
                text = if (isBatch && applyToAll) "批量标签（可选 / 本地推荐）" else "标签（可选 / 本地推荐）",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.background)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (customTagInput.isEmpty()) {
                        Text("输入自定义标签并添加…", color = colors.textMuted, fontSize = 12.sp)
                    }
                    BasicTextField(
                        value = customTagInput,
                        onValueChange = { if (it.length <= 16) customTagInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = colors.textPrimary, fontSize = 12.sp),
                        cursorBrush = SolidColor(colors.textPrimary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val clean = customTagInput.trim()
                            if (clean.isNotEmpty()) {
                                val normalized = if (clean.startsWith("#")) clean else "#$clean"
                                updateActiveTags(activeTags + normalized)
                                customTagInput = ""
                            }
                        }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.pillBg)
                        .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                        .clickable {
                            val clean = customTagInput.trim()
                            if (clean.isNotEmpty()) {
                                val normalized = if (clean.startsWith("#")) clean else "#$clean"
                                updateActiveTags(activeTags + normalized)
                                customTagInput = ""
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text("+ 标签", color = colors.textPrimary, fontSize = 12.sp)
                }
            }

            if (suggestedTags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    suggestedTags.forEach { tag ->
                        val selected = tag in activeTags
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) colors.primaryButtonBg else colors.pillBg)
                                .border(
                                    1.dp,
                                    if (selected) colors.primaryButtonBg else colors.border,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    updateActiveTags(if (selected) activeTags - tag else activeTags + tag)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = tag,
                                color = if (selected) colors.primaryButtonText else colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Collection Selector + Inline Create Collection
            Text(
                text = if (isBatch && applyToAll) "批量归入图集" else "归入图集",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            val collectionOptions = listOf("" to MuseVaultConstants.COLLECTION_UNASSIGNED_LABEL) +
                customCollections.map { it.name to it.name }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(collectionOptions, key = { it.first }) { (value, label) ->
                    val selected = activeCollection == value
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.navActiveBg else colors.subtleBg)
                            .border(
                                1.dp,
                                if (selected) colors.borderStrong else colors.border,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { updateActiveCollection(value) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (selected) colors.textPrimary else colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                        )
                    }
                }
                item {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp))
                            .clickable { showNewCollectionInput = !showNewCollectionInput }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(text = "+ 新建图集", color = colors.textSecondary, fontSize = 12.sp)
                    }
                }
            }

            if (showNewCollectionInput) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.background)
                            .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        if (newCollectionInput.isEmpty()) {
                            Text("输入新图集名称…", color = colors.textMuted, fontSize = 12.sp)
                        }
                        BasicTextField(
                            value = newCollectionInput,
                            onValueChange = { if (it.length <= 20) newCollectionInput = it },
                            singleLine = true,
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 12.sp),
                            cursorBrush = SolidColor(colors.textPrimary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.primaryButtonBg)
                            .clickable {
                                val clean = newCollectionInput.trim()
                                if (clean.isNotEmpty() && clean != MuseVaultConstants.COLLECTION_FAVORITES) {
                                    onCreateCollection(clean)
                                    updateActiveCollection(clean)
                                    newCollectionInput = ""
                                    showNewCollectionInput = false
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("创建", color = colors.primaryButtonText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Inspiration Note Input (multiline, 240-char limit aligned with DetailScreen)
            Text(text = "灵感随笔", color = colors.textSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.background)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (activeNote.isEmpty()) {
                    Text(
                        text = "记下一瞬间的光影、构图或情绪参考…",
                        color = colors.textMuted,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                }
                BasicTextField(
                    value = activeNote,
                    onValueChange = { if (it.length <= 240) updateActiveNote(it) },
                    singleLine = false,
                    maxLines = 5,
                    textStyle = TextStyle(
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    ),
                    cursorBrush = SolidColor(colors.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp, max = 120.dp)
                )
            }

            Spacer(Modifier.height(18.dp))

            // High-Contrast Primary Submit Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryButtonBg)
                    .clickable(enabled = !batch.isSaving) {
                        onConfirmBatchImport(
                            applyToAll,
                            perUriTags.toMap(),
                            perUriCollection.toMap(),
                            perUriNote.toMap(),
                            sharedTags,
                            sharedCollection,
                            sharedNote
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (batch.isSaving) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.primaryButtonText
                        )
                        Text(
                            text = if (isBatch) "正在存入 (${batch.savedCount}/${batch.items.size})…" else "正在存入…",
                            color = colors.primaryButtonText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Text(
                        text = if (isBatch) "批量存入 ${batch.items.size} 张" else "存入灵感库",
                        color = colors.primaryButtonText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.6.sp
                    )
                }
            }
        }
    }
}
