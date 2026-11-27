package com.mangaflow.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.detail.MangaDetailScreen
import com.mangaflow.app.presentation.history.HistoryScreen
import com.mangaflow.app.presentation.home.HomeScreen
import com.mangaflow.app.presentation.library.LibraryScreen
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
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = appState.navController,
        startDestination = HomeRoute,
        modifier = modifier
    ) {
        composable<HomeRoute> {
            HomeScreen(
                onOpenLibrary = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.LIBRARY)
                },
                onOpenHistory = appState::navigateToHistory
            )
        }

        composable<LibraryRoute> {
            LibraryScreen(
                onOpenSearch = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.SEARCH)
                }
            )
        }

        composable<SearchRoute> {
            SearchScreen()
        }

        composable<SettingsRoute> {
            SettingsScreen(
                currentThemeMode = currentThemeMode,
                onSelectThemeMode = onSelectThemeMode
            )
        }

        composable<HistoryRoute> {
            HistoryScreen(
                onNavigateBack = appState::navigateBack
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
                onNavigateBack = appState::navigateBack
            )
        }
    }
}
