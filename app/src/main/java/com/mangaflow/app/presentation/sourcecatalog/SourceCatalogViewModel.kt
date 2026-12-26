package com.mangaflow.app.presentation.sourcecatalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.SourceConnectorType
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceBrowseSort
import com.mangaflow.app.domain.source.SourceError
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single catalog entry rendered in [SourceCatalogScreen] with live library membership state.
 */
data class SourceCatalogItemUi(
    val summary: CatalogMangaSummary,
    val isInLibrary: Boolean = false,
    val cachedMangaId: Long? = null
)

/**
 * Immutable UI state for Kotatsu-style per-source main catalog browsing.
 */
data class SourceCatalogUiState(
    val sourceId: String = "",
    val sourceName: String = "",
    val baseUrl: String? = null,
    val allowLocalCleartextHttp: Boolean = false,
    val connectorType: SourceConnectorType = SourceConnectorType.AUTHORIZED_JSON,
    val supportsSortTabs: Boolean = false,
    val query: String = "",
    val sortBy: SourceBrowseSort = SourceBrowseSort.POPULAR,
    val availableFilters: com.mangaflow.app.domain.source.SourceFilterMetadata =
        com.mangaflow.app.domain.source.SourceFilterMetadata.EMPTY,
    val includedGenres: Set<String> = emptySet(),
    val excludedGenres: Set<String> = emptySet(),
    val selectedStatusName: String? = null,
    val items: List<SourceCatalogItemUi> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val isLoadingInitial: Boolean = true,
    val isLoadingMore: Boolean = false,
    val loadError: String? = null,
    val loadMoreError: String? = null,
    val requiresBrowserLogin: Boolean = false,
    val browserChallengeUrl: String? = null,
    val openingMangaKey: String? = null,
    val addingMangaKeys: Set<String> = emptySet(),
    val noticeMessage: String? = null
) {
    val activeFilterCount: Int
        get() = includedGenres.size + excludedGenres.size + if (!selectedStatusName.isNullOrBlank()) 1 else 0

    val hasActiveFilters: Boolean
        get() = activeFilterCount > 0

    val asLoadState: UiLoadState<SourceCatalogUiState>
        get() = when {
            isLoadingInitial && items.isEmpty() -> UiLoadState.Loading
            loadError != null && items.isEmpty() -> UiLoadState.Error(loadError)
            else -> UiLoadState.Success(this)
        }
}

/**
 * Reactive ViewModel powering [SourceCatalogScreen]: automatically loads the source's main
 * popular/latest manhwa catalog on open, supports in-source search, native genre/status filtering,
 * infinite scroll pagination, one-tap library addition, and auto-caching details before navigating
 * to MangaDetailScreen.
 */
