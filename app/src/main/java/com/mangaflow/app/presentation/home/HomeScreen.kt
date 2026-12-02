package com.mangaflow.app.presentation.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.CollectionStatsRow
import com.mangaflow.app.core.designsystem.component.ContinueReadingHeroCard
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaGridCard
import com.mangaflow.app.core.designsystem.component.MangaListRowCard
import com.mangaflow.app.core.designsystem.component.SectionHeader
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.util.formatStorageBytes
import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

/**
 * Immutable data payload rendered by [HomeScreen].
 */
data class HomeDashboardData(
    val stats: CollectionStats = CollectionStats(),
    val continueReading: MangaItem? = null,
    val recentlyRead: List<MangaItem> = emptyList(),
    val recentlyAdded: List<MangaItem> = emptyList(),
    val recent7DaysChaptersRead: Int = 0,
    val recent7DaysPagesRead: Int = 0,
    val offlineChaptersCount: Int = 0,
    val offlineDownloadsBytes: Long = 0L
) {
    val isEmpty: Boolean
        get() = continueReading == null && recentlyRead.isEmpty() && recentlyAdded.isEmpty()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenLibrary: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMangaDetail: (Long) -> Unit = {},
    onResumeReading: (mangaId: Long, chapterId: Long) -> Unit = { _, _ -> },
    onOpenStatistics: (() -> Unit)? = null,
    onOpenDownloads: (() -> Unit)? = null,
    loadState: UiLoadState<HomeDashboardData> = UiLoadState.Success(HomeDashboardData()),
    isPreviewShowcase: Boolean = false,
    onRetry: (() -> Unit)? = null
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_home"),
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge
                            )
                        }
                        if (isPreviewShowcase) {
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "PREVIEW",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (onOpenDownloads != null) {
                        IconButton(
                            onClick = onOpenDownloads,
                            modifier = Modifier.testTag("home_open_downloads_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DownloadForOffline,
                                contentDescription = stringResource(R.string.nav_downloads)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("home_open_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = stringResource(R.string.home_open_history)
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
        AnimatedContent(
            targetState = loadState,
            contentKey = { it::class },
            transitionSpec = { com.mangaflow.app.presentation.navigation.NavigationTransitions.smoothContentTransitionSpec() },
            label = "home_state_transition",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { state ->
            when (state) {
                UiLoadState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        LoadingStateView(message = "Loading reading dashboard…")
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
                            title = "Unable to Load Dashboard",
                            message = state.message,
                            onRetry = onRetry
                        )
                    }
                }

                is UiLoadState.Success -> {
                    HomeDashboardContent(
                        data = state.data,
                        onOpenLibrary = onOpenLibrary,
                        onOpenHistory = onOpenHistory,
                        onOpenMangaDetail = onOpenMangaDetail,
                        onResumeReading = onResumeReading,
                        onOpenStatistics = onOpenStatistics,
                        onOpenDownloads = onOpenDownloads
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeDashboardContent(
    data: HomeDashboardData,
    onOpenLibrary: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenMangaDetail: (Long) -> Unit,
    onResumeReading: (mangaId: Long, chapterId: Long) -> Unit,
    onOpenStatistics: (() -> Unit)?,
    onOpenDownloads: (() -> Unit)?
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            CollectionStatsRow(stats = data.stats)
        }

        if (onOpenStatistics != null || !data.isEmpty || data.offlineChaptersCount > 0) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_activity_summary_card"),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BarChart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Activity & Offline",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (onOpenStatistics != null) {
                                TextButton(
                                    onClick = onOpenStatistics,
                                    modifier = Modifier.testTag("home_open_statistics_button")
                                ) {
                                    Text(text = "View Statistics")
                                }
                            }
                        }

                        Text(
                            text = "7-day activity: ${data.recent7DaysChaptersRead} ch • ${data.recent7DaysPagesRead} pages • Offline: ${data.offlineChaptersCount} ch (${formatStorageBytes(data.offlineDownloadsBytes)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (onOpenDownloads != null && data.offlineChaptersCount > 0) {
                            OutlinedButton(
                                onClick = onOpenDownloads,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "Manage Offline Downloads")
                            }
                        }
                    }
                }
            }
        }

        if (data.isEmpty) {
            item {
                EmptyStateView(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    title = stringResource(R.string.home_empty_title),
                    description = stringResource(R.string.home_empty_subtitle),
                    primaryActionLabel = stringResource(R.string.home_browse_library),
                    primaryActionTag = "home_open_library_button",
                    onPrimaryAction = onOpenLibrary,
                    secondaryActionLabel = stringResource(R.string.home_open_history),
                    onSecondaryAction = onOpenHistory
                )
            }
        } else {
            data.continueReading?.let { activeManga ->
                item {
                    ContinueReadingHeroCard(
                        manga = activeManga,
                        onResumeReading = {
                            onResumeReading(activeManga.id, activeManga.activeChapterId)
                        },
                        onOpenDetails = { onOpenMangaDetail(activeManga.id) }
                    )
                }
            }

            if (data.recentlyRead.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionHeader(
                            title = "Recently Read",
                            badgeCount = data.recentlyRead.size,
                            actionLabel = "History",
                            onActionClick = onOpenHistory
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(data.recentlyRead, key = { it.id }) { manga ->
                                MangaGridCard(
                                    manga = manga,
                                    onClick = { onOpenMangaDetail(manga.id) },
                                    modifier = Modifier.width(156.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (data.recentlyAdded.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Recently Added",
                        badgeCount = data.recentlyAdded.size,
                        actionLabel = "Library",
                        onActionClick = onOpenLibrary,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                items(data.recentlyAdded, key = { "recent_${it.id}" }) { manga ->
                    MangaListRowCard(
                        manga = manga,
                        onClick = { onOpenMangaDetail(manga.id) }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeScreenPopulatedDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        HomeScreen(
            loadState = UiLoadState.Success(
                HomeDashboardData(
                    stats = MangaFlowPreviewData.sampleStats,
                    continueReading = MangaFlowPreviewData.sampleMangaList.first(),
                    recentlyRead = MangaFlowPreviewData.sampleMangaList.take(3),
                    recentlyAdded = MangaFlowPreviewData.sampleMangaList.takeLast(3)
                )
            ),
            isPreviewShowcase = true,
            onOpenLibrary = {},
            onOpenHistory = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeScreenEmptyLightPreview() {
    MangaFlowTheme(themeMode = ThemeMode.LIGHT) {
        HomeScreen(
            loadState = UiLoadState.Success(HomeDashboardData()),
            onOpenLibrary = {},
            onOpenHistory = {}
        )
    }
}
