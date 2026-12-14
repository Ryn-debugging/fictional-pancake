package com.mangaflow.app.presentation.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.mangaflow.app.R
import kotlin.reflect.KClass
import kotlinx.serialization.Serializable

/**
 * Type-safe navigation destinations across MangaFlow.
 */
sealed interface MangaFlowRoute

@Serializable
data object HomeRoute : MangaFlowRoute

@Serializable
data object LibraryRoute : MangaFlowRoute

@Serializable
data object SearchRoute : MangaFlowRoute

@Serializable
data object SettingsRoute : MangaFlowRoute

@Serializable
data class InAppBrowserRoute(
    val sourceId: String,
    val initialUrl: String,
    val title: String = "Source Browser",
    val allowLocalCleartextHttp: Boolean = false
) : MangaFlowRoute

@Serializable
data object HistoryRoute : MangaFlowRoute

@Serializable
data object SourceManagerRoute : MangaFlowRoute

@Serializable
data object ExtensionsRoute : MangaFlowRoute

@Serializable
data class SourceCatalogRoute(val sourceId: String) : MangaFlowRoute

@Serializable
data object DownloadsRoute : MangaFlowRoute

@Serializable
data object StatisticsRoute : MangaFlowRoute

@Serializable
data class MangaDetailRoute(val mangaId: Long) : MangaFlowRoute

@Serializable
data class ReaderRoute(
    val mangaId: Long,
    val chapterId: Long
) : MangaFlowRoute

/**
 * Primary bottom navigation destinations.
 */
enum class TopLevelDestination(
    val route: MangaFlowRoute,
    val routeClass: KClass<out MangaFlowRoute>,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    HOME(
        route = HomeRoute,
        routeClass = HomeRoute::class,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_tab_home"
    ),
    LIBRARY(
        route = LibraryRoute,
        routeClass = LibraryRoute::class,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.AutoMirrored.Filled.LibraryBooks,
        unselectedIcon = Icons.AutoMirrored.Outlined.LibraryBooks,
        testTag = "nav_tab_library"
    ),
    SEARCH(
        route = SearchRoute,
        routeClass = SearchRoute::class,
        labelRes = R.string.nav_search,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_tab_search"
    ),
    SETTINGS(
        route = SettingsRoute,
        routeClass = SettingsRoute::class,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings"
    )
}
