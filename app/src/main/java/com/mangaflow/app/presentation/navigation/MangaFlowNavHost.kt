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
import com.mangaflow.app.domain.model.ReadingStatisticsSummary
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.detail.MangaDetailScreen
import com.mangaflow.app.presentation.detail.MangaDetailViewModel
import com.mangaflow.app.presentation.downloads.DownloadsScreen
import com.mangaflow.app.presentation.downloads.DownloadsUiState
import com.mangaflow.app.presentation.downloads.DownloadsViewModel
import com.mangaflow.app.presentation.history.HistoryScreen
import com.mangaflow.app.presentation.history.HistoryViewModel
import com.mangaflow.app.presentation.home.HomeDashboardData
import com.mangaflow.app.presentation.home.HomeScreen
import com.mangaflow.app.presentation.home.HomeViewModel
import com.mangaflow.app.presentation.library.ImportUiStatus
import com.mangaflow.app.presentation.library.LibraryScreen
import com.mangaflow.app.presentation.library.LibraryViewModel
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import com.mangaflow.app.presentation.reader.ReaderScreen
import com.mangaflow.app.presentation.reader.ReaderViewModel
import com.mangaflow.app.presentation.search.SearchScreen
import com.mangaflow.app.presentation.search.SearchViewModel
import com.mangaflow.app.presentation.settings.SettingsActionUiState
import com.mangaflow.app.presentation.settings.SettingsScreen
import com.mangaflow.app.presentation.settings.SettingsViewModel
import com.mangaflow.app.presentation.sourcemanager.SourceManagerScreen
import com.mangaflow.app.presentation.sourcemanager.SourceManagerUiState
import com.mangaflow.app.presentation.sourcemanager.SourceManagerViewModel
import com.mangaflow.app.presentation.statistics.StatisticsScreen
import com.mangaflow.app.presentation.statistics.StatisticsViewModel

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
    val context = LocalContext.current
    val hasAppContainer = context.applicationContext is MangaFlowApplication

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
                onResumeReading = appState::navigateToReader,
                onOpenStatistics = appState::navigateToStatistics,
                onOpenDownloads = appState::navigateToDownloads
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
            val categories = if (libraryVm != null) {
                val cats by libraryVm.categories.collectAsStateWithLifecycle()
                cats
            } else {
                emptyList()
            }
            val importStatus = if (libraryVm != null) {
                val status by libraryVm.importStatus.collectAsStateWithLifecycle()
                status
            } else {
                ImportUiStatus.Idle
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
                categories = categories,
                onCreateCategory = libraryVm?.let { vm -> vm::createCategory },
                onDeleteCategory = libraryVm?.let { vm -> vm::deleteCategory },
                onOpenDownloads = appState::navigateToDownloads,
                onOpenSearch = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.SEARCH)
                },
                onOpenMangaDetail = appState::navigateToMangaDetail
            )
        }

        composable<SearchRoute> {
            val searchVm = if (hasAppContainer) {
                viewModel<SearchViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }

            if (searchVm != null && !isPreviewShowcaseEnabled) {
                val searchUiState by searchVm.uiState.collectAsStateWithLifecycle()
                SearchScreen(
                    searchUiState = searchUiState,
                    onQueryChange = searchVm::onQueryChanged,
                    onSubmitSearch = { searchVm.submitSearch() },
                    onSelectRecentQuery = searchVm::selectRecentQuery,
                    onRemoveHistoryQuery = searchVm::removeHistoryQuery,
                    onClearHistory = searchVm::clearSearchHistory,
                    onSelectSuggestion = searchVm::selectSuggestion,
                    onSelectSourceFilter = searchVm::selectSourceFilter,
                    onSelectCategoryFilter = searchVm::selectCategoryFilter,
                    onSelectStatusFilter = searchVm::selectStatusFilter,
                    onToggleFavoritesFilter = searchVm::toggleFavoritesFilter,
                    onClearStatusAndFavorites = searchVm::clearStatusAndFavorites,
                    onSelectSortOption = searchVm::selectSortOption,
                    onResetAllFilters = searchVm::resetAllFilters,
                    onAddRemoteToLibrary = { sId, sKey ->
                        searchVm.addRemoteMangaToLibrary(sId, sKey)
                    },
                    onOpenRemoteMangaDetail = { sId, sKey ->
                        searchVm.openRemoteMangaDetail(sId, sKey) { mangaId ->
                            appState.navigateToMangaDetail(mangaId)
                        }
                    },
                    onOpenSourceManager = appState::navigateToSourceManager,
                    onDismissActionMessage = searchVm::dismissActionMessage,
                    onOpenMangaDetail = appState::navigateToMangaDetail
                )
            } else if (searchVm != null) {
                val searchUiState by searchVm.uiState.collectAsStateWithLifecycle()
                val isEmptyDb = (searchUiState as? UiLoadState.Success)?.data?.totalLibraryCount == 0
                if (isEmptyDb) {
                    SearchScreen(
                        loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
                        onOpenSourceManager = appState::navigateToSourceManager,
                        onOpenMangaDetail = appState::navigateToMangaDetail
                    )
                } else {
                    SearchScreen(
                        searchUiState = searchUiState,
                        onQueryChange = searchVm::onQueryChanged,
                        onSubmitSearch = { searchVm.submitSearch() },
                        onSelectRecentQuery = searchVm::selectRecentQuery,
                        onRemoveHistoryQuery = searchVm::removeHistoryQuery,
                        onClearHistory = searchVm::clearSearchHistory,
                        onSelectSuggestion = searchVm::selectSuggestion,
                        onSelectSourceFilter = searchVm::selectSourceFilter,
                        onSelectCategoryFilter = searchVm::selectCategoryFilter,
                        onSelectStatusFilter = searchVm::selectStatusFilter,
                        onToggleFavoritesFilter = searchVm::toggleFavoritesFilter,
                        onClearStatusAndFavorites = searchVm::clearStatusAndFavorites,
                        onSelectSortOption = searchVm::selectSortOption,
                        onResetAllFilters = searchVm::resetAllFilters,
                        onAddRemoteToLibrary = { sId, sKey ->
                            searchVm.addRemoteMangaToLibrary(sId, sKey)
                        },
                        onOpenRemoteMangaDetail = { sId, sKey ->
                            searchVm.openRemoteMangaDetail(sId, sKey) { mangaId ->
                                appState.navigateToMangaDetail(mangaId)
                            }
                        },
                        onOpenSourceManager = appState::navigateToSourceManager,
                        onDismissActionMessage = searchVm::dismissActionMessage,
                        onOpenMangaDetail = appState::navigateToMangaDetail
                    )
                }
            } else {
                val previewCatalog = if (isPreviewShowcaseEnabled) {
                    MangaFlowPreviewData.sampleMangaList
                } else {
                    emptyList()
                }
                SearchScreen(
                    loadState = UiLoadState.Success(previewCatalog),
                    onOpenSourceManager = appState::navigateToSourceManager,
                    onOpenMangaDetail = appState::navigateToMangaDetail
                )
            }
        }

        composable<SettingsRoute> {
            val settingsVm = if (hasAppContainer) {
                viewModel<SettingsViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val actionState = if (settingsVm != null) {
                val s by settingsVm.uiState.collectAsStateWithLifecycle()
                s
            } else {
                SettingsActionUiState()
            }

            SettingsScreen(
                currentThemeMode = currentThemeMode,
                onSelectThemeMode = onSelectThemeMode,
                readerPreferences = readerPreferences,
                onSelectReaderMode = onSelectReaderMode,
                onSelectReadingDirection = onSelectReadingDirection,
                onSelectReaderBackground = onSelectReaderBackground,
                isPreviewShowcaseEnabled = isPreviewShowcaseEnabled,
                onTogglePreviewShowcase = onTogglePreviewShowcase,
                onOpenSourceManager = appState::navigateToSourceManager,
                onOpenDownloads = appState::navigateToDownloads,
                onOpenStatistics = appState::navigateToStatistics,
                settingsActionState = actionState,
                onExportBackupToUri = settingsVm?.let { vm -> vm::exportBackupToUri },
                onInspectBackupUri = settingsVm?.let { vm ->
                    { uri -> vm.inspectBackupFileForRestore(context, uri) }
                },
                onConfirmRestoreBackup = settingsVm?.let { vm -> vm::confirmPendingRestore },
                onCancelRestoreBackup = settingsVm?.let { vm -> vm::cancelPendingRestore },
                onClearThumbnailCache = settingsVm?.let { vm -> vm::clearThumbnailCache },
                onDismissActionBanner = settingsVm?.let { vm -> vm::dismissBanner }
            )
        }

        composable<SourceManagerRoute> {
            val sourceVm = if (hasAppContainer) {
                viewModel<SourceManagerViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val loadState = if (sourceVm != null) {
                val observed by sourceVm.uiState.collectAsStateWithLifecycle()
                observed
            } else {
                UiLoadState.Success(SourceManagerUiState())
            }

            SourceManagerScreen(
                onNavigateBack = appState::navigateBack,
                loadState = loadState,
                onToggleSourceEnabled = { id, enabled ->
                    sourceVm?.setSourceEnabled(id, enabled)
                },
                onCheckStatus = { id ->
                    sourceVm?.checkSourceStatus(id)
                },
                onRefreshAll = {
                    sourceVm?.refreshAllSources()
                },
                onAddCustomJsonSource = { id, name, baseUrl, lang ->
                    sourceVm?.addAuthorizedJsonSource(id, name, baseUrl, lang) ?: false
                },
                onDismissBanner = {
                    sourceVm?.dismissBanner()
                }
            )
        }

        composable<DownloadsRoute> {
            val downloadsVm = if (hasAppContainer) {
                viewModel<DownloadsViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val loadState = if (downloadsVm != null) {
                val observed by downloadsVm.uiState.collectAsStateWithLifecycle()
                observed
            } else {
                UiLoadState.Success(DownloadsUiState())
            }

            DownloadsScreen(
                onNavigateBack = appState::navigateBack,
                loadState = loadState,
                onPauseDownload = { chapterId -> downloadsVm?.pauseDownload(chapterId) },
                onResumeDownload = { chapterId -> downloadsVm?.resumeDownload(chapterId) },
                onCancelDownload = { chapterId -> downloadsVm?.cancelDownload(chapterId) },
                onRetryDownload = { chapterId -> downloadsVm?.retryDownload(chapterId) },
                onDeleteDownload = { chapterId -> downloadsVm?.deleteDownloadedChapter(chapterId) },
                onClearThumbnailCache = { downloadsVm?.clearThumbnailCache() },
                onDeleteAllDownloads = { downloadsVm?.deleteAllDownloads() },
                onDismissBanner = { downloadsVm?.dismissBanner() }
            )
        }

        composable<StatisticsRoute> {
            val statsVm = if (hasAppContainer) {
                viewModel<StatisticsViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val loadState = if (statsVm != null) {
                val observed by statsVm.uiState.collectAsStateWithLifecycle()
                observed
            } else {
                UiLoadState.Success(ReadingStatisticsSummary())
            }

            StatisticsScreen(
                onNavigateBack = appState::navigateBack,
                loadState = loadState,
                onOpenMangaDetail = appState::navigateToMangaDetail,
                onOpenDownloads = appState::navigateToDownloads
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
                onToggleInLibrary = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { inLib -> detailVm.setInLibrary(route.mangaId, inLib) }
                } else {
                    null
                },
                onSelectReadingStatus = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { status -> detailVm.updateReadingStatus(route.mangaId, status) }
                } else {
                    null
                },
                onSaveCategories = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { categoryIds -> detailVm.setCategoriesForManga(route.mangaId, categoryIds) }
                } else {
                    null
                },
                onCreateAndAssignCategory = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { name, currentIds ->
                        detailVm.createAndAssignCategory(route.mangaId, name, currentIds)
                    }
                } else {
                    null
                },
                onDownloadChapter = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.downloadChapter(route.mangaId, chapterId) }
                } else {
                    null
                },
                onPauseChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.pauseChapterDownload(chapterId) }
                } else {
                    null
                },
                onResumeChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.resumeChapterDownload(chapterId) }
                } else {
                    null
                },
                onRetryChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.retryChapterDownload(chapterId) }
                } else {
                    null
                },
                onDeleteChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.deleteChapterDownload(chapterId) }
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
