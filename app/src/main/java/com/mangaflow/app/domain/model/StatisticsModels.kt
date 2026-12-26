package com.mangaflow.app.domain.model

/**
 * Per-source count of titles in the user's unified library.
 */
data class SourceLibraryCount(
    val sourceId: String,
    val sourceName: String,
    val titleCount: Int,
    val readChaptersCount: Int
)

/**
 * Daily reading activity bucket used to display recent 7-day reading streaks and progress.
 */
data class DailyReadingBucket(
    val label: String,
    val chaptersRead: Int,
    val pagesRead: Int
)

/**
 * Comprehensive library, progress, source, offline download, and 7-day reading activity metrics.
 */
data class ReadingStatisticsSummary(
    // Library Statistics (in_library == true only)
    val totalLibraryManga: Int = 0,
    val totalChaptersInLibrary: Int = 0,
    val libraryChaptersCompleted: Int = 0,
    val overallCompletionPercent: Int = 0,
    val favoritesCount: Int = 0,
    val statusCounts: Map<ReadingStatus, Int> = ReadingStatus.entries.associateWith { 0 },
    val sourceBreakdown: List<SourceLibraryCount> = emptyList(),
    val sourceCountsMap: Map<String, Int> = emptyMap(),
    // Reading Activity Statistics (all reading, independent of Library membership)
    val totalChaptersCompleted: Int = 0,
    val totalChaptersInProgress: Int = 0,
    val totalPagesRead: Int = 0,
    val recent7DaysChaptersRead: Int = 0,
    val recent7DaysCompletedChapters: Int = 0,
    val recent7DaysPagesRead: Int = 0,
    val activeReadingDays7d: Int = 0,
    val activeReadingDaysAllTime: Int = 0,
    val dailyActivity: List<DailyReadingBucket> = emptyList(),
    val recentHistory: List<ReadingHistoryItem> = emptyList(),
    val completedDownloadsCount: Int = 0,
    val downloadedBytes: Long = 0L
)
