package com.mangaflow.app.presentation.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Presentation model for a chapter loaded in [ReaderScreen].
 */
data class ReaderSessionModel(
    val mangaId: Long,
    val chapterId: Long,
    val mangaTitle: String,
    val chapterTitle: String,
    val totalPages: Int = 24,
    val initialPage: Int = 1,
    val pages: List<ReaderPageSource> = emptyList()
)

@Composable
fun ReaderScreen(
    mangaId: Long,
    chapterId: Long,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    readerPreferences: ReaderPreferences = ReaderPreferences(),
    loadState: UiLoadState<ReaderSessionModel>? = null,
    onPageChanged: ((currentPage: Int, totalPages: Int) -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedState = loadState ?: UiLoadState.Success(defaultSession(mangaId, chapterId))

    var readerMode by rememberSaveable { mutableStateOf(readerPreferences.defaultMode) }
    var direction by rememberSaveable { mutableStateOf(readerPreferences.readingDirection) }
    var background by rememberSaveable { mutableStateOf(readerPreferences.background) }
    var isHudVisible by rememberSaveable { mutableStateOf(true) }

    val canvasColor = when (background) {
        ReaderBackground.OBSIDIAN -> Color(0xFF0C1017)
        ReaderBackground.PURE_BLACK -> Color(0xFF000000)
        ReaderBackground.WARM_PAPER -> Color(0xFFF3EEE3)
    }
    val sheetSurfaceColor = when (background) {
        ReaderBackground.OBSIDIAN -> Color(0xFF161D29)
        ReaderBackground.PURE_BLACK -> Color(0xFF10131A)
        ReaderBackground.WARM_PAPER -> Color(0xFFFFFCF5)
    }
    val sheetContentColor = when (background) {
        ReaderBackground.WARM_PAPER -> Color(0xFF1D222B)
        else -> Color(0xFFE6ECF5)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColor)
            .testTag("screen_reader")
    ) {
        when (resolvedState) {
            UiLoadState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    LoadingStateView(message = "Opening chapter stream…")
                }
            }

            is UiLoadState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    ErrorStateView(
                        title = "Unable to Open Chapter",
                        message = resolvedState.message,
                        onRetry = onRetry
                    )
                }
            }

            is UiLoadState.Success -> {
                ReaderInteractiveViewport(
                    session = resolvedState.data,
                    readerMode = readerMode,
                    direction = direction,
                    background = background,
                    isHudVisible = isHudVisible,
                    sheetSurfaceColor = sheetSurfaceColor,
                    sheetContentColor = sheetContentColor,
                    onToggleHud = { isHudVisible = !isHudVisible },
                    onSelectMode = { readerMode = it },
                    onToggleDirection = {
                        direction = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                            ReadingDirection.LEFT_TO_RIGHT
                        } else {
                            ReadingDirection.RIGHT_TO_LEFT
                        }
                    },
                    onSelectBackground = { background = it },
                    onPageChanged = onPageChanged,
                    onNavigateBack = onNavigateBack
                )
            }
        }
    }
}

