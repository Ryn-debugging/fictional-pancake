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
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() },
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() }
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
            nowMillis = clockMillisProvider(),
            zone = zoneIdProvider()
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
        private val DayLabelFormatter: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEE", Locale.US)

        /**
         * Consistent per-chapter page counting rule:
         * - Completed chapters contribute maxOf(currentPage, totalPages) so reopening a completed
         *   chapter at an earlier page neither inflates nor downgrades total pages read.
         * - Partial chapters contribute currentPage (>= 0).
         */
        internal fun pagesReadFor(record: ReadingProgressRecord): Int =
            if (record.isCompleted && record.totalPages > 0) {
                maxOf(record.currentPage, record.totalPages)
            } else {
                record.currentPage.coerceAtLeast(0)
            }

        fun computeSummary(
            libraryItems: List<MangaItem>,
            allProgress: List<ReadingProgressRecord>,
            recentHistory: List<ReadingHistoryItem>,
            downloads: List<DownloadItem>,
            storage: StorageUsageSummary,
            nowMillis: Long,
            zone: ZoneId = ZoneId.systemDefault()
        ): ReadingStatisticsSummary {
            // 1. LIBRARY STATISTICS (strictly in_library == true)
            val libraryIds = libraryItems.map { it.id }.toSet()
            val libraryProgress = allProgress.filter { it.mangaId in libraryIds }

            val totalLibraryManga = libraryItems.size
            val totalChaptersInLibrary = libraryItems.sumOf { it.totalChapters }
            val completedFromLibraryManga = libraryItems.sumOf { it.readChapters }
            val completedFromLibraryProgress = libraryProgress.count { it.isCompleted }
            val libraryChaptersCompleted = maxOf(completedFromLibraryManga, completedFromLibraryProgress)

            val overallCompletionPercent = if (totalChaptersInLibrary > 0) {
                ((libraryChaptersCompleted.toFloat() / totalChaptersInLibrary.toFloat()) * 100f)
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

            // 2. READING ACTIVITY STATISTICS (always allProgress — independent of Library membership)
            val totalChaptersCompleted = allProgress.count { it.isCompleted }
            val totalChaptersInProgress = allProgress.count { !it.isCompleted && it.currentPage > 0 }
            val totalPagesRead = allProgress.sumOf(::pagesReadFor)

            // Local calendar-day boundaries for Last 7 Days (today minus 6 days through today inclusive)
            val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val windowStartDate = today.minusDays(6)

            val recentRecords = allProgress.filter { record ->
                if (record.lastReadAt <= 0L) return@filter false
                val recordDate = Instant.ofEpochMilli(record.lastReadAt).atZone(zone).toLocalDate()
                !recordDate.isBefore(windowStartDate) && !recordDate.isAfter(today)
            }
            val recent7DaysChaptersRead = recentRecords.size
            val recent7DaysCompletedChapters = recentRecords.count { it.isCompleted }
            val recent7DaysPagesRead = recentRecords.sumOf(::pagesReadFor)

            val recordsByDate = recentRecords.groupBy { record ->
                Instant.ofEpochMilli(record.lastReadAt).atZone(zone).toLocalDate()
            }
            val dailyActivity = (6 downTo 0).map { daysAgo ->
                val date: LocalDate = today.minusDays(daysAgo.toLong())
                val bucketRecords = recordsByDate[date].orEmpty()
                DailyReadingBucket(
                    label = date.format(DayLabelFormatter),
                    chaptersRead = bucketRecords.size,
                    pagesRead = bucketRecords.sumOf(::pagesReadFor)
                )
            }
            val activeReadingDays7d = dailyActivity.count { it.chaptersRead > 0 || it.pagesRead > 0 }
            val activeReadingDaysAllTime = allProgress
                .asSequence()
                .filter { it.lastReadAt > 0L && (it.currentPage > 0 || it.isCompleted) }
                .map { Instant.ofEpochMilli(it.lastReadAt).atZone(zone).toLocalDate() }
                .distinct()
                .count()

            val completedDownloads = maxOf(
                storage.downloadedChaptersCount,
                downloads.count { it.status == DownloadStatus.COMPLETED }
            )

            return ReadingStatisticsSummary(
                totalLibraryManga = totalLibraryManga,
                totalChaptersInLibrary = totalChaptersInLibrary,
                libraryChaptersCompleted = libraryChaptersCompleted,
                overallCompletionPercent = overallCompletionPercent,
                favoritesCount = favoritesCount,
                statusCounts = statusCounts,
                sourceBreakdown = sourceBreakdown,
                sourceCountsMap = sourceCountsMap,
                totalChaptersCompleted = totalChaptersCompleted,
                totalChaptersInProgress = totalChaptersInProgress,
                totalPagesRead = totalPagesRead,
                recent7DaysChaptersRead = recent7DaysChaptersRead,
                recent7DaysCompletedChapters = recent7DaysCompletedChapters,
                recent7DaysPagesRead = recent7DaysPagesRead,
                activeReadingDays7d = activeReadingDays7d,
                activeReadingDaysAllTime = activeReadingDaysAllTime,
                dailyActivity = dailyActivity,
                recentHistory = recentHistory,
                completedDownloadsCount = completedDownloads,
                downloadedBytes = storage.downloadsBytes
            )
        }
    }
}
