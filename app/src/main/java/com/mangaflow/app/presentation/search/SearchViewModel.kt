package com.mangaflow.app.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSortComparator
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.SearchHistoryRepository
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.MangaSourceEngine
import com.mangaflow.app.domain.source.SourceCatalogEntry
import com.mangaflow.app.domain.source.SourceSearchQuery
import com.mangaflow.app.domain.source.sourceErrorOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Remote catalog hit returned from an enabled [SourceKind.AUTHORIZED_REMOTE] connector.
 */
data class RemoteSearchHit(
    val sourceId: String,
    val sourceName: String,
    val summary: CatalogMangaSummary,
    val isInLibrary: Boolean = false,
    val cachedMangaId: Long? = null
)

/**
 * Non-fatal error reported by an individual remote source during multi-source search.
 */
data class SourceSearchWarning(
    val sourceId: String,
    val sourceName: String,
    val message: String,
    val baseUrl: String? = null,
    val requiresBrowserLogin: Boolean = false,
    val allowLocalCleartextHttp: Boolean = false
)

/**
 * Registered source filter option displayed in Search filter chips.
 */
data class SourceFilterOption(
    val sourceId: String,
    val sourceName: String,
    val kind: SourceKind,
    val isEnabled: Boolean
)

/**
 * Practical suggestion computed from library titles, authors, and categories.
 */
enum class SuggestionKind {
    TITLE,
    AUTHOR,
    CATEGORY
}

data class SearchSuggestion(
    val text: String,
    val kind: SuggestionKind
)

/**
 * Unified reactive UI state for [SearchScreen].
 */
data class SearchUiState(
    val query: String = "",
    val selectedSourceId: String? = null,
    val selectedCategoryName: String? = null,
    val selectedStatus: ReadingStatus? = null,
    val onlyFavorites: Boolean = false,
    val sortOption: LibrarySortOption = LibrarySortOption.TITLE,
    val includedGenres: Set<String> = emptySet(),
    val excludedGenres: Set<String> = emptySet(),
    val selectedStatusName: String? = null,
    val localMatches: List<MangaItem> = emptyList(),
    val remoteHits: List<RemoteSearchHit> = emptyList(),
    val isSearchingRemote: Boolean = false,
    val remoteWarnings: List<SourceSearchWarning> = emptyList(),
    val recentQueries: List<String> = emptyList(),
    val suggestions: List<SearchSuggestion> = emptyList(),
    val availableSources: List<SourceFilterOption> = emptyList(),
    val availableCategories: List<Category> = emptyList(),
    val totalLibraryCount: Int = 0,
    val addingKeys: Set<String> = emptySet(),
    val actionMessage: String? = null
) {
    val activeGenreFilterCount: Int
        get() = includedGenres.size + excludedGenres.size + if (!selectedStatusName.isNullOrBlank()) 1 else 0
}

/**
 * Reactive ViewModel orchestrating unified local Room search, connected remote catalog search,
 * source/category/status/favorites/genre filtering, deterministic sorting, persistent search history,
 * practical query suggestions, and one-tap library addition.
 */
