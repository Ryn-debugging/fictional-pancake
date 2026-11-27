package com.mangaflow.app.presentation.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.domain.model.ChapterSourceFormat
import com.mangaflow.app.domain.model.ReaderPageSource
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.source.MangaSourceEngine
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * ViewModel resolving chapter reader sessions (including streaming local page descriptors
 * and authorized remote source pages) from Room and persisting reading progress.
 */
class ReaderViewModel(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val readingProgressRepository: ReadingProgressRepository,
    private val chapterPageLoader: LocalChapterPageLoader? = null,
    private val sourceEngine: MangaSourceEngine? = null
) : ViewModel() {

    private val promotedMangaIds = ConcurrentHashMap.newKeySet<Long>()
    private val lastSavedProgressByChapter = ConcurrentHashMap<Long, SavedProgressSnapshot>()

    fun observeSession(mangaId: Long, chapterId: Long): Flow<UiLoadState<ReaderSessionModel>?> =
        combine(
            mangaRepository.observeMangaById(mangaId),
            chapterRepository.observeChaptersForManga(mangaId),
            readingProgressRepository.observeProgressForChapter(chapterId)
        ) { manga, chapters, progress ->
            val currentIndex = chapters.indexOfFirst { it.id == chapterId }
            val chapter = if (currentIndex >= 0) chapters[currentIndex] else null
            if (manga != null && chapter != null) {
                val pagesResult = when {
                    chapter.sourceFormat == ChapterSourceFormat.REMOTE && sourceEngine != null -> {
                        val key = chapter.sourceChapterKey.ifBlank { chapter.sourceUri }
                        when (val remotePages = sourceEngine.getChapterPages(manga.sourceId, key)) {
                            is AppResult.Error -> remotePages
                            is AppResult.Success -> AppResult.Success(
                                remotePages.data
                                    .sortedBy { it.index }
                                    .map { ReaderPageSource.DirectUri(it.imageUrlOrUri) }
                            )
                        }
                    }
                    chapterPageLoader != null &&
                        (chapter.sourceUri.isNotBlank() || chapter.sourceFormat == ChapterSourceFormat.REMOTE) -> {
                        chapterPageLoader.loadPages(chapter = chapter, sourceId = manga.sourceId)
                    }
                    else -> AppResult.Success(emptyList())
                }

                when (pagesResult) {
                    is AppResult.Error -> UiLoadState.Error(pagesResult.message)
                    is AppResult.Success -> {
                        val resolvedPages = pagesResult.data
                        val totalPages = resolvedPages.size
                            .takeIf { it > 0 }
                            ?: chapter.totalPages.takeIf { it > 0 }
                            ?: 1
                        val savedPage = progress?.currentPage?.takeIf { it > 0 } ?: 1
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
                        UiLoadState.Success(
                            ReaderSessionModel(
                                mangaId = manga.id,
                                chapterId = chapter.id,
                                mangaTitle = manga.title,
                                chapterTitle = chapter.title,
                                totalPages = totalPages,
                                initialPage = savedPage.coerceIn(1, totalPages),
                                initialScrollOffset = progress?.scrollOffset?.coerceAtLeast(0) ?: 0,
                                previousChapterId = previousChapterId,
                                nextChapterId = nextChapterId,
                                chapterNumberLabel = "Ch. ${chapter.chapterNumber}",
                                pages = resolvedPages
                            )
                        ) as UiLoadState<ReaderSessionModel>
                    }
                }
            } else {
                null
            }
        }.catch { error ->
            emit(UiLoadState.Error(error.message ?: "Unable to open chapter"))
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
            page = normalizedPage,
            totalPages = normalizedTotal,
            scrollOffset = normalizedOffset
        )
        if (lastSavedProgressByChapter[chapterId] == snapshot) {
            return
        }
        lastSavedProgressByChapter[chapterId] = snapshot

        viewModelScope.launch {
            if (chapterRepository.getChapterById(chapterId) != null) {
                readingProgressRepository.recordProgress(
                    mangaId = mangaId,
                    chapterId = chapterId,
                    currentPage = normalizedPage,
                    totalPages = normalizedTotal,
                    scrollOffset = normalizedOffset
                )
                if (promotedMangaIds.add(mangaId)) {
                    val manga = mangaRepository.getMangaById(mangaId)
                    if (manga != null && manga.status == ReadingStatus.PLAN_TO_READ) {
                        mangaRepository.updateReadingStatus(
                            mangaId = mangaId,
                            status = ReadingStatus.READING
                        )
                    }
                }
            }
        }
    }

    private data class SavedProgressSnapshot(
        val page: Int,
        val totalPages: Int,
        val scrollOffset: Int
    )
}
