package com.mangaflow.app.presentation.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaCoverArt
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.SectionHeader
import com.mangaflow.app.core.designsystem.component.StatusFilterChipRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSortComparator
import com.mangaflow.app.domain.model.MangaSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceKind
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    onOpenMangaDetail: (Long) -> Unit = {},
    loadState: UiLoadState<List<MangaItem>> = UiLoadState.Success(emptyList()),
    initialQuery: String = "",
    onRetry: (() -> Unit)? = null,
    searchUiState: UiLoadState<SearchUiState>? = null,
    onQueryChange: ((String) -> Unit)? = null,
    onSubmitSearch: ((String) -> Unit)? = null,
    onSelectRecentQuery: ((String) -> Unit)? = null,
    onRemoveHistoryQuery: ((String) -> Unit)? = null,
    onClearHistory: (() -> Unit)? = null,
    onSelectSuggestion: ((SearchSuggestion) -> Unit)? = null,
    onSelectSourceFilter: ((String?) -> Unit)? = null,
    onSelectCategoryFilter: ((String?) -> Unit)? = null,
    onSelectStatusFilter: ((ReadingStatus?) -> Unit)? = null,
    onToggleFavoritesFilter: (() -> Unit)? = null,
    onClearStatusAndFavorites: (() -> Unit)? = null,
    onSelectSortOption: ((LibrarySortOption) -> Unit)? = null,
    onResetAllFilters: (() -> Unit)? = null,
    onAddRemoteToLibrary: ((sourceId: String, sourceMangaKey: String) -> Unit)? = null,
    onOpenRemoteMangaDetail: ((sourceId: String, sourceMangaKey: String) -> Unit)? = null,
    onOpenSourceManager: (() -> Unit)? = null,
    onBrowseSource: ((sourceId: String) -> Unit)? = null,
    onOpenInAppBrowser: ((sourceId: String, url: String, title: String, allowLocalHttp: Boolean) -> Unit)? = null,
    onDismissActionMessage: (() -> Unit)? = null
) {
    // Standalone fallback state (used when SearchScreen is invoked directly in Phase 2 tests/previews)
    var localQuery by rememberSaveable { mutableStateOf(initialQuery) }
    var localSelectedStatus by rememberSaveable { mutableStateOf<ReadingStatus?>(null) }
    var localOnlyFavorites by rememberSaveable { mutableStateOf(false) }
    var localSelectedSourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var localSelectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var localSortOption by rememberSaveable { mutableStateOf(LibrarySortOption.TITLE) }

    var showSortMenu by remember { mutableStateOf(false) }

    val resolvedState: UiLoadState<SearchUiState> = searchUiState ?: when (loadState) {
        is UiLoadState.Loading -> UiLoadState.Loading
        is UiLoadState.Error -> UiLoadState.Error(loadState.message)
        is UiLoadState.Success -> {
            val catalog = loadState.data
            val normalizedQuery = localQuery.trim().lowercase()
            val matches = catalog
                .filter { manga ->
                    val matchesQuery = normalizedQuery.isEmpty() ||
                        manga.title.lowercase().contains(normalizedQuery) ||
                        manga.author.lowercase().contains(normalizedQuery) ||
                        manga.categories.any { it.lowercase().contains(normalizedQuery) }
                    val matchesSource = localSelectedSourceId == null ||
                        manga.sourceId.equals(localSelectedSourceId, ignoreCase = true)
                    val matchesCategory = localSelectedCategory == null ||
                        manga.categories.any { it.equals(localSelectedCategory, ignoreCase = true) }
                    val matchesStatus = localSelectedStatus == null || manga.status == localSelectedStatus
                    val matchesFav = !localOnlyFavorites || manga.isFavorite
                    matchesQuery && matchesSource && matchesCategory && matchesStatus && matchesFav
                }
                .sortedWith(MangaSortComparator.forOption(localSortOption))

            val fallbackCategories = catalog
                .flatMap { it.categories }
                .distinctBy { it.lowercase() }
                .mapIndexed { idx, name -> Category(id = (idx + 1).toLong(), name = name) }

            val fallbackSources = buildList {
                add(
                    SourceFilterOption(
                        sourceId = MangaSource.LOCAL_SOURCE_ID,
                        sourceName = "Local Storage",
                        kind = SourceKind.LOCAL,
                        isEnabled = true
                    )
                )
                catalog.distinctBy { it.sourceId }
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

            UiLoadState.Success(
                SearchUiState(
                    query = localQuery,
                    selectedSourceId = localSelectedSourceId,
                    selectedCategoryName = localSelectedCategory,
                    selectedStatus = localSelectedStatus,
                    onlyFavorites = localOnlyFavorites,
                    sortOption = localSortOption,
                    localMatches = matches,
                    availableSources = fallbackSources,
                    availableCategories = fallbackCategories,
                    totalLibraryCount = catalog.size
                )
            )
        }
    }

    val activeUi = (resolvedState as? UiLoadState.Success)?.data
    val activeQuery = activeUi?.query ?: localQuery
    val activeSort = activeUi?.sortOption ?: localSortOption

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_search"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_search),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (onOpenSourceManager != null) {
                        IconButton(
                            onClick = onOpenSourceManager,
                            modifier = Modifier.testTag("search_open_source_manager_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Dns,
                                contentDescription = stringResource(R.string.search_source_manager)
                            )
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("search_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = "Sort search results"
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            LibrarySortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = option.displayName) },
                                    leadingIcon = if (activeSort == option) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        if (onSelectSortOption != null) {
                                            onSelectSortOption(option)
                                        } else {
                                            localSortOption = option
                                        }
                                        showSortMenu = false
                                    },
                                    modifier = Modifier.testTag("search_sort_option_${option.name.lowercase()}")
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = activeQuery,
                onValueChange = { next ->
                    if (onQueryChange != null) {
                        onQueryChange(next)
                    } else {
                        localQuery = next
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("search_query_input"),
                placeholder = {
                    Text(text = stringResource(R.string.search_placeholder))
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (activeQuery.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                if (onQueryChange != null) {
                                    onQueryChange("")
                                } else {
                                    localQuery = ""
                                }
                            },
                            modifier = Modifier.testTag("search_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.search_clear)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        onSubmitSearch?.invoke(activeQuery)
                    }
                ),
                shape = CircleShape
            )

            AnimatedContent(
                targetState = resolvedState,
                contentKey = { it::class },
                transitionSpec = { com.mangaflow.app.presentation.navigation.NavigationTransitions.smoothContentTransitionSpec() },
                label = "search_state_transition",
                modifier = Modifier.fillMaxSize()
            ) { state ->
                when (state) {
                    UiLoadState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                        ) {
                            LoadingStateView(message = "Searching collection…")
                        }
                    }

                    is UiLoadState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            ErrorStateView(
                                title = "Search Failed",
                                message = state.message,
                                onRetry = onRetry
                            )
                        }
                    }

                    is UiLoadState.Success -> {
                        val ui = state.data
                        val enabledRemoteSources = ui.availableSources.filter {
                            it.kind == SourceKind.AUTHORIZED_REMOTE && it.isEnabled
                        }
                        val hasRemoteConnectors = enabledRemoteSources.isNotEmpty()

                        Column(modifier = Modifier.fillMaxSize()) {
                            if (enabledRemoteSources.isNotEmpty() && onBrowseSource != null && activeQuery.isBlank()) {
                                BrowseSourcesStrip(
                                    sources = enabledRemoteSources,
                                    onBrowseSource = onBrowseSource,
                                    onOpenSourceManager = onOpenSourceManager
                                )
                            }

                            // Status + Favorites chip row
                            StatusFilterChipRow(
                                selectedStatus = ui.selectedStatus,
                                onlyFavorites = ui.onlyFavorites,
                                onSelectAll = {
                                    if (onClearStatusAndFavorites != null) {
                                        onClearStatusAndFavorites()
                                    } else {
                                        localSelectedStatus = null
                                        localOnlyFavorites = false
                                    }
                                },
                                onToggleFavorites = {
                                    if (onToggleFavoritesFilter != null) {
                                        onToggleFavoritesFilter()
                                    } else {
                                        localOnlyFavorites = !localOnlyFavorites
                                    }
                                },
                                onSelectStatus = { tapped ->
                                    if (onSelectStatusFilter != null) {
                                        onSelectStatusFilter(tapped)
                                    } else {
                                        localSelectedStatus =
                                            if (localSelectedStatus == tapped) null else tapped
                                    }
                                },
                                modifier = Modifier.padding(vertical = 4.dp)
                            )

                            // Source filter row
                            if (ui.availableSources.isNotEmpty()) {
                                SourceFilterChipRow(
                                    sources = ui.availableSources,
                                    selectedSourceId = ui.selectedSourceId,
                                    onSelectSource = { sourceId ->
                                        if (onSelectSourceFilter != null) {
                                            onSelectSourceFilter(sourceId)
                                        } else {
                                            localSelectedSourceId =
                                                if (sourceId != null && localSelectedSourceId.equals(sourceId, true)) {
                                                    null
                                                } else {
                                                    sourceId
                                                }
                                        }
                                    }
                                )
                            }

                            // Category filter row
                            if (ui.availableCategories.isNotEmpty()) {
                                CategoryFilterChipRow(
                                    categories = ui.availableCategories,
                                    selectedCategoryName = ui.selectedCategoryName,
                                    onSelectCategory = { catName ->
                                        if (onSelectCategoryFilter != null) {
                                            onSelectCategoryFilter(catName)
                                        } else {
                                            localSelectedCategory =
                                                if (catName != null && localSelectedCategory.equals(catName, true)) {
                                                    null
                                                } else {
                                                    catName
                                                }
                                        }
                                    }
                                )
                            }

                            AnimatedVisibility(visible = ui.isSearchingRemote) {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .testTag("search_remote_loading")
                                )
                            }

                            ui.actionMessage?.let { msg ->
                                SearchNoticeBanner(
                                    message = msg,
                                    isWarning = false,
                                    onDismiss = { onDismissActionMessage?.invoke() },
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                )
                            }

                            ui.remoteWarnings.forEach { warning ->
                                val canOpenBrowser = warning.requiresBrowserLogin &&
                                    !warning.baseUrl.isNullOrBlank() &&
                                    onOpenInAppBrowser != null
                                SearchNoticeBanner(
                                    message = "${warning.sourceName}: ${warning.message}",
                                    isWarning = true,
                                    onDismiss = null,
                                    actionLabel = if (canOpenBrowser) "Open Browser" else null,
                                    onAction = if (canOpenBrowser) {
                                        {
                                            onOpenInAppBrowser!!(
                                                warning.sourceId,
                                                warning.baseUrl!!,
                                                warning.sourceName,
                                                warning.allowLocalCleartextHttp
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .testTag("search_source_warning_${warning.sourceId}")
                                )
                            }

                            val hasAnyHistoryOrSuggestions =
                                ui.recentQueries.isNotEmpty() || ui.suggestions.isNotEmpty()
                            val hasResults = ui.localMatches.isNotEmpty() || ui.remoteHits.isNotEmpty()
                            val nothingIndexedAndNoRemote =
                                ui.totalLibraryCount == 0 && !hasRemoteConnectors && ui.remoteHits.isEmpty()

                            if (nothingIndexedAndNoRemote && !hasAnyHistoryOrSuggestions && ui.query.isBlank()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.Search,
                                        title = stringResource(R.string.search_empty_library_title),
                                        description = stringResource(R.string.search_empty_library_subtitle),
                                        primaryActionLabel = if (onOpenSourceManager != null) {
                                            "Manage Sources"
                                        } else {
                                            null
                                        },
                                        primaryActionTag = if (onOpenSourceManager != null) {
                                            "search_empty_manage_sources_button"
                                        } else {
                                            null
                                        },
                                        onPrimaryAction = onOpenSourceManager
                                    )
                                }
                            } else if (!hasResults && !ui.isSearchingRemote && !hasAnyHistoryOrSuggestions) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.SearchOff,
                                        title = stringResource(R.string.search_no_results_title),
                                        description = "No titles matched \"${ui.query.trim()}\" with the selected filters.",
                                        primaryActionLabel = "Clear Search",
                                        primaryActionTag = "search_reset_button",
                                        onPrimaryAction = {
                                            if (onResetAllFilters != null) {
                                                onResetAllFilters()
                                            } else {
                                                localQuery = ""
                                                localSelectedSourceId = null
                                                localSelectedCategory = null
                                                localSelectedStatus = null
                                                localOnlyFavorites = false
                                            }
                                        }
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("search_results_list"),
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Recent searches section
                                    if (ui.recentQueries.isNotEmpty() &&
                                        (ui.query.isBlank() || ui.recentQueries.any {
                                            it.contains(ui.query.trim(), ignoreCase = true)
                                        })
                                    ) {
                                        item(key = "history_section") {
                                            RecentSearchesSection(
                                                queries = ui.recentQueries,
                                                onSelectQuery = { q ->
                                                    if (onSelectRecentQuery != null) {
                                                        onSelectRecentQuery(q)
                                                    } else {
                                                        localQuery = q
                                                    }
                                                },
                                                onRemoveQuery = { q -> onRemoveHistoryQuery?.invoke(q) },
                                                onClearAll = { onClearHistory?.invoke() }
                                            )
                                        }
                                    }

                                    // Suggestions strip when typing or browsing
                                    if (ui.suggestions.isNotEmpty() && ui.query.isNotBlank()) {
                                        item(key = "suggestions_section") {
                                            SuggestionsSection(
                                                suggestions = ui.suggestions,
                                                onSelectSuggestion = { suggestion ->
                                                    if (onSelectSuggestion != null) {
                                                        onSelectSuggestion(suggestion)
                                                    } else {
                                                        localQuery = suggestion.text
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    // Empty matches inside LazyColumn while history/suggestions exist
                                    if (!hasResults && !ui.isSearchingRemote) {
                                        item(key = "no_matches_card") {
                                            EmptyStateView(
                                                icon = Icons.Outlined.SearchOff,
                                                title = stringResource(R.string.search_no_results_title),
                                                description = if (ui.query.isNotBlank()) {
                                                    "No titles matched \"${ui.query.trim()}\" with the selected filters."
                                                } else {
                                                    "Enter a query or adjust filters to search your library and enabled catalog sources."
                                                },
                                                primaryActionLabel = "Clear Search",
                                                primaryActionTag = "search_reset_button",
                                                onPrimaryAction = {
                                                    if (onResetAllFilters != null) {
                                                        onResetAllFilters()
                                                    } else {
                                                        localQuery = ""
                                                        localSelectedSourceId = null
                                                        localSelectedCategory = null
                                                        localSelectedStatus = null
                                                        localOnlyFavorites = false
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    if (ui.localMatches.isNotEmpty()) {
                                        if (ui.remoteHits.isNotEmpty()) {
                                            item(key = "local_header") {
                                                SectionHeader(
                                                    title = "Library Results",
                                                    badgeCount = ui.localMatches.size
                                                )
                                            }
                                        }
                                        items(ui.localMatches, key = { "local_${it.id}" }) { manga ->
                                            MangaListRowCard(
                                                manga = manga,
                                                onClick = { onOpenMangaDetail(manga.id) }
                                            )
                                        }
                                    }

                                    if (ui.remoteHits.isNotEmpty()) {
                                        item(key = "remote_header") {
                                            SectionHeader(
                                                title = "Catalog Results",
                                                badgeCount = ui.remoteHits.size
                                            )
                                        }
                                        items(
                                            items = ui.remoteHits,
                                            key = { "remote_${it.sourceId}_${it.summary.identity.normalizedMangaKey}" }
                                        ) { hit ->
                                            val busyKey = "${hit.sourceId}::${hit.summary.identity.normalizedMangaKey}"
                                            RemoteCatalogHitCard(
                                                hit = hit,
                                                isBusy = busyKey in ui.addingKeys,
                                                onOpenDetails = {
                                                    val cachedId = hit.cachedMangaId
                                                    if (cachedId != null) {
                                                        onOpenMangaDetail(cachedId)
                                                    } else {
                                                        onOpenRemoteMangaDetail?.invoke(
                                                            hit.sourceId,
                                                            hit.summary.identity.normalizedMangaKey
                                                        )
                                                    }
                                                },
                                                onAddToLibrary = {
                                                    onAddRemoteToLibrary?.invoke(
                                                        hit.sourceId,
                                                        hit.summary.identity.normalizedMangaKey
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseSourcesStrip(
    sources: List<SourceFilterOption>,
    onBrowseSource: (String) -> Unit,
    onOpenSourceManager: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 6.dp)
            .testTag("search_browse_sources_row"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Browse Sources",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (onOpenSourceManager != null) {
                TextButton(
                    onClick = onOpenSourceManager,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text(text = "Manage")
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sources, key = { "browse_${it.sourceId}" }) { source ->
                FilledTonalButton(
                    onClick = { onBrowseSource(source.sourceId) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("search_browse_source_${source.sourceId}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudQueue,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = source.sourceName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceFilterChipRow(
    sources: List<SourceFilterOption>,
    selectedSourceId: String?,
    onSelectSource: (String?) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "source_all") {
            FilterChip(
                selected = selectedSourceId == null,
                onClick = { onSelectSource(null) },
                label = { Text(text = "All Sources") },
                modifier = Modifier.testTag("search_source_filter_all")
            )
        }
        items(sources, key = { it.sourceId }) { source ->
            val selected = selectedSourceId.equals(source.sourceId, ignoreCase = true)
            FilterChip(
                selected = selected,
                onClick = { onSelectSource(source.sourceId) },
                enabled = source.isEnabled,
                label = { Text(text = source.sourceName) },
                modifier = Modifier.testTag(
                    "search_source_filter_${source.sourceId.lowercase()}"
                )
            )
        }
    }
}

@Composable
private fun CategoryFilterChipRow(
    categories: List<Category>,
    selectedCategoryName: String?,
    onSelectCategory: (String?) -> Unit
) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(categories, key = { it.id }) { category ->
            val selected = selectedCategoryName.equals(category.name, ignoreCase = true)
            FilterChip(
                selected = selected,
                onClick = { onSelectCategory(category.name) },
                label = { Text(text = category.name) },
                modifier = Modifier.testTag(
                    "search_category_filter_${category.name.lowercase()}"
                )
            )
        }
    }
}

@Composable
private fun RecentSearchesSection(
    queries: List<String>,
    onSelectQuery: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent Searches",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onClearAll,
                modifier = Modifier.testTag("search_clear_history_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Clear History")
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(queries, key = { "hist_$it" }) { q ->
                InputChip(
                    selected = false,
                    onClick = { onSelectQuery(q) },
                    label = { Text(text = q) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { onRemoveQuery(q) },
                            modifier = Modifier
                                .size(18.dp)
                                .testTag("search_history_remove_$q")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Remove $q",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    },
                    modifier = Modifier.testTag("search_history_chip_$q")
                )
            }
        }
    }
}

@Composable
private fun SuggestionsSection(
    suggestions: List<SearchSuggestion>,
    onSelectSuggestion: (SearchSuggestion) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Suggestions",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(suggestions, key = { "${it.kind}_${it.text}" }) { suggestion ->
                SuggestionChip(
                    onClick = { onSelectSuggestion(suggestion) },
                    label = { Text(text = suggestion.text) },
                    modifier = Modifier.testTag("search_suggestion_${suggestion.text}")
                )
            }
        }
    }
}

@Composable
private fun RemoteCatalogHitCard(
    hit: RemoteSearchHit,
    isBusy: Boolean,
    onOpenDetails: () -> Unit,
    onAddToLibrary: () -> Unit
) {
    val mangaKey = hit.summary.identity.normalizedMangaKey
    Card(
        onClick = onOpenDetails,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_remote_card_${hit.sourceId}_$mangaKey"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MangaCoverArt(
                title = hit.summary.title,
                paletteIndex = abs(hit.summary.title.hashCode()) % 6,
                coverUri = hit.summary.coverUrl,
                formatLabel = "ONLINE",
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(2f / 3f)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudQueue,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = hit.sourceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                Text(
                    text = hit.summary.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = buildString {
                        append(hit.summary.author.ifBlank { "Authorized Catalog" })
                        if (hit.summary.genres.isNotEmpty()) {
                            append(" • ")
                            append(hit.summary.genres.take(2).joinToString(", "))
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hit.isInLibrary) {
                        OutlinedButton(
                            onClick = onOpenDetails,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag(
                                "search_in_library_${hit.sourceId}_$mangaKey"
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "In Library")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onAddToLibrary,
                            enabled = !isBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag(
                                "search_add_to_library_${hit.sourceId}_$mangaKey"
                            )
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Add to Library")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchNoticeBanner(
    message: String,
    isWarning: Boolean,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val containerColor = if (isWarning) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isWarning) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isWarning) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                modifier = Modifier.weight(1f)
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor
                    )
                }
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        tint = contentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SearchScreenResultsDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        SearchScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
            initialQuery = "Iron",
            onOpenSourceManager = {}
        )
    }
}
