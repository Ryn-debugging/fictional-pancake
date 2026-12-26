package com.mangaflow.app.presentation.statistics

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.component.PokachiGlassSurface
import com.mangaflow.app.core.designsystem.component.ReadingProgressBar
import com.mangaflow.app.core.designsystem.component.SectionHeader
import com.mangaflow.app.core.designsystem.component.accentColor
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.util.formatStorageBytes
import com.mangaflow.app.domain.model.DailyReadingBucket
import com.mangaflow.app.domain.model.ReadingStatisticsSummary
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.SourceLibraryCount
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    loadState: UiLoadState<ReadingStatisticsSummary> = UiLoadState.Success(ReadingStatisticsSummary()),
    onOpenMangaDetail: (Long) -> Unit = {},
    onOpenDownloads: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_statistics"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_statistics),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    )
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
            label = "statistics_state_transition",
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { state ->
            when (state) {
                UiLoadState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        LoadingStateView(message = "Calculating reading statistics…")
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
                            title = "Statistics Unavailable",
                            message = state.message,
                            onRetry = onRetry
                        )
                    }
                }

                is UiLoadState.Success -> {
                    val summary = state.data
                    val hasAnyReadingActivity = summary.totalPagesRead > 0 ||
                        summary.totalChaptersCompleted > 0 ||
                        summary.recent7DaysChaptersRead > 0 ||
                        summary.recentHistory.isNotEmpty()
                    if (summary.totalLibraryManga == 0 && !hasAnyReadingActivity) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            EmptyStateView(
                                icon = Icons.Outlined.BarChart,
                                title = stringResource(R.string.statistics_empty_title),
                                description = stringResource(R.string.statistics_empty_subtitle)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("statistics_content_list"),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // 1. Collection Overview (Library titles only)
                            item(key = "overview_tiles") {
                                OverviewMetricsCard(summary = summary)
                            }

                            // 2. Reading Activity (All reading, including Search & Extensions)
                            item(key = "weekly_activity") {
                                WeeklyReadingActivityCard(
                                    summary = summary,
                                    onOpenDownloads = onOpenDownloads
                                )
                            }

                            // 3. Reading Status Distribution (Library titles only)
                            item(key = "status_breakdown") {
                                StatusDistributionCard(summary = summary)
                            }

                            if (summary.sourceBreakdown.isNotEmpty()) {
                                item(key = "source_breakdown") {
                                    SourceDistributionCard(summary = summary)
                                }
                            }

                            if (summary.recentHistory.isNotEmpty()) {
                                item(key = "recent_history_header") {
                                    SectionHeader(
                                        title = "Recent Reading Activity",
                                        badgeCount = summary.recentHistory.size
                                    )
                                }

                                items(
                                    items = summary.recentHistory,
                                    key = { "stat_hist_${it.id}" }
                                ) { item ->
                                    Card(
                                        onClick = { onOpenMangaDetail(item.manga.id) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.History,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Column {
                                                    Text(
                                                        text = item.manga.title,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${item.chapterTitle} • Page ${item.currentPage}/${item.totalPages}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Text(
                                                text = item.lastReadRelativeTime,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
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
private fun OverviewMetricsCard(
    summary: ReadingStatisticsSummary,
    modifier: Modifier = Modifier
) {
    PokachiGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("statistics_overview_card"),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Collection Overview",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Saved in Library only",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    value = summary.totalLibraryManga.toString(),
                    label = "Library Titles",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    value = "${summary.libraryChaptersCompleted}/${summary.totalChaptersInLibrary}",
                    label = "Library Ch.",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    value = summary.favoritesCount.toString(),
                    label = "Favorites",
                    modifier = Modifier.weight(1f)
                )
            }

            ReadingProgressBar(
                progress = summary.overallCompletionPercent / 100f,
                trackHeight = 8.dp,
                leadingLabel = "Library Completion",
                trailingLabel = "${summary.overallCompletionPercent}%"
            )

            if (summary.totalLibraryManga == 0 && (summary.totalPagesRead > 0 || summary.totalChaptersCompleted > 0)) {
                Text(
                    text = "No titles saved in Library yet — reading from Search & Extensions is tracked in Reading Activity below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatusDistributionCard(
    summary: ReadingStatisticsSummary,
    modifier: Modifier = Modifier
) {
    val total = summary.totalLibraryManga.coerceAtLeast(1)
    PokachiGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("statistics_status_card"),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Reading Status Distribution",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Library titles only",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ReadingStatus.entries.forEach { status ->
                val count = summary.statusCounts[status] ?: 0
                ReadingProgressBar(
                    progress = count.toFloat() / total.toFloat(),
                    trackHeight = 6.dp,
                    accentColor = status.accentColor(),
                    leadingLabel = status.displayName,
                    trailingLabel = "$count title(s)"
                )
            }
        }
    }
}

@Composable
private fun SourceDistributionCard(
    summary: ReadingStatisticsSummary,
    modifier: Modifier = Modifier
) {
    val total = summary.totalLibraryManga.coerceAtLeast(1)
    PokachiGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("statistics_source_card"),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Sources Breakdown",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Library titles by source",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            summary.sourceBreakdown.forEach { source ->
                ReadingProgressBar(
                    progress = source.titleCount.toFloat() / total.toFloat(),
                    trackHeight = 6.dp,
                    leadingLabel = source.sourceName,
                    trailingLabel = "${source.titleCount} title(s) • ${source.readChaptersCount} ch"
                )
            }
        }
    }
}

@Composable
private fun WeeklyReadingActivityCard(
    summary: ReadingStatisticsSummary,
    onOpenDownloads: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    PokachiGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("statistics_activity_card"),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Reading Activity",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "All reading • includes Search & Extensions",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    value = summary.totalChaptersCompleted.toString(),
                    label = "Completed Ch.",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    value = summary.totalPagesRead.toString(),
                    label = "Pages Read",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    value = summary.activeReadingDaysAllTime.toString(),
                    label = "Active Days",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    value = summary.recent7DaysChaptersRead.toString(),
                    label = "7d Active Ch.",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    value = summary.recent7DaysPagesRead.toString(),
                    label = "7d Pages",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    value = summary.activeReadingDays7d.toString(),
                    label = "7d Active Days",
                    modifier = Modifier.weight(1f)
                )
            }

            if (summary.dailyActivity.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.dailyActivity.forEach { bucket ->
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = if (bucket.chaptersRead > 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = bucket.chaptersRead.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (bucket.chaptersRead > 0) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Text(
                                    text = bucket.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (bucket.chaptersRead > 0) {
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Offline: ${summary.completedDownloadsCount} ch • ${formatStorageBytes(summary.downloadedBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onOpenDownloads != null) {
                    androidx.compose.material3.TextButton(
                        onClick = onOpenDownloads,
                        modifier = Modifier.testTag("statistics_open_downloads_button")
                    ) {
                        Text(text = "Downloads")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun StatisticsScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        StatisticsScreen(
            onNavigateBack = {},
            loadState = UiLoadState.Success(
                ReadingStatisticsSummary(
                    totalLibraryManga = 5,
                    totalChaptersInLibrary = 110,
                    totalChaptersCompleted = 49,
                    totalPagesRead = 840,
                    overallCompletionPercent = 45,
                    favoritesCount = 3,
                    statusCounts = mapOf(
                        ReadingStatus.READING to 2,
                        ReadingStatus.COMPLETED to 1,
                        ReadingStatus.ON_HOLD to 1,
                        ReadingStatus.PLAN_TO_READ to 1
                    ),
                    sourceBreakdown = listOf(
                        SourceLibraryCount("LOCAL", "Local Storage", 4, 41),
                        SourceLibraryCount("OPEN_COMICS_EN", "Open Comics EN", 1, 8)
                    ),
                    recent7DaysChaptersRead = 6,
                    recent7DaysPagesRead = 132,
                    dailyActivity = listOf(
                        DailyReadingBucket("Mon", 1, 20),
                        DailyReadingBucket("Tue", 0, 0),
                        DailyReadingBucket("Wed", 2, 42),
                        DailyReadingBucket("Thu", 1, 18),
                        DailyReadingBucket("Fri", 0, 0),
                        DailyReadingBucket("Sat", 1, 28),
                        DailyReadingBucket("Sun", 1, 24)
                    ),
                    recentHistory = MangaFlowPreviewData.sampleHistory,
                    completedDownloadsCount = 2,
                    downloadedBytes = 14_200_000L
                )
            )
        )
    }
}
