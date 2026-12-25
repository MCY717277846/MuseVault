package com.musevault.app.ui.importsheet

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.musevault.app.PendingImportState
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickImportSheet(
    pending: PendingImportState,
    onDismiss: () -> Unit,
    onConfirmImport: (selectedTags: Set<String>, collection: String, note: String) -> Unit
) {
    val colors = MuseVaultTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTags by remember(pending.sourceUri) { mutableStateOf(setOf("#电影感")) }
    var selectedCollection by remember(pending.sourceUri) {
        mutableStateOf(MuseVaultConstants.COLLECTION_DEFAULT)
    }
    var noteText by remember(pending.sourceUri) { mutableStateOf("") }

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
        ) {
            // Header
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
                    text = "本地离线解析",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.pillBg)
                        .border(1.dp, colors.border, RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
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
                    model = pending.sourceUri,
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
                    val colorFamilyName = MuseVaultConstants.COLOR_FAMILIES
                        .find { it.id == pending.colorFamily }?.name ?: "黑白灰"
                    Text(
                        text = if (pending.isAnalyzing) "正在识别色彩与 EXIF…" else "色系归档 · $colorFamilyName",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pending.cameraModel} · ${pending.exifParams}",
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
                        Text(
                            text = "自动提取主色",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                        if (pending.isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.6.dp,
                                color = colors.textSecondary
                            )
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pending.paletteHexes.take(4).forEach { hex ->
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

            Spacer(Modifier.height(16.dp))

            // Quick Multi-Select Tags
            Text(
                text = "快捷标签（可多选）",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                MuseVaultConstants.DEFAULT_TAGS
                    .filter { it != MuseVaultConstants.TAG_ALL }
                    .forEach { tag ->
                        val selected = tag in selectedTags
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
                                    selectedTags = if (selected) selectedTags - tag else selectedTags + tag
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

            Spacer(Modifier.height(16.dp))

            // Collection Selector
            Text(
                text = "归入图集",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MuseVaultConstants.DEFAULT_COLLECTIONS) { col ->
                    val selected = selectedCollection == col
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) colors.navActiveBg else colors.subtleBg)
                            .border(
                                1.dp,
                                if (selected) colors.borderStrong else colors.border,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { selectedCollection = col }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = col,
                            color = if (selected) colors.textPrimary else colors.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Inspiration Note Input
            Text(
                text = "灵感随笔",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.background)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                if (noteText.isEmpty()) {
                    Text(
                        text = "记下一瞬间的光影、构图或情绪参考…",
                        color = colors.textMuted,
                        fontSize = 13.sp
                    )
                }
                BasicTextField(
                    value = noteText,
                    onValueChange = { if (it.length <= 160) noteText = it },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(colors.textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(18.dp))

            // High-Contrast Primary Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryButtonBg)
                    .clickable(enabled = !pending.isSaving) {
                        onConfirmImport(selectedTags, selectedCollection, noteText)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (pending.isSaving) {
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
                            text = "正在存入…",
                            color = colors.primaryButtonText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                } else {
                    Text(
                        text = "存入灵感库",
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
