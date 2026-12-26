package com.mangaflow.app.presentation.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.LibraryAddCheck
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RemoveDone
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.component.MangaCoverArt
import com.mangaflow.app.core.designsystem.component.PokachiGlassBadge
import com.mangaflow.app.core.designsystem.component.PokachiGlassChip
import com.mangaflow.app.core.designsystem.component.PokachiGlassIconButton
import com.mangaflow.app.core.designsystem.component.PokachiGlassSurface
import com.mangaflow.app.core.designsystem.component.PokachiPillButton
import com.mangaflow.app.core.designsystem.component.PokachiPillStyle
import com.mangaflow.app.core.designsystem.component.ReadingProgressBar
import com.mangaflow.app.core.designsystem.component.ReadingStatusBadge
import com.mangaflow.app.core.designsystem.component.SectionHeader
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.core.designsystem.theme.PokachiGlassRim
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.ChapterFilterMode
import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.MangaSource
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
    val chapterDownloads: Map<Long, DownloadItem> = emptyMap(),
    val chapterSortAscending: Boolean = true,
    val isRefreshing: Boolean = false,
    val actionMessage: String? = null,
    val actionError: String? = null
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MangaDetailScreen(
    mangaId: Long,
    onNavigateBack: () -> Unit,
    onOpenChapter: (mangaId: Long, chapterId: Long) -> Unit,
    modifier: Modifier = Modifier,
    loadState: UiLoadState<MangaDetailUiModel>? = null,
    onGenreClick: ((String) -> Unit)? = null,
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
    onRefreshSource: (() -> Unit)? = null,
    onToggleChapterSort: ((ascending: Boolean) -> Unit)? = null,
    onMarkChapterCompleted: ((ChapterItem, Boolean) -> Unit)? = null,
    onMarkChaptersCompleted: ((List<ChapterItem>, Boolean) -> Unit)? = null,
    onMarkPreviousChaptersRead: ((ChapterItem, List<ChapterItem>) -> Unit)? = null,
    onDownloadUnreadChapters: ((List<ChapterItem>, Map<Long, DownloadItem>) -> Unit)? = null,
    onDownloadChapters: ((List<Long>) -> Unit)? = null,
    onDeleteDownloadedChapters: ((List<Long>) -> Unit)? = null,
    onDeleteAllDownloads: (() -> Unit)? = null,
    onRemoveFromLibrary: (() -> Unit)? = null,
    onDeleteMangaPermanently: ((coverUri: String?) -> Unit)? = null,
    onDismissActionFeedback: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedLoadState = loadState ?: UiLoadState.Success(defaultDetailForId(mangaId))

    var isFavoriteOverride by rememberSaveable(mangaId) { mutableStateOf<Boolean?>(null) }
    var inLibraryOverride by rememberSaveable(mangaId) { mutableStateOf<Boolean?>(null) }
    var statusOverride by rememberSaveable(mangaId) { mutableStateOf<ReadingStatus?>(null) }
    var localSortAscending by rememberSaveable(mangaId) { mutableStateOf(true) }
    var chapterFilter by rememberSaveable(mangaId) { mutableStateOf(ChapterFilterMode.ALL) }
    var showCategoriesDialog by rememberSaveable(mangaId) { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDeleteMangaDialog by rememberSaveable(mangaId) { mutableStateOf(false) }
    var isSelectionMode by rememberSaveable(mangaId) { mutableStateOf(false) }
    var selectedChapterIds by remember(mangaId) { mutableStateOf<Set<Long>>(emptySet()) }

    val successDetail = (resolvedLoadState as? UiLoadState.Success)?.data
    val activeSortAscending = if (onToggleChapterSort != null && successDetail != null) {
        successDetail.chapterSortAscending
    } else {
        localSortAscending
    }

    if (showCategoriesDialog && successDetail != null) {
        AssignCategoriesDialog(
            availableCategories = successDetail.availableCategories,
            assignedIds = successDetail.assignedCategoryIds,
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

    if (showDeleteMangaDialog && successDetail != null) {
        AlertDialog(
            onDismissRequest = { showDeleteMangaDialog = false },
            modifier = Modifier.testTag("detail_delete_dialog"),
            title = { Text(text = "Remove \"${successDetail.manga.title}\"?") },
            text = {
                Text(
                    text = "Choose whether to only remove this title from your Library (preserving reading progress & offline downloads) or permanently delete all data and offline files.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = {
                            showDeleteMangaDialog = false
                            if (onRemoveFromLibrary != null) {
                                onRemoveFromLibrary()
                            } else {
                                inLibraryOverride = false
                                onToggleInLibrary?.invoke(false)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("detail_delete_remove_only_button")
                    ) {
                        Text(text = "Remove from Library")
                    }
                    if (onDeleteMangaPermanently != null) {
                        Button(
                            onClick = {
                                showDeleteMangaDialog = false
                                onDeleteMangaPermanently(successDetail.manga.coverUri)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("detail_delete_permanent_button")
                        ) {
                            Text(text = "Delete Permanently")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteMangaDialog = false }) {
                    Text(text = "Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("screen_manga_detail"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (isSelectionMode && successDetail != null) {
                TopAppBar(
                    title = {
                        Text(
                            text = "${selectedChapterIds.size} selected",
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                isSelectionMode = false
                                selectedChapterIds = emptySet()
                            },
                            modifier = Modifier.testTag("detail_selection_close_button")
                        ) {
                            Icon(imageVector = Icons.Outlined.Close, contentDescription = "Close selection")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val allIds = successDetail.chapters.map { it.id }.toSet()
                                selectedChapterIds = if (selectedChapterIds == allIds) {
                                    emptySet()
                                } else {
                                    allIds
                                }
                            },
                            modifier = Modifier.testTag("detail_selection_select_all")
                        ) {
                            Icon(imageVector = Icons.Outlined.SelectAll, contentDescription = "Select all chapters")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.nav_manga_detail),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                    actions = {
                        if (successDetail != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 10.dp)
                            ) {
                                if (onRefreshSource != null &&
                                    successDetail.manga.sourceId != MangaSource.LOCAL_SOURCE_ID
                                ) {
                                    PokachiGlassIconButton(
                                        onClick = {
                                            if (!successDetail.isRefreshing) onRefreshSource()
                                        },
                                        icon = Icons.Outlined.Refresh,
                                        contentDescription = "Refresh metadata & chapters",
                                        size = 34.dp,
                                        modifier = Modifier.testTag("detail_refresh_button")
                                    )
                                }

                                val isSaved = if (onToggleInLibrary != null || onToggleFavorite != null) {
                                    successDetail.manga.inLibrary || successDetail.manga.isFavorite
                                } else {
                                    (inLibraryOverride ?: successDetail.manga.inLibrary) ||
                                        (isFavoriteOverride ?: successDetail.manga.isFavorite)
                                }
                                PokachiGlassIconButton(
                                    onClick = {
                                        val nextSaved = !isSaved
                                        inLibraryOverride = nextSaved
                                        isFavoriteOverride = nextSaved
                                        onToggleInLibrary?.invoke(nextSaved)
                                        onToggleFavorite?.invoke(nextSaved)
                                    },
                                    icon = if (isSaved) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = if (isSaved) "In Library (tap to remove)" else "Add to Library",
                                    highlighted = isSaved,
                                    tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    size = 34.dp,
                                    modifier = Modifier.testTag("detail_favorite_button")
                                )

                                val hasMenuActions = onDownloadUnreadChapters != null ||
                                    onMarkChaptersCompleted != null ||
                                    onDeleteAllDownloads != null ||
                                    onRemoveFromLibrary != null ||
                                    onDeleteMangaPermanently != null
                                if (hasMenuActions) {
                                    Box {
                                        PokachiGlassIconButton(
                                            onClick = { showOverflowMenu = true },
                                            icon = Icons.Outlined.MoreVert,
                                            contentDescription = "More actions",
                                            size = 34.dp,
                                            modifier = Modifier.testTag("detail_overflow_button")
                                        )
                                        DropdownMenu(
                                            expanded = showOverflowMenu,
                                            onDismissRequest = { showOverflowMenu = false }
                                        ) {
                                        if (onDownloadUnreadChapters != null) {
                                            DropdownMenuItem(
                                                text = { Text(text = "Download unread chapters") },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onDownloadUnreadChapters(
                                                        successDetail.chapters,
                                                        successDetail.chapterDownloads
                                                    )
                                                },
                                                modifier = Modifier.testTag("detail_menu_download_unread")
                                            )
                                        }
                                        if (onMarkChaptersCompleted != null) {
                                            DropdownMenuItem(
                                                text = { Text(text = "Mark all chapters read") },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onMarkChaptersCompleted(successDetail.chapters, true)
                                                },
                                                modifier = Modifier.testTag("detail_menu_mark_all_read")
                                            )
                                            DropdownMenuItem(
                                                text = { Text(text = "Mark all chapters unread") },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onMarkChaptersCompleted(successDetail.chapters, false)
                                                },
                                                modifier = Modifier.testTag("detail_menu_mark_all_unread")
                                            )
                                        }
                                        if (onDeleteAllDownloads != null &&
                                            successDetail.chapterDownloads.values.any {
                                                it.status == DownloadStatus.COMPLETED ||
                                                    it.status == DownloadStatus.PAUSED
                                            }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(text = "Remove all offline downloads") },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onDeleteAllDownloads()
                                                },
                                                modifier = Modifier.testTag("detail_menu_remove_downloads")
                                            )
                                        }
                                        if (onRemoveFromLibrary != null || onDeleteMangaPermanently != null) {
                                            DropdownMenuItem(
                                                text = { Text(text = "Remove / Delete manga…") },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    showDeleteMangaDialog = true
                                                },
                                                modifier = Modifier.testTag("detail_menu_delete_manga")
                                            )
                                        }
                                        }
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
        },
        bottomBar = {
            if (isSelectionMode && selectedChapterIds.isNotEmpty() && successDetail != null) {
                val chosenChapters = successDetail.chapters.filter { it.id in selectedChapterIds }
                Surface(
                    tonalElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detail_chapter_selection_bar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onMarkChaptersCompleted != null) {
                            IconButton(
                                onClick = {
                                    onMarkChaptersCompleted(chosenChapters, true)
                                    isSelectionMode = false
                                    selectedChapterIds = emptySet()
                                },
                                modifier = Modifier.testTag("detail_batch_mark_read")
                            ) {
                                Icon(imageVector = Icons.Outlined.DoneAll, contentDescription = "Mark selected read")
                            }
                            IconButton(
                                onClick = {
                                    onMarkChaptersCompleted(chosenChapters, false)
                                    isSelectionMode = false
                                    selectedChapterIds = emptySet()
                                },
                                modifier = Modifier.testTag("detail_batch_mark_unread")
                            ) {
                                Icon(imageVector = Icons.Outlined.RemoveDone, contentDescription = "Mark selected unread")
                            }
                        }
                        if (onDownloadChapters != null) {
                            IconButton(
                                onClick = {
                                    onDownloadChapters(chosenChapters.map { it.id })
                                    isSelectionMode = false
                                    selectedChapterIds = emptySet()
                                },
                                modifier = Modifier.testTag("detail_batch_download")
                            ) {
                                Icon(imageVector = Icons.Outlined.Download, contentDescription = "Download selected")
                            }
                        }
                        if (onDeleteDownloadedChapters != null) {
                            IconButton(
                                onClick = {
                                    onDeleteDownloadedChapters(chosenChapters.map { it.id })
                                    isSelectionMode = false
                                    selectedChapterIds = emptySet()
                                },
                                modifier = Modifier.testTag("detail_batch_delete_downloads")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete selected downloads"
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = resolvedLoadState,
            contentKey = { it::class },
            transitionSpec = { com.mangaflow.app.presentation.navigation.NavigationTransitions.smoothContentTransitionSpec() },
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
                    val targetChapter = remember(detail.chapters, detail.manga.activeChapterId) {
                        resolveContinueReadingChapter(
                            chapters = detail.chapters,
                            activeChapterId = detail.manga.activeChapterId
                        )
                    }
                    val targetChapterId = targetChapter?.id ?: 1L
                    val hasAnyInProgress = remember(detail.chapters) {
                        detail.chapters.any { it.currentPage > 0 && !it.isCompleted }
                    }
                    val ctaLabel = when {
                        targetChapter != null && hasAnyInProgress ->
                            "Continue • Ch. ${targetChapter.chapterNumber}"
                        targetChapter != null && detail.manga.readChapters > 0 && !targetChapter.isCompleted ->
                            "Continue • Ch. ${targetChapter.chapterNumber}"
                        targetChapter != null && detail.manga.readChapters > 0 ->
                            "Read Latest • Ch. ${targetChapter.chapterNumber}"
                        detail.manga.readChapters > 0 -> "Continue Reading"
                        else -> "Start Reading"
                    }

                    val offlineCount = remember(detail.chapterDownloads) {
                        detail.chapterDownloads.values.count { it.status == DownloadStatus.COMPLETED }
                    }

                    val visibleChapters = remember(
                        detail.chapters,
                        activeSortAscending,
                        chapterFilter,
                        detail.chapterDownloads
                    ) {
                        val filtered = when (chapterFilter) {
                            ChapterFilterMode.ALL -> detail.chapters
                            ChapterFilterMode.UNREAD -> detail.chapters.filter { !it.isCompleted }
                            ChapterFilterMode.DOWNLOADED -> detail.chapters.filter {
                                detail.chapterDownloads[it.id]?.status == DownloadStatus.COMPLETED
                            }
                        }
                        if (activeSortAscending) filtered else filtered.reversed()
                    }

                    val canPullRefresh = onRefreshSource != null &&
                        detail.manga.sourceId != MangaSource.LOCAL_SOURCE_ID

                    @Composable
                    fun DetailBodyList() {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 10.dp,
                                bottom = if (isSelectionMode) 84.dp else 16.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val bannerMessage = detail.actionError ?: detail.actionMessage
                            if (bannerMessage != null) {
                                item(key = "detail_feedback_banner") {
                                    val isErr = detail.actionError != null
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("detail_action_banner"),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isErr) {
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
                                            val fg = if (isErr) {
                                                MaterialTheme.colorScheme.onErrorContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            }
                                            Text(
                                                text = bannerMessage,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = fg,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { onDismissActionFeedback?.invoke() },
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .testTag("detail_dismiss_banner_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Close,
                                                    contentDescription = "Dismiss",
                                                    tint = fg,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            item {
                                val heroShape = RoundedCornerShape(24.dp)
                                val bgColor = MaterialTheme.colorScheme.background
                                val surfaceColor = MaterialTheme.colorScheme.surfaceContainer
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(heroShape)
                                        .background(surfaceColor)
                                        .border(BorderStroke(1.dp, PokachiGlassRim), heroShape)
                                        .testTag("detail_hero_card")
                                ) {
                                    // Atmospheric cover backdrop (real cover art) or subtle slate glow (fallback)
                                    if (!detail.manga.coverUri.isNullOrBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .alpha(0.24f)
                                        ) {
                                            MangaCoverArt(
                                                title = detail.manga.title,
                                                paletteIndex = detail.manga.coverPaletteIndex,
                                                coverUri = detail.manga.coverUri,
                                                formatLabel = null,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(
                                                    Brush.linearGradient(
                                                        colors = listOf(
                                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                                            surfaceColor.copy(alpha = 0.85f),
                                                            bgColor.copy(alpha = 0.95f)
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(
                                                        bgColor.copy(alpha = 0.62f),
                                                        bgColor.copy(alpha = 0.86f),
                                                        surfaceColor.copy(alpha = 0.96f)
                                                    )
                                                )
                                            )
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        val isLocalSource = detail.manga.sourceId == MangaSource.LOCAL_SOURCE_ID
                                        MangaCoverArt(
                                            title = detail.manga.title,
                                            paletteIndex = detail.manga.coverPaletteIndex,
                                            coverUri = detail.manga.coverUri,
                                            formatLabel = if (isLocalSource) detail.manga.formatLabel else null,
                                            modifier = Modifier
                                                .width(96.dp)
                                                .aspectRatio(2f / 3f)
                                                .clip(RoundedCornerShape(14.dp))
                                                .border(
                                                    BorderStroke(1.dp, PokachiGlassRim),
                                                    RoundedCornerShape(14.dp)
                                                )
                                        )

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            PokachiGlassBadge(text = detail.manga.sourceName)

                                            Text(
                                                text = detail.manga.title,
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontSize = 18.sp,
                                                    lineHeight = 22.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                ),
                                                color = MaterialTheme.colorScheme.onBackground,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Text(
                                                text = detail.manga.author,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Text(
                                                text = if (loadState == null) {
                                                    "Manga ID: ${detail.manga.id}"
                                                } else {
                                                    "${detail.manga.readChapters}/${detail.manga.totalChapters} ch • $offlineCount offline"
                                                },
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            if (detail.manga.categories.isNotEmpty()) {
                                item(key = "detail_genre_chips") {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("detail_genre_chips_row")
                                    ) {
                                        items(detail.manga.categories) { genre ->
                                            val slug = genre.lowercase().replace(" ", "_")
                                            PokachiGlassChip(
                                                label = genre,
                                                selected = false,
                                                onClick = { onGenreClick?.invoke(genre) },
                                                modifier = Modifier.testTag("detail_genre_chip_$slug")
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                val hasUnreadChapters = detail.chapters.any { !it.isCompleted }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PokachiPillButton(
                                        text = ctaLabel,
                                        onClick = { onOpenChapter(detail.manga.id, targetChapterId) },
                                        style = PokachiPillStyle.PRIMARY_SILVER,
                                        leadingIcon = Icons.Filled.PlayArrow,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 11.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_open_reader_button")
                                    )

                                    PokachiGlassIconButton(
                                        onClick = {
                                            if (onDownloadUnreadChapters != null && hasUnreadChapters) {
                                                onDownloadUnreadChapters(
                                                    detail.chapters,
                                                    detail.chapterDownloads
                                                )
                                            }
                                        },
                                        icon = Icons.Outlined.Download,
                                        contentDescription = "Download unread chapters offline",
                                        size = 42.dp,
                                        tint = if (onDownloadUnreadChapters != null && hasUnreadChapters) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                        },
                                        modifier = Modifier.testTag("detail_offline_button")
                                    )

                                    if (onSaveCategories != null || onCreateAndAssignCategory != null) {
                                        PokachiGlassIconButton(
                                            onClick = { showCategoriesDialog = true },
                                            icon = Icons.AutoMirrored.Outlined.Label,
                                            contentDescription = "Manage categories",
                                            size = 42.dp,
                                            modifier = Modifier.testTag("detail_manage_categories_button")
                                        )
                                    }
                                }
                            }

                            item {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(ReadingStatus.entries) { status ->
                                        PokachiGlassChip(
                                            label = status.displayName,
                                            selected = activeStatus == status,
                                            onClick = {
                                                statusOverride = status
                                                onSelectReadingStatus?.invoke(status)
                                            },
                                            modifier = Modifier.testTag(
                                                "detail_status_chip_${status.name.lowercase()}"
                                            )
                                        )
                                    }
                                }
                            }

                            item {
                                var synopsisExpanded by rememberSaveable(mangaId) { mutableStateOf(false) }
                                PokachiGlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { synopsisExpanded = !synopsisExpanded }
                                        .testTag("detail_synopsis_card"),
                                    shape = RoundedCornerShape(18.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Synopsis",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = if (synopsisExpanded) "Show less" else "Read more",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.testTag("detail_synopsis_toggle")
                                            )
                                        }
                                        Text(
                                            text = detail.manga.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = if (synopsisExpanded) Int.MAX_VALUE else 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        SectionHeader(
                                            title = "Chapters",
                                            badgeCount = visibleChapters.size,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            PokachiGlassIconButton(
                                                onClick = {
                                                    val nextSort = !activeSortAscending
                                                    localSortAscending = nextSort
                                                    onToggleChapterSort?.invoke(nextSort)
                                                },
                                                icon = Icons.AutoMirrored.Outlined.Sort,
                                                contentDescription = if (activeSortAscending) {
                                                    "Sort newest first"
                                                } else {
                                                    "Sort oldest first"
                                                },
                                                size = 34.dp,
                                                modifier = Modifier.testTag("detail_chapter_sort_button")
                                            )
                                            if (detail.chapters.isNotEmpty()) {
                                                PokachiGlassIconButton(
                                                    onClick = {
                                                        isSelectionMode = !isSelectionMode
                                                        if (!isSelectionMode) {
                                                            selectedChapterIds = emptySet()
                                                        }
                                                    },
                                                    icon = Icons.Outlined.CheckBox,
                                                    contentDescription = "Select chapters",
                                                    size = 34.dp,
                                                    highlighted = isSelectionMode,
                                                    modifier = Modifier.testTag("detail_chapter_select_button")
                                                )
                                            }
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ChapterFilterMode.entries.forEach { mode ->
                                            PokachiGlassChip(
                                                label = mode.displayName,
                                                selected = chapterFilter == mode,
                                                onClick = { chapterFilter = mode },
                                                modifier = Modifier.testTag(
                                                    "detail_chapter_filter_${mode.name.lowercase()}"
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            items(visibleChapters, key = { it.id }) { chapter ->
                                val isChapterSelected = chapter.id in selectedChapterIds
                                ChapterRowCard(
                                    chapter = chapter,
                                    download = detail.chapterDownloads[chapter.id],
                                    isSelectionMode = isSelectionMode,
                                    isSelected = isChapterSelected,
                                    onClick = {
                                        if (isSelectionMode) {
                                            selectedChapterIds = if (isChapterSelected) {
                                                selectedChapterIds - chapter.id
                                            } else {
                                                selectedChapterIds + chapter.id
                                            }
                                        } else {
                                            onOpenChapter(detail.manga.id, chapter.id)
                                        }
                                    },
                                    onLongClick = {
                                        isSelectionMode = true
                                        selectedChapterIds = selectedChapterIds + chapter.id
                                    },
                                    onDownload = onDownloadChapter?.let { cb -> { cb(chapter.id) } },
                                    onPauseDownload = onPauseChapterDownload?.let { cb -> { cb(chapter.id) } },
                                    onResumeDownload = onResumeChapterDownload?.let { cb -> { cb(chapter.id) } },
                                    onRetryDownload = onRetryChapterDownload?.let { cb -> { cb(chapter.id) } },
                                    onDeleteDownload = onDeleteChapterDownload?.let { cb -> { cb(chapter.id) } },
                                    onToggleCompleted = onMarkChapterCompleted?.let { cb ->
                                        { done -> cb(chapter, done) }
                                    },
                                    onMarkPreviousRead = onMarkPreviousChaptersRead?.let { cb ->
                                        { cb(chapter, detail.chapters) }
                                    },
                                    onStartSelectMultiple = {
                                        isSelectionMode = true
                                        selectedChapterIds = selectedChapterIds + chapter.id
                                    }
                                )
                            }
                        }
                    }

                    if (canPullRefresh) {
                        PullToRefreshBox(
                            isRefreshing = detail.isRefreshing,
                            onRefresh = { onRefreshSource?.invoke() },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            DetailBodyList()
                        }
                    } else {
                        DetailBodyList()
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
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .widthIn(max = 420.dp)
            .testTag("detail_categories_dialog"),
        title = { Text(text = "Assign Categories") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    label = { Text(text = "New category") },
                    singleLine = true,
                    trailingIcon = {
                        TextButton(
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
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detail_new_category_input")
                )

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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRowCard(
    chapter: ChapterItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    download: DownloadItem? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onPauseDownload: (() -> Unit)? = null,
    onResumeDownload: (() -> Unit)? = null,
    onRetryDownload: (() -> Unit)? = null,
    onDeleteDownload: (() -> Unit)? = null,
    onToggleCompleted: ((Boolean) -> Unit)? = null,
    onMarkPreviousRead: (() -> Unit)? = null,
    onStartSelectMultiple: (() -> Unit)? = null
) {
    var showChapterMenu by remember { mutableStateOf(false) }

    val rowShape = RoundedCornerShape(18.dp)
    PokachiGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("chapter_row_${chapter.id}"),
        shape = rowShape,
        accentBorder = !chapter.isCompleted || (isSelectionMode && isSelected),
        elevatedDock = isSelectionMode && isSelected
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelectionMode) {
                    Icon(
                        imageVector = if (isSelected) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Outlined.RadioButtonUnchecked
                        },
                        contentDescription = if (isSelected) "Selected" else "Not selected",
                        tint = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (chapter.isCompleted) FontWeight.Medium else FontWeight.SemiBold
                        ),
                        color = if (chapter.isCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.58f)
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
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            download?.status == DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                            chapter.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isSelectionMode && (onDownload != null || download != null)) {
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

                    if (!isSelectionMode &&
                        (onToggleCompleted != null || onMarkPreviousRead != null || onStartSelectMultiple != null)
                    ) {
                        Box {
                            IconButton(
                                onClick = { showChapterMenu = true },
                                modifier = Modifier.testTag("detail_chapter_menu_${chapter.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "Chapter actions"
                                )
                            }
                            DropdownMenu(
                                expanded = showChapterMenu,
                                onDismissRequest = { showChapterMenu = false }
                            ) {
                                if (onToggleCompleted != null) {
                                    if (!chapter.isCompleted) {
                                        DropdownMenuItem(
                                            text = { Text("Mark as read") },
                                            onClick = {
                                                showChapterMenu = false
                                                onToggleCompleted(true)
                                            },
                                            modifier = Modifier.testTag("detail_chapter_mark_read_${chapter.id}")
                                        )
                                    }
                                    if (chapter.isCompleted || chapter.currentPage > 0) {
                                        DropdownMenuItem(
                                            text = { Text("Mark as unread") },
                                            onClick = {
                                                showChapterMenu = false
                                                onToggleCompleted(false)
                                            },
                                            modifier = Modifier.testTag("detail_chapter_mark_unread_${chapter.id}")
                                        )
                                    }
                                }
                                if (onMarkPreviousRead != null) {
                                    DropdownMenuItem(
                                        text = { Text("Mark previous as read") },
                                        onClick = {
                                            showChapterMenu = false
                                            onMarkPreviousRead()
                                        },
                                        modifier = Modifier.testTag("detail_chapter_mark_prev_${chapter.id}")
                                    )
                                }
                                if (onStartSelectMultiple != null) {
                                    DropdownMenuItem(
                                        text = { Text("Select multiple") },
                                        onClick = {
                                            showChapterMenu = false
                                            onStartSelectMultiple()
                                        },
                                        modifier = Modifier.testTag("detail_chapter_select_this_${chapter.id}")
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
