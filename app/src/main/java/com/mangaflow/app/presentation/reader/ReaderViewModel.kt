package com.mangaflow.app.presentation.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.DownloadRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * ViewModel resolving chapter reader sessions (prioritizing completed offline downloads,
 * O(1) random-access CBZ page descriptors, and authorized remote source pages) from Room and
 * persisting reading progress.
 */
class ReaderViewModel(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val readingProgressRepository: ReadingProgressRepository,
    private val chapterPageLoader: LocalChapterPageLoader? = null,
    private val sourceEngine: MangaSourceEngine? = null,
    private val downloadRepository: DownloadRepository? = null,
    private val dispatchers: DispatcherProvider? = null
) : ViewModel() {

    private val promotedMangaIds = ConcurrentHashMap.newKeySet<Long>()
    private val latestRequestedProgressByChapter = ConcurrentHashMap<Long, SavedProgressSnapshot>()
    private val lastPersistedProgressByChapter = ConcurrentHashMap<Long, SavedProgressSnapshot>()
    private val resolvedPagesCache = ConcurrentHashMap<PageCacheKey, List<ReaderPageSource>>()
    private val progressWriteMutex = kotlinx.coroutines.sync.Mutex()

    fun observeSession(mangaId: Long, chapterId: Long): Flow<UiLoadState<ReaderSessionModel>?> {
        val downloadsFlow = downloadRepository?.observeDownloadsForManga(mangaId) ?: flowOf(emptyList())
        var lockedInitialPage: Int? = null
        var lockedInitialScrollOffset: Int? = null
        return combine(
            mangaRepository.observeMangaById(mangaId),
            chapterRepository.observeChaptersForManga(mangaId),
            readingProgressRepository.observeProgressForChapter(chapterId),
            downloadsFlow
        ) { manga, chapters, progress, downloads ->
            val currentIndex = chapters.indexOfFirst { it.id == chapterId }
            val chapter = if (currentIndex >= 0) chapters[currentIndex] else null
            if (manga != null && chapter != null) {
                val completedDownloadIds = downloads
                    .filter { it.status == DownloadStatus.COMPLETED }
                    .map { it.chapterId }
                    .toSet()
                val isOfflineCompleted = chapter.id in completedDownloadIds
                val cacheKey = PageCacheKey(
                    chapterId = chapter.id,
                    sourceUri = chapter.sourceUri,
                    offlineCompleted = isOfflineCompleted
                )

                val cachedPages = resolvedPagesCache[cacheKey]
                val pagesResult = if (cachedPages != null) {
                    AppResult.Success(cachedPages)
                } else {
                    val offlinePages = chapterPageLoader?.resolveCompletedOfflinePages(chapter.id)
                        ?: resolveOfflinePagesViaRepository(chapter.id)
                    val activeSourceEngine = sourceEngine
                    val loaded = when {
                        offlinePages != null -> AppResult.Success(offlinePages)
                        chapter.sourceFormat == ChapterSourceFormat.REMOTE && activeSourceEngine != null -> {
                            val key = chapter.sourceChapterKey.ifBlank { chapter.sourceUri }
                            val config = runCatching { activeSourceEngine.getConfiguration(manga.sourceId) }.getOrNull()
                            val allowLocalHttp = config?.allowLocalCleartextHttp ?: false
                            when (val remotePages = activeSourceEngine.getChapterPages(manga.sourceId, key)) {
                                is AppResult.Error -> remotePages
                                is AppResult.Success -> {
                                    val validatedPages = mutableListOf<ReaderPageSource>()
                                    var validationFailure: AppResult.Error? = null
                                    for (page in remotePages.data.sortedBy { it.index }) {
                                        when (
                                            val check = com.mangaflow.app.core.security.UrlSecurityPolicy.validateRemoteAssetUrl(
                                                rawUrl = page.imageUrlOrUri,
                                                allowLocalCleartextHttp = allowLocalHttp
                                            )
                                        ) {
                                            is AppResult.Error -> {
                                                validationFailure = AppResult.Error(
                                                    "Blocked unsafe page URL from '${manga.sourceId}': ${check.message}"
                                                )
                                                break
                                            }
                                            is AppResult.Success -> {
                                                validatedPages += ReaderPageSource.DirectUri(check.data.toExternalForm())
                                            }
                                        }
                                    }
                                    validationFailure ?: AppResult.Success(validatedPages)
                                }
                            }
                        }
                        chapterPageLoader != null &&
                            (chapter.sourceUri.isNotBlank() || chapter.sourceFormat == ChapterSourceFormat.REMOTE) -> {
                            chapterPageLoader.loadPages(chapter = chapter, sourceId = manga.sourceId)
                        }
                        else -> AppResult.Success(emptyList())
                    }
                    if (loaded is AppResult.Success) {
                        resolvedPagesCache[cacheKey] = loaded.data
                    }
                    loaded
                }

                when (pagesResult) {
                    is AppResult.Error -> UiLoadState.Error(pagesResult.message)
                    is AppResult.Success -> {
                        val resolvedPages = pagesResult.data
                        val totalPages = resolvedPages.size
                            .takeIf { it > 0 }
                            ?: chapter.totalPages.takeIf { it > 0 }
                            ?: 1
                        val resolvedSavedPage = (progress?.currentPage?.takeIf { it > 0 } ?: 1)
                            .coerceIn(1, totalPages)
                        val resolvedScrollOffset = progress?.scrollOffset?.coerceAtLeast(0) ?: 0
                        val sessionInitialPage = lockedInitialPage
                            ?: resolvedSavedPage.also { lockedInitialPage = it }
                        val sessionInitialOffset = lockedInitialScrollOffset
                            ?: resolvedScrollOffset.also { lockedInitialScrollOffset = it }
                        val previousChapterId = if (currentIndex > 0) {
                            chapters[currentIndex - 1].id
                        } else {
                            null
                        }
                        val nextChapterId = if (currentIndex in 0 until chapters.lastIndex) {
                            chapters[currentIndex + 1].id
                        } else {
                            null
                        }
                        val chapterSummaries = chapters.map { item ->
                            ReaderChapterSummary(
                                id = item.id,
                                chapterNumberLabel = "Ch. ${item.chapterNumber}",
                                title = item.title,
                                currentPage = item.currentPage,
                                totalPages = item.totalPages.coerceAtLeast(1),
                                isCurrent = item.id == chapter.id,
                                isDownloadedOffline = item.id in completedDownloadIds
                            )
                        }
                        UiLoadState.Success(
                            ReaderSessionModel(
                                mangaId = manga.id,
                                chapterId = chapter.id,
                                mangaTitle = manga.title,
                                chapterTitle = chapter.title,
                                totalPages = totalPages,
                                initialPage = sessionInitialPage.coerceIn(1, totalPages),
                                initialScrollOffset = sessionInitialOffset,
                                previousChapterId = previousChapterId,
                                nextChapterId = nextChapterId,
                                chapterNumberLabel = "Ch. ${chapter.chapterNumber}",
                                pages = resolvedPages,
                                chapters = chapterSummaries
                            )
                        ) as UiLoadState<ReaderSessionModel>
                    }
                }
            } else {
                null
            }
        }
            .distinctUntilChanged()
            .catch { error ->
                emit(UiLoadState.Error(error.message ?: "Unable to open chapter"))
            }
    }

    fun recordPageProgress(
        mangaId: Long,
        chapterId: Long,
        currentPage: Int,
        totalPages: Int,
        scrollOffset: Int = 0
    ) {
        val normalizedPage = currentPage.coerceAtLeast(1)
        val normalizedTotal = totalPages.coerceAtLeast(1)
        val normalizedOffset = scrollOffset.coerceAtLeast(0)
        val snapshot = SavedProgressSnapshot(
            mangaId = mangaId,
            page = normalizedPage,
            totalPages = normalizedTotal,
            scrollOffset = normalizedOffset
        )
        if (latestRequestedProgressByChapter[chapterId] == snapshot &&
            lastPersistedProgressByChapter[chapterId] == snapshot
        ) {
            return
        }
        latestRequestedProgressByChapter[chapterId] = snapshot

        viewModelScope.launch(dispatchers?.io ?: EmptyCoroutineContext) {
            progressWriteMutex.lock()
            try {
                val target = latestRequestedProgressByChapter[chapterId] ?: return@launch
                if (lastPersistedProgressByChapter[chapterId] == target) {
                    return@launch
                }
                if (chapterRepository.getChapterById(chapterId) != null) {
                    readingProgressRepository.recordProgress(
                        mangaId = target.mangaId,
                        chapterId = chapterId,
                        currentPage = target.page,
                        totalPages = target.totalPages,
                        scrollOffset = target.scrollOffset
                    )
                    lastPersistedProgressByChapter[chapterId] = target
                    if (promotedMangaIds.add(target.mangaId)) {
                        val manga = mangaRepository.getMangaById(target.mangaId)
                        if (manga != null && manga.status == ReadingStatus.PLAN_TO_READ) {
                            mangaRepository.updateReadingStatus(
                                mangaId = target.mangaId,
                                status = ReadingStatus.READING
                            )
                        }
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                // Database/container torn down concurrently on reader exit; ignore cleanly.
            } finally {
                progressWriteMutex.unlock()
            }
        }
    }

    private suspend fun resolveOfflinePagesViaRepository(chapterId: Long): List<ReaderPageSource>? {
        val downloadRepo = downloadRepository ?: return null
        val download = downloadRepo.getDownloadForChapter(chapterId) ?: return null
        if (download.status != DownloadStatus.COMPLETED) return null
        val uriStr = download.destinationUri?.takeIf { it.isNotBlank() } ?: return null
        val dir = com.mangaflow.app.data.download.DefaultOfflineDownloadManager.uriToFile(uriStr)
            ?: return null
        val pageFiles = com.mangaflow.app.data.download.DefaultOfflineDownloadManager.listValidPageFiles(dir)
        if (pageFiles.isEmpty()) return null
        return pageFiles.map { file ->
            ReaderPageSource.DirectUri(android.net.Uri.fromFile(file).toString())
        }
    }

    private data class SavedProgressSnapshot(
        val mangaId: Long,
        val page: Int,
        val totalPages: Int,
        val scrollOffset: Int
    )

    private data class PageCacheKey(
        val chapterId: Long,
        val sourceUri: String,
        val offlineCompleted: Boolean
    )
}
