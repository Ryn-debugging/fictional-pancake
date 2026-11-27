package com.mangaflow.app.presentation.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.Category
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.MangaRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Reactive ViewModel streaming unified local + online library titles and custom categories from Room.
 */
class LibraryViewModel(
    mangaRepository: MangaRepository,
    categoryRepository: CategoryRepository
) : ViewModel() {

    val libraryState: StateFlow<UiLoadState<List<MangaItem>>> =
        mangaRepository.observeLibraryManga()
            .map<List<MangaItem>, UiLoadState<List<MangaItem>>> { UiLoadState.Success(it) }
            .catch { error ->
                emit(UiLoadState.Error(error.message ?: "Failed to load library"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UiLoadState.Success(emptyList())
            )

    val categories: StateFlow<List<Category>> =
        categoryRepository.observeCategories()
            .catch { emit(emptyList()) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = emptyList()
            )
}
