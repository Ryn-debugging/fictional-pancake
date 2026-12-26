package com.mangaflow.app.presentation.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.GenreFilterBottomSheet
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaCoverArt
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.PokachiDefaultFilterMetadata
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.component.PokachiGlassSurface
import com.mangaflow.app.core.designsystem.component.PokachiLogoMark
import com.mangaflow.app.core.designsystem.component.SectionHeader
import com.mangaflow.app.core.designsystem.component.StatusFilterChipRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.designsystem.theme.PokachiGlassBorder
import com.mangaflow.app.core.designsystem.theme.PokachiOnSilver
import com.mangaflow.app.core.designsystem.theme.PokachiPlatinumSilver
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
    onApplyGenreFilters: ((includedGenres: Set<String>, excludedGenres: Set<String>, statusName: String?) -> Unit)? = null,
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
    var localIncludedGenres by remember { mutableStateOf<Set<String>>(emptySet()) }
    var localExcludedGenres by remember { mutableStateOf<Set<String>>(emptySet()) }
    var localSelectedStatusName by rememberSaveable { mutableStateOf<String?>(null) }

    var showSortMenu by remember { mutableStateOf(false) }
    var showGenreSheet by rememberSaveable { mutableStateOf(false) }

    val resolvedState: UiLoadState<SearchUiState> = searchUiState ?: when (loadState) {
        is UiLoadState.Loading -> UiLoadState.Loading
        is UiLoadState.Error -> UiLoadState.Error(loadState.message)
        is UiLoadState.Success -> {
            val catalog = loadState.data
            val normalizedQuery = localQuery.trim().lowercase()
            val incLower = localIncludedGenres.map { it.lowercase() }.toSet()
            val excLower = localExcludedGenres.map { it.lowercase() }.toSet()
            val statusLower = localSelectedStatusName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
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
                    val tags = (manga.categories + listOfNotNull(manga.formatLabel)).map { it.lowercase() }.toSet()
                    val matchesInc = incLower.isEmpty() || incLower.all { req -> tags.any { it.contains(req) || req.contains(it) } }
                    val matchesExc = excLower.isEmpty() || tags.none { t -> excLower.any { ex -> t.contains(ex) || ex.contains(t) } }
                    val matchesStatusName = statusLower == null ||
                        manga.status.displayName.lowercase().contains(statusLower) ||
                        (statusLower == "ongoing" && manga.status == ReadingStatus.READING)
                    matchesQuery && matchesSource && matchesCategory && matchesStatus &&
                        matchesFav && matchesInc && matchesExc && matchesStatusName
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
                    includedGenres = localIncludedGenres,
                    excludedGenres = localExcludedGenres,
                    selectedStatusName = localSelectedStatusName,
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
    val activeIncluded = activeUi?.includedGenres ?: localIncludedGenres
    val activeExcluded = activeUi?.excludedGenres ?: localExcludedGenres
    val activeStatusName = activeUi?.selectedStatusName ?: localSelectedStatusName
    val activeGenreCount = activeIncluded.size + activeExcluded.size + if (!activeStatusName.isNullOrBlank()) 1 else 0
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (showGenreSheet) {
        GenreFilterBottomSheet(
            metadata = PokachiDefaultFilterMetadata.DEFAULT,
            initialIncludedGenres = activeIncluded,
            initialExcludedGenres = activeExcluded,
            initialStatusName = activeStatusName,
            onApply = { inc, exc, status ->
                if (onApplyGenreFilters != null) {
                    onApplyGenreFilters(inc, exc, status)
                } else {
                    localIncludedGenres = inc
                    localExcludedGenres = exc
                    localSelectedStatusName = status
                }
            },
            onDismiss = { showGenreSheet = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_search"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PokachiLogoMark(size = 24.dp)
                        Text(
                            text = stringResource(R.string.nav_search),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        )
                    }
                },
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        if (onOpenSourceManager != null) {
                            PokachiGlassIconButton(
                                onClick = onOpenSourceManager,
                                icon = Icons.Outlined.Dns,
                                contentDescription = stringResource(R.string.search_source_manager),
                                size = 34.dp,
                                modifier = Modifier.testTag("search_open_source_manager_button")
                            )
                        }

                        Box {
                            PokachiGlassIconButton(
                                onClick = { showSortMenu = true },
                                icon = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = "Sort search results",
                                size = 34.dp,
                                modifier = Modifier.testTag("search_sort_button")
                            )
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
            // FigCraft 03: Frosted Glass Search Pill + Circular Platinum Silver Filter Button in 1 row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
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
                        .weight(1f)
                        .testTag("search_query_input"),
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = if (isDark) Color(0xD91B1E24) else MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = if (isDark) Color(0xC415181E) else MaterialTheme.colorScheme.surfaceContainer,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = if (isDark) PokachiGlassBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                )

                // Circular Platinum Silver Genre Filter trigger with active count badge
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary)
                        .clickable(role = Role.Button) { showGenreSheet = true }
                        .testTag("search_genre_filter_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.filter_genre_sheet_title),
                        tint = if (isDark) PokachiOnSilver else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    if (activeGenreCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(17.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0E1014))
                                .border(BorderStroke(1.dp, PokachiPlatinumSilver), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = activeGenreCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = PokachiPlatinumSilver
                            )
                        }
                    }
                }
            }

            if (activeGenreCount > 0) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .testTag("search_active_genre_filters_row"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(activeIncluded.toList()) { genre ->
                        PokachiGlassBadge(text = "+ $genre", highlighted = true)
                    }
                    items(activeExcluded.toList()) { genre ->
                        PokachiGlassBadge(text = "− $genre", highlighted = false)
                    }
                    if (!activeStatusName.isNullOrBlank()) {
                        item {
                            PokachiGlassBadge(text = activeStatusName, highlighted = true)
                        }
                    }
                    item {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    if (onApplyGenreFilters != null) {
                                        onApplyGenreFilters(emptySet(), emptySet(), null)
                                    } else {
                                        localIncludedGenres = emptySet()
                                        localExcludedGenres = emptySet()
                                        localSelectedStatusName = null
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("search_clear_genre_filters_button")
                        )
                    }
                }
            }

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
                            val isExploringEmptyQuery = activeQuery.isBlank() && activeGenreCount == 0 && ui.selectedSourceId == null
                            if (enabledRemoteSources.isNotEmpty() && onBrowseSource != null && isExploringEmptyQuery) {
                                BrowseSourcesStrip(
                                    sources = enabledRemoteSources,
                                    onBrowseSource = onBrowseSource,
                                    onOpenSourceManager = onOpenSourceManager
                                )
                            }

                            // Show Source Filter pills ONLY when user is actively searching/filtering results
                            // (eliminates duplication with Browse Sources on initial Explore view)
                            val showSourceFilterRow = !isExploringEmptyQuery && ui.availableSources.isNotEmpty()
                            if (showSourceFilterRow) {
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

                            // Personal Library reading-status chips only appear when explicitly filtering Local Storage
                            val isFilteringLocalOnly = ui.selectedSourceId.equals(
                                MangaSource.LOCAL_SOURCE_ID,
                                ignoreCase = true
                            )
                            if (isFilteringLocalOnly) {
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
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (onOpenSourceManager != null) {
                Text(
                    text = "Manage ›",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onOpenSourceManager)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sources, key = { "browse_${it.sourceId}" }) { source ->
                com.mangaflow.app.core.designsystem.component.PokachiPillButton(
                    text = source.sourceName,
                    onClick = { onBrowseSource(source.sourceId) },
                    style = com.mangaflow.app.core.designsystem.component.PokachiPillStyle.SECONDARY_GLASS,
                    leadingIcon = Icons.Outlined.CloudQueue,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("search_browse_source_${source.sourceId}")
                )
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
            .padding(vertical = 3.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "source_all") {
            PokachiGlassChip(
                label = "All Sources",
                selected = selectedSourceId == null,
                onClick = { onSelectSource(null) },
                modifier = Modifier.testTag("search_source_filter_all")
            )
        }
        items(sources, key = { it.sourceId }) { source ->
            val selected = selectedSourceId.equals(source.sourceId, ignoreCase = true)
            PokachiGlassChip(
                label = source.sourceName,
                selected = selected,
                onClick = {
                    if (source.isEnabled) {
                        onSelectSource(source.sourceId)
                    }
                },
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
            .padding(vertical = 3.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(categories, key = { it.id }) { category ->
            val selected = selectedCategoryName.equals(category.name, ignoreCase = true)
            PokachiGlassChip(
                label = category.name,
                selected = selected,
                onClick = { onSelectCategory(category.name) },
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
    val cardShape = RoundedCornerShape(18.dp)
    PokachiGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .clickable(onClick = onOpenDetails)
            .testTag("search_remote_card_${hit.sourceId}_$mangaKey"),
        shape = cardShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MangaCoverArt(
                title = hit.summary.title,
                paletteIndex = abs(hit.summary.title.hashCode()) % 6,
                coverUri = hit.summary.coverUrl,
                formatLabel = null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .width(62.dp)
                    .aspectRatio(2f / 3f)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PokachiGlassBadge(
                        text = hit.sourceName,
                        highlighted = true
                    )
                    hit.summary.statusLabel?.takeIf { it.isNotBlank() }?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = hit.summary.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (hit.summary.description.isNotBlank()) {
                    Text(
                        text = hit.summary.description,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    if (hit.isInLibrary) {
                        com.mangaflow.app.core.designsystem.component.PokachiPillButton(
                            text = "In Library",
                            onClick = onOpenDetails,
                            style = com.mangaflow.app.core.designsystem.component.PokachiPillStyle.SECONDARY_GLASS,
                            leadingIcon = Icons.Filled.Check,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag(
                                "search_in_library_${hit.sourceId}_$mangaKey"
                            )
                        )
                    } else {
                        com.mangaflow.app.core.designsystem.component.PokachiPillButton(
                            text = if (isBusy) "Adding…" else "Add",
                            onClick = onAddToLibrary,
                            enabled = !isBusy,
                            style = com.mangaflow.app.core.designsystem.component.PokachiPillStyle.PRIMARY_SILVER,
                            leadingIcon = Icons.Outlined.Add,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag(
                                "search_add_to_library_${hit.sourceId}_$mangaKey"
                            )
                        )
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
