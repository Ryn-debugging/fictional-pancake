package com.mangaflow.app.core.designsystem.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.mangaflow.app.domain.model.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = FlowCyanDark,
    onPrimary = OnFlowCyanDark,
    primaryContainer = FlowCyanContainerDark,
    onPrimaryContainer = OnFlowCyanContainerDark,
    secondary = SlateBlueDark,
    onSecondary = OnSlateBlueDark,
    secondaryContainer = SlateBlueContainerDark,
    onSecondaryContainer = OnSlateBlueContainerDark,
    tertiary = BookmarkCoralDark,
    onTertiary = OnBookmarkCoralDark,
    tertiaryContainer = BookmarkCoralContainerDark,
    onTertiaryContainer = OnBookmarkCoralContainerDark,
    background = ObsidianBackground,
    onBackground = OnObsidian,
    surface = ObsidianSurface,
    onSurface = OnObsidian,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = OnObsidianMuted,
    outline = ObsidianOutline
)

private val LightColorScheme = lightColorScheme(
    primary = FlowCyanLight,
    onPrimary = OnFlowCyanLight,
    primaryContainer = FlowCyanContainerLight,
    onPrimaryContainer = OnFlowCyanContainerLight,
    secondary = SlateBlueLight,
    onSecondary = OnSlateBlueLight,
    secondaryContainer = SlateBlueContainerLight,
    onSecondaryContainer = OnSlateBlueContainerLight,
    tertiary = BookmarkCoralLight,
    onTertiary = OnBookmarkCoralLight,
    tertiaryContainer = BookmarkCoralContainerLight,
    onTertiaryContainer = OnBookmarkCoralContainerLight,
    background = PaperBackground,
    onBackground = OnPaper,
    surface = PaperSurface,
    onSurface = OnPaper,
    surfaceContainer = PaperSurfaceContainer,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = OnPaperMuted,
    outline = PaperOutline
)

/**
 * Root Material 3 theme for MangaFlow supporting Dark-first, Light, and System modes.
 */
@Composable
fun MangaFlowTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !useDarkTheme
                insetsController.isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MangaFlowTypography,
        shapes = MangaFlowShapes,
        content = content
    )
}
