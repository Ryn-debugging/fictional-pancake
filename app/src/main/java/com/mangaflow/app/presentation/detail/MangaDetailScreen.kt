package com.mangaflow.app.presentation.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.LibraryAddCheck
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaCoverArt
import com.mangaflow.app.core.designsystem.component.ReadingProgressBar
import com.mangaflow.app.core.designsystem.component.ReadingStatusBadge
import com.mangaflow.app.core.designsystem.component.SectionHeader
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData

/**
 * Presentation payload for [MangaDetailScreen].
 */
data class MangaDetailUiModel(
    val manga: MangaItem,
    val chapters: List<ChapterItem>,
    val availableCategories: List<Category> = emptyList(),
    val assignedCategoryIds: Set<Long> = emptySet(),
    val chapterDownloads: Map<Long, DownloadItem> = emptyMap()
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaDetailScreen(
    mangaId: Long,
    onNavigateBack: () -> Unit,
    onOpenChapter: (mangaId: Long, chapterId: Long) -> Unit,
    modifier: Modifier = Modifier,
    loadState: UiLoadState<MangaDetailUiModel>? = null,
    onToggleFavorite: ((Boolean) -> Unit)? = null,
    onToggleInLibrary: ((Boolean) -> Unit)? = null,
    onSelectReadingStatus: ((ReadingStatus) -> Unit)? = null,
    onSaveCategories: ((Set<Long>) -> Unit)? = null,
    onCreateAndAssignCategory: ((name: String, currentIds: Set<Long>) -> Unit)? = null,
    onDownloadChapter: ((chapterId: Long) -> Unit)? = null,
    onPauseChapterDownload: ((chapterId: Long) -> Unit)? = null,
    onResumeChapterDownload: ((chapterId: Long) -> Unit)? = null,
    onRetryChapterDownload: ((chapterId: Long) -> Unit)? = null,
    onDeleteChapterDownload: ((chapterId: Long) -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedLoadState = loadState ?: UiLoadState.Success(defaultDetailForId(mangaId))

    var isFavoriteOverride by rememberSaveable(mangaId) { mutableStateOf<Boolean?>(null) }
    var inLibraryOverride by rememberSaveable(mangaId) { mutableStateOf<Boolean?>(null) }
    var statusOverride by rememberSaveable(mangaId) { mutableStateOf<ReadingStatus?>(null) }
    var showCategoriesDialog by rememberSaveable(mangaId) { mutableStateOf(false) }

    if (showCategoriesDialog && resolvedLoadState is UiLoadState.Success) {
        val detail = resolvedLoadState.data
        AssignCategoriesDialog(
            availableCategories = detail.availableCategories,
            assignedIds = detail.assignedCategoryIds,
            onSave = { selectedIds ->
                onSaveCategories?.invoke(selectedIds)
                showCategoriesDialog = false
            },
            onCreateCategory = { name, currentIds ->
                onCreateAndAssignCategory?.invoke(name, currentIds)
            },
            onDismiss = { showCategoriesDialog = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_manga_detail"),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.nav_manga_detail),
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
                actions = {
                    if (resolvedLoadState is UiLoadState.Success) {
                        val fav = if (onToggleFavorite != null) {
                            resolvedLoadState.data.manga.isFavorite
                        } else {
                            isFavoriteOverride ?: resolvedLoadState.data.manga.isFavorite
                        }
                        IconButton(
                            onClick = {
                                val nextFav = !fav
                                isFavoriteOverride = nextFav
                                onToggleFavorite?.invoke(nextFav)
                            },
                            modifier = Modifier.testTag("detail_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (fav) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Outlined.FavoriteBorder
                                },
                                contentDescription = if (fav) {
                                    "Remove from favorites"
                                } else {
                                    "Add to favorites"
                                },
                                tint = if (fav) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                }
                            )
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
        AnimatedContent(
            targetState = resolvedLoadState,
            label = "detail_state_transition",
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
                        LoadingStateView(message = "Loading manga metadata…")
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
                            title = "Could Not Open Title",
                            message = state.message,
                            onRetry = onRetry
                        )
                    }
                }

                is UiLoadState.Success -> {
                    val detail = state.data
                    val activeStatus = if (onSelectReadingStatus != null) {
                        detail.manga.status
                    } else {
                        statusOverride ?: detail.manga.status
                    }
                    val activeInLibrary = if (onToggleInLibrary != null) {
                        detail.manga.inLibrary
                    } else {
                        inLibraryOverride ?: detail.manga.inLibrary
                    }
                    val firstChapterId = detail.chapters.firstOrNull()?.id ?: 1L

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                MangaCoverArt(
                                    title = detail.manga.title,
                                    paletteIndex = detail.manga.coverPaletteIndex,
                                    coverUri = detail.manga.coverUri,
                                    formatLabel = detail.manga.formatLabel,
                                    modifier = Modifier
                                        .width(112.dp)
                                        .aspectRatio(2f / 3f)
                                )

                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReadingStatusBadge(status = activeStatus)

                                    Text(
                                        text = detail.manga.title,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )

                                    Text(
                                        text = detail.manga.author,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Text(
                                        text = detail.manga.sourceName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )

                                    Text(
                                        text = "Manga ID: ${detail.manga.id}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onOpenChapter(detail.manga.id, firstChapterId) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("detail_open_reader_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (detail.manga.readChapters > 0) {
                                            "Continue Reading"
                                        } else {
                                            "Start Reading"
                                        }
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (activeInLibrary) {
                                        OutlinedButton(
                                            onClick = {
                                                inLibraryOverride = false
                                                onToggleInLibrary?.invoke(false)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("detail_toggle_library_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.LibraryAddCheck,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(text = "In Library")
                                        }
                                    } else {
                                        FilledTonalButton(
                                            onClick = {
                                                inLibraryOverride = true
                                                onToggleInLibrary?.invoke(true)
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("detail_toggle_library_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.LibraryAdd,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(text = "Add to Library")
                                        }
                                    }

                                    if (onSaveCategories != null || onCreateAndAssignCategory != null) {
                                        OutlinedButton(
                                            onClick = { showCategoriesDialog = true },
                                            modifier = Modifier.testTag("detail_manage_categories_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.Label,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(text = "Categories")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Reading Status",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(ReadingStatus.entries) { status ->
                                        FilterChip(
                                            selected = activeStatus == status,
                                            onClick = {
                                                statusOverride = status
                                                onSelectReadingStatus?.invoke(status)
                                            },
                                            label = { Text(text = status.displayName) },
                                            modifier = Modifier.testTag(
                                                "detail_status_chip_${status.name.lowercase()}"
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.large,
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
                                    Text(
                                        text = "Synopsis",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = detail.manga.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    if (detail.manga.categories.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            detail.manga.categories.forEach { category ->
                                                AssistChip(
                                                    onClick = {},
                                                    label = { Text(text = category) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            SectionHeader(
                                title = "Chapters",
                                badgeCount = detail.chapters.size
                            )
                        }

                        items(detail.chapters, key = { it.id }) { chapter ->
                            ChapterRowCard(
                                chapter = chapter,
                                download = detail.chapterDownloads[chapter.id],
                                onClick = { onOpenChapter(detail.manga.id, chapter.id) },
                                onDownload = onDownloadChapter?.let { cb -> { cb(chapter.id) } },
                                onPauseDownload = onPauseChapterDownload?.let { cb -> { cb(chapter.id) } },
                                onResumeDownload = onResumeChapterDownload?.let { cb -> { cb(chapter.id) } },
                                onRetryDownload = onRetryChapterDownload?.let { cb -> { cb(chapter.id) } },
                                onDeleteDownload = onDeleteChapterDownload?.let { cb -> { cb(chapter.id) } }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssignCategoriesDialog(
    availableCategories: List<Category>,
    assignedIds: Set<Long>,
    onSave: (Set<Long>) -> Unit,
    onCreateCategory: (String, Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedIds by remember(assignedIds) { mutableStateOf(assignedIds) }
    var newCategoryName by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("detail_categories_dialog"),
        title = { Text(text = "Assign Categories") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        label = { Text(text = "New category") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("detail_new_category_input")
                    )
                    Button(
                        onClick = {
                            val trimmed = newCategoryName.trim()
                            if (trimmed.isNotEmpty()) {
                                onCreateCategory(trimmed, selectedIds)
                                newCategoryName = ""
                            }
                        },
                        enabled = newCategoryName.trim().isNotEmpty(),
                        modifier = Modifier.testTag("detail_create_category_button")
                    ) {
                        Text(text = "Add")
                    }
                }

                if (availableCategories.isEmpty()) {
                    Text(
                        text = "Create a category above to organize this manga.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    availableCategories.forEach { category ->
                        val isChecked = category.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_category_option_${category.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    selectedIds = if (checked) {
                                        selectedIds + category.id
                                    } else {
                                        selectedIds - category.id
                                    }
                                }
                            )
                            Text(
                                text = category.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selectedIds) },
                modifier = Modifier.testTag("detail_categories_save_button")
            ) {
                Text(text = "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        }
    )
}

@Composable
private fun ChapterRowCard(
    chapter: ChapterItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    download: DownloadItem? = null,
    onDownload: (() -> Unit)? = null,
    onPauseDownload: (() -> Unit)? = null,
    onResumeDownload: (() -> Unit)? = null,
    onRetryDownload: (() -> Unit)? = null,
    onDeleteDownload: (() -> Unit)? = null
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("chapter_row_${chapter.id}"),
        shape = MaterialTheme.shapes.medium,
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
                        text = chapter.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (chapter.isCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (download?.status) {
                        DownloadStatus.COMPLETED -> "${chapter.releaseOrImportDate} • Saved offline"
                        DownloadStatus.DOWNLOADING ->
                            "Downloading ${download.downloadedPages}/${download.totalPages} pages"
                        DownloadStatus.QUEUED -> "Queued for download"
                        DownloadStatus.PAUSED ->
                            "Paused (${download.downloadedPages}/${download.totalPages} pages)"
                        DownloadStatus.FAILED ->
                            "Download failed${download.errorMessage?.let { ": $it" }.orEmpty()}"
                        DownloadStatus.CANCELED,
                        null -> chapter.releaseOrImportDate
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (download?.status == DownloadStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (chapter.isCompleted) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Completed",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (onDownload != null || download != null) {
                        when (download?.status) {
                            DownloadStatus.QUEUED,
                            DownloadStatus.DOWNLOADING -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                IconButton(
                                    onClick = { onPauseDownload?.invoke() },
                                    modifier = Modifier.testTag("detail_chapter_download_${chapter.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Pause,
                                        contentDescription = "Pause download"
                                    )
                                }
                            }

                            DownloadStatus.PAUSED -> {
                                IconButton(
                                    onClick = { onResumeDownload?.invoke() ?: onDownload?.invoke() },
                                    modifier = Modifier.testTag("detail_chapter_download_${chapter.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = "Resume download",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            DownloadStatus.FAILED -> {
                                IconButton(
                                    onClick = { onRetryDownload?.invoke() ?: onDownload?.invoke() },
                                    modifier = Modifier.testTag("detail_chapter_download_${chapter.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Retry download",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            DownloadStatus.COMPLETED -> {
                                IconButton(
                                    onClick = { onDeleteDownload?.invoke() },
                                    modifier = Modifier.testTag("detail_chapter_download_${chapter.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DownloadDone,
                                        contentDescription = "Remove offline download",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            DownloadStatus.CANCELED,
                            null -> {
                                IconButton(
                                    onClick = { onDownload?.invoke() },
                                    modifier = Modifier.testTag("detail_chapter_download_${chapter.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = "Download chapter offline"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (download != null &&
                (download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.PAUSED) &&
                download.totalPages > 0
            ) {
                val dlProgress = (download.downloadedPages.toFloat() / download.totalPages.toFloat()).coerceIn(0f, 1f)
                ReadingProgressBar(
                    progress = dlProgress,
                    trackHeight = 4.dp,
                    leadingLabel = "Offline ${download.downloadedPages}/${download.totalPages}",
                    trailingLabel = "${(dlProgress * 100).toInt()}%"
                )
            }

            if (chapter.totalPages > 0 && chapter.currentPage > 0 && !chapter.isCompleted) {
                ReadingProgressBar(
                    progress = chapter.progressFraction,
                    trackHeight = 4.dp,
                    leadingLabel = "Page ${chapter.currentPage} of ${chapter.totalPages}",
                    trailingLabel = "${(chapter.progressFraction * 100).toInt()}%"
                )
            }
        }
    }
}

private fun defaultDetailForId(mangaId: Long): MangaDetailUiModel {
    val match = MangaFlowPreviewData.sampleMangaList.firstOrNull { it.id == mangaId }
        ?: MangaItem(
            id = mangaId,
            title = "Local Manga Volume #$mangaId",
            author = "Local Collection",
            description = "Ready to display imported local chapter archives, metadata, categories, and persistent page progress.",
            status = ReadingStatus.PLAN_TO_READ,
            isFavorite = false,
            categories = listOf("Local Archive"),
            formatLabel = "CBZ",
            coverPaletteIndex = (mangaId % 6).toInt(),
            totalChapters = 1,
            readChapters = 0
        )
    return MangaDetailUiModel(
        manga = match,
        chapters = if (MangaFlowPreviewData.sampleMangaList.any { it.id == mangaId }) {
            MangaFlowPreviewData.chaptersForManga(mangaId)
        } else {
            listOf(
                ChapterItem(
                    id = 1L,
                    mangaId = mangaId,
                    chapterNumber = 1,
                    title = "Chapter 1",
                    currentPage = 0,
                    totalPages = 24,
                    releaseOrImportDate = "Local chapter slot"
                )
            )
        }
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun MangaDetailScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        MangaDetailScreen(
            mangaId = 1L,
            onNavigateBack = {},
            onOpenChapter = { _, _ -> }
        )
    }
}
