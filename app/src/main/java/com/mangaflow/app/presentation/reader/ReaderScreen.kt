package com.mangaflow.app.presentation.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ZoomOutMap
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Precision
import coil.size.Size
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Lightweight chapter entry displayed in the Quick Chapter List sheet inside [ReaderScreen].
 */
data class ReaderChapterSummary(
    val id: Long,
    val chapterNumberLabel: String,
    val title: String,
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val isCurrent: Boolean = false,
    val isDownloadedOffline: Boolean = false
)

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
    val pages: List<ReaderPageSource> = emptyList(),
    val chapters: List<ReaderChapterSummary> = emptyList()
)

internal data class ReaderSpreadSlot(
    val primaryPage: Int,
    val secondaryPage: Int? = null
)

internal fun buildSpreadSlots(totalPages: Int, coverOffset: Boolean): List<ReaderSpreadSlot> {
    val safeTotal = totalPages.coerceAtLeast(1)
    val slots = ArrayList<ReaderSpreadSlot>((safeTotal + 1) / 2 + 1)
    var page = 1
    if (coverOffset) {
        slots += ReaderSpreadSlot(primaryPage = 1, secondaryPage = null)
        page = 2
    }
    while (page <= safeTotal) {
        val second = if (page + 1 <= safeTotal) page + 1 else null
        slots += ReaderSpreadSlot(primaryPage = page, secondaryPage = second)
        page += 2
    }
    return slots
}

internal fun spreadSlotIndexForPage(slots: List<ReaderSpreadSlot>, pageNumber: Int): Int {
    val idx = slots.indexOfFirst { it.primaryPage == pageNumber || it.secondaryPage == pageNumber }
    return if (idx >= 0) idx else 0
}