class SearchViewModel(
    private val mangaRepository: MangaRepository,
    private val categoryRepository: CategoryRepository? = null,
    private val sourceEngine: MangaSourceEngine? = null,
    private val searchHistoryRepository: SearchHistoryRepository? = null
) : ViewModel() {

    private data class FilterCriteria(
        val query: String = "",
        val selectedSourceId: String? = null,
        val selectedCategoryName: String? = null,
        val selectedStatus: ReadingStatus? = null,
        val onlyFavorites: Boolean = false,
        val sortOption: LibrarySortOption = LibrarySortOption.TITLE,
        val includedGenres: Set<String> = emptySet(),
        val excludedGenres: Set<String> = emptySet(),
        val selectedStatusName: String? = null
    )

    private data class RemoteSearchSnapshot(
        val isSearching: Boolean = false,
        val hits: List<RemoteSearchHit> = emptyList(),
        val warnings: List<SourceSearchWarning> = emptyList(),
        val lastQueryKey: String? = null
    )

    private val filterCriteria = MutableStateFlow(FilterCriteria())
    private val remoteSnapshot = MutableStateFlow(RemoteSearchSnapshot())
    private val addingKeys = MutableStateFlow<Set<String>>(emptySet())
    private val actionMessage = MutableStateFlow<String?>(null)
    private var remoteSearchJob: Job? = null

    /**
     * Legacy Phase 3–6 state stream preserved for backward compatibility.
     */
    val catalogState: StateFlow<UiLoadState<List<MangaItem>>> =
        mangaRepository.observeLibraryManga()
            .map<List<MangaItem>, UiLoadState<List<MangaItem>>> { UiLoadState.Success(it) }
            .catch { error ->
                emit(UiLoadState.Error(error.message ?: "Failed to search library"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UiLoadState.Success(emptyList())
            )

    private val categoriesFlow = (categoryRepository?.observeCategories() ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val historyFlow = (searchHistoryRepository?.observeRecentQueries(limit = 10)
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val sourcesFlow = (sourceEngine?.observeSourceCatalogEntries()
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val localCatalogFlow = mangaRepository.observeLibraryManga()
        .map<List<MangaItem>, UiLoadState<List<MangaItem>>> { UiLoadState.Success(it) }
        .catch { error ->
            emit(UiLoadState.Error(error.message ?: "Failed to load collection"))
        }

    private data class CoreInputs(
        val libraryState: UiLoadState<List<MangaItem>>,
        val categories: List<Category>,
        val recentQueries: List<String>,
        val sourceEntries: List<SourceCatalogEntry>,
        val criteria: FilterCriteria
    )

    private val coreInputsFlow = combine(
        localCatalogFlow,
        categoriesFlow,
        historyFlow,
        sourcesFlow,
        filterCriteria
    ) { libraryState, categories, recentQueries, sourceEntries, criteria ->
        CoreInputs(
            libraryState = libraryState,
            categories = categories,
            recentQueries = recentQueries,
            sourceEntries = sourceEntries,
            criteria = criteria
        )
    }

    val uiState: StateFlow<UiLoadState<SearchUiState>> = combine(
        coreInputsFlow,
        remoteSnapshot,
        addingKeys,
        actionMessage
    ) { core, remote, busyKeys, notice ->
        when (val libState = core.libraryState) {
            is UiLoadState.Loading -> UiLoadState.Loading
            is UiLoadState.Error -> UiLoadState.Error(libState.message)
            is UiLoadState.Success -> {
                val libraryItems = libState.data
                val criteria = core.criteria
                val normalizedQuery = criteria.query.trim().lowercase()

                val includedLower = criteria.includedGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                val excludedLower = criteria.excludedGenres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
                val statusNameLower = criteria.selectedStatusName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

                val filteredLocal = libraryItems
                    .filter { manga ->
                        val matchesQuery = normalizedQuery.isEmpty() ||
                            manga.title.lowercase().contains(normalizedQuery) ||
                            manga.author.lowercase().contains(normalizedQuery) ||
                            manga.description.lowercase().contains(normalizedQuery) ||
                            manga.categories.any { it.lowercase().contains(normalizedQuery) }
                        val matchesSource = criteria.selectedSourceId == null ||
                            manga.sourceId.equals(criteria.selectedSourceId, ignoreCase = true)
                        val matchesCategory = criteria.selectedCategoryName == null ||
                            manga.categories.any {
                                it.equals(criteria.selectedCategoryName, ignoreCase = true)
                            }
                        val matchesStatus = criteria.selectedStatus == null ||
                            manga.status == criteria.selectedStatus
                        val matchesFav = !criteria.onlyFavorites || manga.isFavorite
                        val mangaTags = (manga.categories + listOfNotNull(manga.formatLabel))
                            .map { it.trim().lowercase() }
                            .toSet()
                        val matchesIncluded = includedLower.isEmpty() ||
                            includedLower.all { req -> mangaTags.any { it.contains(req) || req.contains(it) } }
                        val matchesExcluded = excludedLower.isEmpty() ||
                            mangaTags.none { tag -> excludedLower.any { ex -> tag.contains(ex) || ex.contains(tag) } }
                        val matchesStatusName = statusNameLower == null ||
                            manga.status.displayName.lowercase().contains(statusNameLower) ||
                            (statusNameLower == "ongoing" && manga.status == ReadingStatus.READING)
                        matchesQuery && matchesSource && matchesCategory && matchesStatus &&
                            matchesFav && matchesIncluded && matchesExcluded && matchesStatusName
                    }
                    .sortedWith(MangaSortComparator.forOption(criteria.sortOption))

                val libraryLookup = libraryItems.associateBy { item ->
                    "${item.sourceId}::${item.sourceMangaKey}"
                }

                val enabledSourceIds = core.sourceEntries
                    .filter { it.configuration.isEnabled }
                    .map { it.metadata.sourceId }
                    .toSet()

                val filteredRemote = remote.hits
                    .filter { hit ->
                        (enabledSourceIds.isEmpty() || hit.sourceId in enabledSourceIds) &&
                            (criteria.selectedSourceId == null ||
                                hit.sourceId.equals(criteria.selectedSourceId, ignoreCase = true)) &&
                            (criteria.selectedCategoryName == null ||
                                hit.summary.genres.any {
                                    it.equals(criteria.selectedCategoryName, ignoreCase = true)
                                })
                    }
                    .map { hit ->
                        val key = "${hit.sourceId}::${hit.summary.identity.normalizedMangaKey}"
                        val inLibItem = libraryLookup[key]
                        hit.copy(
                            isInLibrary = inLibItem != null,
                            cachedMangaId = inLibItem?.id ?: hit.cachedMangaId
                        )
                    }

                val availableSources = if (core.sourceEntries.isNotEmpty()) {
                    core.sourceEntries.map { entry ->
                        SourceFilterOption(
                            sourceId = entry.metadata.sourceId,
                            sourceName = entry.metadata.name,
                            kind = entry.metadata.kind,
                            isEnabled = entry.configuration.isEnabled
                        )
                    }
                } else {
                    buildList {
                        add(
                            SourceFilterOption(
                                sourceId = MangaSource.LOCAL_SOURCE_ID,
                                sourceName = "Local Storage",
                                kind = SourceKind.LOCAL,
                                isEnabled = true
                            )
                        )
                        libraryItems
                            .distinctBy { it.sourceId }
                            .filterNot { it.sourceId == MangaSource.LOCAL_SOURCE_ID }
                            .forEach { item ->
                                add(
                                    SourceFilterOption(
                                        sourceId = item.sourceId,
                                        sourceName = item.sourceName,
                                        kind = SourceKind.AUTHORIZED_REMOTE,
                                        isEnabled = true
                                    )
                                )
                            }
                    }
                }

                val suggestions = computeSuggestions(
                    query = criteria.query,
                    libraryItems = libraryItems,
                    categories = core.categories
                )

                UiLoadState.Success(
                    SearchUiState(
                        query = criteria.query,
                        selectedSourceId = criteria.selectedSourceId,
                        selectedCategoryName = criteria.selectedCategoryName,
                        selectedStatus = criteria.selectedStatus,
                        onlyFavorites = criteria.onlyFavorites,
                        sortOption = criteria.sortOption,
                        includedGenres = criteria.includedGenres,
                        excludedGenres = criteria.excludedGenres,
                        selectedStatusName = criteria.selectedStatusName,
                        localMatches = filteredLocal,
                        remoteHits = filteredRemote,
                        isSearchingRemote = remote.isSearching,
                        remoteWarnings = remote.warnings,
                        recentQueries = core.recentQueries,
                        suggestions = suggestions,
                        availableSources = availableSources,
                        availableCategories = core.categories,
                        totalLibraryCount = libraryItems.size,
                        addingKeys = busyKeys,
                        actionMessage = notice
                    )
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UiLoadState.Success(SearchUiState())
    )

    fun onQueryChanged(query: String) {
        filterCriteria.update { it.copy(query = query) }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            remoteSearchJob?.cancel()
            remoteSnapshot.value = RemoteSearchSnapshot()
        } else {
            scheduleRemoteSearch(trimmed, debounceMs = 250L)
        }
    }

    fun submitSearch(explicitQuery: String? = null) {
        val target = (explicitQuery ?: filterCriteria.value.query).trim()
        if (explicitQuery != null) {
            filterCriteria.update { it.copy(query = explicitQuery) }
        }
        if (target.isNotEmpty()) {
            viewModelScope.launch {
                searchHistoryRepository?.recordQuery(target)
            }
            scheduleRemoteSearch(target, debounceMs = 0L)
        } else {
            remoteSearchJob?.cancel()
            remoteSnapshot.value = RemoteSearchSnapshot()
        }
    }

    fun selectRecentQuery(query: String) {
        submitSearch(query)
    }

    fun selectSuggestion(suggestion: SearchSuggestion) {
        submitSearch(suggestion.text)
    }

    fun removeHistoryQuery(query: String) {
        viewModelScope.launch {
            searchHistoryRepository?.removeQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            searchHistoryRepository?.clearHistory()
        }
    }

    fun selectSourceFilter(sourceId: String?) {
        val current = filterCriteria.value.selectedSourceId
        val next = if (sourceId != null && current.equals(sourceId, ignoreCase = true)) {
            null
        } else {
            sourceId
        }
        filterCriteria.update { it.copy(selectedSourceId = next) }
        val q = filterCriteria.value.query.trim()
        if (q.isNotEmpty()) {
            scheduleRemoteSearch(q, debounceMs = 0L)
        }
    }

    fun selectCategoryFilter(categoryName: String?) {
        val current = filterCriteria.value.selectedCategoryName
        val next = if (categoryName != null && current.equals(categoryName, ignoreCase = true)) {
            null
        } else {
            categoryName
        }
        filterCriteria.update { it.copy(selectedCategoryName = next) }
        val q = filterCriteria.value.query.trim()
        if (q.isNotEmpty()) {
            scheduleRemoteSearch(q, debounceMs = 0L)
        }
    }

    fun selectStatusFilter(status: ReadingStatus?) {
        val current = filterCriteria.value.selectedStatus
        val next = if (status != null && current == status) null else status
        filterCriteria.update { it.copy(selectedStatus = next) }
    }

    fun toggleFavoritesFilter() {
        filterCriteria.update { it.copy(onlyFavorites = !it.onlyFavorites) }
    }

    fun clearStatusAndFavorites() {
        filterCriteria.update { it.copy(selectedStatus = null, onlyFavorites = false) }
    }

    fun selectSortOption(option: LibrarySortOption) {
        filterCriteria.update { it.copy(sortOption = option) }
    }

    /**
     * Single-batch genre & status filter update: applies all selected draft filters at once
     * and triggers at most one remote search when a query or active genre filter is present.
     */
    fun applyGenreFilters(
        includedGenres: Set<String>,
        excludedGenres: Set<String>,
        statusName: String?
    ) {
        val cleanedStatus = statusName?.trim()?.takeIf { it.isNotEmpty() }
        filterCriteria.update {
            it.copy(
                includedGenres = includedGenres,
                excludedGenres = excludedGenres,
                selectedStatusName = cleanedStatus
            )
        }
        val q = filterCriteria.value.query.trim()
        val hasGenreFilters = includedGenres.isNotEmpty() || excludedGenres.isNotEmpty() || cleanedStatus != null
        if (q.isNotEmpty() || hasGenreFilters) {
            scheduleRemoteSearch(q, debounceMs = 0L)
        } else {
            remoteSearchJob?.cancel()
            remoteSnapshot.value = RemoteSearchSnapshot()
        }
    }

    fun resetAllFilters() {
        remoteSearchJob?.cancel()
        filterCriteria.value = FilterCriteria(sortOption = filterCriteria.value.sortOption)
        remoteSnapshot.value = RemoteSearchSnapshot()
    }

    fun addRemoteMangaToLibrary(
        sourceId: String,
        sourceMangaKey: String,
        onAdded: ((Long) -> Unit)? = null
    ) {
        val engine = sourceEngine ?: return
        val busyKey = "$sourceId::$sourceMangaKey"
        if (busyKey in addingKeys.value) return

        viewModelScope.launch {
            addingKeys.update { it + busyKey }
            try {
                when (
                    val result = engine.fetchAndCacheMangaDetails(
                        sourceId = sourceId,
                        sourceMangaKey = sourceMangaKey,
                        addToLibrary = true
                    )
                ) {
                    is AppResult.Success -> {
                        val cached = result.data
                        actionMessage.value = "Added \"${cached.details.title}\" to Library"
                        remoteSnapshot.update { snap ->
                            snap.copy(
                                hits = snap.hits.map { hit ->
                                    if (hit.sourceId == sourceId &&
                                        hit.summary.identity.normalizedMangaKey == sourceMangaKey
                                    ) {
                                        hit.copy(isInLibrary = true, cachedMangaId = cached.mangaId)
                                    } else {
                                        hit
                                    }
                                }
                            )
                        }
                        onAdded?.invoke(cached.mangaId)
                    }

                    is AppResult.Error -> {
                        actionMessage.value = result.message
                    }
                }
            } finally {
                addingKeys.update { it - busyKey }
            }
        }
    }

    fun openRemoteMangaDetail(
        sourceId: String,
        sourceMangaKey: String,
        onOpened: (Long) -> Unit
    ) {
        val engine = sourceEngine ?: return
        val busyKey = "$sourceId::$sourceMangaKey"
        if (busyKey in addingKeys.value) return

        viewModelScope.launch {
            addingKeys.update { it + busyKey }
            try {
                val existingId = mangaRepository.getMangaIdBySourceKey(sourceId, sourceMangaKey)
                if (existingId != null) {
                    onOpened(existingId)
                    return@launch
                }
                when (
                    val result = engine.fetchAndCacheMangaDetails(
                        sourceId = sourceId,
                        sourceMangaKey = sourceMangaKey,
                        addToLibrary = false
                    )
                ) {
                    is AppResult.Success -> {
                        val cached = result.data
                        remoteSnapshot.update { snap ->
                            snap.copy(
                                hits = snap.hits.map { hit ->
                                    if (hit.sourceId == sourceId &&
                                        hit.summary.identity.normalizedMangaKey == sourceMangaKey
                                    ) {
                                        hit.copy(cachedMangaId = cached.mangaId)
                                    } else {
                                        hit
                                    }
                                }
                            )
                        }
                        onOpened(cached.mangaId)
                    }

                    is AppResult.Error -> {
                        actionMessage.value = result.message
                    }
                }
            } finally {
                addingKeys.update { it - busyKey }
            }
        }
    }

    fun dismissActionMessage() {
        actionMessage.value = null
    }

    private fun scheduleRemoteSearch(rawQuery: String, debounceMs: Long) {
        val engine = sourceEngine ?: return
        remoteSearchJob?.cancel()
        remoteSearchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            val criteria = filterCriteria.value
            val selectedSource = criteria.selectedSourceId
            if (selectedSource != null && selectedSource.equals(MangaSource.LOCAL_SOURCE_ID, ignoreCase = true)) {
                remoteSnapshot.value = RemoteSearchSnapshot(
                    isSearching = false,
                    hits = emptyList(),
                    warnings = emptyList(),
                    lastQueryKey = rawQuery
                )
                return@launch
            }

            remoteSnapshot.update { it.copy(isSearching = true, warnings = emptyList()) }
            val query = SourceSearchQuery(
                query = rawQuery,
                categories = criteria.selectedCategoryName?.let { setOf(it) } ?: emptySet(),
                statusFilter = criteria.selectedStatus,
                includedGenres = criteria.includedGenres,
                excludedGenres = criteria.excludedGenres,
                statusFilterName = criteria.selectedStatusName
            )

            val hits = mutableListOf<RemoteSearchHit>()
            val warnings = mutableListOf<SourceSearchWarning>()

            if (selectedSource != null) {
                val connector = engine.getConnector(selectedSource)
                if (connector != null && connector.metadata.kind != SourceKind.LOCAL) {
                    when (val res = engine.searchSource(selectedSource, query)) {
                        is AppResult.Success -> {
                            res.data.items.forEach { item ->
                                hits += RemoteSearchHit(
                                    sourceId = connector.metadata.sourceId,
                                    sourceName = connector.metadata.name,
                                    summary = item
                                )
                            }
                        }

                        is AppResult.Error -> {
                            val srcCfg = runCatching { engine.getConfiguration(connector.metadata.sourceId) }.getOrNull()
                            val needsBrowser = res.sourceErrorOrNull() is com.mangaflow.app.domain.source.SourceError.Unauthorized ||
                                res.sourceErrorOrNull() is com.mangaflow.app.domain.source.SourceError.AccessBlocked
                            warnings += SourceSearchWarning(
                                sourceId = connector.metadata.sourceId,
                                sourceName = connector.metadata.name,
                                message = res.message,
                                baseUrl = srcCfg?.baseUrlOverride ?: connector.metadata.baseUrl,
                                requiresBrowserLogin = needsBrowser,
                                allowLocalCleartextHttp = srcCfg?.allowLocalCleartextHttp == true
                            )
                        }
                    }
                }
            } else {
                val outcomes = engine.searchAllEnabledSources(query)
                outcomes
                    .filter { it.metadata.kind != SourceKind.LOCAL }
                    .forEach { outcome ->
                        when (val res = outcome.result) {
                            is AppResult.Success -> {
                                res.data.items.forEach { item ->
                                    hits += RemoteSearchHit(
                                        sourceId = outcome.metadata.sourceId,
                                        sourceName = outcome.metadata.name,
                                        summary = item
                                    )
                                }
                            }

                            is AppResult.Error -> {
                                val srcCfg = runCatching {
                                    engine.getConfiguration(outcome.metadata.sourceId)
                                }.getOrNull()
                                val needsBrowser = res.sourceErrorOrNull() is com.mangaflow.app.domain.source.SourceError.Unauthorized ||
                                    res.sourceErrorOrNull() is com.mangaflow.app.domain.source.SourceError.AccessBlocked
                                warnings += SourceSearchWarning(
                                    sourceId = outcome.metadata.sourceId,
                                    sourceName = outcome.metadata.name,
                                    message = res.message,
                                    baseUrl = srcCfg?.baseUrlOverride ?: outcome.metadata.baseUrl,
                                    requiresBrowserLogin = needsBrowser,
                                    allowLocalCleartextHttp = srcCfg?.allowLocalCleartextHttp == true
                                )
                            }
                        }
                    }
            }

            remoteSnapshot.value = RemoteSearchSnapshot(
                isSearching = false,
                hits = hits,
                warnings = warnings,
                lastQueryKey = rawQuery
            )
        }
    }

    private fun computeSuggestions(
        query: String,
        libraryItems: List<MangaItem>,
        categories: List<Category>
    ): List<SearchSuggestion> {
        val needle = query.trim().lowercase()
        val seen = HashSet<String>()
        val result = mutableListOf<SearchSuggestion>()

        fun addCandidate(raw: String, kind: SuggestionKind) {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) return
            val key = cleaned.lowercase()
            if (needle.isNotEmpty() && !key.contains(needle)) return
            if (needle.isNotEmpty() && key == needle) return
            if (seen.add(key)) {
                result += SearchSuggestion(text = cleaned, kind = kind)
            }
        }

        libraryItems.forEach { item ->
            addCandidate(item.title, SuggestionKind.TITLE)
        }
        libraryItems.forEach { item ->
            if (!item.author.equals("Unknown Author", ignoreCase = true)) {
                addCandidate(item.author, SuggestionKind.AUTHOR)
            }
        }
        categories.forEach { cat ->
            addCandidate(cat.name, SuggestionKind.CATEGORY)
        }
        libraryItems.flatMap { it.categories }.forEach { catName ->
            addCandidate(catName, SuggestionKind.CATEGORY)
        }

        return result.take(8)
    }
}
