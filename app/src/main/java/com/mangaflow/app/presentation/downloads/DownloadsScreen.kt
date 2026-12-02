package com.mangaflow.app.presentation.downloads

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.mangaflow.app.core.designsystem.component.ReadingProgressBar
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.util.formatStorageBytes
import com.mangaflow.app.data.download.DownloadQueueSettings
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.StorageUsageSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    loadState: UiLoadState<DownloadsUiState> = UiLoadState.Success(DownloadsUiState()),
    onPauseDownload: (chapterId: Long) -> Unit = {},
    onResumeDownload: (chapterId: Long) -> Unit = {},
    onCancelDownload: (chapterId: Long) -> Unit = {},
    onRetryDownload: (chapterId: Long) -> Unit = {},
    onDeleteDownload: (chapterId: Long) -> Unit = {},
    onClearThumbnailCache: () -> Unit = {},
    onDeleteAllDownloads: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onRetryLoad: (() -> Unit)? = null,
    onPauseAll: () -> Unit = {},
    onResumeAll: () -> Unit = {},
    onCancelAll: () -> Unit = {},
    onSetMaxConcurrent: (Int) -> Unit = {},
    onSetWifiOnly: (Boolean) -> Unit = {}
) {
    var showDeleteAllConfirm by rememberSaveable { mutableStateOf(false) }

    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            modifier = Modifier.testTag("downloads_delete_all_confirm_dialog"),
            title = { Text(text = "Delete All Offline Downloads?") },
            text = {
                Text(
                    text = "This removes all downloaded chapter pages stored for offline reading. Library metadata and reading progress remain intact."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        onDeleteAllDownloads()
                    },
                    modifier = Modifier.testTag("downloads_confirm_delete_all_button")
                ) {
                    Text(text = "Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_downloads"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_downloads),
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
            contentKey = { it::class },
            transitionSpec = { com.mangaflow.app.presentation.navigation.NavigationTransitions.smoothContentTransitionSpec() },
            label = "downloads_state_transition",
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
                        LoadingStateView(message = "Loading offline downloads…")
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
                            title = "Downloads Unavailable",
                            message = state.message,
                            onRetry = onRetryLoad
                        )
                    }
                }

                is UiLoadState.Success -> {
                    val ui = state.data
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("downloads_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val banner = ui.errorMessage ?: ui.statusMessage
                        if (banner != null) {
                            item(key = "downloads_banner") {
                                val isError = ui.errorMessage != null
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("downloads_banner"),
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isError) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val contentColor = if (isError) {
                                            MaterialTheme.colorScheme.onErrorContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                        Text(
                                            text = banner,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = contentColor,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = onDismissBanner,
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Dismiss",
                                                tint = contentColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "storage_summary") {
                            StorageSummaryCard(
                                storageUsage = ui.storageUsage,
                                hasDownloads = ui.entries.isNotEmpty(),
                                onClearThumbnailCache = onClearThumbnailCache,
                                onRequestDeleteAll = { showDeleteAllConfirm = true }
                            )
                        }

                        item(key = "queue_controls") {
                            QueueControlsCard(
                                settings = ui.queueSettings,
                                hasEntries = ui.entries.isNotEmpty(),
                                onPauseAll = onPauseAll,
                                onResumeAll = onResumeAll,
                                onCancelAll = onCancelAll,
                                onSetMaxConcurrent = onSetMaxConcurrent,
                                onSetWifiOnly = onSetWifiOnly
                            )
                        }

                        if (ui.entries.isEmpty()) {
                            item(key = "downloads_empty") {
                                EmptyStateView(
                                    icon = Icons.Outlined.DownloadForOffline,
                                    title = stringResource(R.string.downloads_empty_title),
                                    description = stringResource(R.string.downloads_empty_subtitle)
                                )
                            }
                        } else {
                            items(ui.entries, key = { it.download.chapterId }) { entry ->
                                DownloadQueueCard(
                                    entry = entry,
                                    onPause = { onPauseDownload(entry.download.chapterId) },
                                    onResume = { onResumeDownload(entry.download.chapterId) },
                                    onCancel = { onCancelDownload(entry.download.chapterId) },
                                    onRetry = { onRetryDownload(entry.download.chapterId) },
                                    onDelete = { onDeleteDownload(entry.download.chapterId) }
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
private fun StorageSummaryCard(
    storageUsage: StorageUsageSummary,
    hasDownloads: Boolean,
    onClearThumbnailCache: () -> Unit,
    onRequestDeleteAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("downloads_storage_card"),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Storage Usage",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${storageUsage.downloadedChaptersCount} offline chapter(s) • ${formatStorageBytes(storageUsage.downloadsBytes)} chapters • ${formatStorageBytes(storageUsage.thumbnailCacheBytes)} thumbnails",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onClearThumbnailCache,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("downloads_clear_thumbnails_button")
                ) {
                    Text(text = "Clear Thumbnails")
                }

                if (hasDownloads || storageUsage.downloadsBytes > 0L) {
                    OutlinedButton(
                        onClick = onRequestDeleteAll,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("downloads_delete_all_button")
                    ) {
                        Text(text = "Delete Downloads")
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueControlsCard(
    settings: DownloadQueueSettings,
    hasEntries: Boolean,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onSetMaxConcurrent: (Int) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("downloads_queue_controls"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Download queue",
                style = MaterialTheme.typography.titleSmall
            )
            if (hasEntries) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onPauseAll,
                        modifier = Modifier.testTag("downloads_pause_all_button")
                    ) { Text(text = "Pause all") }
                    OutlinedButton(
                        onClick = onResumeAll,
                        modifier = Modifier.testTag("downloads_resume_all_button")
                    ) { Text(text = "Resume all") }
                    TextButton(
                        onClick = onCancelAll,
                        modifier = Modifier.testTag("downloads_cancel_all_button")
                    ) { Text(text = "Cancel all") }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Parallel downloads: ${settings.maxConcurrent}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("downloads_concurrency_label")
                )
                Row {
                    OutlinedButton(
                        onClick = { onSetMaxConcurrent(settings.maxConcurrent - 1) },
                        enabled = settings.maxConcurrent > DownloadQueueSettings.MIN_CONCURRENT,
                        modifier = Modifier.testTag("downloads_concurrency_decrease")
                    ) { Text(text = "−") }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { onSetMaxConcurrent(settings.maxConcurrent + 1) },
                        enabled = settings.maxConcurrent < DownloadQueueSettings.MAX_CONCURRENT,
                        modifier = Modifier.testTag("downloads_concurrency_increase")
                    ) { Text(text = "+") }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Wi-Fi only", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (settings.wifiOnly) {
                            "Downloads wait for an unmetered connection."
                        } else {
                            "Downloads may use mobile data."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.wifiOnly,
                    onCheckedChange = onSetWifiOnly,
                    modifier = Modifier.testTag("downloads_wifi_only_switch")
                )
            }
        }
    }
}

@Composable
private fun DownloadQueueCard(
    entry: DownloadEntryUiModel,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = entry.download
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download_card_${item.chapterId}"),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.mangaTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entry.chapterTitle} • ${entry.sourceName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                DownloadStatusPill(status = item.status, chapterId = item.chapterId)
            }

            if (item.totalPages > 0) {
                ReadingProgressBar(
                    progress = entry.progressFraction,
                    trackHeight = 5.dp,
                    leadingLabel = "${item.downloadedPages} / ${item.totalPages} pages",
                    trailingLabel = "${(entry.progressFraction * 100).toInt()}%"
                )
            }

            if (item.attemptCount > 0 &&
                (item.status == DownloadStatus.QUEUED || item.status == DownloadStatus.FAILED)
            ) {
                Text(
                    text = if (item.status == DownloadStatus.QUEUED) {
                        "Retrying — attempt ${item.attemptCount}/3 failed"
                    } else {
                        "Gave up after ${item.attemptCount} attempts"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("download_attempts_${item.chapterId}")
                )
            }

            item.errorMessage?.takeIf { it.isNotBlank() }?.let { errMsg ->
                Text(
                    text = errMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (item.status) {
                    DownloadStatus.QUEUED,
                    DownloadStatus.DOWNLOADING -> {
                        OutlinedButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("download_pause_${item.chapterId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Pause")
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("download_cancel_${item.chapterId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Cancel")
                        }
                    }

                    DownloadStatus.PAUSED -> {
                        Button(
                            onClick = onResume,
                            modifier = Modifier.testTag("download_resume_${item.chapterId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Resume")
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("download_cancel_${item.chapterId}")
                        ) {
                            Text(text = "Cancel")
                        }
                    }

                    DownloadStatus.FAILED,
                    DownloadStatus.CANCELED -> {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier.testTag("download_retry_${item.chapterId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Retry")
                        }
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("download_delete_${item.chapterId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Remove")
                        }
                    }

                    DownloadStatus.COMPLETED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DownloadDone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Saved offline",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("download_delete_${item.chapterId}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Delete")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadStatusPill(
    status: DownloadStatus,
    chapterId: Long,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (status) {
        DownloadStatus.COMPLETED ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        DownloadStatus.FAILED,
        DownloadStatus.CANCELED ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        DownloadStatus.DOWNLOADING,
        DownloadStatus.QUEUED ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        DownloadStatus.PAUSED ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier.testTag("download_status_${chapterId}"),
        shape = MaterialTheme.shapes.small,
        color = bg
    ) {
        Text(
            text = status.name,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DownloadsScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        DownloadsScreen(
            onNavigateBack = {},
            loadState = UiLoadState.Success(
                DownloadsUiState(
                    storageUsage = StorageUsageSummary(
                        downloadedChaptersCount = 1,
                        downloadsBytes = 2_400_000L,
                        thumbnailCacheBytes = 128_000L
                    ),
                    entries = listOf(
                        DownloadEntryUiModel(
                            download = DownloadItem(
                                id = 1L,
                                mangaId = 10L,
                                chapterId = 100L,
                                status = DownloadStatus.DOWNLOADING,
                                downloadedPages = 7,
                                totalPages = 14,
                                createdAt = 1L,
                                updatedAt = 2L
                            ),
                            mangaTitle = "Eclipse Protocol",
                            chapterTitle = "Chapter 1 — Ignition",
                            sourceName = "Open Comics EN"
                        )
                    )
                )
            )
        )
    }
}
