package com.booksmanhwa.platform.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = DeepTeal,
    onPrimary = Color.White,
    primaryContainer = DeepTealContainer,
    onPrimaryContainer = OnDeepTealContainer,
    secondary = Terracotta,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = OnTerracottaContainer,
    tertiary = MutedSlateBlue,
    onTertiary = Color.White,
    tertiaryContainer = MutedSlateContainer,
    onTertiaryContainer = OnMutedSlateContainer,
    background = PaperBackground,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceSubtle,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = PaperSurface,
    surfaceContainer = PaperSurfaceSubtle,
    surfaceContainerHigh = PaperSurfaceHigh,
    outline = HairlineLight,
    outlineVariant = HairlineLight,
    error = ErrorLight
)

private val DarkColors = darkColorScheme(
    primary = SoftSageTeal,
    onPrimary = Color(0xFF072B28),
    primaryContainer = SoftSageContainer,
    onPrimaryContainer = OnSoftSageContainer,
    secondary = WarmCopper,
    onSecondary = Color(0xFF3E1C07),
    secondaryContainer = WarmCopperContainer,
    onSecondaryContainer = OnWarmCopperContainer,
    tertiary = SoftSteel,
    onTertiary = Color(0xFF132533),
    tertiaryContainer = SoftSteelContainer,
    onTertiaryContainer = OnSoftSteelContainer,
    background = ObsidianBackground,
    onBackground = ChalkPrimary,
    surface = ObsidianSurface,
    onSurface = ChalkPrimary,
    surfaceVariant = ObsidianSurfaceSubtle,
    onSurfaceVariant = ChalkSecondary,
    surfaceContainerLowest = Color(0xFF0D0F12),
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceSubtle,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = HairlineDark,
    outlineVariant = HairlineDark,
    error = ErrorDark
)

private val AmoledColors = DarkColors.copy(
    background = AmoledBackground,
    surface = AmoledSurface,
    surfaceVariant = AmoledSurfaceSubtle,
    surfaceContainerLowest = AmoledBackground,
    surfaceContainerLow = AmoledSurface,
    surfaceContainer = AmoledSurfaceSubtle,
    surfaceContainerHigh = AmoledSurfaceHigh
)

enum class VisualThemeSelection {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED
}

@Composable
fun BooksManhwaTheme(
    themeSelection: VisualThemeSelection = VisualThemeSelection.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeSelection) {
        VisualThemeSelection.SYSTEM -> systemDark
        VisualThemeSelection.LIGHT -> false
        VisualThemeSelection.DARK, VisualThemeSelection.AMOLED -> true
    }

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (themeSelection == VisualThemeSelection.AMOLED) {
                base.copy(background = AmoledBackground, surface = AmoledSurface)
            } else {
                base
            }
        }
        themeSelection == VisualThemeSelection.AMOLED -> AmoledColors
        useDark -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PlatformTypography,
        shapes = PlatformShapes,
        content = content
    )
}
