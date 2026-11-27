package com.mangaflow.app.presentation.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * ViewModel resolving chapter reader sessions (including streaming local page descriptors)
 * from Room and persisting reading progress.
 */
class ReaderViewModel(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val readingProgressRepository: ReadingProgressRepository,
    private val chapterPageLoader: LocalChapterPageLoader? = null
) : ViewModel() {

    fun observeSession(mangaId: Long, chapterId: Long): Flow<UiLoadState<ReaderSessionModel>?> =
        combine(
            mangaRepository.observeMangaById(mangaId),
            chapterRepository.observeChaptersForManga(mangaId),
            readingProgressRepository.observeProgressForChapter(chapterId)
        ) { manga, chapters, progress ->
            val chapter = chapters.firstOrNull { it.id == chapterId }
            if (manga != null && chapter != null) {
                val pagesResult = if (chapterPageLoader != null && chapter.sourceUri.isNotBlank()) {
                    chapterPageLoader.loadPages(chapter)
                } else {
                    AppResult.Success(emptyList())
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
                        UiLoadState.Success(
                            ReaderSessionModel(
                                mangaId = manga.id,
                                chapterId = chapter.id,
                                mangaTitle = manga.title,
                                chapterTitle = chapter.title,
                                totalPages = totalPages,
                                initialPage = savedPage.coerceIn(1, totalPages),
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
        viewModelScope.launch {
            if (chapterRepository.getChapterById(chapterId) != null) {
                readingProgressRepository.recordProgress(
                    mangaId = mangaId,
                    chapterId = chapterId,
                    currentPage = currentPage,
                    totalPages = totalPages,
                    scrollOffset = scrollOffset
                )
            }
        }
    }
}
