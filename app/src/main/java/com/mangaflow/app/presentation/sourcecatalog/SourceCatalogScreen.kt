package com.mangaflow.app.presentation.sourcecatalog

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.GenreFilterBottomSheet
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.theme.PokachiGlassBorder
import com.mangaflow.app.core.designsystem.theme.PokachiOnSilver
import com.mangaflow.app.core.designsystem.theme.PokachiPlatinumSilver
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.SourceBrowseSort
import com.mangaflow.app.presentation.navigation.NavigationTransitions
import kotlin.math.abs

/**
 * Pokachi per-source main catalog screen (FigCraft 07 — Source Catalog):
 * 3-column cover grid with Silver Glass top bar, conditional Native Genre Filter sheet,
 * Popular/Latest sort strip, infinite scroll pagination, quick library add, and full Cloudflare support.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourceCatalogScreen(
    uiState: SourceCatalogUiState,
    onNavigateBack: () -> Unit,
    onSelectSort: (SourceBrowseSort) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onRefresh: () -> Unit,
    onLoadNextPage: () -> Unit,
    onOpenManga: (CatalogMangaSummary) -> Unit,
    onQuickAddToLibrary: (CatalogMangaSummary) -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenInAppBrowser: ((sourceId: String, url: String, title: String, allowLocalHttp: Boolean) -> Unit)? = null,
    onApplyFilters: ((includedGenres: Set<String>, excludedGenres: Set<String>, statusName: String?) -> Unit)? = null,
    onClearFilters: (() -> Unit)? = null
) {
    var isSearchExpanded by rememberSaveable(uiState.sourceId) { mutableStateOf(false) }
    var showFilterSheet by rememberSaveable(uiState.sourceId) { mutableStateOf(false) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (showFilterSheet && uiState.availableFilters.hasAnyFilters) {
        GenreFilterBottomSheet(
            metadata = uiState.availableFilters,
            initialIncludedGenres = uiState.includedGenres,
            initialExcludedGenres = uiState.excludedGenres,
            initialStatusName = uiState.selectedStatusName,
            onApply = { inc, exc, status ->
                onApplyFilters?.invoke(inc, exc, status)
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_source_catalog"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = uiState.sourceName.ifBlank { uiState.sourceId },
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                uiState.query.isNotBlank() -> "Search: \"${uiState.query}\""
                                uiState.hasActiveFilters -> "${uiState.activeFilterCount} active filters"
                                uiState.supportsSortTabs -> "${uiState.sortBy.displayName} Catalog"
                                else -> "Main Catalog"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    Box(modifier = Modifier.padding(start = 10.dp)) {
                        PokachiGlassIconButton(
                            onClick = onNavigateBack,
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back),
                            size = 34.dp,
                            modifier = Modifier.testTag("nav_back_button")
                        )
                    }
                },
                actions = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        if (uiState.availableFilters.hasAnyFilters) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.hasActiveFilters) {
                                            if (isDark) PokachiPlatinumSilver else MaterialTheme.colorScheme.primary
                                        } else {
                                            if (isDark) Color(0xC415181E) else MaterialTheme.colorScheme.surfaceContainer
                                        }
                                    )
                                    .border(
                                        BorderStroke(
                                            1.dp,
                                            if (uiState.hasActiveFilters) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                if (isDark) PokachiGlassBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                                            }
                                        ),
                                        CircleShape
                                    )
                                    .clickable(role = Role.Button) { showFilterSheet = true }
                                    .testTag("source_catalog_filter_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.filter_genre_sheet_title),
                                    tint = if (uiState.hasActiveFilters) {
                                        if (isDark) PokachiOnSilver else MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.size(17.dp)
                                )
                                if (uiState.activeFilterCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF0E1014))
                                            .border(BorderStroke(1.dp, PokachiPlatinumSilver), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = uiState.activeFilterCount.toString(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = PokachiPlatinumSilver
                                        )
                                    }
                                }
                            }
                        }

                        PokachiGlassIconButton(
                            onClick = {
                                isSearchExpanded = !isSearchExpanded
                                if (!isSearchExpanded && uiState.query.isNotBlank()) {
                                    onClearSearch()
                                }
                            },
                            icon = if (isSearchExpanded) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = if (isSearchExpanded) "Close search" else "Search in source",
                            size = 34.dp,
                            modifier = Modifier.testTag("source_catalog_search_toggle")
                        )

                        val browserUrl = uiState.baseUrl
                        if (!browserUrl.isNullOrBlank() && onOpenInAppBrowser != null) {
                            PokachiGlassIconButton(
                                onClick = {
                                    onOpenInAppBrowser(
                                        uiState.sourceId,
                                        browserUrl,
                                        uiState.sourceName.ifBlank { uiState.sourceId },
                                        uiState.allowLocalCleartextHttp
                                    )
                                },
                                icon = Icons.Outlined.Language,
                                contentDescription = "Open source in browser",
                                size = 34.dp,
                                modifier = Modifier.testTag("source_catalog_browser_button")
                            )
                        }

                        PokachiGlassIconButton(
                            onClick = onRefresh,
                            icon = Icons.Outlined.Refresh,
                            contentDescription = "Refresh catalog",
                            size = 34.dp,
                            modifier = Modifier.testTag("source_catalog_refresh_button")
                        )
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
            AnimatedVisibility(visible = isSearchExpanded || uiState.query.isNotBlank()) {
                OutlinedTextField(
                    value = uiState.query,
                    onValueChange = onQueryChange,
                    placeholder = { Text(text = "Search in ${uiState.sourceName.ifBlank { "source" }}…") },
                    singleLine = true,
                    leadingIcon = {
                        Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (uiState.query.isNotBlank()) {
                            IconButton(
                                onClick = onClearSearch,
                                modifier = Modifier.testTag("source_catalog_search_clear")
                            ) {
                                Icon(imageVector = Icons.Outlined.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = if (isDark) Color(0xD91B1E24) else MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = if (isDark) Color(0xC415181E) else MaterialTheme.colorScheme.surfaceContainer,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = if (isDark) PokachiGlassBorder else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("source_catalog_search_input")
                )
            }

            if ((uiState.supportsSortTabs && uiState.query.isBlank()) || uiState.hasActiveFilters) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (uiState.supportsSortTabs && uiState.query.isBlank()) {
                        items(SourceBrowseSort.entries) { sortOption ->
                            PokachiGlassChip(
                                label = sortOption.displayName,
                                selected = uiState.sortBy == sortOption,
                                onClick = { onSelectSort(sortOption) },
                                modifier = Modifier.testTag("source_catalog_sort_${sortOption.name.lowercase()}")
                            )
                        }
                    }

                    if (uiState.hasActiveFilters) {
                        items(uiState.includedGenres.toList()) { genre ->
                            PokachiGlassBadge(text = "+ $genre", highlighted = true)
                        }
                        items(uiState.excludedGenres.toList()) { genre ->
                            PokachiGlassBadge(text = "− $genre", highlighted = false)
                        }
                        uiState.selectedStatusName?.let { statusLabel ->
                            item {
                                PokachiGlassBadge(text = statusLabel, highlighted = true)
                            }
                        }
                        if (onClearFilters != null) {
                            item {
                                Text(
                                    text = "Reset",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.Button, onClick = onClearFilters)
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("source_catalog_clear_filters_button")
                                )
                            }
                        }
                    }
                }
            }

            uiState.noticeMessage?.let { notice ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("source_catalog_notice_banner"),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissNotice,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = uiState.asLoadState,
                contentKey = { it::class },
                transitionSpec = { NavigationTransitions.smoothContentTransitionSpec() },
                label = "source_catalog_state_transition",
                modifier = Modifier.fillMaxSize()
            ) { loadState ->
                when (loadState) {
                    UiLoadState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            LoadingStateView(
                                message = "Loading ${uiState.sourceName.ifBlank { "source" }} catalog…",
                                skeletonCount = 4
                            )
                        }
                    }

                    is UiLoadState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            ErrorStateView(
                                title = "Unable to Load Catalog",
                                message = loadState.message,
                                onRetry = onRefresh
                            )
                            val browserUrl = uiState.browserChallengeUrl?.takeIf { it.isNotBlank() } ?: uiState.baseUrl
                            if (uiState.requiresBrowserLogin &&
                                !browserUrl.isNullOrBlank() &&
                                onOpenInAppBrowser != null
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                FilledTonalButton(
                                    onClick = {
                                        onOpenInAppBrowser(
                                            uiState.sourceId,
                                            browserUrl,
                                            uiState.sourceName.ifBlank { uiState.sourceId },
                                            uiState.allowLocalCleartextHttp
                                        )
                                    },
                                    modifier = Modifier.testTag("source_catalog_error_open_browser")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = "Open in Browser")
                                }
                            }
                        }
                    }

                    is UiLoadState.Success -> {
                        val state = loadState.data
                        if (state.items.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                EmptyStateView(
                                    icon = Icons.Outlined.Explore,
                                    title = if (state.query.isNotBlank()) {
                                        "No Matches Found"
                                    } else {
                                        "Catalog Is Empty"
                                    },
                                    description = if (state.query.isNotBlank()) {
                                        "No titles matched \"${state.query}\" in ${state.sourceName}."
                                    } else {
                                        "No titles were returned from ${state.sourceName}'s main page. Try searching or adjusting the source selectors."
                                    },
                                    primaryActionLabel = if (state.query.isNotBlank()) "Clear Search" else "Refresh",
                                    onPrimaryAction = if (state.query.isNotBlank()) onClearSearch else onRefresh
                                )
                            }
                        } else {
                            SourceCatalogCoverGrid(
                                state = state,
                                onOpenManga = onOpenManga,
                                onQuickAddToLibrary = onQuickAddToLibrary,
                                onLoadNextPage = onLoadNextPage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceCatalogCoverGrid(
    state: SourceCatalogUiState,
    onOpenManga: (CatalogMangaSummary) -> Unit,
    onQuickAddToLibrary: (CatalogMangaSummary) -> Unit,
    onLoadNextPage: () -> Unit
) {
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember(gridState, state.hasNextPage, state.isLoadingMore, state.items.size) {
        derivedStateOf {
            if (!state.hasNextPage || state.isLoadingMore || state.items.isEmpty()) {
                false
            } else {
                val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (state.items.size - 4).coerceAtLeast(0)
            }
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            onLoadNextPage()
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 108.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("source_catalog_grid")
    ) {
        items(
            items = state.items,
            key = { it.summary.identity.normalizedMangaKey }
        ) { item ->
            val key = item.summary.identity.normalizedMangaKey
            SourceCatalogPosterCard(
                item = item,
                isOpening = state.openingMangaKey == key,
                isAdding = key in state.addingMangaKeys,
                onClick = { onOpenManga(item.summary) },
                onQuickAdd = { onQuickAddToLibrary(item.summary) }
            )
        }

        if (state.isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                        .testTag("source_catalog_loading_more"),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                }
            }
        } else if (state.loadMoreError != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.loadMoreError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onLoadNextPage) {
                        Text(text = "Retry")
                    }
                }
            }
        } else if (state.hasNextPage) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = onLoadNextPage,
                        modifier = Modifier.testTag("source_catalog_load_more_button")
                    ) {
                        Text(text = "Load More")
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceCatalogPosterCard(
    item: SourceCatalogItemUi,
    isOpening: Boolean,
    isAdding: Boolean,
    onClick: () -> Unit,
    onQuickAdd: () -> Unit
) {
    val summary = item.summary
    val key = summary.identity.normalizedMangaKey
    val cardShape = RoundedCornerShape(16.dp)
    val paletteColors = remember(summary.title) {
        val palettes = listOf(
            Color(0xFF1F242D) to Color(0xFF333B4A),
            Color(0xFF282230) to Color(0xFF473A57),
            Color(0xFF1A2929) to Color(0xFF2B4645),
            Color(0xFF2B2220) to Color(0xFF4A3732),
            Color(0xFF202832) to Color(0xFF374759)
        )
        palettes[abs(summary.title.hashCode()) % palettes.size]
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(cardShape)
            .border(BorderStroke(1.dp, PokachiGlassBorder), cardShape)
            .clickable(enabled = !isOpening, onClick = onClick)
            .testTag("source_catalog_item_$key"),
        shape = cardShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(paletteColors.first, paletteColors.second)))
        ) {
            if (!summary.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = summary.coverUrl,
                    contentDescription = summary.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Bottom gradient scrim for readable title
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xC80E1014),
                                Color(0xF00E1014)
                            )
                        )
                    )
                    .padding(horizontal = 7.dp, vertical = 7.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = summary.title,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color(0xFFF2F4F8),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (summary.author.isNotBlank()) {
                        Text(
                            text = summary.author,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = Color(0xFFB3BAC6),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Top-right quick-add / in-library circular badge (FigCraft 07 — Source Catalog)
            if (item.isInLibrary) {
                Surface(
                    shape = CircleShape,
                    color = PokachiPlatinumSilver,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .testTag("source_catalog_in_library_$key")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "In Library",
                            tint = PokachiOnSilver,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = Color(0xCC15181E),
                    border = BorderStroke(1.dp, PokachiGlassBorder),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clickable(enabled = !isAdding, onClick = onQuickAdd)
                        .testTag("source_catalog_quick_add_$key")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isAdding) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = PokachiPlatinumSilver
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add to Library",
                                tint = PokachiPlatinumSilver,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            if (isOpening) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.48f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = PokachiPlatinumSilver
                    )
                }
            }
        }
    }
}
