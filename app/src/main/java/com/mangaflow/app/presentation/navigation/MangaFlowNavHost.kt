package com.mangaflow.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.mangaflow.app.MangaFlowApplication
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.di.AppViewModelProvider
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.detail.MangaDetailScreen
import com.mangaflow.app.presentation.detail.MangaDetailViewModel
import com.mangaflow.app.presentation.history.HistoryScreen
import com.mangaflow.app.presentation.history.HistoryViewModel
import com.mangaflow.app.presentation.home.HomeDashboardData
import com.mangaflow.app.presentation.home.HomeScreen
import com.mangaflow.app.presentation.home.HomeViewModel
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.library.LibraryViewModel
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.reader.ReaderViewModel
import com.mangaflow.app.presentation.search.SearchScreen
import com.mangaflow.app.presentation.search.SearchViewModel
import com.mangaflow.app.presentation.settings.SettingsScreen

/**
 * Central Compose [NavHost] wiring all type-safe [MangaFlowRoute] destinations
 * to reactive Room-backed ViewModels when running inside [MangaFlowApplication].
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
    val hasAppContainer = LocalContext.current.applicationContext is MangaFlowApplication

    val previewHomeData = remember {
        HomeDashboardData(
            stats = MangaFlowPreviewData.sampleStats,
            continueReading = MangaFlowPreviewData.sampleMangaList.firstOrNull(),
            recentlyRead = MangaFlowPreviewData.sampleMangaList.take(4),
            recentlyAdded = MangaFlowPreviewData.sampleMangaList
                .sortedByDescending { it.addedOrder }
                .take(3)
        )
    }

    NavHost(
        navController = appState.navController,
        startDestination = HomeRoute,
        modifier = modifier
    ) {
        composable<HomeRoute> {
            val dbLoadState = if (hasAppContainer) {
                val vm: HomeViewModel = viewModel(factory = AppViewModelProvider.Factory)
                val state by vm.uiState.collectAsStateWithLifecycle()
                state
            } else {
                UiLoadState.Success(HomeDashboardData())
            }

            val effectiveState = if (isPreviewShowcaseEnabled &&
                (dbLoadState as? UiLoadState.Success)?.data?.isEmpty == true
            ) {
                UiLoadState.Success(previewHomeData)
            } else {
                dbLoadState
            }

            HomeScreen(
                loadState = effectiveState,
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
            val libraryVm = if (hasAppContainer) {
                viewModel<LibraryViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val dbLoadState = if (libraryVm != null) {
                val state by libraryVm.libraryState.collectAsStateWithLifecycle()
                state
            } else {
                UiLoadState.Success(emptyList())
            }
            val importStatus = if (libraryVm != null) {
                val status by libraryVm.importStatus.collectAsStateWithLifecycle()
                status
            } else {
                com.mangaflow.app.presentation.library.ImportUiStatus.Idle
            }

            val effectiveState = if (isPreviewShowcaseEnabled &&
                (dbLoadState as? UiLoadState.Success)?.data?.isEmpty() == true
            ) {
                UiLoadState.Success(MangaFlowPreviewData.sampleMangaList)
            } else {
                dbLoadState
            }

            LibraryScreen(
                loadState = effectiveState,
                importStatus = importStatus,
                onImportDocuments = libraryVm?.let { vm -> vm::importDocuments },
                onImportFolderTree = libraryVm?.let { vm -> vm::importFolderTree },
                onDismissImportStatus = libraryVm?.let { vm -> vm::dismissImportStatus } ?: {},
                onOpenSearch = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.SEARCH)
                },
                onOpenMangaDetail = appState::navigateToMangaDetail
            )
        }

        composable<SearchRoute> {
            val dbLoadState = if (hasAppContainer) {
                val vm: SearchViewModel = viewModel(factory = AppViewModelProvider.Factory)
                val state by vm.catalogState.collectAsStateWithLifecycle()
                state
            } else {
                UiLoadState.Success(emptyList())
            }

            val effectiveState = if (isPreviewShowcaseEnabled &&
                (dbLoadState as? UiLoadState.Success)?.data?.isEmpty() == true
            ) {
                UiLoadState.Success(MangaFlowPreviewData.sampleMangaList)
            } else {
                dbLoadState
            }

            SearchScreen(
                loadState = effectiveState,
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
            val dbLoadState = if (hasAppContainer) {
                val vm: HistoryViewModel = viewModel(factory = AppViewModelProvider.Factory)
                val state by vm.historyState.collectAsStateWithLifecycle()
                state
            } else {
                UiLoadState.Success(emptyList())
            }

            val effectiveState = if (isPreviewShowcaseEnabled &&
                (dbLoadState as? UiLoadState.Success)?.data?.isEmpty() == true
            ) {
                UiLoadState.Success(MangaFlowPreviewData.sampleHistory)
            } else {
                dbLoadState
            }

            HistoryScreen(
                loadState = effectiveState,
                onNavigateBack = appState::navigateBack,
                onOpenMangaDetail = appState::navigateToMangaDetail,
                onResumeChapter = appState::navigateToReader
            )
        }

        composable<MangaDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<MangaDetailRoute>()
            val detailVm = if (hasAppContainer) {
                viewModel<MangaDetailViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val dbDetailState = if (detailVm != null) {
                val flow = remember(detailVm, route.mangaId) {
                    detailVm.observeDetail(route.mangaId)
                }
                val observed by flow.collectAsStateWithLifecycle(
                    initialValue = null
                )
                observed
            } else {
                null
            }

            MangaDetailScreen(
                mangaId = route.mangaId,
                loadState = dbDetailState,
                onToggleFavorite = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { fav -> detailVm.setFavorite(route.mangaId, fav) }
                } else {
                    null
                },
                onSelectReadingStatus = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { status -> detailVm.updateReadingStatus(route.mangaId, status) }
                } else {
                    null
                },
                onNavigateBack = appState::navigateBack,
                onOpenChapter = appState::navigateToReader
            )
        }

        composable<ReaderRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ReaderRoute>()
            val readerVm = if (hasAppContainer) {
                viewModel<ReaderViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val dbReaderState = if (readerVm != null) {
                val flow = remember(readerVm, route.mangaId, route.chapterId) {
                    readerVm.observeSession(route.mangaId, route.chapterId)
                }
                val observed by flow.collectAsStateWithLifecycle(
                    initialValue = null
                )
                observed
            } else {
                null
            }

            ReaderScreen(
                mangaId = route.mangaId,
                chapterId = route.chapterId,
                readerPreferences = readerPreferences,
                loadState = dbReaderState,
                onPageChanged = if (readerVm != null && dbReaderState is UiLoadState.Success) {
                    { page, total, scrollOffset ->
                        readerVm.recordPageProgress(
                            mangaId = route.mangaId,
                            chapterId = route.chapterId,
                            currentPage = page,
                            totalPages = total,
                            scrollOffset = scrollOffset
                        )
                    }
                } else {
                    null
                },
                onNavigateToChapter = { targetChapterId ->
                    appState.navigateToReader(
                        mangaId = route.mangaId,
                        chapterId = targetChapterId,
                        replaceCurrent = true
                    )
                },
                onNavigateBack = appState::navigateBack
            )
        }
    }
}
