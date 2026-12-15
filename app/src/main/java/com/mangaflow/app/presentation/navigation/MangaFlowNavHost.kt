package com.mangaflow.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.mangaflow.app.core.permission.rememberNotificationPermissionGate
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
import com.mangaflow.app.presentation.library.LibraryActionStatus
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
    onUpdateReaderPreferences: (ReaderPreferences) -> Unit = {},
    isPreviewShowcaseEnabled: Boolean = false,
    onTogglePreviewShowcase: (Boolean) -> Unit = {},
    tabTransitionDelayMillis: Long = NavigationTransitions.DEFAULT_TAB_SETTLE_DELAY_MS
) {
    val context = LocalContext.current
    val hasAppContainer = context.applicationContext is MangaFlowApplication

    // Skip brief loading delay only on initial cold-start render of Home; enable on every tab switch.
    val lastTopLevelRef = remember { arrayOf<TopLevelDestination?>(null) }
    var hasSwitchedTab by remember { androidx.compose.runtime.mutableStateOf(false) }
    val activeTopLevel = appState.currentTopLevelDestination
    androidx.compose.runtime.LaunchedEffect(activeTopLevel) {
        if (activeTopLevel != null) {
            val prev = lastTopLevelRef[0]
            if (prev != null && prev != activeTopLevel) {
                hasSwitchedTab = true
            }
            lastTopLevelRef[0] = activeTopLevel
        }
    }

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
        enterTransition = { NavigationTransitions.enterTransition(this) },
        exitTransition = { NavigationTransitions.exitTransition(this) },
        popEnterTransition = { NavigationTransitions.popEnterTransition(this) },
        popExitTransition = { NavigationTransitions.popExitTransition(this) },
        modifier = modifier
    ) {
        composable<HomeRoute> { backStackEntry ->
            KotatsuTabTransitionHost(
                tabKey = "home_${backStackEntry.id}",
                enableBriefLoading = hasSwitchedTab,
                delayMillis = tabTransitionDelayMillis
            ) {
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
        }

        composable<LibraryRoute> { backStackEntry ->
            KotatsuTabTransitionHost(
                tabKey = "library_${backStackEntry.id}",
                enableBriefLoading = true,
                delayMillis = tabTransitionDelayMillis
            ) {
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
                val libraryPrefs = if (libraryVm != null) {
                    val prefs by libraryVm.libraryPreferences.collectAsStateWithLifecycle()
                    prefs
                } else {
                    null
                }
                val actionStatus = if (libraryVm != null) {
                    val act by libraryVm.actionStatus.collectAsStateWithLifecycle()
                    act
                } else {
                    LibraryActionStatus.Idle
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
                    libraryPreferences = libraryPrefs,
                    onSelectLayoutMode = libraryVm?.let { vm -> vm::setLayoutMode },
                    onSelectSortOption = libraryVm?.let { vm -> vm::setSortOption },
                    importStatus = importStatus,
                    onImportDocuments = libraryVm?.let { vm -> vm::importDocuments },
                    onImportFolderTree = libraryVm?.let { vm -> vm::importFolderTree },
                    onDismissImportStatus = libraryVm?.let { vm -> vm::dismissImportStatus } ?: {},
                    actionStatus = actionStatus,
                    onDismissActionStatus = libraryVm?.let { vm -> vm::dismissActionStatus } ?: {},
                    onRefreshUpdates = libraryVm?.let { vm -> vm::refreshLibraryUpdates },
                    categories = categories,
                    onCreateCategory = libraryVm?.let { vm -> vm::createCategory },
                    onDeleteCategory = libraryVm?.let { vm -> vm::deleteCategory },
                    onBatchSetReadingStatus = libraryVm?.let { vm -> vm::batchSetReadingStatus },
                    onBatchSetFavorite = libraryVm?.let { vm -> vm::batchSetFavorite },
                    onBatchAssignCategories = libraryVm?.let { vm -> vm::batchAssignCategories },
                    onCreateCategoryAndBatchAdd = libraryVm?.let { vm -> vm::createCategoryAndBatchAdd },
                    onBatchRemoveFromLibrary = libraryVm?.let { vm -> vm::batchRemoveFromLibrary },
                    onBatchDeletePermanently = libraryVm?.let { vm -> vm::batchDeletePermanently },
                    onOpenDownloads = appState::navigateToDownloads,
                    onWatchFolderTree = libraryVm?.let { vm -> vm::watchFolderTree },
                    onOpenSearch = {
                        appState.navigateToTopLevelDestination(TopLevelDestination.SEARCH)
                    },
                    onOpenMangaDetail = appState::navigateToMangaDetail
                )
            }
        }

        composable<SearchRoute> { backStackEntry ->
            KotatsuTabTransitionHost(
                tabKey = "search_${backStackEntry.id}",
                enableBriefLoading = true,
                delayMillis = tabTransitionDelayMillis
            ) {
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
                        onBrowseSource = appState::navigateToSourceCatalog,
                        onOpenInAppBrowser = appState::navigateToInAppBrowser,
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
                            onBrowseSource = appState::navigateToSourceCatalog,
                            onOpenInAppBrowser = appState::navigateToInAppBrowser,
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
                            onBrowseSource = appState::navigateToSourceCatalog,
                            onOpenInAppBrowser = appState::navigateToInAppBrowser,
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
                        onBrowseSource = appState::navigateToSourceCatalog,
                        onOpenInAppBrowser = appState::navigateToInAppBrowser,
                        onOpenMangaDetail = appState::navigateToMangaDetail
                    )
                }
            }
        }

        composable<SettingsRoute> { backStackEntry ->
            KotatsuTabTransitionHost(
                tabKey = "settings_${backStackEntry.id}",
                enableBriefLoading = true,
                delayMillis = tabTransitionDelayMillis
            ) {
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
                    onUpdateReaderPreferences = onUpdateReaderPreferences,
                    isPreviewShowcaseEnabled = isPreviewShowcaseEnabled,
                    onTogglePreviewShowcase = onTogglePreviewShowcase,
                    onOpenSourceManager = appState::navigateToSourceManager,
                    onOpenExtensions = appState::navigateToExtensions,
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
                    onClearImageCache = settingsVm?.let { vm -> vm::clearImageCache },
                    onDismissActionBanner = settingsVm?.let { vm -> vm::dismissBanner },
                    onSetUpdateSchedule = settingsVm?.let { vm -> vm::setUpdateSchedule },
                    onCheckUpdatesNow = settingsVm?.let { vm -> vm::checkUpdatesNow },
                    onAddWatchedFolder = settingsVm?.let { vm -> vm::addWatchedFolder },
                    onToggleWatchedFolder = settingsVm?.let { vm -> vm::setWatchedFolderEnabled },
                    onSyncWatchedFolder = settingsVm?.let { vm -> vm::syncWatchedFolder },
                    onRemoveWatchedFolder = settingsVm?.let { vm -> vm::removeWatchedFolder }
                )
            }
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
                onSaveRemoteSource = { draft, isEdit ->
                    sourceVm?.saveRemoteSource(draft, isEdit) ?: false
                },
                onTestConnection = { draft ->
                    sourceVm?.testConnection(draft)
                },
                onResetConnectionTest = {
                    sourceVm?.resetConnectionTest()
                },
                onResetSaveState = {
                    sourceVm?.resetSaveState()
                },
                onRequestDeleteSource = { id ->
                    sourceVm?.requestDeleteSource(id)
                },
                onConfirmDeleteSource = { mode ->
                    sourceVm?.confirmDeleteSource(mode)
                },
                onDismissDeleteDialog = {
                    sourceVm?.dismissDeleteDialog()
                },
                onDismissBanner = {
                    sourceVm?.dismissBanner()
                },
                onOpenInAppBrowser = appState::navigateToInAppBrowser,
                onClearSourceCookies = { id, url ->
                    sourceVm?.clearSourceCookies(id, url)
                },
                onBrowseSource = appState::navigateToSourceCatalog,
                onOpenLibrary = {
                    appState.navigateToTopLevelDestination(TopLevelDestination.LIBRARY)
                },
                onOpenExtensions = appState::navigateToExtensions
            )
        }

        composable<ExtensionsRoute> {
            val extVm = if (hasAppContainer) {
                viewModel<com.mangaflow.app.presentation.extensions.ExtensionsViewModel>(
                    factory = AppViewModelProvider.Factory
                )
            } else {
                null
            }
            val uiState = if (extVm != null) {
                val observed by extVm.uiState.collectAsStateWithLifecycle()
                observed
            } else {
                com.mangaflow.app.presentation.extensions.ExtensionsUiState()
            }

            com.mangaflow.app.presentation.extensions.ExtensionsScreen(
                uiState = uiState,
                onNavigateBack = appState::navigateBack,
                onRefresh = { extVm?.refreshAll() },
                onSearchQueryChange = { extVm?.onSearchQueryChange(it) },
                onSelectLanguage = { extVm?.onSelectLanguage(it) },
                onToggleSafeMode = { extVm?.onToggleSafeMode(it) },
                onToggleShowNsfw = { extVm?.onToggleShowNsfw(it) },
                onTrustExtension = { pkg, sig -> extVm?.onTrustExtension(pkg, sig) },
                onRevokeTrust = { pkg -> extVm?.onRevokeTrust(pkg) },
                onToggleExtensionEnabled = { pkg, enabled -> extVm?.onToggleExtensionEnabled(pkg, enabled) },
                onInstallExtension = { ext -> extVm?.onInstallExtension(ext) },
                onUninstallExtension = { pkg -> extVm?.onUninstallExtension(pkg) },
                onAddRepo = { url, cb -> extVm?.onAddRepo(url, cb) },
                onRemoveRepo = { baseUrl -> extVm?.onRemoveRepo(baseUrl) },
                onBrowseSource = appState::navigateToSourceCatalog,
                onDismissStatusMessage = { extVm?.onDismissStatusMessage() }
            )
        }

        composable<SourceCatalogRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<SourceCatalogRoute>()
            val catalogVm = if (hasAppContainer) {
                viewModel<com.mangaflow.app.presentation.sourcecatalog.SourceCatalogViewModel>(
                    factory = AppViewModelProvider.Factory
                )
            } else {
                null
            }
            androidx.compose.runtime.LaunchedEffect(route.sourceId, catalogVm) {
                catalogVm?.initialize(route.sourceId)
            }
            HandleSingleBrowserCompletionRefresh(
                savedStateHandle = backStackEntry.savedStateHandle,
                enabled = catalogVm != null,
                onRefresh = { catalogVm?.refresh() }
            )
            val uiState = if (catalogVm != null) {
                val state by catalogVm.uiState.collectAsStateWithLifecycle()
                state
            } else {
                com.mangaflow.app.presentation.sourcecatalog.SourceCatalogUiState(
                    sourceId = route.sourceId,
                    sourceName = route.sourceId,
                    isLoadingInitial = false
                )
            }

            com.mangaflow.app.presentation.sourcecatalog.SourceCatalogScreen(
                uiState = uiState,
                onNavigateBack = appState::navigateBack,
                onSelectSort = { sort -> catalogVm?.selectSort(sort) },
                onQueryChange = { q -> catalogVm?.updateQuery(q) },
                onSubmitSearch = { catalogVm?.submitSearch() },
                onClearSearch = { catalogVm?.clearSearch() },
                onRefresh = { catalogVm?.refresh() },
                onLoadNextPage = { catalogVm?.loadNextPage() },
                onOpenManga = { summary ->
                    catalogVm?.openManga(summary) { mangaId ->
                        appState.navigateToMangaDetail(mangaId)
                    }
                },
                onQuickAddToLibrary = { summary ->
                    catalogVm?.quickAddToLibrary(summary)
                },
                onDismissNotice = { catalogVm?.dismissNotice() },
                onOpenInAppBrowser = appState::navigateToInAppBrowser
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

            val notificationGate = rememberNotificationPermissionGate()
            DownloadsScreen(
                onNavigateBack = appState::navigateBack,
                loadState = loadState,
                onPauseDownload = { chapterId -> downloadsVm?.pauseDownload(chapterId) },
                onResumeDownload = { chapterId ->
                    notificationGate.run { downloadsVm?.resumeDownload(chapterId) }
                },
                onCancelDownload = { chapterId -> downloadsVm?.cancelDownload(chapterId) },
                onRetryDownload = { chapterId ->
                    notificationGate.run { downloadsVm?.retryDownload(chapterId) }
                },
                onPauseAll = { downloadsVm?.pauseAll() },
                onResumeAll = { notificationGate.run { downloadsVm?.resumeAll() } },
                onCancelAll = { downloadsVm?.cancelAll() },
                onSetMaxConcurrent = { downloadsVm?.setMaxConcurrent(it) },
                onSetWifiOnly = { downloadsVm?.setWifiOnly(it) },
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
            val historyVm = if (hasAppContainer) {
                viewModel<HistoryViewModel>(factory = AppViewModelProvider.Factory)
            } else {
                null
            }
            val dbLoadState = if (historyVm != null) {
                val state by historyVm.historyState.collectAsStateWithLifecycle()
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
                onResumeChapter = appState::navigateToReader,
                onRemoveChapter = historyVm?.let { vm -> vm::removeChapterFromHistory },
                onRemoveMangaHistory = historyVm?.let { vm -> vm::removeMangaFromHistory },
                onClearAllHistory = historyVm?.let { vm -> vm::clearAllHistory }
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

            val detailNotificationGate = rememberNotificationPermissionGate()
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
                    { chapterId ->
                        detailNotificationGate.run { detailVm.downloadChapter(route.mangaId, chapterId) }
                    }
                } else {
                    null
                },
                onPauseChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.pauseChapterDownload(chapterId) }
                } else {
                    null
                },
                onResumeChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId ->
                        detailNotificationGate.run { detailVm.resumeChapterDownload(chapterId) }
                    }
                } else {
                    null
                },
                onRetryChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId ->
                        detailNotificationGate.run { detailVm.retryChapterDownload(chapterId) }
                    }
                } else {
                    null
                },
                onDeleteChapterDownload = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterId -> detailVm.deleteChapterDownload(chapterId) }
                } else {
                    null
                },
                onRefreshSource = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { detailVm.refreshFromSource(route.mangaId) }
                } else {
                    null
                },
                onToggleChapterSort = detailVm?.let { vm -> vm::setChapterSortAscending },
                onMarkChapterCompleted = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapter, completed ->
                        detailVm.setChapterCompleted(route.mangaId, chapter, completed)
                    }
                } else {
                    null
                },
                onMarkChaptersCompleted = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapters, completed ->
                        detailVm.setChaptersCompleted(route.mangaId, chapters, completed)
                    }
                } else {
                    null
                },
                onMarkPreviousChaptersRead = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapter, allChapters ->
                        detailVm.markPreviousChaptersRead(route.mangaId, chapter, allChapters)
                    }
                } else {
                    null
                },
                onDownloadUnreadChapters = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapters, downloads ->
                        detailNotificationGate.run {
                            detailVm.downloadUnreadChapters(route.mangaId, chapters, downloads)
                        }
                    }
                } else {
                    null
                },
                onDownloadChapters = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterIds ->
                        detailNotificationGate.run {
                            detailVm.downloadChapters(route.mangaId, chapterIds)
                        }
                    }
                } else {
                    null
                },
                onDeleteDownloadedChapters = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { chapterIds -> detailVm.deleteDownloadedChapters(chapterIds) }
                } else {
                    null
                },
                onDeleteAllDownloads = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { detailVm.deleteAllDownloadsForManga(route.mangaId) }
                } else {
                    null
                },
                onRemoveFromLibrary = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { detailVm.removeFromLibrary(route.mangaId) }
                } else {
                    null
                },
                onDeleteMangaPermanently = if (detailVm != null && dbDetailState is UiLoadState.Success) {
                    { coverUri ->
                        detailVm.deleteMangaPermanently(route.mangaId, coverUri) {
                            appState.navigateBack()
                        }
                    }
                } else {
                    null
                },
                onDismissActionFeedback = detailVm?.let { vm -> vm::dismissActionFeedback },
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
            val dbReaderState = if (readerVm != null && !isPreviewShowcaseEnabled) {
                val flow = remember(readerVm, route.mangaId, route.chapterId) {
                    readerVm.observeSession(route.mangaId, route.chapterId)
                }
                val observed by flow.collectAsStateWithLifecycle(
                    initialValue = UiLoadState.Loading
                )
                observed ?: UiLoadState.Error(
                    "Unable to find chapter #${route.chapterId} for this title."
                )
            } else {
                null
            }

            ReaderScreen(
                mangaId = route.mangaId,
                chapterId = route.chapterId,
                readerPreferences = readerPreferences,
                onUpdateReaderPreferences = onUpdateReaderPreferences,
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

        composable<InAppBrowserRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<InAppBrowserRoute>()
            val cookieBridge = remember(context, hasAppContainer) {
                if (hasAppContainer) {
                    (context.applicationContext as MangaFlowApplication).container.webCookieBridge
                } else {
                    null
                }
            }
            com.mangaflow.app.presentation.browser.InAppBrowserScreen(
                sourceId = route.sourceId,
                initialUrl = route.initialUrl,
                title = route.title,
                allowLocalCleartextHttp = route.allowLocalCleartextHttp,
                onClearCookiesForUrl = { url -> cookieBridge?.clearCookiesForUrl(url) },
                onFlushCookies = { cookieBridge?.flush() },
                onSyncCookiesForUrl = { url -> cookieBridge?.syncFromWebView(url) },
                onNavigateBack = {
                    val synced = if (cookieBridge != null) {
                        runCatching {
                            cookieBridge.syncFromWebView(route.initialUrl)
                            true
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (synced) {
                        appState.navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set(IN_APP_BROWSER_COMPLETION_TOKEN_KEY, System.nanoTime())
                    }
                    appState.navigateBack()
                }
            )
        }
    }
}

internal const val IN_APP_BROWSER_COMPLETION_TOKEN_KEY = "in_app_browser_completion_token"

@Composable
internal fun HandleSingleBrowserCompletionRefresh(
    savedStateHandle: androidx.lifecycle.SavedStateHandle,
    enabled: Boolean,
    onRefresh: () -> Unit
) {
    val browserCompletionToken by savedStateHandle
        .getStateFlow(IN_APP_BROWSER_COMPLETION_TOKEN_KEY, 0L)
        .collectAsStateWithLifecycle()
    var lastHandledToken by androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableLongStateOf(0L)
    }
    androidx.compose.runtime.LaunchedEffect(browserCompletionToken, enabled) {
        if (browserCompletionToken != 0L && browserCompletionToken != lastHandledToken && enabled) {
            lastHandledToken = browserCompletionToken
            savedStateHandle[IN_APP_BROWSER_COMPLETION_TOKEN_KEY] = 0L
            onRefresh()
        }
    }
}
