package com.musevault.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musevault.app.ui.theme.MuseVaultTheme

enum class MainTab { GALLERY, COLLECTIONS }

enum class BatchDestructiveMode {
    DELETE_PERMANENT,
    REMOVE_FROM_COLLECTION,
    UNFAVORITE
}

@Composable
fun FloatingBottomNav(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .shadow(
                    elevation = if (colors.isDark) 20.dp else 10.dp,
                    shape = RoundedCornerShape(999.dp),
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.45f)
                )
                .clip(RoundedCornerShape(999.dp))
                .background(colors.glass)
                .border(1.dp, colors.border, RoundedCornerShape(999.dp))
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NavTabItem(
                label = "画廊",
                icon = Icons.Outlined.Dashboard,
                selected = activeTab == MainTab.GALLERY,
                onClick = { onSelectTab(MainTab.GALLERY) }
            )
            NavTabItem(
                label = "策展",
                icon = Icons.Outlined.CollectionsBookmark,
                selected = activeTab == MainTab.COLLECTIONS,
                onClick = { onSelectTab(MainTab.COLLECTIONS) }
            )
            Box(
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.primaryButtonBg)
                    .clickable(onClick = onImportClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "快速入库",
                    tint = colors.primaryButtonText,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@Composable
fun BatchActionBar(
    selectedCount: Int,
    destructiveMode: BatchDestructiveMode = BatchDestructiveMode.DELETE_PERMANENT,
    onAssignCollection: () -> Unit,
    onAddTag: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors
    val enabled = selectedCount > 0
    val (actionLabel, actionIcon, actionTint) = when (destructiveMode) {
        BatchDestructiveMode.REMOVE_FROM_COLLECTION ->
            Triple("移出图集", Icons.Outlined.RemoveCircleOutline, colors.textPrimary)
        BatchDestructiveMode.UNFAVORITE ->
            Triple("取消收藏", Icons.Outlined.FavoriteBorder, colors.textPrimary)
        BatchDestructiveMode.DELETE_PERMANENT ->
            Triple("移出", Icons.Outlined.DeleteOutline, colors.danger)
    }

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .shadow(
                    elevation = if (colors.isDark) 20.dp else 10.dp,
                    shape = RoundedCornerShape(999.dp),
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = Color.Black.copy(alpha = 0.45f)
                )
                .clip(RoundedCornerShape(999.dp))
                .background(colors.glass)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BatchBarButton(
                label = "归入图集",
                icon = Icons.Outlined.CollectionsBookmark,
                tint = colors.textPrimary,
                enabled = enabled,
                onClick = onAssignCollection
            )
            BatchBarButton(
                label = "加标签",
                icon = Icons.Outlined.Label,
                tint = colors.textPrimary,
                enabled = enabled,
                onClick = onAddTag
            )
            BatchBarButton(
                label = actionLabel,
                icon = actionIcon,
                tint = actionTint,
                enabled = enabled,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun BatchBarButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun NavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MuseVaultTheme.colors
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.navActiveBg else Color.Transparent,
        label = "navTabBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.textPrimary else colors.textSecondary,
        label = "navTabContent"
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(17.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            letterSpacing = 0.4.sp
        )
    }
}
