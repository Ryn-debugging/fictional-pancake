package com.mangaflow.app.presentation.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.mangaflow.app.R
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.core.designsystem.component.ErrorStateView
import com.mangaflow.app.core.designsystem.component.LoadingStateView
import com.mangaflow.app.core.designsystem.theme.MangaFlowTheme
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReaderScaleType
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.presentation.preview.MangaFlowPreviewData
import kotlin.math.abs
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
    val initialScrollOffset: Int = 0,
    val previousChapterId: Long? = null,
    val nextChapterId: Long? = null,
    val chapterNumberLabel: String = "",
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
    onPageChanged: ((currentPage: Int, totalPages: Int, scrollOffset: Int) -> Unit)? = null,
    onNavigateToChapter: ((Long) -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedState = loadState ?: UiLoadState.Success(defaultSession(mangaId, chapterId))

    var readerMode by rememberSaveable { mutableStateOf(readerPreferences.defaultMode) }
    var direction by rememberSaveable { mutableStateOf(readerPreferences.readingDirection) }
    var background by rememberSaveable { mutableStateOf(readerPreferences.background) }
    var scaleType by rememberSaveable { mutableStateOf(readerPreferences.scaleType) }
    var isFullscreen by rememberSaveable { mutableStateOf(false) }
    var isHudVisible by rememberSaveable { mutableStateOf(true) }

    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(isFullscreen, view, context) {
        val window = context.findActivity()?.window
        val controller = if (window != null) {
            runCatching { WindowCompat.getInsetsController(window, view) }.getOrNull()
        } else {
            null
        }
        if (controller != null) {
            runCatching {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (isFullscreen) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
        onDispose {
            if (controller != null) {
                runCatching {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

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
                val session = resolvedState.data
                val isLiveSession = loadState != null
                key(session.mangaId, session.chapterId, isLiveSession) {
                    ReaderInteractiveViewport(
                        session = session,
                        isLiveSession = isLiveSession,
                        readerMode = readerMode,
                        direction = direction,
                        background = background,
                        scaleType = scaleType,
                        isFullscreen = isFullscreen,
                        isHudVisible = isHudVisible,
                        sheetSurfaceColor = sheetSurfaceColor,
                        sheetContentColor = sheetContentColor,
                        onToggleHud = {
                            val nextVisible = !isHudVisible
                            isHudVisible = nextVisible
                            if (nextVisible && isFullscreen) {
                                isFullscreen = false
                            }
                        },
                        onSetHudVisible = { visible ->
                            isHudVisible = visible
                            if (visible && isFullscreen) {
                                isFullscreen = false
                            }
                        },
                        onToggleFullscreen = {
                            val nextFullscreen = !isFullscreen
                            isFullscreen = nextFullscreen
                            isHudVisible = !nextFullscreen
                        },
                        onSelectMode = { readerMode = it },
                        onToggleDirection = {
                            direction = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                                ReadingDirection.LEFT_TO_RIGHT
                            } else {
                                ReadingDirection.RIGHT_TO_LEFT
                            }
                        },
                        onToggleScaleType = {
                            scaleType = if (scaleType == ReaderScaleType.FIT_SCREEN) {
                                ReaderScaleType.FIT_WIDTH
                            } else {
                                ReaderScaleType.FIT_SCREEN
                            }
                        },
                        onSelectBackground = { background = it },
                        onPageChanged = onPageChanged,
                        onNavigateToChapter = onNavigateToChapter,
                        onNavigateBack = onNavigateBack
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderInteractiveViewport(
    session: ReaderSessionModel,
    isLiveSession: Boolean,
    readerMode: ReaderMode,
    direction: ReadingDirection,
    background: ReaderBackground,
    scaleType: ReaderScaleType,
    isFullscreen: Boolean,
    isHudVisible: Boolean,
    sheetSurfaceColor: Color,
    sheetContentColor: Color,
    onToggleHud: () -> Unit,
    onSetHudVisible: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectMode: (ReaderMode) -> Unit,
    onToggleDirection: () -> Unit,
    onToggleScaleType: () -> Unit,
    onSelectBackground: (ReaderBackground) -> Unit,
    onPageChanged: ((currentPage: Int, totalPages: Int, scrollOffset: Int) -> Unit)?,
    onNavigateToChapter: ((Long) -> Unit)?,
    onNavigateBack: () -> Unit
) {
    val totalPages = session.totalPages.coerceAtLeast(1)
    var currentPage by rememberSaveable(
        session.mangaId,
        session.chapterId,
        isLiveSession
    ) {
        mutableIntStateOf(session.initialPage.coerceIn(1, totalPages))
    }
    var hasInitializedFromSession by remember(session.mangaId, session.chapterId, isLiveSession) {
        mutableStateOf(false)
    }

    var zoomScale by rememberSaveable(session.mangaId, session.chapterId, isLiveSession) {
        mutableFloatStateOf(1f)
    }
    var panOffsetX by rememberSaveable(session.mangaId, session.chapterId, isLiveSession) {
        mutableFloatStateOf(0f)
    }
    var panOffsetY by rememberSaveable(session.mangaId, session.chapterId, isLiveSession) {
        mutableFloatStateOf(0f)
    }

    fun resetZoom() {
        zoomScale = 1f
        panOffsetX = 0f
        panOffsetY = 0f
    }

    val verticalListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = session.initialScrollOffset.coerceAtLeast(0)
    )
    val pagerState = rememberPagerState(
        initialPage = (currentPage - 1).coerceIn(0, totalPages - 1),
        pageCount = { totalPages }
    )
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(session.chapterId, session.initialPage, session.initialScrollOffset, totalPages) {
        if (!hasInitializedFromSession) {
            hasInitializedFromSession = true
            val initial = session.initialPage.coerceIn(1, totalPages)
            currentPage = initial
            if (readerMode == ReaderMode.VERTICAL_SCROLL) {
                verticalListState.scrollToItem(
                    index = (initial - 1).coerceAtLeast(0),
                    scrollOffset = session.initialScrollOffset.coerceAtLeast(0)
                )
            } else {
                pagerState.scrollToPage((initial - 1).coerceIn(0, totalPages - 1))
            }
        } else if (currentPage > totalPages) {
            currentPage = totalPages
        }
    }

    // Memory-efficient adjacent page preloading (current + next page only, bounded resolution)
    LaunchedEffect(currentPage, session.pages) {
        if (session.pages.isEmpty()) return@LaunchedEffect
        val indicesToPreload = listOf(currentPage - 1, currentPage)
            .filter { it in session.pages.indices }
        for (idx in indicesToPreload) {
            val source = session.pages[idx]
            val request = ImageRequest.Builder(context)
                .data(source)
                .size(1080, 1600)
                .precision(Precision.INEXACT)
                .build()
            context.imageLoader.enqueue(request)
        }
    }

    // Sync Vertical LazyColumn scroll index & offset -> currentPage + persistence callback
    var hasVerticalScrollStarted by remember(session.mangaId, session.chapterId, isLiveSession) {
        mutableStateOf(false)
    }
    val visibleScrollOffset by remember {
        derivedStateOf { verticalListState.firstVisibleItemScrollOffset.coerceAtLeast(0) }
    }

    LaunchedEffect(verticalListState, readerMode, totalPages) {
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            kotlinx.coroutines.flow.combine(
                androidx.compose.runtime.snapshotFlow { verticalListState.firstVisibleItemIndex },
                androidx.compose.runtime.snapshotFlow { verticalListState.isScrollInProgress }
            ) { index, inProgress -> index to inProgress }
                .collect { (index, inProgress) ->
                    if (inProgress) {
                        hasVerticalScrollStarted = true
                    }
                    if (hasVerticalScrollStarted) {
                        currentPage = (index + 1).coerceIn(1, totalPages)
                    }
                }
        }
    }

    // Sync HorizontalPager page changes -> currentPage + zoom reset
    LaunchedEffect(pagerState.currentPage, readerMode) {
        if (readerMode != ReaderMode.VERTICAL_SCROLL) {
            val pagerPage = (pagerState.currentPage + 1).coerceIn(1, totalPages)
            if (currentPage != pagerPage) {
                currentPage = pagerPage
                resetZoom()
            }
        }
    }

    // Align the active viewport container only when switching readerMode
    LaunchedEffect(readerMode) {
        val targetIndex = (currentPage - 1).coerceIn(0, totalPages - 1)
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            if (verticalListState.firstVisibleItemIndex != targetIndex) {
                hasVerticalScrollStarted = false
                verticalListState.scrollToItem(targetIndex)
            }
        } else {
            if (pagerState.currentPage != targetIndex) {
                pagerState.scrollToPage(targetIndex)
            }
        }
    }

    LaunchedEffect(currentPage, totalPages, visibleScrollOffset, readerMode) {
        val reportedOffset = if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            visibleScrollOffset
        } else {
            0
        }
        onPageChanged?.invoke(currentPage, totalPages, reportedOffset)
    }

    fun jumpToPage(targetPage: Int) {
        val clamped = targetPage.coerceIn(1, totalPages)
        if (clamped != currentPage) {
            resetZoom()
        }
        currentPage = clamped
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            hasVerticalScrollStarted = false
            coroutineScope.launch {
                verticalListState.scrollToItem(clamped - 1)
            }
        } else {
            coroutineScope.launch {
                pagerState.scrollToPage(clamped - 1)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val viewportHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        var lastTapUptimeMillis by remember { mutableLongStateOf(0L) }
        var lastTapPosition by remember { mutableStateOf(Offset.Zero) }
        var hudBeforeLastTap by remember { mutableStateOf(isHudVisible) }

        val currentReaderModeState = androidx.compose.runtime.rememberUpdatedState(readerMode)
        val currentDirectionState = androidx.compose.runtime.rememberUpdatedState(direction)
        val currentPageState = androidx.compose.runtime.rememberUpdatedState(currentPage)
        val totalPagesState = androidx.compose.runtime.rememberUpdatedState(totalPages)
        val zoomScaleState = androidx.compose.runtime.rememberUpdatedState(zoomScale)
        val isHudVisibleState = androidx.compose.runtime.rememberUpdatedState(isHudVisible)
        val viewportWidthState = androidx.compose.runtime.rememberUpdatedState(viewportWidthPx)
        val viewportHeightState = androidx.compose.runtime.rememberUpdatedState(viewportHeightPx)

        val gestureModifier = Modifier
            .semantics {
                onClick {
                    onToggleHud()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPosition = down.position
                    val downTime = down.uptimeMillis
                    var movedBeyondSlop = false
                    var multiTouchSeen = false

                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2) {
                            multiTouchSeen = true
                        }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val isMultiTouch = event.changes.size >= 2
                        val activeZoom = zoomScaleState.value
                        val isZoomed = activeZoom > 1.01f

                        if (isMultiTouch || isZoomed) {
                            val newScale = (activeZoom * zoomChange).coerceIn(1f, 4f)
                            val maxOffsetX = (viewportWidthState.value * (newScale - 1f)) / 2f
                            val maxOffsetY = (viewportHeightState.value * (newScale - 1f)) / 2f

                            if (newScale <= 1.01f) {
                                zoomScale = 1f
                                panOffsetX = 0f
                                panOffsetY = 0f
                            } else {
                                zoomScale = newScale
                                panOffsetX = (panOffsetX + panChange.x)
                                    .coerceIn(-maxOffsetX, maxOffsetX)
                                panOffsetY = (panOffsetY + panChange.y)
                                    .coerceIn(-maxOffsetY, maxOffsetY)
                            }
                            if (isMultiTouch || abs(panChange.x) > 0.5f || abs(panChange.y) > 0.5f) {
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) {
                                        change.consume()
                                    }
                                }
                            }
                        }

                        val primary = event.changes.firstOrNull { it.id == down.id }
                        if (primary != null && (primary.position - downPosition).getDistance() > viewConfiguration.touchSlop) {
                            movedBeyondSlop = true
                        }
                        if (event.changes.all { !it.pressed || it.changedToUp() }) {
                            val up = event.changes.firstOrNull { it.id == down.id }
                            if (!movedBeyondSlop &&
                                !multiTouchSeen &&
                                up != null &&
                                (up.uptimeMillis - downTime) < 350L
                            ) {
                                val tapPos = up.position
                                val isDoubleTap = (up.uptimeMillis - lastTapUptimeMillis) < viewConfiguration.doubleTapTimeoutMillis &&
                                    (tapPos - lastTapPosition).getDistance() < viewConfiguration.touchSlop * 4f
                                if (isDoubleTap) {
                                    lastTapUptimeMillis = 0L
                                    onSetHudVisible(hudBeforeLastTap)
                                    if (zoomScaleState.value > 1.05f) {
                                        resetZoom()
                                    } else {
                                        val targetZoom = 2.25f
                                        val centerX = size.width / 2f
                                        val centerY = size.height / 2f
                                        val maxOffsetX = (size.width * (targetZoom - 1f)) / 2f
                                        val maxOffsetY = (size.height * (targetZoom - 1f)) / 2f
                                        zoomScale = targetZoom
                                        panOffsetX = ((centerX - tapPos.x) * (targetZoom - 1f))
                                            .coerceIn(-maxOffsetX, maxOffsetX)
                                        panOffsetY = ((centerY - tapPos.y) * (targetZoom - 1f))
                                            .coerceIn(-maxOffsetY, maxOffsetY)
                                    }
                                } else {
                                    lastTapUptimeMillis = up.uptimeMillis
                                    lastTapPosition = tapPos
                                    hudBeforeLastTap = isHudVisibleState.value
                                    val activeMode = currentReaderModeState.value
                                    val activeDirection = currentDirectionState.value
                                    val activePage = currentPageState.value
                                    val activeTotal = totalPagesState.value
                                    if (activeMode != ReaderMode.VERTICAL_SCROLL && zoomScaleState.value <= 1.05f) {
                                        val width = size.width.toFloat().coerceAtLeast(1f)
                                        val relativeX = tapPos.x / width
                                        when {
                                            relativeX < 0.25f -> {
                                                val target = if (activeDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                                    activePage + 1
                                                } else {
                                                    activePage - 1
                                                }
                                                if (target in 1..activeTotal) {
                                                    jumpToPage(target)
                                                } else {
                                                    onToggleHud()
                                                }
                                            }
                                            relativeX > 0.75f -> {
                                                val target = if (activeDirection == ReadingDirection.RIGHT_TO_LEFT) {
                                                    activePage - 1
                                                } else {
                                                    activePage + 1
                                                }
                                                if (target in 1..activeTotal) {
                                                    jumpToPage(target)
                                                } else {
                                                    onToggleHud()
                                                }
                                            }
                                            else -> onToggleHud()
                                        }
                                    } else {
                                        onToggleHud()
                                    }
                                }
                            }
                            break
                        }
                    }
                }
            }

        val zoomLayerModifier = Modifier.graphicsLayer {
            scaleX = zoomScale
            scaleY = zoomScale
            translationX = panOffsetX
            translationY = panOffsetY
        }

        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            val horizontalPadding = if (scaleType == ReaderScaleType.FIT_WIDTH) 0.dp else 16.dp
            LazyColumn(
                state = verticalListState,
                userScrollEnabled = zoomScale <= 1.05f,
                modifier = Modifier
                    .fillMaxSize()
                    .then(gestureModifier)
                    .then(zoomLayerModifier)
                    .testTag("reader_canvas_tap_area"),
                contentPadding = PaddingValues(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = if (isHudVisible) 136.dp else 16.dp,
                    bottom = if (isHudVisible) 144.dp else 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(
                    if (scaleType == ReaderScaleType.FIT_WIDTH) 4.dp else 12.dp
                )
            ) {
                items(totalPages, key = { it + 1 }) { index ->
                    ReaderPageSheet(
                        mangaId = session.mangaId,
                        chapterId = session.chapterId,
                        pageNumber = index + 1,
                        totalPages = totalPages,
                        modeLabel = readerMode.displayName,
                        directionLabel = direction.shortLabel,
                        scaleType = scaleType,
                        surfaceColor = sheetSurfaceColor,
                        contentColor = sheetContentColor,
                        pageSource = session.pages.getOrNull(index)
                    )
                }
            }
        } else {
            val horizontalPadding = if (scaleType == ReaderScaleType.FIT_WIDTH) 0.dp else 16.dp
            val verticalPadding = if (isHudVisible) 72.dp else 8.dp
            HorizontalPager(
                state = pagerState,
                reverseLayout = direction == ReadingDirection.RIGHT_TO_LEFT,
                userScrollEnabled = zoomScale <= 1.05f,
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
                modifier = Modifier
                    .fillMaxSize()
                    .then(gestureModifier)
                    .then(zoomLayerModifier)
                    .testTag("reader_canvas_tap_area")
            ) { pageIndex ->
                val pageNumber = pageIndex + 1
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (readerMode == ReaderMode.DOUBLE_PAGE && pageNumber < totalPages) {
                        val leftPage = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                            pageNumber + 1
                        } else {
                            pageNumber
                        }
                        val rightPage = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                            pageNumber
                        } else {
                            pageNumber + 1
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ReaderPageSheet(
                                mangaId = session.mangaId,
                                chapterId = session.chapterId,
                                pageNumber = leftPage,
                                totalPages = totalPages,
                                modeLabel = "Spread",
                                directionLabel = direction.shortLabel,
                                scaleType = scaleType,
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
                                scaleType = scaleType,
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
                            pageNumber = pageNumber,
                            totalPages = totalPages,
                            modeLabel = readerMode.displayName,
                            directionLabel = direction.shortLabel,
                            scaleType = scaleType,
                            surfaceColor = sheetSurfaceColor,
                            contentColor = sheetContentColor,
                            pageSource = session.pages.getOrNull(pageIndex)
                        )
                    }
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
                                text = if (session.chapterNumberLabel.isNotBlank()) {
                                    "Manga #${session.mangaId} • Chapter #${session.chapterId} • ${session.chapterTitle}"
                                } else {
                                    "Manga #${session.mangaId} • Chapter #${session.chapterId}"
                                },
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
                                .padding(end = 4.dp)
                                .testTag("reader_direction_button")
                        )

                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("reader_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) {
                                    Icons.Outlined.FullscreenExit
                                } else {
                                    Icons.Outlined.Fullscreen
                                },
                                contentDescription = if (isFullscreen) {
                                    "Exit fullscreen"
                                } else {
                                    "Enter fullscreen"
                                },
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReaderMode.entries.forEach { mode ->
                            FilterChip(
                                selected = readerMode == mode,
                                onClick = { onSelectMode(mode) },
                                label = { Text(text = mode.displayName) },
                                modifier = Modifier.testTag(
                                    "reader_mode_chip_${mode.name.lowercase()}"
                                )
                            )
                        }

                        FilterChip(
                            selected = scaleType == ReaderScaleType.FIT_WIDTH,
                            onClick = onToggleScaleType,
                            label = { Text(text = scaleType.displayName) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.FitScreen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("reader_scale_toggle_button")
                        )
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                session.previousChapterId?.let { target ->
                                    onNavigateToChapter?.invoke(target)
                                }
                            },
                            enabled = session.previousChapterId != null && onNavigateToChapter != null,
                            modifier = Modifier.testTag("reader_prev_chapter_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SkipPrevious,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Prev Ch")
                        }

                        LazyRow(
                            modifier = Modifier.weight(1f),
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

                        TextButton(
                            onClick = {
                                session.nextChapterId?.let { target ->
                                    onNavigateToChapter?.invoke(target)
                                }
                            },
                            enabled = session.nextChapterId != null && onNavigateToChapter != null,
                            modifier = Modifier.testTag("reader_next_chapter_button")
                        ) {
                            Text(text = "Next Ch")
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Outlined.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Floating Reset Zoom indicator above HUD overlays so clicks are never intercepted
        if (zoomScale > 1.05f) {
            AssistChip(
                onClick = ::resetZoom,
                label = {
                    Text(
                        text = "Reset Zoom (${String.format(java.util.Locale.ROOT, "%.1fx", zoomScale)})"
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.ZoomOutMap,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = if (isHudVisible) 180.dp else 12.dp, end = 12.dp)
                    .testTag("reader_reset_zoom_button")
            )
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
    scaleType: ReaderScaleType,
    surfaceColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    pageSource: ReaderPageSource? = null
) {
    val contentScale = when (scaleType) {
        ReaderScaleType.FIT_SCREEN -> ContentScale.Fit
        ReaderScaleType.FIT_WIDTH -> ContentScale.FillWidth
    }
    val cardModifier = if (scaleType == ReaderScaleType.FIT_WIDTH) {
        modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
    } else {
        modifier
            .fillMaxWidth()
            .aspectRatio(0.70f)
    }

    Card(
        modifier = cardModifier,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.14f)),
        colors = CardDefaults.cardColors(containerColor = surfaceColor)
    ) {
        if (pageSource != null) {
            var retryAttempt by remember(pageSource) { mutableIntStateOf(0) }
            val context = LocalContext.current
            val imageRequest = remember(pageSource, retryAttempt, context) {
                ImageRequest.Builder(context)
                    .data(pageSource)
                    .setParameter("retry_attempt", retryAttempt, memoryCacheKey = null)
                    .crossfade(true)
                    .build()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("reader_rendered_page_$pageNumber"),
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = imageRequest,
                    contentDescription = "Page $pageNumber of $totalPages",
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize()
                ) {
                    when (painter.state) {
                        is AsyncImagePainter.State.Loading -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp)
                                    .testTag("reader_page_loading_$pageNumber"),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(32.dp),
                                    strokeWidth = 3.dp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Loading page $pageNumber…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = contentColor.copy(alpha = 0.72f)
                                )
                            }
                        }

                        is AsyncImagePainter.State.Error -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(20.dp)
                                    .testTag("reader_page_error_$pageNumber"),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BrokenImage,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Failed to load page $pageNumber",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = contentColor,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                FilledTonalButton(
                                    onClick = { retryAttempt++ },
                                    modifier = Modifier.testTag("reader_page_retry_$pageNumber")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Retry Page")
                                }
                            }
                        }

                        else -> SubcomposeAsyncImageContent()
                    }
                }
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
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
