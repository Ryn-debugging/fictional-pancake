package com.mangaflow.app.presentation.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaGridCard
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.StatusFilterChipRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMangaDetail: (Long) -> Unit = {},
    loadState: UiLoadState<List<MangaItem>> = UiLoadState.Success(emptyList()),
    initialLayoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    onRetry: (() -> Unit)? = null
) {
    var layoutMode by rememberSaveable { mutableStateOf(initialLayoutMode) }
    var selectedStatus by rememberSaveable { mutableStateOf<ReadingStatus?>(null) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    var sortOption by rememberSaveable { mutableStateOf(LibrarySortOption.LAST_READ) }
    var showSortMenu by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_library"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_library),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("library_open_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.library_open_search)
                        )
                    }

                    IconButton(
                        onClick = {
                            layoutMode = if (layoutMode == LibraryLayoutMode.GRID) {
                                LibraryLayoutMode.LIST
                            } else {
                                LibraryLayoutMode.GRID
                            }
                        },
                        modifier = Modifier.testTag("library_layout_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (layoutMode == LibraryLayoutMode.GRID) {
                                Icons.Outlined.ViewAgenda
                            } else {
                                Icons.Outlined.GridView
                            },
                            contentDescription = stringResource(R.string.library_toggle_layout)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("library_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = stringResource(R.string.library_sort_options)
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            LibrarySortOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = option.displayName) },
                                    onClick = {
                                        sortOption = option
                                        showSortMenu = false
                                    }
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
            StatusFilterChipRow(
                selectedStatus = selectedStatus,
                onlyFavorites = onlyFavorites,
                onSelectAll = {
                    selectedStatus = null
                    onlyFavorites = false
                },
                onToggleFavorites = { onlyFavorites = !onlyFavorites },
                onSelectStatus = { tapped ->
                    selectedStatus = if (selectedStatus == tapped) null else tapped
                },
                modifier = Modifier.padding(bottom = 8.dp)
            )

            AnimatedContent(
                targetState = loadState,
                label = "library_state_transition",
                modifier = Modifier.fillMaxSize()
            ) { state ->
                when (state) {
                    UiLoadState.Loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            LoadingStateView(message = "Scanning local library…")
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
                                title = "Library Unavailable",
                                message = state.message,
                                onRetry = onRetry
                            )
                        }
                    }

                    is UiLoadState.Success -> {
                        val allItems = state.data
                        if (allItems.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                EmptyStateView(
                                    icon = Icons.AutoMirrored.Outlined.LibraryBooks,
                                    title = stringResource(R.string.library_empty_title),
                                    description = stringResource(R.string.library_empty_subtitle),
                                    primaryActionLabel = stringResource(R.string.library_open_search),
                                    onPrimaryAction = onOpenSearch
                                )
                            }
                        } else {
                            val filtered = remember(allItems, selectedStatus, onlyFavorites, sortOption) {
                                allItems
                                    .filter { item ->
                                        (selectedStatus == null || item.status == selectedStatus) &&
                                            (!onlyFavorites || item.isFavorite)
                                    }
                                    .sortedWith(sortComparator(sortOption))
                            }

                            if (filtered.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.FilterAltOff,
                                        title = stringResource(R.string.library_filter_empty_title),
                                        description = stringResource(R.string.library_filter_empty_subtitle),
                                        primaryActionLabel = stringResource(R.string.library_clear_filters),
                                        primaryActionTag = "library_clear_filters_button",
                                        onPrimaryAction = {
                                            selectedStatus = null
                                            onlyFavorites = false
                                        }
                                    )
                                }
                            } else if (layoutMode == LibraryLayoutMode.GRID) {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 152.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("library_grid_container"),
                                    contentPadding = PaddingValues(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    items(filtered, key = { it.id }) { manga ->
                                        MangaGridCard(
                                            manga = manga,
                                            onClick = { onOpenMangaDetail(manga.id) }
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("library_list_container"),
                                    contentPadding = PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(filtered, key = { it.id }) { manga ->
                                        MangaListRowCard(
                                            manga = manga,
                                            onClick = { onOpenMangaDetail(manga.id) }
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

private fun sortComparator(option: LibrarySortOption): Comparator<MangaItem> = when (option) {
    LibrarySortOption.LAST_READ -> compareByDescending { it.lastReadOrder }
    LibrarySortOption.RECENTLY_ADDED -> compareByDescending { it.addedOrder }
    LibrarySortOption.TITLE_ASC -> compareBy { it.title.lowercase() }
    LibrarySortOption.PROGRESS_DESC -> compareByDescending { it.overallProgressFraction }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LibraryGridDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        LibraryScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
            initialLayoutMode = LibraryLayoutMode.GRID,
            onOpenSearch = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LibraryListLightPreview() {
    MangaFlowTheme(themeMode = ThemeMode.LIGHT) {
        LibraryScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
            initialLayoutMode = LibraryLayoutMode.LIST,
            onOpenSearch = {}
        )
    }
}
