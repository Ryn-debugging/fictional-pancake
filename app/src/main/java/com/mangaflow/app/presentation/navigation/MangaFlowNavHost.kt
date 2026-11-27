package com.mangaflow.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.detail.MangaDetailScreen
import com.mangaflow.app.presentation.history.HistoryScreen
import com.mangaflow.app.presentation.home.HomeDashboardData
import com.mangaflow.app.presentation.home.HomeScreen
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.search.SearchScreen
import com.mangaflow.app.presentation.settings.SettingsScreen

/**
 * Central Compose [NavHost] wiring all type-safe [MangaFlowRoute] destinations.
 */
@Composable
fun MangaFlowNavHost(
    appState: MangaFlowAppState,
    currentThemeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
    readerPreferences: ReaderPreferences = ReaderPreferences(),
    onSelectReaderMode: (ReaderMode) -> Unit = {},
    onSelectReadingDirection: (ReadingDirection) -> Unit = {},
    onSelectReaderBackground: (ReaderBackground) -> Unit = {},
    isPreviewShowcaseEnabled: Boolean = false,
    onTogglePreviewShowcase: (Boolean) -> Unit = {}
) {
    val homeData = if (isPreviewShowcaseEnabled) {
        HomeDashboardData(
            stats = MangaFlowPreviewData.sampleStats,
            continueReading = MangaFlowPreviewData.sampleMangaList.firstOrNull(),
            recentlyRead = MangaFlowPreviewData.sampleMangaList.take(4),
            recentlyAdded = MangaFlowPreviewData.sampleMangaList.sortedByDescending { it.addedOrder }.take(3)
        )
    } else {
        HomeDashboardData()
    }

    val libraryCatalog = if (isPreviewShowcaseEnabled) {
        MangaFlowPreviewData.sampleMangaList
    } else {
        emptyList()
    }

    val historyFeed = if (isPreviewShowcaseEnabled) {
        MangaFlowPreviewData.sampleHistory
    } else {
        emptyList()
    }

    NavHost(
        navController = appState.navController,
        startDestination = HomeRoute,
        modifier = modifier
    ) {
        composable<HomeRoute> {
            HomeScreen(
                loadState = UiLoadState.Success(homeData),
                isPreviewShowcase = isPreviewShowcaseEnabled,
                onOpenLibrary = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.LIBRARY)
                },
                onOpenHistory = appState::navigateToHistory,
                onOpenMangaDetail = appState::navigateToMangaDetail,
                onResumeReading = appState::navigateToReader
            )
        }

        composable<LibraryRoute> {
            LibraryScreen(
                loadState = UiLoadState.Success(libraryCatalog),
                onOpenSearch = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.SEARCH)
                },
                onOpenMangaDetail = appState::navigateToMangaDetail
            )
        }

        composable<SearchRoute> {
            SearchScreen(
                loadState = UiLoadState.Success(libraryCatalog),
                onOpenMangaDetail = appState::navigateToMangaDetail
            )
        }

        composable<SettingsRoute> {
            SettingsScreen(
                currentThemeMode = currentThemeMode,
                onSelectThemeMode = onSelectThemeMode,
                readerPreferences = readerPreferences,
                onSelectReaderMode = onSelectReaderMode,
                onSelectReadingDirection = onSelectReadingDirection,
                onSelectReaderBackground = onSelectReaderBackground,
                isPreviewShowcaseEnabled = isPreviewShowcaseEnabled,
                onTogglePreviewShowcase = onTogglePreviewShowcase
            )
        }

        composable<HistoryRoute> {
            HistoryScreen(
                loadState = UiLoadState.Success(historyFeed),
                onNavigateBack = appState::navigateBack,
                onOpenMangaDetail = appState::navigateToMangaDetail,
                onResumeChapter = appState::navigateToReader
            )
        }

        composable<MangaDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<MangaDetailRoute>()
            MangaDetailScreen(
                mangaId = route.mangaId,
                onNavigateBack = appState::navigateBack,
                onOpenChapter = appState::navigateToReader
            )
        }

        composable<ReaderRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ReaderRoute>()
            ReaderScreen(
                mangaId = route.mangaId,
                chapterId = route.chapterId,
                readerPreferences = readerPreferences,
                onNavigateBack = appState::navigateBack
            )
        }
    }
}
