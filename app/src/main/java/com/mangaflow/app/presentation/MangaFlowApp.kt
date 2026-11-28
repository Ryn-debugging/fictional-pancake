package com.mangaflow.app.presentation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.navigation.MangaFlowAppState
import com.mangaflow.app.presentation.navigation.MangaFlowNavHost
import com.mangaflow.app.presentation.navigation.TopLevelDestination
import com.mangaflow.app.presentation.navigation.rememberMangaFlowAppState

/**
 * Top-level MangaFlow Compose shell hosting the adaptive Material 3 bottom navigation bar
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
                MangaFlowBottomBar(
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
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        )
    }
}

@Composable
private fun MangaFlowBottomBar(
    destinations: List<TopLevelDestination>,
    currentDestination: TopLevelDestination?,
    onNavigateToDestination: (TopLevelDestination) -> Unit
) {
    NavigationBar(
        modifier = Modifier.testTag("mangaflow_bottom_bar"),
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        destinations.forEach { destination ->
            val selected = currentDestination == destination
            val label = stringResource(destination.labelRes)
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigateToDestination(destination) },
                icon = {
                    Icon(
                        imageVector = if (selected) {
                            destination.selectedIcon
                        } else {
                            destination.unselectedIcon
                        },
                        contentDescription = label
                    )
                },
                label = { Text(text = label) },
                modifier = Modifier.testTag(destination.testTag)
            )
        }
    }
}
