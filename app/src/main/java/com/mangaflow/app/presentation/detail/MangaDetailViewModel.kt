package com.mangaflow.app.presentation.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.MangaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * ViewModel providing reactive manga metadata & chapter list observation plus persistent
 * Favorite and [ReadingStatus] mutations in Room.
 */
class MangaDetailViewModel(
    private val mangaRepository: MangaRepository,
    private val chapterRepository: ChapterRepository
) : ViewModel() {

    fun observeDetail(mangaId: Long): Flow<UiLoadState<MangaDetailUiModel>?> = combine(
        mangaRepository.observeMangaById(mangaId),
        chapterRepository.observeChaptersForManga(mangaId)
    ) { manga, chapters ->
        manga?.let {
            UiLoadState.Success(
                MangaDetailUiModel(
                    manga = it,
                    chapters = chapters
                )
            ) as UiLoadState<MangaDetailUiModel>
        }
    }.catch { error ->
        emit(UiLoadState.Error(error.message ?: "Unable to load manga details"))
    }

    fun setFavorite(mangaId: Long, isFavorite: Boolean) {
        viewModelScope.launch {
            mangaRepository.setFavorite(mangaId = mangaId, isFavorite = isFavorite)
        }
    }

    fun updateReadingStatus(mangaId: Long, status: ReadingStatus) {
        viewModelScope.launch {
            mangaRepository.updateReadingStatus(mangaId = mangaId, status = status)
        }
    }
}