class SourceCatalogViewModel(
    private val sourceEngine: MangaSourceEngine,
    private val mangaRepository: MangaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourceCatalogUiState())
    val uiState: StateFlow<SourceCatalogUiState> = _uiState.asStateFlow()

    private var activeSourceId: String? = null
    private var fetchJob: Job? = null
    private var libraryObserverJob: Job? = null
    private var rawItems: List<CatalogMangaSummary> = emptyList()
    private var libraryByKey: Map<String, Long> = emptyMap()

    fun initialize(sourceId: String) {
        val normalized = sourceId.trim()
        if (normalized.isEmpty()) return
        if (activeSourceId == normalized && (_uiState.value.items.isNotEmpty() || _uiState.value.isLoadingInitial && fetchJob?.isActive == true)) {
            return
        }
        activeSourceId = normalized
        rawItems = emptyList()
        libraryByKey = emptyMap()

        observeLibraryForSource(normalized)

        viewModelScope.launch {
            runCatching { sourceEngine.restorePersistedSources() }
            val connector = sourceEngine.getConnector(normalized)
            val config = runCatching { sourceEngine.getConfiguration(normalized) }.getOrNull()
            val metadata = connector?.metadata
            val resolvedBaseUrl = config?.baseUrlOverride?.takeIf { it.isNotBlank() } ?: metadata?.baseUrl
            val filterMetadata = runCatching {
                sourceEngine.getSourceFilterMetadata(normalized)
            }.getOrDefault(com.mangaflow.app.domain.source.SourceFilterMetadata.EMPTY)

            _uiState.update {
                it.copy(
                    sourceId = normalized,
                    sourceName = metadata?.name ?: normalized,
                    baseUrl = resolvedBaseUrl,
                    allowLocalCleartextHttp = config?.allowLocalCleartextHttp ?: false,
                    connectorType = metadata?.connectorType ?: SourceConnectorType.AUTHORIZED_JSON,
                    supportsSortTabs = metadata?.connectorType == SourceConnectorType.MANGADEX_API ||
                        (connector as? com.mangaflow.app.data.extension.ExtensionConnectorAdapter)?.supportsLatest == true,
                    availableFilters = filterMetadata,
                    includedGenres = emptySet(),
                    excludedGenres = emptySet(),
                    selectedStatusName = null,
                    isLoadingInitial = true,
                    loadError = null,
                    loadMoreError = null,
                    requiresBrowserLogin = false,
                    items = emptyList(),
                    page = 1,
                    hasNextPage = false
                )
            }
            if (connector == null) {
                _uiState.update {
                    it.copy(
                        isLoadingInitial = false,
                        loadError = "Source '$normalized' is not registered or has been removed."
                    )
                }
                return@launch
            }
            if (metadata?.kind != SourceKind.LOCAL && config?.isEnabled == false) {
                _uiState.update {
                    it.copy(
                        isLoadingInitial = false,
                        loadError = "Source '${metadata?.name ?: normalized}' is currently disabled. Enable it in Source Manager to browse."
                    )
                }
                return@launch
            }
            loadPage(page = 1, append = false)
        }
    }

    private fun observeLibraryForSource(sourceId: String) {
        libraryObserverJob?.cancel()
        libraryObserverJob = viewModelScope.launch {
            mangaRepository.observeLibraryManga().collect { libraryItems ->
                libraryByKey = libraryItems
                    .filter { it.sourceId.equals(sourceId, ignoreCase = true) }
                    .associate { it.sourceMangaKey to it.id }
                _uiState.update { state ->
                    state.copy(items = mapItemsWithLibraryState(rawItems))
                }
            }
        }
    }

    fun selectSort(sort: SourceBrowseSort) {
        if (_uiState.value.sortBy == sort && _uiState.value.query.isBlank()) return
        _uiState.update { it.copy(sortBy = sort, query = "") }
        loadPage(page = 1, append = false)
    }

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
    }

    fun submitSearch(overrideQuery: String? = null) {
        val targetQuery = (overrideQuery ?: _uiState.value.query).trim()
        _uiState.update { it.copy(query = targetQuery) }
        loadPage(page = 1, append = false)
    }

    fun clearSearch() {
        val wasNonEmpty = _uiState.value.query.isNotBlank()
        _uiState.update { it.copy(query = "") }
        if (wasNonEmpty) {
            loadPage(page = 1, append = false)
        }
    }

    /**
     * Single-batch filter application: updates active genre/status filters and triggers
     * exactly one catalog page reload.
     */
    fun applyFilters(
        includedGenres: Set<String>,
        excludedGenres: Set<String>,
        statusName: String?
    ) {
        _uiState.update {
            it.copy(
                includedGenres = includedGenres,
                excludedGenres = excludedGenres,
                selectedStatusName = statusName?.trim()?.takeIf { s -> s.isNotEmpty() }
            )
        }
        loadPage(page = 1, append = false)
    }

    fun clearFilters() {
        if (!_uiState.value.hasActiveFilters) return
        _uiState.update {
            it.copy(
                includedGenres = emptySet(),
                excludedGenres = emptySet(),
                selectedStatusName = null
            )
        }
        loadPage(page = 1, append = false)
    }

    fun refresh() {
        loadPage(page = 1, append = false)
    }

    fun loadNextPage() {
        val current = _uiState.value
        if (current.isLoadingInitial || current.isLoadingMore || !current.hasNextPage) return
        loadPage(page = current.page + 1, append = true)
    }

    fun dismissNotice() {
        _uiState.update { it.copy(noticeMessage = null) }
    }

    fun openManga(
        summary: CatalogMangaSummary,
        onOpened: (Long) -> Unit
    ) {
        val sourceId = activeSourceId ?: return
        val key = summary.identity.normalizedMangaKey
        if (_uiState.value.openingMangaKey != null) return

        viewModelScope.launch {
            val existingId = libraryByKey[key]
                ?: runCatching { mangaRepository.getMangaIdBySourceKey(sourceId, key) }.getOrNull()
            if (existingId != null) {
                onOpened(existingId)
                return@launch
            }

            _uiState.update { it.copy(openingMangaKey = key, noticeMessage = null) }
            try {
                when (
                    val cached = sourceEngine.fetchAndCacheMangaDetails(
                        sourceId = sourceId,
                        sourceMangaKey = key,
                        addToLibrary = false
                    )
                ) {
                    is AppResult.Success -> {
                        _uiState.update { it.copy(openingMangaKey = null) }
                        onOpened(cached.data.mangaId)
                    }
                    is AppResult.Error -> {
                        val srcErr = cached.sourceErrorOrNull()
                        val needsBrowser = srcErr is SourceError.AccessBlocked ||
                            srcErr is SourceError.Unauthorized
                        _uiState.update {
                            it.copy(
                                openingMangaKey = null,
                                requiresBrowserLogin = it.requiresBrowserLogin || needsBrowser,
                                noticeMessage = "Unable to open '${summary.title}': ${cached.message}"
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        openingMangaKey = null,
                        noticeMessage = t.message ?: "Failed to load manga details"
                    )
                }
            }
        }
    }

    fun quickAddToLibrary(summary: CatalogMangaSummary) {
        val sourceId = activeSourceId ?: return
        val key = summary.identity.normalizedMangaKey
        if (key in _uiState.value.addingMangaKeys) return

        viewModelScope.launch {
            _uiState.update { it.copy(addingMangaKeys = it.addingMangaKeys + key) }
            try {
                when (
                    val res = sourceEngine.fetchAndCacheMangaDetails(
                        sourceId = sourceId,
                        sourceMangaKey = key,
                        addToLibrary = true
                    )
                ) {
                    is AppResult.Success -> {
                        mangaRepository.setInLibrary(res.data.mangaId, true)
                        _uiState.update {
                            it.copy(
                                addingMangaKeys = it.addingMangaKeys - key,
                                noticeMessage = "Added '${summary.title}' to Library"
                            )
                        }
                    }
                    is AppResult.Error -> {
                        _uiState.update {
                            it.copy(
                                addingMangaKeys = it.addingMangaKeys - key,
                                noticeMessage = "Could not add '${summary.title}': ${res.message}"
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        addingMangaKeys = it.addingMangaKeys - key,
                        noticeMessage = t.message ?: "Could not add manga to Library"
                    )
                }
            }
        }
    }

    private fun loadPage(page: Int, append: Boolean) {
        val sourceId = activeSourceId ?: return
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val currentState = _uiState.value
            val currentQuery = currentState.query.trim()
            val currentSort = currentState.sortBy
            val currentIncluded = currentState.includedGenres
            val currentExcluded = currentState.excludedGenres
            val currentStatus = currentState.selectedStatusName
            _uiState.update {
                if (append) {
                    it.copy(isLoadingMore = true, loadMoreError = null)
                } else {
                    it.copy(
                        isLoadingInitial = true,
                        isLoadingMore = false,
                        loadError = null,
                        loadMoreError = null,
                        requiresBrowserLogin = false
                    )
                }
            }

            try {
                when (
                    val result = sourceEngine.searchSource(
                        sourceId = sourceId,
                        query = SourceSearchQuery(
                            query = currentQuery,
                            page = page,
                            sortBy = currentSort,
                            includedGenres = currentIncluded,
                            excludedGenres = currentExcluded,
                            statusFilterName = currentStatus
                        )
                    )
                ) {
                    is AppResult.Success -> {
                        val merged = if (append) {
                            val seen = rawItems.mapTo(HashSet()) { it.identity.normalizedMangaKey }
                            rawItems + result.data.items.filter { seen.add(it.identity.normalizedMangaKey) }
                        } else {
                            result.data.items
                        }
                        rawItems = merged
                        _uiState.update {
                            it.copy(
                                items = mapItemsWithLibraryState(merged),
                                page = result.data.page,
                                hasNextPage = result.data.hasNextPage,
                                isLoadingInitial = false,
                                isLoadingMore = false,
                                loadError = null,
                                loadMoreError = null,
                                requiresBrowserLogin = false,
                                browserChallengeUrl = null
                            )
                        }
                    }

                    is AppResult.Error -> {
                        val srcErr = result.sourceErrorOrNull()
                        val needsBrowser = srcErr is SourceError.AccessBlocked ||
                            srcErr is SourceError.Unauthorized
                        val challengeUrl = (srcErr as? SourceError.AccessBlocked)?.challengeUrl
                        _uiState.update {
                            if (append) {
                                it.copy(
                                    isLoadingMore = false,
                                    loadMoreError = result.message,
                                    requiresBrowserLogin = it.requiresBrowserLogin || needsBrowser,
                                    browserChallengeUrl = challengeUrl ?: it.browserChallengeUrl
                                )
                            } else {
                                it.copy(
                                    isLoadingInitial = false,
                                    loadError = result.message,
                                    requiresBrowserLogin = needsBrowser,
                                    browserChallengeUrl = challengeUrl ?: it.baseUrl
                                )
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val msg = t.message ?: "Failed to load catalog"
                _uiState.update {
                    if (append) {
                        it.copy(isLoadingMore = false, loadMoreError = msg)
                    } else {
                        it.copy(isLoadingInitial = false, loadError = msg)
                    }
                }
            }
        }
    }

    private fun mapItemsWithLibraryState(items: List<CatalogMangaSummary>): List<SourceCatalogItemUi> =
        items.map { summary ->
            val cachedId = libraryByKey[summary.identity.normalizedMangaKey]
            SourceCatalogItemUi(
                summary = summary,
                isInLibrary = cachedId != null,
                cachedMangaId = cachedId
            )
        }
}