@Composable
fun ReaderScreen(
    mangaId: Long,
    chapterId: Long,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    readerPreferences: ReaderPreferences = ReaderPreferences(),
    onUpdateReaderPreferences: (ReaderPreferences) -> Unit = {},
    loadState: UiLoadState<ReaderSessionModel>? = null,
    onPageChanged: ((currentPage: Int, totalPages: Int, scrollOffset: Int) -> Unit)? = null,
    onNavigateToChapter: ((Long) -> Unit)? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedState = loadState ?: UiLoadState.Success(defaultSession(mangaId, chapterId))

    var activePrefs by remember { mutableStateOf(readerPreferences.normalized()) }
    LaunchedEffect(readerPreferences) {
        activePrefs = readerPreferences.normalized()
    }

    var isFullscreen by rememberSaveable(mangaId, chapterId) {
        mutableStateOf(readerPreferences.fullscreenByDefault)
    }
    var isHudVisible by rememberSaveable(mangaId, chapterId) {
        mutableStateOf(!readerPreferences.fullscreenByDefault)
    }

    fun updatePreferences(transform: (ReaderPreferences) -> ReaderPreferences) {
        val next = transform(activePrefs).normalized()
        activePrefs = next
        onUpdateReaderPreferences(next)
    }

    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(view, context) {
        val window = context.findActivity()?.window
        val previousCutoutMode = if (window != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val prev = window.attributes.layoutInDisplayCutoutMode
            if (prev != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                runCatching {
                    val attrs = window.attributes
                    attrs.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = attrs
                }
            }
            prev
        } else {
            null
        }
        onDispose {
            if (window != null &&
                previousCutoutMode != null &&
                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P
            ) {
                runCatching {
                    val attrs = window.attributes
                    attrs.layoutInDisplayCutoutMode = previousCutoutMode
                    window.attributes = attrs
                }
            }
        }
    }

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

    DisposableEffect(activePrefs.keepScreenOn, context) {
        val window = context.findActivity()?.window
        if (window != null) {
            runCatching {
                if (activePrefs.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
        onDispose {
            if (window != null && activePrefs.keepScreenOn) {
                runCatching { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
        }
    }

    val canvasColor = when (activePrefs.background) {
        ReaderBackground.OBSIDIAN -> Color(0xFF0C1017)
        ReaderBackground.PURE_BLACK -> Color(0xFF000000)
        ReaderBackground.WARM_PAPER -> Color(0xFFF3EEE3)
    }
    val sheetSurfaceColor = when (activePrefs.background) {
        ReaderBackground.OBSIDIAN -> Color(0xFF161D29)
        ReaderBackground.PURE_BLACK -> Color(0xFF10131A)
        ReaderBackground.WARM_PAPER -> Color(0xFFFFFCF5)
    }
    val sheetContentColor = when (activePrefs.background) {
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
                        preferences = activePrefs,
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
                        onUpdatePreferences = ::updatePreferences,
                        onPageChanged = onPageChanged,
                        onNavigateToChapter = onNavigateToChapter,
                        onNavigateBack = onNavigateBack
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ReaderInteractiveViewport(
    session: ReaderSessionModel,
    isLiveSession: Boolean,
    preferences: ReaderPreferences,
    isFullscreen: Boolean,
    isHudVisible: Boolean,
    sheetSurfaceColor: Color,
    sheetContentColor: Color,
    onToggleHud: () -> Unit,
    onSetHudVisible: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onUpdatePreferences: ((ReaderPreferences) -> ReaderPreferences) -> Unit,
    onPageChanged: ((currentPage: Int, totalPages: Int, scrollOffset: Int) -> Unit)?,
    onNavigateToChapter: ((Long) -> Unit)?,
    onNavigateBack: () -> Unit
) {
    val readerMode = preferences.defaultMode
    val direction = preferences.readingDirection
    val background = preferences.background
    val scaleType = preferences.scaleType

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

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }

    var zoomScale by rememberSaveable(session.mangaId, session.chapterId, isLiveSession) {
        mutableFloatStateOf(1f)
    }
    var panOffsetX by rememberSaveable(session.mangaId, session.chapterId, isLiveSession) {
        mutableFloatStateOf(0f)
    }
    var panOffsetY by rememberSaveable(session.mangaId, session.chapterId, isLiveSession) {
        mutableFloatStateOf(0f)
    }
    var isZoomGestureScrolling by remember(session.mangaId, session.chapterId, isLiveSession) {
        mutableStateOf(false)
    }

    fun resetZoom() {
        zoomScale = 1f
        panOffsetX = 0f
        panOffsetY = 0f
        isZoomGestureScrolling = false
    }

    val spreadSlots = remember(totalPages, preferences.doublePageCoverOffset) {
        buildSpreadSlots(totalPages, preferences.doublePageCoverOffset)
    }
    val initialSlotIndex = remember(currentPage, readerMode, spreadSlots) {
        if (readerMode == ReaderMode.DOUBLE_PAGE) {
            spreadSlotIndexForPage(spreadSlots, currentPage)
        } else {
            (currentPage - 1).coerceIn(0, totalPages - 1)
        }
    }

    val verticalListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPage - 1).coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = session.initialScrollOffset.coerceAtLeast(0)
    )
    val pagerState = rememberPagerState(
        initialPage = initialSlotIndex,
        pageCount = {
            if (readerMode == ReaderMode.DOUBLE_PAGE) spreadSlots.size else totalPages
        }
    )
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    var suppressPagerSync by remember { mutableStateOf(false) }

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
                val targetIndex = if (readerMode == ReaderMode.DOUBLE_PAGE) {
                    spreadSlotIndexForPage(spreadSlots, initial)
                } else {
                    (initial - 1).coerceIn(0, totalPages - 1)
                }
                suppressPagerSync = true
                try {
                    pagerState.scrollToPage(targetIndex)
                } finally {
                    suppressPagerSync = false
                }
            }
        } else if (currentPage > totalPages) {
            currentPage = totalPages
        }
    }

    // Sync Vertical LazyColumn scroll index & offset -> currentPage + throttled persistence callback
    var hasVerticalScrollStarted by remember(session.mangaId, session.chapterId, isLiveSession) {
        mutableStateOf(false)
    }

    LaunchedEffect(verticalListState, readerMode, totalPages) {
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            kotlinx.coroutines.flow.combine(
                snapshotFlow { verticalListState.firstVisibleItemIndex },
                snapshotFlow { verticalListState.isScrollInProgress }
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

    // Align the active viewport container FIRST when switching readerMode or double-page cover offset,
    // and only then observe HorizontalPager swipes so stale pagerState.currentPage never resets currentPage.
    LaunchedEffect(readerMode, preferences.doublePageCoverOffset, spreadSlots, totalPages) {
        resetZoom()
        if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            val targetIdx = (currentPage - 1).coerceIn(0, totalPages - 1)
            if (verticalListState.firstVisibleItemIndex != targetIdx) {
                hasVerticalScrollStarted = false
                verticalListState.scrollToItem(targetIdx)
            }
        } else {
            val targetIdx = if (readerMode == ReaderMode.DOUBLE_PAGE) {
                spreadSlotIndexForPage(spreadSlots, currentPage)
            } else {
                (currentPage - 1).coerceIn(0, totalPages - 1)
            }
            if (pagerState.currentPage != targetIdx) {
                suppressPagerSync = true
                try {
                    pagerState.scrollToPage(targetIdx)
                } finally {
                    suppressPagerSync = false
                }
            }
            snapshotFlow { pagerState.currentPage }
                .drop(1)
                .collect { settledSlot ->
                    if (!suppressPagerSync) {
                        val pagerPage = if (readerMode == ReaderMode.DOUBLE_PAGE) {
                            spreadSlots.getOrNull(settledSlot)?.primaryPage ?: 1
                        } else {
                            (settledSlot + 1).coerceIn(1, totalPages)
                        }
                        if (currentPage != pagerPage) {
                            currentPage = pagerPage
                            resetZoom()
                        }
                    }
                }
        }
    }

    var lastReportedProgress by remember(session.mangaId, session.chapterId, isLiveSession) {
        mutableStateOf<Triple<Int, Int, Int>?>(null)
    }
    val onPageChangedState = rememberUpdatedState(onPageChanged)

    fun reportProgressIfChanged(page: Int, total: Int, offset: Int) {
        val safeTotal = total.coerceAtLeast(1)
        val safePage = page.coerceIn(1, safeTotal)
        val safeOffset = offset.coerceAtLeast(0)
        val key = Triple(safePage, safeTotal, safeOffset)
        if (lastReportedProgress == key) return
        val callback = onPageChangedState.value ?: return
        lastReportedProgress = key
        callback(safePage, safeTotal, safeOffset)
    }

    LaunchedEffect(currentPage, totalPages, readerMode, onPageChanged != null) {
        val reportedOffset = if (readerMode == ReaderMode.VERTICAL_SCROLL) {
            verticalListState.firstVisibleItemScrollOffset.coerceAtLeast(0)
        } else {
            0
        }
        reportProgressIfChanged(currentPage, totalPages, reportedOffset)
    }

    LaunchedEffect(readerMode, totalPages, verticalListState, onPageChanged != null) {
        if (readerMode == ReaderMode.VERTICAL_SCROLL && onPageChangedState.value != null) {
            snapshotFlow {
                val visiblePage = (verticalListState.firstVisibleItemIndex + 1).coerceIn(1, totalPages)
                val offset = verticalListState.firstVisibleItemScrollOffset.coerceAtLeast(0)
                val scrolling = verticalListState.isScrollInProgress || isZoomGestureScrolling
                Triple(visiblePage, offset, scrolling)
            }.collectLatest { (visiblePage, offset, scrolling) ->
                if (!scrolling) {
                    reportProgressIfChanged(visiblePage, totalPages, offset)
                } else {
                    val lastPage = lastReportedProgress?.first ?: -1
                    val lastOffset = lastReportedProgress?.third ?: -1
                    if (visiblePage != lastPage || abs(offset - lastOffset) >= 160) {
                        delay(400L)
                        val settledPage = (verticalListState.firstVisibleItemIndex + 1)
                            .coerceIn(1, totalPages)
                        val settledOffset = verticalListState.firstVisibleItemScrollOffset
                            .coerceAtLeast(0)
                        reportProgressIfChanged(settledPage, totalPages, settledOffset)
                    }
                }
            }
        }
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
            val targetSlot = if (readerMode == ReaderMode.DOUBLE_PAGE) {
                spreadSlotIndexForPage(spreadSlots, clamped)
            } else {
                clamped - 1
            }
            coroutineScope.launch {
                pagerState.scrollToPage(targetSlot)
            }
        }
    }

    fun navigateForward() {
        if (readerMode == ReaderMode.DOUBLE_PAGE) {
            val slotIdx = spreadSlotIndexForPage(spreadSlots, currentPage)
            val nextSlot = spreadSlots.getOrNull(slotIdx + 1)
            if (nextSlot != null) {
                jumpToPage(nextSlot.primaryPage)
            }
        } else if (currentPage < totalPages) {
            jumpToPage(currentPage + 1)
        }
    }

    fun navigateBackward() {
        if (readerMode == ReaderMode.DOUBLE_PAGE) {
            val slotIdx = spreadSlotIndexForPage(spreadSlots, currentPage)
            val prevSlot = spreadSlots.getOrNull(slotIdx - 1)
            if (prevSlot != null) {
                jumpToPage(prevSlot.primaryPage)
            }
        } else if (currentPage > 1) {
            jumpToPage(currentPage - 1)
        }
    }

    val volumeKeysActive =
        preferences.volumeKeysNavigation && !showSettingsSheet && !showChaptersSheet
    val volumeActiveState = rememberUpdatedState(volumeKeysActive)
    val forwardNavState = rememberUpdatedState(::navigateForward)
    val backwardNavState = rememberUpdatedState(::navigateBackward)

    LaunchedEffect(volumeKeysActive) {
        if (volumeKeysActive) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    DisposableEffect(view, volumeKeysActive) {
        if (!volumeKeysActive) {
            onDispose {}
        } else {
            val listener = ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
                if (!volumeActiveState.value) return@OnUnhandledKeyEventListenerCompat false
                when (event.keyCode) {
                    android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> {
                        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                            forwardNavState.value()
                        }
                        true
                    }
                    android.view.KeyEvent.KEYCODE_VOLUME_UP -> {
                        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                            backwardNavState.value()
                        }
                        true
                    }
                    else -> false
                }
            }
            ViewCompat.addOnUnhandledKeyEventListener(view, listener)
            onDispose {
                ViewCompat.removeOnUnhandledKeyEventListener(view, listener)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable(enabled = volumeKeysActive)
            .onPreviewKeyEvent { keyEvent ->
                if (!volumeActiveState.value) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.VolumeDown -> {
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            forwardNavState.value()
                        }
                        true
                    }
                    Key.VolumeUp -> {
                        if (keyEvent.type == KeyEventType.KeyDown) {
                            backwardNavState.value()
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val viewportWidthPxInt = constraints.maxWidth.coerceAtLeast(1)
        val viewportHeightPxInt = constraints.maxHeight.coerceAtLeast(1)
        val viewportWidthPx = viewportWidthPxInt.toFloat()
        val viewportHeightPx = viewportHeightPxInt.toFloat()
        val viewportHeightDp = with(LocalDensity.current) { viewportHeightPxInt.toDp() }

        val targetDecodeSize = remember(viewportWidthPxInt, viewportHeightPxInt, readerMode, scaleType) {
            computeReaderDecodeSize(
                viewportWidthPx = viewportWidthPxInt,
                viewportHeightPx = viewportHeightPxInt,
                readerMode = readerMode,
                scaleType = scaleType
            )
        }
        val pageAspectRatios = remember(session.mangaId, session.chapterId, session.pages) {
            mutableStateMapOf<ReaderPageSource, Float>()
        }

        // Memory & Disk preloading calibrated to the exact ImageRequest Size used by ReaderPageSheet
        LaunchedEffect(currentPage, session.pages, preferences.preloadPages, targetDecodeSize) {
            if (session.pages.isEmpty()) return@LaunchedEffect
            val aheadCount = preferences.preloadPages.coerceIn(
                ReaderPreferences.MIN_PRELOAD_PAGES,
                ReaderPreferences.MAX_PRELOAD_PAGES
            )
            val prevIdx = (currentPage - 2).takeIf { it in session.pages.indices }
            val currentIdx = (currentPage - 1).takeIf { it in session.pages.indices }
            val aheadIndices = (currentPage until (currentPage + aheadCount).coerceAtMost(session.pages.size))
            val indicesToPreload = buildList {
                currentIdx?.let(::add)
                addAll(aheadIndices)
                prevIdx?.let(::add)
            }
            for (idx in indicesToPreload) {
                val pageSource = session.pages[idx]
                val request = buildReaderPageImageRequest(
                    context = context,
                    pageSource = pageSource,
                    targetSize = targetDecodeSize,
                    onDecodedDimensions = { width, height ->
                        pageAspectRatios[pageSource] = clampReaderAspectRatio(width, height)
                    }
                )
                context.imageLoader.enqueue(request)
            }
        }

        var lastTapUptimeMillis by remember { mutableLongStateOf(0L) }
        var lastTapPosition by remember { mutableStateOf(Offset.Zero) }
        var hudBeforeLastTap by remember { mutableStateOf(isHudVisible) }

        val currentReaderModeState = rememberUpdatedState(readerMode)
        val currentDirectionState = rememberUpdatedState(direction)
        val currentPageState = rememberUpdatedState(currentPage)
        val totalPagesState = rememberUpdatedState(totalPages)
        val zoomScaleState = rememberUpdatedState(zoomScale)
        val isHudVisibleState = rememberUpdatedState(isHudVisible)
        val viewportWidthState = rememberUpdatedState(viewportWidthPx)
        val viewportHeightState = rememberUpdatedState(viewportHeightPx)

        DisposableEffect(session.mangaId, session.chapterId, isLiveSession) {
            onDispose {
                val finalOffset = if (currentReaderModeState.value == ReaderMode.VERTICAL_SCROLL) {
                    verticalListState.firstVisibleItemScrollOffset.coerceAtLeast(0)
                } else {
                    0
                }
                reportProgressIfChanged(currentPageState.value, totalPagesState.value, finalOffset)
            }
        }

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
                                isZoomGestureScrolling = false
                            } else {
                                zoomScale = newScale
                                panOffsetX = (panOffsetX + panChange.x)
                                    .coerceIn(-maxOffsetX, maxOffsetX)
                                if (currentReaderModeState.value == ReaderMode.VERTICAL_SCROLL && !isMultiTouch) {
                                    val unclampedPanY = panOffsetY + panChange.y
                                    val clampedPanY = unclampedPanY.coerceIn(-maxOffsetY, maxOffsetY)
                                    panOffsetY = clampedPanY
                                    val overflowY = unclampedPanY - clampedPanY
                                    if (abs(overflowY) > 0.5f) {
                                        isZoomGestureScrolling = true
                                        verticalListState.dispatchRawDelta(-overflowY / newScale)
                                        hasVerticalScrollStarted = true
                                        currentPage = (verticalListState.firstVisibleItemIndex + 1)
                                            .coerceIn(1, totalPagesState.value)
                                    }
                                } else {
                                    panOffsetY = (panOffsetY + panChange.y)
                                        .coerceIn(-maxOffsetY, maxOffsetY)
                                }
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
                            isZoomGestureScrolling = false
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
                                                val moveForward = activeDirection == ReadingDirection.RIGHT_TO_LEFT
                                                val canMove = if (moveForward) activePage < activeTotal else activePage > 1
                                                if (canMove) {
                                                    if (moveForward) forwardNavState.value() else backwardNavState.value()
                                                } else {
                                                    onToggleHud()
                                                }
                                            }
                                            relativeX > 0.75f -> {
                                                val moveForward = activeDirection != ReadingDirection.RIGHT_TO_LEFT
                                                val canMove = if (moveForward) activePage < activeTotal else activePage > 1
                                                if (canMove) {
                                                    if (moveForward) forwardNavState.value() else backwardNavState.value()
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
            val isGapless = preferences.webtoonGapless
            val horizontalPadding = if (isGapless || scaleType == ReaderScaleType.FIT_WIDTH) 0.dp else 16.dp
            val verticalSpacing = when {
                isGapless -> 0.dp
                scaleType == ReaderScaleType.FIT_WIDTH -> 4.dp
                else -> 12.dp
            }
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
                    top = if (isGapless) 0.dp else 12.dp,
                    bottom = if (isGapless) 0.dp else 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(verticalSpacing)
            ) {
                items(totalPages, key = { it + 1 }) { index ->
                    val pageSource = session.pages.getOrNull(index)
                    ReaderPageSheet(
                        mangaId = session.mangaId,
                        chapterId = session.chapterId,
                        pageNumber = index + 1,
                        totalPages = totalPages,
                        modeLabel = readerMode.displayName,
                        directionLabel = direction.shortLabel,
                        scaleType = scaleType,
                        readerMode = readerMode,
                        viewportHeightDp = viewportHeightDp,
                        targetDecodeSize = targetDecodeSize,
                        gapless = isGapless,
                        surfaceColor = sheetSurfaceColor,
                        contentColor = sheetContentColor,
                        pageSource = pageSource,
                        cachedAspectRatio = pageSource?.let { pageAspectRatios[it] },
                        onAspectRatioResolved = { resolvedRatio ->
                            if (pageSource != null) {
                                pageAspectRatios[pageSource] = resolvedRatio
                            }
                        }
                    )
                }
            }
        } else {
            val horizontalPadding = when {
                readerMode == ReaderMode.SINGLE_PAGE -> 0.dp
                scaleType == ReaderScaleType.FIT_WIDTH -> 0.dp
                else -> 8.dp
            }
            HorizontalPager(
                state = pagerState,
                reverseLayout = direction == ReadingDirection.RIGHT_TO_LEFT,
                userScrollEnabled = zoomScale <= 1.05f,
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 0.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .then(gestureModifier)
                    .then(zoomLayerModifier)
                    .testTag("reader_canvas_tap_area")
            ) { pageIndex ->
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (readerMode == ReaderMode.DOUBLE_PAGE) {
                        val slot = spreadSlots.getOrNull(pageIndex)
                            ?: ReaderSpreadSlot(primaryPage = (pageIndex + 1).coerceIn(1, totalPages))
                        val secondPage = slot.secondaryPage
                        if (secondPage != null) {
                            val leftPage = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                                secondPage
                            } else {
                                slot.primaryPage
                            }
                            val rightPage = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                                slot.primaryPage
                            } else {
                                secondPage
                            }
                            val leftSource = session.pages.getOrNull(leftPage - 1)
                            val rightSource = session.pages.getOrNull(rightPage - 1)
                            Row(
                                modifier = Modifier.fillMaxSize(),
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
                                    readerMode = readerMode,
                                    viewportHeightDp = viewportHeightDp,
                                    targetDecodeSize = targetDecodeSize,
                                    gapless = false,
                                    surfaceColor = sheetSurfaceColor,
                                    contentColor = sheetContentColor,
                                    pageSource = leftSource,
                                    cachedAspectRatio = leftSource?.let { pageAspectRatios[it] },
                                    onAspectRatioResolved = { resolvedRatio ->
                                        if (leftSource != null) {
                                            pageAspectRatios[leftSource] = resolvedRatio
                                        }
                                    },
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
                                    readerMode = readerMode,
                                    viewportHeightDp = viewportHeightDp,
                                    targetDecodeSize = targetDecodeSize,
                                    gapless = false,
                                    surfaceColor = sheetSurfaceColor,
                                    contentColor = sheetContentColor,
                                    pageSource = rightSource,
                                    cachedAspectRatio = rightSource?.let { pageAspectRatios[it] },
                                    onAspectRatioResolved = { resolvedRatio ->
                                        if (rightSource != null) {
                                            pageAspectRatios[rightSource] = resolvedRatio
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            val primarySource = session.pages.getOrNull(slot.primaryPage - 1)
                            ReaderPageSheet(
                                mangaId = session.mangaId,
                                chapterId = session.chapterId,
                                pageNumber = slot.primaryPage,
                                totalPages = totalPages,
                                modeLabel = if (slot.primaryPage == 1) "Cover" else "Spread",
                                directionLabel = direction.shortLabel,
                                scaleType = scaleType,
                                readerMode = readerMode,
                                viewportHeightDp = viewportHeightDp,
                                targetDecodeSize = targetDecodeSize,
                                gapless = false,
                                surfaceColor = sheetSurfaceColor,
                                contentColor = sheetContentColor,
                                pageSource = primarySource,
                                cachedAspectRatio = primarySource?.let { pageAspectRatios[it] },
                                onAspectRatioResolved = { resolvedRatio ->
                                    if (primarySource != null) {
                                        pageAspectRatios[primarySource] = resolvedRatio
                                    }
                                }
                            )
                        }
                    } else {
                        val pageNumber = pageIndex + 1
                        val singleSource = session.pages.getOrNull(pageIndex)
                        ReaderPageSheet(
                            mangaId = session.mangaId,
                            chapterId = session.chapterId,
                            pageNumber = pageNumber,
                            totalPages = totalPages,
                            modeLabel = readerMode.displayName,
                            directionLabel = direction.shortLabel,
                            scaleType = scaleType,
                            readerMode = readerMode,
                            viewportHeightDp = viewportHeightDp,
                            targetDecodeSize = targetDecodeSize,
                            gapless = false,
                            surfaceColor = sheetSurfaceColor,
                            contentColor = sheetContentColor,
                            pageSource = singleSource,
                            cachedAspectRatio = singleSource?.let { pageAspectRatios[it] },
                            onAspectRatioResolved = { resolvedRatio ->
                                if (singleSource != null) {
                                    pageAspectRatios[singleSource] = resolvedRatio
                                }
                            }
                        )
                    }
                }
            }
        }

        // Brightness Dimmer Scrim (rendered above pages, beneath HUD/dialogs, consumes no input)
        if (preferences.screenDimLevel > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Color.Black.copy(
                            alpha = preferences.screenDimLevel.coerceIn(0f, ReaderPreferences.MAX_DIM_LEVEL)
                        )
                    )
                    .testTag("reader_dim_overlay")
            )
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
                                    "${session.chapterNumberLabel} • ${session.chapterTitle}"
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
                            onClick = {
                                val nextDir = if (direction == ReadingDirection.RIGHT_TO_LEFT) {
                                    ReadingDirection.LEFT_TO_RIGHT
                                } else {
                                    ReadingDirection.RIGHT_TO_LEFT
                                }
                                onUpdatePreferences { it.copy(readingDirection = nextDir) }
                            },
                            label = { Text(text = direction.shortLabel) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.SwapHoriz,
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier
                                .padding(end = 2.dp)
                                .testTag("reader_direction_button")
                        )

                        IconButton(
                            onClick = { showChaptersSheet = true },
                            modifier = Modifier.testTag("reader_chapters_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.List,
                                contentDescription = "Chapter list",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        IconButton(
                            onClick = { showSettingsSheet = true },
                            modifier = Modifier.testTag("reader_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Reader settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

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
                        val isWebtoonPreset =
                            readerMode == ReaderMode.VERTICAL_SCROLL && preferences.webtoonGapless
                        FilterChip(
                            selected = isWebtoonPreset,
                            onClick = {
                                onUpdatePreferences {
                                    it.copy(
                                        defaultMode = ReaderMode.VERTICAL_SCROLL,
                                        webtoonGapless = true,
                                        scaleType = ReaderScaleType.FIT_WIDTH
                                    )
                                }
                            },
                            label = { Text(text = "Webtoon") },
                            modifier = Modifier.testTag("reader_mode_chip_webtoon")
                        )

                        ReaderMode.entries.forEach { mode ->
                            val isSelected = if (mode == ReaderMode.VERTICAL_SCROLL) {
                                readerMode == ReaderMode.VERTICAL_SCROLL && !preferences.webtoonGapless
                            } else {
                                readerMode == mode
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    onUpdatePreferences {
                                        if (mode == ReaderMode.VERTICAL_SCROLL) {
                                            it.copy(defaultMode = mode, webtoonGapless = false)
                                        } else {
                                            it.copy(defaultMode = mode)
                                        }
                                    }
                                },
                                label = { Text(text = mode.displayName) },
                                modifier = Modifier.testTag(
                                    "reader_mode_chip_${mode.name.lowercase()}"
                                )
                            )
                        }

                        FilterChip(
                            selected = scaleType == ReaderScaleType.FIT_WIDTH,
                            onClick = {
                                val nextScale = if (scaleType == ReaderScaleType.FIT_SCREEN) {
                                    ReaderScaleType.FIT_WIDTH
                                } else {
                                    ReaderScaleType.FIT_SCREEN
                                }
                                onUpdatePreferences { it.copy(scaleType = nextScale) }
                            },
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
                            onClick = { navigateBackward() },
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
                            onClick = { navigateForward() },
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
                                    onClick = {
                                        onUpdatePreferences { it.copy(background = option) }
                                    },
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

        if (showSettingsSheet) {
            ReaderSettingsBottomSheet(
                preferences = preferences,
                onDismiss = { showSettingsSheet = false },
                onUpdatePreferences = onUpdatePreferences
            )
        }

        if (showChaptersSheet) {
            ReaderChapterListBottomSheet(
                session = session,
                onDismiss = { showChaptersSheet = false },
                onSelectChapter = { targetId ->
                    showChaptersSheet = false
                    if (targetId != session.chapterId) {
                        onNavigateToChapter?.invoke(targetId)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ReaderSettingsBottomSheet(
    preferences: ReaderPreferences,
    onDismiss: () -> Unit,
    onUpdatePreferences: ((ReaderPreferences) -> ReaderPreferences) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("reader_settings_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Reader Settings",
                style = MaterialTheme.typography.titleLarge
            )

            Text(text = "Reading Mode", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val isWebtoonSheetPreset =
                    preferences.defaultMode == ReaderMode.VERTICAL_SCROLL && preferences.webtoonGapless
                FilterChip(
                    selected = isWebtoonSheetPreset,
                    onClick = {
                        onUpdatePreferences {
                            it.copy(
                                defaultMode = ReaderMode.VERTICAL_SCROLL,
                                webtoonGapless = true,
                                scaleType = ReaderScaleType.FIT_WIDTH
                            )
                        }
                    },
                    label = { Text(text = "Webtoon") },
                    modifier = Modifier.testTag("reader_sheet_mode_webtoon")
                )
                ReaderMode.entries.forEach { mode ->
                    val isSelected = if (mode == ReaderMode.VERTICAL_SCROLL) {
                        preferences.defaultMode == ReaderMode.VERTICAL_SCROLL && !preferences.webtoonGapless
                    } else {
                        preferences.defaultMode == mode
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onUpdatePreferences {
                                if (mode == ReaderMode.VERTICAL_SCROLL) {
                                    it.copy(defaultMode = mode, webtoonGapless = false)
                                } else {
                                    it.copy(defaultMode = mode)
                                }
                            }
                        },
                        label = { Text(text = mode.displayName) },
                        modifier = Modifier.testTag("reader_sheet_mode_${mode.name.lowercase()}")
                    )
                }
            }

            Text(text = "Reading Direction", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingDirection.entries.forEach { dir ->
                    FilterChip(
                        selected = preferences.readingDirection == dir,
                        onClick = { onUpdatePreferences { it.copy(readingDirection = dir) } },
                        label = { Text(text = dir.displayName) },
                        modifier = Modifier.testTag("reader_sheet_dir_${dir.shortLabel.lowercase()}")
                    )
                }
            }

            Text(text = "Image Scaling", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ReaderScaleType.entries.forEach { scale ->
                    FilterChip(
                        selected = preferences.scaleType == scale,
                        onClick = { onUpdatePreferences { it.copy(scaleType = scale) } },
                        label = { Text(text = scale.displayName) },
                        modifier = Modifier.testTag("reader_sheet_scale_${scale.name.lowercase()}")
                    )
                }
            }

            Text(text = "Canvas Background", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ReaderBackground.entries.forEach { bg ->
                    FilterChip(
                        selected = preferences.background == bg,
                        onClick = { onUpdatePreferences { it.copy(background = bg) } },
                        label = { Text(text = bg.displayName) },
                        modifier = Modifier.testTag("reader_sheet_bg_${bg.name.lowercase()}")
                    )
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val dimPercent = (preferences.screenDimLevel * 100).roundToInt()
                Text(
                    text = "Brightness Dimmer: $dimPercent%",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("reader_sheet_dim_label")
                )
                Slider(
                    value = preferences.screenDimLevel,
                    onValueChange = { value ->
                        onUpdatePreferences { it.copy(screenDimLevel = value) }
                    },
                    valueRange = 0f..ReaderPreferences.MAX_DIM_LEVEL,
                    modifier = Modifier.testTag("reader_sheet_dim_slider")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Preload upcoming pages: ${preferences.preloadPages}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("reader_sheet_preload_label")
                    )
                    Text(
                        text = "Range 1–4 ahead (+1 previous)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = {
                            onUpdatePreferences { it.copy(preloadPages = it.preloadPages - 1) }
                        },
                        enabled = preferences.preloadPages > ReaderPreferences.MIN_PRELOAD_PAGES,
                        modifier = Modifier.testTag("reader_sheet_preload_decrease")
                    ) { Text(text = "−") }
                    OutlinedButton(
                        onClick = {
                            onUpdatePreferences { it.copy(preloadPages = it.preloadPages + 1) }
                        },
                        enabled = preferences.preloadPages < ReaderPreferences.MAX_PRELOAD_PAGES,
                        modifier = Modifier.testTag("reader_sheet_preload_increase")
                    ) { Text(text = "+") }
                }
            }

            ReaderSheetToggleRow(
                title = "Keep screen on",
                checked = preferences.keepScreenOn,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(keepScreenOn = checked) }
                },
                testTag = "reader_sheet_keep_screen_on_switch"
            )

            ReaderSheetToggleRow(
                title = "Start in fullscreen",
                checked = preferences.fullscreenByDefault,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(fullscreenByDefault = checked) }
                },
                testTag = "reader_sheet_fullscreen_default_switch"
            )

            ReaderSheetToggleRow(
                title = "Volume keys turn pages",
                checked = preferences.volumeKeysNavigation,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(volumeKeysNavigation = checked) }
                },
                testTag = "reader_sheet_volume_keys_switch"
            )

            ReaderSheetToggleRow(
                title = "Seamless webtoon (gapless vertical)",
                checked = preferences.webtoonGapless,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(webtoonGapless = checked) }
                },
                testTag = "reader_sheet_webtoon_gapless_switch"
            )

            ReaderSheetToggleRow(
                title = "Single cover in double-page mode",
                checked = preferences.doublePageCoverOffset,
                onCheckedChange = { checked ->
                    onUpdatePreferences { it.copy(doublePageCoverOffset = checked) }
                },
                testTag = "reader_sheet_double_cover_switch"
            )
        }
    }
}

