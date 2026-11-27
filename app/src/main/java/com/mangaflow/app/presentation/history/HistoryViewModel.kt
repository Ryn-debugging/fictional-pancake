package com.mangaflow.app.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Reactive ViewModel streaming chronological reading history from [ReadingProgressRepository].
 */
class HistoryViewModel(
    readingProgressRepository: ReadingProgressRepository
) : ViewModel() {

    val historyState: StateFlow<UiLoadState<List<ReadingHistoryItem>>> =
        readingProgressRepository.observeRecentHistory()
            .map<List<ReadingHistoryItem>, UiLoadState<List<ReadingHistoryItem>>> {
                UiLoadState.Success(it)
            }
            .catch { error ->
                emit(UiLoadState.Error(error.message ?: "Failed to load reading history"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = UiLoadState.Success(emptyList())
            )
}
