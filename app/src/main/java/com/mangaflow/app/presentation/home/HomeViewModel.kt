package com.mangaflow.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.repository.MangaRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Reactive ViewModel combining Room collection statistics and library items into [HomeDashboardData].
 */
class HomeViewModel(
    mangaRepository: MangaRepository
) : ViewModel() {

    val uiState: StateFlow<UiLoadState<HomeDashboardData>> = combine(
        mangaRepository.observeCollectionStats(),
        mangaRepository.observeLibraryManga()
    ) { stats, libraryItems ->
        val recentlyRead = libraryItems
            .filter { it.lastReadOrder > 0 }
            .sortedByDescending { it.lastReadOrder }
        val recentlyAdded = libraryItems
            .sortedByDescending { it.addedOrder }
            .take(6)

        UiLoadState.Success(
            HomeDashboardData(
                stats = stats,
                continueReading = recentlyRead.firstOrNull(),
                recentlyRead = recentlyRead.take(8),
                recentlyAdded = recentlyAdded
            )
        ) as UiLoadState<HomeDashboardData>
    }
        .catch { error ->
            emit(UiLoadState.Error(error.message ?: "Failed to load home dashboard"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UiLoadState.Success(HomeDashboardData())
        )
}
