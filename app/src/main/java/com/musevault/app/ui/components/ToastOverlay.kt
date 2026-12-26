package com.musevault.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musevault.app.ui.theme.MuseVaultTheme
import com.musevault.app.ui.theme.parseHexColor

data class ToastMessage(
    val id: Long = System.currentTimeMillis(),
    val text: String,
    val dotHex: String = "#F5F5F5",
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

@Composable
fun ToastOverlay(
    toast: ToastMessage?,
    onDismiss: () -> Unit,
    bottomPadding: Dp = 86.dp,
    modifier: Modifier = Modifier
) {
    val colors = MuseVaultTheme.colors

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = bottomPadding, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = toast != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 }
        ) {
            if (toast != null) {
                val defaultDot = colors.textPrimary
                val dotColor = if (toast.dotHex.equals("#F5F5F5", ignoreCase = true)) {
                    defaultDot
                } else {
                    parseHexColor(toast.dotHex, defaultDot)
                }

                Row(
                    modifier = Modifier
                        .widthIn(max = 340.dp)
                        .shadow(
                            elevation = if (colors.isDark) 14.dp else 8.dp,
                            shape = RoundedCornerShape(999.dp),
                            ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.5f else 0.18f),
                            spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.5f else 0.18f)
                        )
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.toastBg)
                        .border(1.dp, colors.toastBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 15.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                            .border(0.5.dp, colors.borderStrong, CircleShape)
                    )
                    Text(
                        text = toast.text,
                        color = colors.toastText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!toast.actionLabel.isNullOrBlank() && toast.onAction != null) {
                        Text(
                            text = toast.actionLabel,
                            color = colors.toastActionText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.toastActionBg)
                                .border(1.dp, colors.toastActionBorder, RoundedCornerShape(999.dp))
                                .clickable {
                                    toast.onAction.invoke()
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
