package com.mangaflow.app.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mangaflow.app.core.designsystem.component.PokachiFloatingBottomNavBar
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.navigation.MangaFlowAppState
import com.mangaflow.app.presentation.navigation.MangaFlowNavHost
import com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState

/**
 * Top-level Pokachi Compose shell hosting the floating frosted glass 4-tab bottom navigation bar
 * and [MangaFlowNavHost].
 */
@Composable
fun MangaFlowApp(
    currentThemeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
    readerPreferences: ReaderPreferences = ReaderPreferences(),
    onSelectReaderMode: (ReaderMode) -> Unit = {},
    onSelectReadingDirection: (ReadingDirection) -> Unit = {},
    onSelectReaderBackground: (ReaderBackground) -> Unit = {},
    onUpdateReaderPreferences: (ReaderPreferences) -> Unit = {},
    isPreviewShowcaseEnabled: Boolean = false,
    onTogglePreviewShowcase: (Boolean) -> Unit = {},
    isShowcaseSupported: Boolean = com.mangaflow.app.BuildConfig.DEBUG,
    appState: MangaFlowAppState = rememberMangaFlowAppState()
) {
    val activeTopLevel = appState.currentTopLevelDestination

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            AnimatedVisibility(
                visible = appState.shouldShowBottomBar,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it })
            ) {
                PokachiFloatingBottomNavBar(
                    destinations = appState.topLevelDestinations,
                    currentDestination = activeTopLevel,
                    onNavigateToDestination = appState::navigateToTopLevelDestination
                )
            }
        }
    ) { innerPadding ->
        MangaFlowNavHost(
            appState = appState,
            currentThemeMode = currentThemeMode,
            onSelectThemeMode = onSelectThemeMode,
            readerPreferences = readerPreferences,
            onSelectReaderMode = onSelectReaderMode,
            onSelectReadingDirection = onSelectReadingDirection,
            onSelectReaderBackground = onSelectReaderBackground,
            onUpdateReaderPreferences = onUpdateReaderPreferences,
            isPreviewShowcaseEnabled = isPreviewShowcaseEnabled,
            onTogglePreviewShowcase = onTogglePreviewShowcase,
            isShowcaseSupported = isShowcaseSupported,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        )
    }
}
