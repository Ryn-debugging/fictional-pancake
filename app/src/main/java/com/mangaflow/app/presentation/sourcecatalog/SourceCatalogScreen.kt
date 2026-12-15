package com.mangaflow.app.presentation.sourcecatalog

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.domain.source.CatalogMangaSummary
import com.mangaflow.app.domain.source.SourceBrowseSort
import com.mangaflow.app.presentation.navigation.NavigationTransitions
import kotlin.math.abs

/**
 * Kotatsu-inspired per-source main catalog screen: opens directly onto a browseable cover grid
 * of popular/latest manhwa & manga from the selected source, with in-source search, infinite
 * scroll pagination, quick library addition, and one-tap navigation into MangaDetailScreen.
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
    onOpenInAppBrowser: ((sourceId: String, url: String, title: String, allowLocalHttp: Boolean) -> Unit)? = null
) {
    var isSearchExpanded by rememberSaveable(uiState.sourceId) { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_source_catalog"),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = uiState.sourceName.ifBlank { uiState.sourceId },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                uiState.query.isNotBlank() -> "Search: \"${uiState.query}\""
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
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("nav_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            isSearchExpanded = !isSearchExpanded
                            if (!isSearchExpanded && uiState.query.isNotBlank()) {
                                onClearSearch()
                            }
                        },
                        modifier = Modifier.testTag("source_catalog_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (isSearchExpanded) Icons.Outlined.Close else Icons.Outlined.Search,
                            contentDescription = if (isSearchExpanded) "Close search" else "Search in source"
                        )
                    }
                    val browserUrl = uiState.baseUrl
                    if (!browserUrl.isNullOrBlank() && onOpenInAppBrowser != null) {
                        IconButton(
                            onClick = {
                                onOpenInAppBrowser(
                                    uiState.sourceId,
                                    browserUrl,
                                    uiState.sourceName.ifBlank { uiState.sourceId },
                                    uiState.allowLocalCleartextHttp
                                )
                            },
                            modifier = Modifier.testTag("source_catalog_browser_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = "Open source in browser"
                            )
                        }
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("source_catalog_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh catalog"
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
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("source_catalog_search_input")
                )
            }

            if (uiState.supportsSortTabs && uiState.query.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourceBrowseSort.entries.forEach { sortOption ->
                        FilterChip(
                            selected = uiState.sortBy == sortOption,
                            onClick = { onSelectSort(sortOption) },
                            label = { Text(text = sortOption.displayName) },
                            modifier = Modifier.testTag("source_catalog_sort_${sortOption.name.lowercase()}")
                        )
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
                        val browserUrl = uiState.browserChallengeUrl?.takeIf { it.isNotBlank() } ?: uiState.baseUrl
                        if (uiState.requiresBrowserLogin &&
                            !browserUrl.isNullOrBlank() &&
                            onOpenInAppBrowser != null
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Text(
                                    text = "Verifikasi Diperlukan",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Sumber ini membutuhkan verifikasi manual di browser internal untuk melanjutkan.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                if (loadState.message.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = loadState.message,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                                Spacer(modifier = Modifier.height(20.dp))
                                androidx.compose.material3.Button(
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
                                    Text(text = "Selesaikan")
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                androidx.compose.material3.TextButton(onClick = onRefresh) {
                                    Text(text = "Coba Lagi")
                                }
                            }
                        } else {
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
        columns = GridCells.Adaptive(minSize = 148.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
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
    val paletteColors = remember(summary.title) {
        val palettes = listOf(
            Color(0xFF1F2A44) to Color(0xFF3E4E75),
            Color(0xFF342240) to Color(0xFF6B3E75),
            Color(0xFF193836) to Color(0xFF2D6B66),
            Color(0xFF3F271E) to Color(0xFF7B4938),
            Color(0xFF253240) to Color(0xFF47627D)
        )
        palettes[abs(summary.title.hashCode()) % palettes.size]
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clickable(enabled = !isOpening, onClick = onClick)
            .testTag("source_catalog_item_$key"),
        shape = MaterialTheme.shapes.medium,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                                Color.Black.copy(alpha = 0.78f),
                                Color.Black.copy(alpha = 0.92f)
                            )
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = summary.title,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (summary.author.isNotBlank()) {
                        Text(
                            text = summary.author,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Top-left Library badge or Top-right quick-add button
            if (item.isInLibrary) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .testTag("source_catalog_in_library_$key")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Library",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(30.dp)
                        .clickable(enabled = !isAdding, onClick = onQuickAdd)
                        .testTag("source_catalog_quick_add_$key")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isAdding) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Add to Library",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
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
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                        color = Color.White
                    )
                }
            }
        }
    }
}
