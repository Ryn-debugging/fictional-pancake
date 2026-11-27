package com.mangaflow.app.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.repository.MangaRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Reactive ViewModel exposing Room library items for instant local search and status filtering.
 */
class SearchViewModel(
    mangaRepository: MangaRepository
) : ViewModel() {

    val catalogState: StateFlow<UiLoadState<List<MangaItem>>> =
        mangaRepository.observeLibraryManga()
            .map<List<MangaItem>, UiLoadState<List<MangaItem>>> { UiLoadState.Success(it) }
            .catch { error ->
                emit(UiLoadState.Error(error.message ?: "Failed to search library"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UiLoadState.Success(emptyList())
            )
}
