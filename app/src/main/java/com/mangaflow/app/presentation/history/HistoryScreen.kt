package com.mangaflow.app.presentation.history

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.EmptyStateView
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaCoverArt
import com.mangaflow.app.core.designsystem.component.ReadingProgressBar
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMangaDetail: (Long) -> Unit = {},
    onResumeChapter: (mangaId: Long, chapterId: Long) -> Unit = { _, _ -> },
    loadState: UiLoadState<List<ReadingHistoryItem>> = UiLoadState.Success(emptyList()),
    onRetry: (() -> Unit)? = null
) {
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_history"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_history),
                        style = MaterialTheme.typography.titleLarge
                    )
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
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = loadState,
            label = "history_state_transition",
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
                        LoadingStateView(message = "Loading reading history…")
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
                            title = "History Unavailable",
                            message = state.message,
                            onRetry = onRetry
                        )
                    }
                }

                is UiLoadState.Success -> {
                    val entries = state.data
                    if (entries.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            EmptyStateView(
                                icon = Icons.Outlined.History,
                                title = stringResource(R.string.history_empty_title),
                                description = stringResource(R.string.history_empty_subtitle)
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("history_entries_list"),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(entries, key = { it.id }) { item ->
                                HistoryEntryCard(
                                    entry = item,
                                    onOpenMangaDetail = { onOpenMangaDetail(item.manga.id) },
                                    onResumeChapter = {
                                        onResumeChapter(item.manga.id, item.chapterId)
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

@Composable
private fun HistoryEntryCard(
    entry: ReadingHistoryItem,
    onOpenMangaDetail: () -> Unit,
    onResumeChapter: () -> Unit
) {
    Card(
        onClick = onOpenMangaDetail,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_card_${entry.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MangaCoverArt(
                title = entry.manga.title,
                paletteIndex = entry.manga.coverPaletteIndex,
                coverUri = entry.manga.coverUri,
                formatLabel = entry.manga.formatLabel,
                modifier = Modifier
                    .width(64.dp)
                    .aspectRatio(2f / 3f)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = entry.lastReadRelativeTime,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = entry.manga.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = entry.chapterTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                ReadingProgressBar(
                    progress = entry.progressFraction,
                    trackHeight = 5.dp,
                    leadingLabel = "Page ${entry.currentPage} / ${entry.totalPages}",
                    trailingLabel = "${(entry.progressFraction * 100).toInt()}%"
                )
            }

            FilledTonalButton(
                onClick = onResumeChapter,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("history_resume_${entry.id}")
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Read")
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HistoryScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        HistoryScreen(
            loadState = UiLoadState.Success(MangaFlowPreviewData.sampleHistory),
            onNavigateBack = {}
        )
    }
}
