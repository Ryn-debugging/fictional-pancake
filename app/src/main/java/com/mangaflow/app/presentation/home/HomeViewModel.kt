package com.mangaflow.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.repository.StorageUsageSummary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * Reactive ViewModel combining Room collection statistics, 7-day reading activity,
 * offline readiness, and library items into [HomeDashboardData].
 */
class HomeViewModel(
    mangaRepository: MangaRepository,
    readingProgressRepository: ReadingProgressRepository? = null,
    offlineDownloadManager: OfflineDownloadManager? = null
) : ViewModel() {

    private val progressFlow = (readingProgressRepository?.observeAllProgress() ?: flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val downloadsFlow = (offlineDownloadManager?.observeDownloads() ?: flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val storageFlow = (offlineDownloadManager?.observeStorageUsage() ?: flowOf(StorageUsageSummary()))
        .catch { emit(StorageUsageSummary()) }

    val uiState: StateFlow<UiLoadState<HomeDashboardData>> = combine(
        mangaRepository.observeCollectionStats(),
        mangaRepository.observeLibraryManga(),
        progressFlow,
        downloadsFlow,
        storageFlow
    ) { stats, libraryItems, allProgress, downloads, storage ->
        val recentlyRead = libraryItems
            .filter { it.lastReadOrder > 0 }
            .sortedByDescending { it.lastReadOrder }
        val recentlyAdded = libraryItems
            .sortedByDescending { it.addedOrder }
            .take(6)

        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
        val windowStartDate = today.minusDays(6)
        val recent7Days = allProgress.filter { record ->
            if (record.lastReadAt <= 0L) return@filter false
            val recordDate = java.time.Instant.ofEpochMilli(record.lastReadAt).atZone(zone).toLocalDate()
            !recordDate.isBefore(windowStartDate) && !recordDate.isAfter(today)
        }
        val recent7DaysChapters = recent7Days.size
        val recent7DaysPages = recent7Days.sumOf { record ->
            if (record.isCompleted && record.totalPages > 0) {
                maxOf(record.currentPage, record.totalPages)
            } else {
                record.currentPage.coerceAtLeast(0)
            }
        }
        val completedDownloads = maxOf(
            storage.downloadedChaptersCount,
            downloads.count { it.status == DownloadStatus.COMPLETED }
        )

        UiLoadState.Success(
            HomeDashboardData(
                stats = stats,
                continueReading = recentlyRead.firstOrNull(),
                recentlyRead = recentlyRead.take(8),
                recentlyAdded = recentlyAdded,
                recent7DaysChaptersRead = recent7DaysChapters,
                recent7DaysPagesRead = recent7DaysPages,
                offlineChaptersCount = completedDownloads,
                offlineDownloadsBytes = storage.downloadsBytes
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

    private companion object {
        const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L
    }
}
