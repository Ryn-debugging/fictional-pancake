package com.mangaflow.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

@Composable
fun rememberMangaFlowAppState(
    navController: NavHostController = rememberNavController()
): MangaFlowAppState = remember(navController) {
    MangaFlowAppState(navController = navController)
}

/**
 * UI navigation state holder managing top-level tab switching, secondary route navigation,
 * and adaptive bottom bar visibility.
 */
@Stable
class MangaFlowAppState(
    val navController: NavHostController
) {
    val topLevelDestinations: List<TopLevelDestination> = TopLevelDestination.entries

    var pendingSearchGenre: String? by mutableStateOf(null)
        private set

    fun navigateToSearchWithGenre(genre: String) {
        val cleaned = genre.trim()
        if (cleaned.isNotEmpty()) {
            pendingSearchGenre = cleaned
        }
        navigateToTopLevelDestination(TopLevelDestination.SEARCH)
    }

    fun consumePendingSearchGenre(): String? {
        val value = pendingSearchGenre
        pendingSearchGenre = null
        return value
    }

    val currentDestination: NavDestination?
        @Composable get() = navController.currentBackStackEntryAsState().value?.destination

    val currentTopLevelDestination: TopLevelDestination?
        @Composable get() {
            val destination = currentDestination ?: return null
            return topLevelDestinations.firstOrNull { topLevel ->
                destination.hierarchy.any { it.hasRoute(topLevel.routeClass) }
            }
        }

    val shouldShowBottomBar: Boolean
        @Composable get() {
            val destination = currentDestination ?: return true
            val isFullScreenRoute = destination.hasRoute<MangaDetailRoute>() ||
                destination.hasRoute<ReaderRoute>() ||
                destination.hasRoute<HistoryRoute>() ||
                destination.hasRoute<SourceManagerRoute>() ||
                destination.hasRoute<ExtensionsRoute>() ||
                destination.hasRoute<SourceCatalogRoute>() ||
                destination.hasRoute<DownloadsRoute>() ||
                destination.hasRoute<StatisticsRoute>() ||
                destination.hasRoute<InAppBrowserRoute>()
            return !isFullScreenRoute
        }

    fun navigateToTopLevelDestination(destination: TopLevelDestination) {
        navController.navigate(destination.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateToHistory() {
        navController.navigate(HistoryRoute) {
            launchSingleTop = true
        }
    }

    fun navigateToSourceManager() {
        navController.navigate(SourceManagerRoute) {
            launchSingleTop = true
        }
    }

    fun navigateToExtensions() {
        navController.navigate(ExtensionsRoute) {
            launchSingleTop = true
        }
    }

    fun navigateToSourceCatalog(sourceId: String) {
        navController.navigate(SourceCatalogRoute(sourceId = sourceId)) {
            launchSingleTop = true
        }
    }

    fun navigateToDownloads() {
        navController.navigate(DownloadsRoute) {
            launchSingleTop = true
        }
    }

    fun navigateToStatistics() {
        navController.navigate(StatisticsRoute) {
            launchSingleTop = true
        }
    }

    fun navigateToMangaDetail(mangaId: Long) {
        navController.navigate(MangaDetailRoute(mangaId = mangaId))
    }

    fun navigateToReader(
        mangaId: Long,
        chapterId: Long,
        replaceCurrent: Boolean = false
    ) {
        navController.navigate(ReaderRoute(mangaId = mangaId, chapterId = chapterId)) {
            if (replaceCurrent) {
                popUpTo<ReaderRoute> { inclusive = true }
            }
        }
    }

    fun navigateToInAppBrowser(
        sourceId: String,
        initialUrl: String,
        title: String = "Source Browser",
        allowLocalCleartextHttp: Boolean = false
    ) {
        navController.navigate(
            InAppBrowserRoute(
                sourceId = sourceId,
                initialUrl = initialUrl,
                title = title,
                allowLocalCleartextHttp = allowLocalCleartextHttp
            )
        )
    }

    fun navigateBack() {
        navController.popBackStack()
    }
}
