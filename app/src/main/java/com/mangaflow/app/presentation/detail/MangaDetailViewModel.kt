package com.mangaflow.app.presentation.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * ViewModel providing reactive manga metadata & chapter list observation plus persistent
 * Favorite, [ReadingStatus], library membership, category assignment, and offline chapter
 * download mutations.
 */
class MangaDetailViewModel(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository,
    private val categoryRepository: CategoryRepository? = null,
    private val offlineDownloadManager: OfflineDownloadManager? = null
) : ViewModel() {

    fun observeDetail(mangaId: Long): Flow<UiLoadState<MangaDetailUiModel>?> {
        val allCategoriesFlow = (categoryRepository?.observeCategories() ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }
        val assignedCategoriesFlow = (categoryRepository?.observeCategoriesForManga(mangaId) ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }
        val downloadsFlow = (offlineDownloadManager?.observeDownloadsForManga(mangaId) ?: flowOf(emptyList()))
            .catch { emit(emptyList()) }

        return combine(
            mangaRepository.observeMangaById(mangaId),
            chapterRepository.observeChaptersForManga(mangaId),
            allCategoriesFlow,
            assignedCategoriesFlow,
            downloadsFlow
        ) { manga, chapters, allCategories, assignedCategories, downloads ->
            manga?.let {
                UiLoadState.Success(
                    MangaDetailUiModel(
                        manga = it,
                        chapters = chapters,
                        availableCategories = allCategories,
                        assignedCategoryIds = assignedCategories.map { cat -> cat.id }.toSet(),
                        chapterDownloads = downloads.associateBy { dl -> dl.chapterId }
                    )
                ) as UiLoadState<MangaDetailUiModel>
            }
        }.catch { error ->
            emit(UiLoadState.Error(error.message ?: "Unable to load manga details"))
        }
    }

    fun setFavorite(mangaId: Long, isFavorite: Boolean) {
        viewModelScope.launch {
            mangaRepository.setFavorite(mangaId = mangaId, isFavorite = isFavorite)
        }
    }

    fun setInLibrary(mangaId: Long, inLibrary: Boolean) {
        viewModelScope.launch {
            mangaRepository.setInLibrary(mangaId = mangaId, inLibrary = inLibrary)
        }
    }

    fun updateReadingStatus(mangaId: Long, status: ReadingStatus) {
        viewModelScope.launch {
            mangaRepository.updateReadingStatus(mangaId = mangaId, status = status)
        }
    }

    fun setCategoriesForManga(mangaId: Long, categoryIds: Set<Long>) {
        val repo = categoryRepository ?: return
        viewModelScope.launch {
            repo.setCategoriesForManga(mangaId = mangaId, categoryIds = categoryIds)
        }
    }

    fun createAndAssignCategory(mangaId: Long, name: String, currentCategoryIds: Set<Long>) {
        val repo = categoryRepository ?: return
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val newId = repo.createCategory(trimmed)
            repo.setCategoriesForManga(mangaId, currentCategoryIds + newId)
        }
    }

    fun downloadChapter(mangaId: Long, chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.enqueueChapterDownload(mangaId = mangaId, chapterId = chapterId)
        }
    }

    fun pauseChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.pauseDownload(chapterId)
        }
    }

    fun resumeChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.resumeDownload(chapterId)
        }
    }

    fun retryChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.retryDownload(chapterId)
        }
    }

    fun deleteChapterDownload(chapterId: Long) {
        val manager = offlineDownloadManager ?: return
        viewModelScope.launch {
            manager.deleteDownloadedChapter(chapterId)
        }
    }
}
