package com.mangaflow.app.presentation.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.core.common.UiLoadState
import com.mangaflow.app.domain.model.DailyReadingBucket
import com.mangaflow.app.domain.model.DownloadItem
import com.mangaflow.app.domain.model.DownloadStatus
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ReadingProgressRecord
import com.mangaflow.app.domain.model.ReadingStatus
import com.mangaflow.app.domain.model.ReadingStatisticsSummary
import com.mangaflow.app.domain.model.SourceLibraryCount
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.repository.StorageUsageSummary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

/**
 * Reactive ViewModel aggregating comprehensive library, progress, source distribution,
 * offline storage, and 7-day reading activity metrics from Room and [OfflineDownloadManager].
 */
class StatisticsViewModel(
    mangaRepository: MangaRepository,
    readingProgressRepository: ReadingProgressRepository,
    offlineDownloadManager: OfflineDownloadManager? = null,
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val downloadsFlow = (offlineDownloadManager?.observeDownloads() ?: flowOf(emptyList()))
        .catch { emit(emptyList()) }

    private val storageFlow = (offlineDownloadManager?.observeStorageUsage() ?: flowOf(StorageUsageSummary()))
        .catch { emit(StorageUsageSummary()) }

    val uiState: StateFlow<UiLoadState<ReadingStatisticsSummary>> = combine(
        mangaRepository.observeLibraryManga(),
        readingProgressRepository.observeAllProgress(),
        readingProgressRepository.observeRecentHistory(limit = 10),
        downloadsFlow,
        storageFlow
    ) { libraryItems, allProgress, recentHistory, downloads, storage ->
        val summary = computeSummary(
            libraryItems = libraryItems,
            allProgress = allProgress,
            recentHistory = recentHistory,
            downloads = downloads,
            storage = storage,
            nowMillis = clockMillisProvider()
        )
        UiLoadState.Success(summary) as UiLoadState<ReadingStatisticsSummary>
    }.catch { err ->
        emit(UiLoadState.Error(err.message ?: "Unable to calculate reading statistics"))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UiLoadState.Success(ReadingStatisticsSummary())
    )

    companion object {
        private const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L
        private val DayLabelFormatter: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEE", Locale.US)

        fun computeSummary(
            libraryItems: List<MangaItem>,
            allProgress: List<ReadingProgressRecord>,
            recentHistory: List<ReadingHistoryItem>,
            downloads: List<DownloadItem>,
            storage: StorageUsageSummary,
            nowMillis: Long
        ): ReadingStatisticsSummary {
            val libraryIds = libraryItems.map { it.id }.toSet()
            val libraryProgress = allProgress.filter { it.mangaId in libraryIds }
            val effectiveProgress = if (libraryProgress.isNotEmpty() || libraryItems.isNotEmpty()) {
                libraryProgress
            } else {
                allProgress
            }

            val totalLibraryManga = libraryItems.size
            val totalChaptersInLibrary = libraryItems.sumOf { it.totalChapters }
            val completedFromManga = libraryItems.sumOf { it.readChapters }
            val completedFromProgress = effectiveProgress.count { it.isCompleted }
            val totalChaptersCompleted = maxOf(completedFromManga, completedFromProgress)

            val totalPagesRead = effectiveProgress.sumOf { record ->
                if (record.isCompleted && record.totalPages > 0) {
                    maxOf(record.currentPage, record.totalPages)
                } else {
                    record.currentPage.coerceAtLeast(0)
                }
            }

            val overallCompletionPercent = if (totalChaptersInLibrary > 0) {
                ((totalChaptersCompleted.toFloat() / totalChaptersInLibrary.toFloat()) * 100f)
                    .roundToInt()
                    .coerceIn(0, 100)
            } else {
                0
            }

            val favoritesCount = libraryItems.count { it.isFavorite }

            val statusCounts = ReadingStatus.entries.associateWith { status ->
                libraryItems.count { it.status == status }
            }

            val sourceBreakdown = libraryItems
                .groupBy { it.sourceId }
                .map { (sourceId, items) ->
                    SourceLibraryCount(
                        sourceId = sourceId,
                        sourceName = items.firstOrNull()?.sourceName?.ifBlank { sourceId } ?: sourceId,
                        titleCount = items.size,
                        readChaptersCount = items.sumOf { it.readChapters }
                    )
                }
                .sortedByDescending { it.titleCount }

            val sourceCountsMap = sourceBreakdown.associate { it.sourceId to it.titleCount }

            val cutoffMillis = (nowMillis - SEVEN_DAYS_MILLIS).coerceAtLeast(0L)
            val recentRecords = effectiveProgress.filter { it.lastReadAt in cutoffMillis..nowMillis }
            val recent7DaysChaptersRead = recentRecords.size
            val recent7DaysPagesRead = recentRecords.sumOf { record ->
                if (record.isCompleted && record.totalPages > 0) {
                    maxOf(record.currentPage, record.totalPages)
                } else {
                    record.currentPage.coerceAtLeast(0)
                }
            }

            val zone = ZoneId.systemDefault()
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val recordsByDate = recentRecords.groupBy { record ->
                Instant.ofEpochMilli(record.lastReadAt).atZone(zone).toLocalDate()
            }
            val dailyActivity = (6 downTo 0).map { daysAgo ->
                val date: LocalDate = today.minusDays(daysAgo.toLong())
                val bucketRecords = recordsByDate[date].orEmpty()
                DailyReadingBucket(
                    label = date.format(DayLabelFormatter),
                    chaptersRead = bucketRecords.size,
                    pagesRead = bucketRecords.sumOf { it.currentPage.coerceAtLeast(0) }
                )
            }

            val completedDownloads = maxOf(
                storage.downloadedChaptersCount,
                downloads.count { it.status == DownloadStatus.COMPLETED }
            )

            return ReadingStatisticsSummary(
                totalLibraryManga = totalLibraryManga,
                totalChaptersInLibrary = totalChaptersInLibrary,
                totalChaptersCompleted = totalChaptersCompleted,
                totalPagesRead = totalPagesRead,
                overallCompletionPercent = overallCompletionPercent,
                favoritesCount = favoritesCount,
                statusCounts = statusCounts,
                sourceBreakdown = sourceBreakdown,
                sourceCountsMap = sourceCountsMap,
                recent7DaysChaptersRead = recent7DaysChaptersRead,
                recent7DaysPagesRead = recent7DaysPagesRead,
                dailyActivity = dailyActivity,
                recentHistory = recentHistory,
                completedDownloadsCount = completedDownloads,
                downloadedBytes = storage.downloadsBytes
            )
        }
    }
}