@Composable
private fun ReaderInteractiveViewport(
    session: ReaderSessionModel,
    readerMode: ReaderMode,
    direction: ReadingDirection,
    background: ReaderBackground,
    isHudVisible: Boolean,
    sheetSurfaceColor: Color,
    sheetContentColor: Color,
    onToggleHud: () -> Unit,
    onSelectMode: (ReaderMode) -> Unit,
    onToggleDirection: () -> Unit,
    onSelectBackground: (ReaderBackground) -> Unit,
    onPageChanged: ((currentPage: Int, totalPages: Int) -> Unit)?,
    onNavigateBack: () -> Unit
) {
    val totalPages = session.totalPages.coerceAtLeast(1)
    var currentPage by rememberSaveable(
        session.mangaId,
        session.chapterId,
        session.pages.isNotEmpty()
    ) {
        mutableIntStateOf(session.initialPage.coerceIn(1, totalPages))
    }
    val verticalListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0)
    )
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(totalPages) {
        if (currentPage > totalPages) {
            currentPage = session.initialPage.coerceIn(1, totalPages)
        }
    }

    val visibleScrollPage by remember(totalPages) {
        derivedStateOf { (verticalListState.firstVisibleItemIndex + 1).coerceIn(1, totalPages) }
    }

    LaunchedEffect(visibleScrollPage, readerMode) {
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            currentPage = visibleScrollPage
        }
    }

    LaunchedEffect(currentPage, totalPages) {
        onPageChanged?.invoke(currentPage, totalPages)
    }

    fun jumpToPage(targetPage: Int) {
        val clamped = targetPage.coerceIn(1, totalPages)
        currentPage = clamped
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            coroutineScope.launch {
                verticalListState.scrollToItem(clamped - 1)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            LazyColumn(
                state = verticalListState,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleHud
                    )
                    .testTag("reader_canvas_tap_area"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(totalPages, key = { it + 1 }) { index ->
                    ReaderPageSheet(
                        mangaId = session.mangaId,
                        chapterId = session.chapterId,
                        pageNumber = index + 1,
                        totalPages = totalPages,
                        modeLabel = readerMode.displayName,
                        directionLabel = direction.shortLabel,
                        surfaceColor = sheetSurfaceColor,
                        contentColor = sheetContentColor,
                        pageSource = session.pages.getOrNull(index)
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleHud
                    )
                    .padding(
                        horizontal = 16.dp,
                        vertical = if (isHudVisible) 72.dp else 12.dp
                    )
                    .testTag("reader_canvas_tap_area"),
                contentAlignment = Alignment.Center
            ) {
                if (readerMode == ReaderMode.DOUBLE_PAGE && currentPage < totalPages) {
                    val leftPage = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                        currentPage + 1
                    } else {
                        currentPage
                    }
                    val rightPage = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                        currentPage
                    } else {
                        currentPage + 1
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderPageSheet(
                            mangaId = session.mangaId,
                            chapterId = session.chapterId,
                            pageNumber = leftPage,
                            totalPages = totalPages,
                            modeLabel = "Spread",
                            directionLabel = direction.shortLabel,
                            surfaceColor = sheetSurfaceColor,
                            contentColor = sheetContentColor,
                            pageSource = session.pages.getOrNull(leftPage - 1),
                            modifier = Modifier.weight(1f)
                        )
                        ReaderPageSheet(
                            mangaId = session.mangaId,
                            chapterId = session.chapterId,
                            pageNumber = rightPage,
                            totalPages = totalPages,
                            modeLabel = "Spread",
                            directionLabel = direction.shortLabel,
                            surfaceColor = sheetSurfaceColor,
                            contentColor = sheetContentColor,
                            pageSource = session.pages.getOrNull(rightPage - 1),
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    ReaderPageSheet(
                        mangaId = session.mangaId,
                        chapterId = session.chapterId,
                        pageNumber = currentPage,
                        totalPages = totalPages,
                        modeLabel = readerMode.displayName,
                        directionLabel = direction.shortLabel,
                        surfaceColor = sheetSurfaceColor,
                        contentColor = sheetContentColor,
                        pageSource = session.pages.getOrNull(currentPage - 1)
                    )
                }
            }
        }

        // Top HUD Overlay
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reader_top_hud")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(bottom = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testTag("nav_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.nav_back),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = session.mangaTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Manga #${session.mangaId} • Chapter #${session.chapterId}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilterChip(
                            selected = direction == ReadingDirection.RIGHT_TO_LEFT,
                            onClick = onToggleDirection,
                            label = { Text(text = direction.shortLabel) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.SwapHoriz,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("reader_direction_button")
                        )
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ReaderMode.entries) { mode ->
                            FilterChip(
                                selected = readerMode == mode,
                                onClick = { onSelectMode(mode) },
                                label = { Text(text = mode.displayName) },
                                modifier = Modifier.testTag(
                                    "reader_mode_chip_${mode.name.lowercase()}"
                                )
                            )
                        }
                    }
                }
            }
        }

        // Bottom HUD Overlay
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reader_bottom_hud")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Page $currentPage / $totalPages",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("reader_page_counter")
                        )
                        Text(
                            text = "${((currentPage.toFloat() / totalPages) * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { jumpToPage(currentPage - 1) },
                            enabled = currentPage > 1,
                            modifier = Modifier.testTag("reader_prev_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Previous page",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = { jumpToPage(it.roundToInt()) },
                            valueRange = 1f..totalPages.toFloat(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_page_slider")
                        )

                        IconButton(
                            onClick = { jumpToPage(currentPage + 1) },
                            enabled = currentPage < totalPages,
                            modifier = Modifier.testTag("reader_next_page_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Next page",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ReaderBackground.entries) { option ->
                            FilterChip(
                                selected = background == option,
                                onClick = { onSelectBackground(option) },
                                label = {
                                    Text(
                                        text = option.displayName,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier.testTag(
                                    "reader_bg_${option.name.lowercase()}"
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderPageSheet(
    mangaId: Long,
    chapterId: Long,
    pageNumber: Int,
    totalPages: Int,
    modeLabel: String,
    directionLabel: String,
    surfaceColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    pageSource: ReaderPageSource? = null
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(0.70f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.14f)),
        colors = CardDefaults.cardColors(containerColor = surfaceColor)
    ) {
        if (pageSource != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("reader_rendered_page_$pageNumber"),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = pageSource,
                    contentDescription = "Page $pageNumber of $totalPages",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$modeLabel • $directionLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor.copy(alpha = 0.6f)
                    )
                    Text(
                        text = "Ch. $chapterId",
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor.copy(alpha = 0.6f)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "PAGE $pageNumber",
                        style = MaterialTheme.typography.headlineMedium,
                        color = contentColor
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Streamed Page Viewport (#$mangaId:$chapterId)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.68f)
                    )
                }

                Text(
                    text = "$pageNumber of $totalPages — Tap center to toggle reader controls",
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.55f)
                )
            }
        }
    }
}

private fun defaultSession(mangaId: Long, chapterId: Long): ReaderSessionModel {
    val manga = MangaFlowPreviewData.sampleMangaList.firstOrNull { it.id == mangaId }
    return ReaderSessionModel(
        mangaId = mangaId,
        chapterId = chapterId,
        mangaTitle = manga?.title ?: "Manga #$mangaId",
        chapterTitle = manga?.activeChapterTitle ?: "Chapter $chapterId",
        totalPages = manga?.totalPages?.takeIf { it > 0 } ?: 24,
        initialPage = manga?.currentPage?.takeIf { it > 0 } ?: 1
    )
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ReaderScreenDarkPreview() {
    MangaFlowTheme(themeMode = ThemeMode.DARK) {
        ReaderScreen(
            mangaId = 1L,
            chapterId = 18L,
            readerPreferences = ReaderPreferences(
                defaultMode = ReaderMode.SINGLE_PAGE,
                readingDirection = ReadingDirection.RIGHT_TO_LEFT,
                background = ReaderBackground.OBSIDIAN
            ),
            onNavigateBack = {}
        )
    }
}
