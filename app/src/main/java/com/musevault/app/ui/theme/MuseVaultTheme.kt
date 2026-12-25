package com.musevault.app.ui.theme

import android.graphics.Color as AndroidColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class MuseVaultColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val glass: Color,
    val drawer: Color,
    val detailBackground: Color,
    val detailButtonBg: Color,
    val pillBg: Color,
    val subtleBg: Color,
    val navActiveBg: Color,
    val cardHeartBg: Color,
    val cardHeartLikedBg: Color,
    val cardHeartIcon: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val primaryButtonBg: Color,
    val primaryButtonText: Color,
    val heartActive: Color,
    val danger: Color,
    val handle: Color,
    val toastBg: Color,
    val toastBorder: Color,
    val toastText: Color,
    val toastActionBg: Color,
    val toastActionBorder: Color,
    val toastActionText: Color
)

private val DarkPalette = MuseVaultColors(
    isDark = true,
    background = Color(0xFF0A0A0A),
    surface = Color(0xFF141414),
    elevated = Color(0xFF1C1C1C),
    glass = Color(0xD4121212),
    drawer = Color(0xEB141414),
    detailBackground = Color(0xFF000000),
    detailButtonBg = Color(0xA6121212),
    pillBg = Color(0x0AFFFFFF),
    subtleBg = Color(0x08FFFFFF),
    navActiveBg = Color(0x1CFFFFFF),
    cardHeartBg = Color(0x59000000),
    cardHeartLikedBg = Color(0x990A0A0A),
    cardHeartIcon = Color(0xCCFFFFFF),
    border = Color(0x14FFFFFF),       // rgba(255,255,255,0.08)
    borderStrong = Color(0x29FFFFFF), // rgba(255,255,255,0.16)
    textPrimary = Color(0xFFF5F5F5),
    textSecondary = Color(0xFF888888),
    textMuted = Color(0xFF5A5A5A),
    primaryButtonBg = Color(0xFFF5F5F5),
    primaryButtonText = Color(0xFF0A0A0A),
    heartActive = Color(0xFFE05252),
    danger = Color(0xFFE06666),
    handle = Color(0x3DFFFFFF),
    toastBg = Color(0xF01C1C1C),
    toastBorder = Color(0x24FFFFFF),
    toastText = Color(0xFFF5F5F5),
    toastActionBg = Color(0x24FFFFFF),
    toastActionBorder = Color(0x40FFFFFF),
    toastActionText = Color(0xFFFFFFFF)
)

private val LightPalette = MuseVaultColors(
    isDark = false,
    background = Color(0xFFF7F7F5),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFF0F0EC),
    glass = Color(0xE0FFFFFF),
    drawer = Color(0xF2FFFFFF),
    detailBackground = Color(0xFFF4F4F1),
    detailButtonBg = Color(0xCCFFFFFF),
    pillBg = Color(0x0A000000),
    subtleBg = Color(0x08000000),
    navActiveBg = Color(0x14000000),
    cardHeartBg = Color(0xBAFFFFFF),
    cardHeartLikedBg = Color(0xE6FFFFFF),
    cardHeartIcon = Color(0xAD111111),
    border = Color(0x14000000),       // rgba(0,0,0,0.08)
    borderStrong = Color(0x29000000), // rgba(0,0,0,0.16)
    textPrimary = Color(0xFF111111),
    textSecondary = Color(0xFF666666),
    textMuted = Color(0xFF999999),
    primaryButtonBg = Color(0xFF111111),
    primaryButtonText = Color(0xFFFFFFFF),
    heartActive = Color(0xFFD94141),
    danger = Color(0xFFCC3D3D),
    handle = Color(0x33000000),
    toastBg = Color(0xF5FFFFFF),
    toastBorder = Color(0x1F000000),
    toastText = Color(0xFF111111),
    toastActionBg = Color(0x12000000),
    toastActionBorder = Color(0x29000000),
    toastActionText = Color(0xFF111111)
)

val LocalMuseVaultColors = staticCompositionLocalOf { DarkPalette }

object MuseVaultTheme {
    val colors: MuseVaultColors
        @Composable
        get() = LocalMuseVaultColors.current
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF444444)): Color {
    return runCatching { Color(AndroidColor.parseColor(hex)) }.getOrDefault(fallback)
}

@Composable
fun MuseVaultTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val mvColors = if (darkTheme) DarkPalette else LightPalette
    val m3Scheme = if (darkTheme) {
        darkColorScheme(
            primary = mvColors.primaryButtonBg,
            onPrimary = mvColors.primaryButtonText,
            background = mvColors.background,
            onBackground = mvColors.textPrimary,
            surface = mvColors.surface,
            onSurface = mvColors.textPrimary,
            surfaceVariant = mvColors.elevated,
            onSurfaceVariant = mvColors.textSecondary,
            outline = mvColors.border
        )
    } else {
        lightColorScheme(
            primary = mvColors.primaryButtonBg,
            onPrimary = mvColors.primaryButtonText,
            background = mvColors.background,
            onBackground = mvColors.textPrimary,
            surface = mvColors.surface,
            onSurface = mvColors.textPrimary,
            surfaceVariant = mvColors.elevated,
            onSurfaceVariant = mvColors.textSecondary,
            outline = mvColors.border
        )
    }

    CompositionLocalProvider(LocalMuseVaultColors provides mvColors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = Typography(),
            content = content
        )
    }
}