@Composable
private fun ReaderSheetToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderChapterListBottomSheet(
    session: ReaderSessionModel,
    onDismiss: () -> Unit,
    onSelectChapter: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val chapters = remember(session.chapters, session.chapterId, session.chapterTitle) {
        if (session.chapters.isNotEmpty()) {
            session.chapters
        } else {
            listOf(
                ReaderChapterSummary(
                    id = session.chapterId,
                    chapterNumberLabel = session.chapterNumberLabel.ifBlank { "Ch. ${session.chapterId}" },
                    title = session.chapterTitle,
                    currentPage = session.initialPage,
                    totalPages = session.totalPages,
                    isCurrent = true
                )
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("reader_chapter_list_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${session.mangaTitle} • Chapters (${chapters.size})",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(chapters, key = { it.id }) { chapter ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChapter(chapter.id) }
                            .testTag("reader_chapter_item_${chapter.id}"),
                        colors = CardDefaults.cardColors(
                            containerColor = if (chapter.isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${chapter.chapterNumberLabel} • ${chapter.title}",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (chapter.isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val progressText = if (chapter.currentPage > 0) {
                                    "Page ${chapter.currentPage} / ${chapter.totalPages}"
                                } else {
                                    "${chapter.totalPages} pages"
                                }
                                Text(
                                    text = progressText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (chapter.isDownloadedOffline) {
                                    Icon(
                                        imageVector = Icons.Outlined.DownloadDone,
                                        contentDescription = "Offline",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (chapter.isCurrent) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Current chapter",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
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

internal const val MAX_WEBTOON_DECODE_HEIGHT_PX: Int = 4096
internal const val MAX_ORIGINAL_DECODE_WIDTH_PX: Int = 2048
internal const val MIN_WEBTOON_ASPECT_RATIO: Float = 0.02f
internal const val MAX_WEBTOON_ASPECT_RATIO: Float = 10f

internal fun clampReaderAspectRatio(width: Float, height: Float): Float {
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) {
        return 0.70f
    }
    return (width / height).coerceIn(MIN_WEBTOON_ASPECT_RATIO, MAX_WEBTOON_ASPECT_RATIO)
}

internal fun computeReaderDecodeSize(
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    readerMode: ReaderMode,
    scaleType: ReaderScaleType
): Size {
    val decodeWidthPx = viewportWidthPx.coerceIn(720, 1440)
    val decodeHeightPx = viewportHeightPx.coerceIn(1080, 2400)
    return when {
        scaleType == ReaderScaleType.ORIGINAL -> Size(
            width = Dimension(MAX_ORIGINAL_DECODE_WIDTH_PX),
            height = Dimension(MAX_WEBTOON_DECODE_HEIGHT_PX)
        )
        readerMode == ReaderMode.VERTICAL_SCROLL || scaleType == ReaderScaleType.FIT_WIDTH -> Size(
            width = Dimension(decodeWidthPx),
            height = Dimension(MAX_WEBTOON_DECODE_HEIGHT_PX)
        )
        else -> Size(decodeWidthPx, decodeHeightPx)
    }
}

internal fun buildReaderPageImageRequest(
    context: Context,
    pageSource: ReaderPageSource,
    targetSize: Size,
    retryAttempt: Int = 0,
    onDecodedDimensions: ((width: Float, height: Float) -> Unit)? = null
): ImageRequest {
    val builder = ImageRequest.Builder(context)
        .data(pageSource)
        .size(targetSize)
        .precision(Precision.INEXACT)
        .allowHardware(false)
    if (onDecodedDimensions != null) {
        builder.listener(
            onSuccess = { _, result ->
                val width = result.drawable.intrinsicWidth.toFloat()
                val height = result.drawable.intrinsicHeight.toFloat()
                if (width > 0f && height > 0f) {
                    onDecodedDimensions(width, height)
                }
            }
        )
    }
    if (retryAttempt > 0) {
        builder.setParameter("retry_attempt", retryAttempt, memoryCacheKey = null)
    }
    return builder.build()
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
    readerMode: ReaderMode,
    viewportHeightDp: Dp,
    targetDecodeSize: Size,
    gapless: Boolean,
    surfaceColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    pageSource: ReaderPageSource? = null,
    cachedAspectRatio: Float? = null,
    onAspectRatioResolved: ((Float) -> Unit)? = null
) {
    val isSeamless = gapless && readerMode == ReaderMode.VERTICAL_SCROLL && pageSource != null
    val isFramelessPaged = readerMode != ReaderMode.VERTICAL_SCROLL && pageSource != null
    val effectiveContentScale = when {
        isSeamless -> ContentScale.FillWidth
        readerMode == ReaderMode.VERTICAL_SCROLL && scaleType == ReaderScaleType.ORIGINAL ->
            ContentScale.FillWidth
        readerMode != ReaderMode.VERTICAL_SCROLL && scaleType == ReaderScaleType.FIT_WIDTH ->
            ContentScale.Fit
        scaleType == ReaderScaleType.FIT_SCREEN -> ContentScale.Fit
        scaleType == ReaderScaleType.FIT_WIDTH -> ContentScale.FillWidth
        scaleType == ReaderScaleType.FIT_HEIGHT -> ContentScale.FillHeight
        else -> ContentScale.None
    }

    var naturalAspectRatio by remember(pageSource) {
        mutableFloatStateOf(cachedAspectRatio ?: 0.70f)
    }
    LaunchedEffect(cachedAspectRatio) {
        if (cachedAspectRatio != null && abs(naturalAspectRatio - cachedAspectRatio) > 0.001f) {
            naturalAspectRatio = cachedAspectRatio
        }
    }

    val updateAspectRatioFromDimensions: (Float, Float) -> Unit = { width, height ->
        if (width.isFinite() && height.isFinite() && width > 0f && height > 0f) {
            val resolvedRatio = clampReaderAspectRatio(width, height)
            if (abs(naturalAspectRatio - resolvedRatio) > 0.001f) {
                naturalAspectRatio = resolvedRatio
            }
            onAspectRatioResolved?.invoke(resolvedRatio)
        }
    }

    val cardModifier = when {
        pageSource == null -> modifier
            .fillMaxWidth()
            .aspectRatio(0.70f)
        isSeamless -> modifier
            .fillMaxWidth()
            .aspectRatio(naturalAspectRatio)
        readerMode == ReaderMode.VERTICAL_SCROLL && scaleType == ReaderScaleType.FIT_HEIGHT -> modifier
            .fillMaxWidth()
            .height((viewportHeightDp - 16.dp).coerceAtLeast(240.dp))
        readerMode == ReaderMode.VERTICAL_SCROLL -> modifier
            .fillMaxWidth()
            .aspectRatio(naturalAspectRatio)
        else -> modifier.fillMaxSize()
    }

    val renderPageImageBody: @Composable () -> Unit = {
        if (pageSource != null) {
            var retryAttempt by remember(pageSource) { mutableIntStateOf(0) }
            val context = LocalContext.current
            val imageRequest = remember(pageSource, targetDecodeSize, retryAttempt, context) {
                buildReaderPageImageRequest(
                    context = context,
                    pageSource = pageSource,
                    targetSize = targetDecodeSize,
                    retryAttempt = retryAttempt,
                    onDecodedDimensions = updateAspectRatioFromDimensions
                )
            }

            val isPagedFitWidth =
                readerMode != ReaderMode.VERTICAL_SCROLL && scaleType == ReaderScaleType.FIT_WIDTH

            val renderImageBox: @Composable (Modifier) -> Unit = { imageContainerModifier ->
                Box(
                    modifier = imageContainerModifier,
                    contentAlignment = Alignment.Center
                ) {
                    SubcomposeAsyncImage(
                        model = imageRequest,
                        contentDescription = "Page $pageNumber of $totalPages",
                        contentScale = effectiveContentScale,
                        onState = { state ->
                            if (state is AsyncImagePainter.State.Success) {
                                val intrinsic = state.painter.intrinsicSize
                                updateAspectRatioFromDimensions(intrinsic.width, intrinsic.height)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val currentPainterState = painter.state
                        LaunchedEffect(currentPainterState) {
                            if (currentPainterState is AsyncImagePainter.State.Success) {
                                val intrinsic = currentPainterState.painter.intrinsicSize
                                updateAspectRatioFromDimensions(intrinsic.width, intrinsic.height)
                            }
                        }
                        when (currentPainterState) {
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
            }

            if (isPagedFitWidth) {
                val pageScrollState = rememberScrollState()
                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val expectedHeight = maxWidth / naturalAspectRatio.coerceAtLeast(MIN_WEBTOON_ASPECT_RATIO)
                    val needsVerticalScroll = expectedHeight > maxHeight + 1.dp
                    LaunchedEffect(needsVerticalScroll, pageSource) {
                        if (!needsVerticalScroll && pageScrollState.value != 0) {
                            pageScrollState.scrollTo(0)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (needsVerticalScroll) {
                                    Modifier.verticalScroll(pageScrollState)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = if (needsVerticalScroll) Alignment.TopCenter else Alignment.Center
                    ) {
                        renderImageBox(
                            if (needsVerticalScroll) {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(naturalAspectRatio)
                                    .testTag("reader_rendered_page_$pageNumber")
                            } else {
                                Modifier
                                    .fillMaxSize()
                                    .testTag("reader_rendered_page_$pageNumber")
                            }
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    renderImageBox(
                        Modifier
                            .fillMaxSize()
                            .testTag("reader_rendered_page_$pageNumber")
                    )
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

    when {
        isSeamless -> {
            Box(
                modifier = cardModifier.testTag("reader_seamless_page_$pageNumber"),
                contentAlignment = Alignment.Center
            ) {
                renderPageImageBody()
            }
        }
        isFramelessPaged -> {
            Box(
                modifier = cardModifier,
                contentAlignment = Alignment.Center
            ) {
                renderPageImageBody()
            }
        }
        else -> {
            Card(
                modifier = cardModifier,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, contentColor.copy(alpha = 0.14f)),
                colors = CardDefaults.cardColors(containerColor = surfaceColor)
            ) {
                renderPageImageBody()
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
