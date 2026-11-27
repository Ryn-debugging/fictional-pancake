package com.mangaflow.app.presentation.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.StatusFilterChipRow
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    onOpenMangaDetail: (Long) -> Unit = {},
    loadState: UiLoadState<List<MangaItem>> = UiLoadState.Success(emptyList()),
    initialQuery: String = "",
    onRetry: (() -> Unit)? = null
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var selectedStatus by rememberSaveable { mutableStateOf<ReadingStatus?>(null) }
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }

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
                value = query,
                onValueChange = { query = it },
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
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { query = "" },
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
                shape = CircleShape
            )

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
                modifier = Modifier.padding(vertical = 8.dp)
            )

            AnimatedContent(
                targetState = loadState,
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
                        val catalog = state.data
                        if (catalog.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                EmptyStateView(
                                    icon = Icons.Outlined.Search,
                                    title = stringResource(R.string.search_empty_library_title),
                                    description = stringResource(R.string.search_empty_library_subtitle)
                                )
                            }
                        } else {
                            val normalizedQuery = query.trim().lowercase()
                            val matches = remember(catalog, normalizedQuery, selectedStatus, onlyFavorites) {
                                catalog.filter { manga ->
                                    val matchesQuery = normalizedQuery.isEmpty() ||
                                        manga.title.lowercase().contains(normalizedQuery) ||
                                        manga.author.lowercase().contains(normalizedQuery) ||
                                        manga.categories.any { it.lowercase().contains(normalizedQuery) }
                                    val matchesStatus = selectedStatus == null || manga.status == selectedStatus
                                    val matchesFav = !onlyFavorites || manga.isFavorite
                                    matchesQuery && matchesStatus && matchesFav
                                }
                            }

                            if (matches.isEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    EmptyStateView(
                                        icon = Icons.Outlined.SearchOff,
                                        title = stringResource(R.string.search_no_results_title),
                                        description = "No local titles matched \"${query.trim()}\" with the selected filters.",
                                        primaryActionLabel = "Clear Search",
                                        primaryActionTag = "search_reset_button",
                                        onPrimaryAction = {
                                            query = ""
                                            selectedStatus = null
                                            onlyFavorites = false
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
                                    items(matches, key = { it.id }) { manga ->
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

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SearchScreenResultsDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        SearchScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleMangaList),
            initialQuery = "Iron"
        )
    }
}
