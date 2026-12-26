package com.mangaflow.app.presentation.preview

import com.mangaflow.app.domain.model.ChapterItem
import com.mangaflow.app.domain.model.CollectionStats
import com.mangaflow.app.domain.model.MangaItem
import com.mangaflow.app.domain.model.ReadingHistoryItem
import com.mangaflow.app.domain.model.ReadingStatus

/**
 * Realistic sample dataset used strictly for Compose `@Preview` functions, Robolectric visual
 * UI tests, and optional temporary Phase 2 UI showcase inspection.
 *
 * Not backed by any database or fake backend; production launch defaults to empty state
 * until local SAF imports and Room persistence are added in Phases 3–4.
 */
object MangaFlowPreviewData {

    val sampleMangaList: List<MangaItem> = listOf(
        MangaItem(
            id = 1L,
            title = "Chronicles of Iron & Mist",
            author = "Haruka Takeda",
            description = "Across a continent of suspended sky-harbors, an archivist and a retired airship mechanic reconstruct a vanished cartographer's atlas.",
            status = ReadingStatus.READING,
            isFavorite = true,
            categories = listOf("Adventure", "Steampunk"),
            formatLabel = "CBZ",
            coverPaletteIndex = 0,
            totalChapters = 24,
            readChapters = 17,
            activeChapterId = 18L,
            activeChapterTitle = "Ch. 18 — The Glass Meridian",
            currentPage = 16,
            totalPages = 24,
            addedOrder = 4,
            lastReadOrder = 6
        ),
        MangaItem(
            id = 2L,
            title = "Lanterns Over Kamo River",
            author = "Mio Sakurai",
            description = "Quiet evening vignettes inside a second-hand Kyoto bookbindery restoring heirloom illustrated manuscripts.",
            status = ReadingStatus.READING,
            isFavorite = true,
            categories = listOf("Slice of Life", "Drama"),
            formatLabel = "CBZ",
            coverPaletteIndex = 1,
            totalChapters = 16,
            readChapters = 9,
            activeChapterId = 10L,
            activeChapterTitle = "Ch. 10 — Rain on Cedar Paper",
            currentPage = 8,
            totalPages = 22,
            addedOrder = 5,
            lastReadOrder = 5
        ),
        MangaItem(
            id = 3L,
            title = "Orbital Botanica",
            author = "Kenji Morita",
            description = "Deep-space agronomists cultivate endangered alpine flora aboard Lagrange Station Seven while investigating an ecological anomaly.",
            status = ReadingStatus.COMPLETED,
            isFavorite = false,
            categories = listOf("Sci-Fi"),
            formatLabel = "FOLDER",
            coverPaletteIndex = 2,
            totalChapters = 12,
            readChapters = 12,
            activeChapterId = 12L,
            activeChapterTitle = "Ch. 12 — Perennial Orbit",
            currentPage = 28,
            totalPages = 28,
            addedOrder = 2,
            lastReadOrder = 4
        ),
        MangaItem(
            id = 4L,
            title = "Cinderblade Atelier",
            author = "Rei Kurosawa",
            description = "An apprentice foundry smith forges ceremonial blades infused with volcanic glass to defend mountain passes.",
            status = ReadingStatus.ON_HOLD,
            isFavorite = false,
            categories = listOf("Fantasy", "Action"),
            formatLabel = "CBZ",
            coverPaletteIndex = 3,
            totalChapters = 30,
            readChapters = 11,
            activeChapterId = 12L,
            activeChapterTitle = "Ch. 12 — Tempered Ash",
            currentPage = 4,
            totalPages = 26,
            addedOrder = 1,
            lastReadOrder = 3
        ),
        MangaItem(
            id = 5L,
            title = "Nocturne for Two Violins",
            author = "Aoi Fujimoto",
            description = "Two conservatory rivals collaborate on an unfinished sonata discovered inside an archival conservatory vault.",
            status = ReadingStatus.PLAN_TO_READ,
            isFavorite = true,
            categories = listOf("Music", "Drama"),
            formatLabel = "CBZ",
            coverPaletteIndex = 4,
            totalChapters = 8,
            readChapters = 0,
            activeChapterId = 1L,
            activeChapterTitle = "Ch. 1 — Prelude in D Minor",
            currentPage = 0,
            totalPages = 30,
            addedOrder = 6,
            lastReadOrder = 1
        )
    )

    val sampleStats: CollectionStats = CollectionStats(
        totalTitles = sampleMangaList.size,
        inProgressCount = sampleMangaList.count { it.status == ReadingStatus.READING },
        completedCount = sampleMangaList.count { it.status == ReadingStatus.COMPLETED },
        totalChaptersRead = sampleMangaList.sumOf { it.readChapters }
    )

    fun chaptersForManga(mangaId: Long): List<ChapterItem> = listOf(
        ChapterItem(
            id = 1L,
            mangaId = mangaId,
            chapterNumber = 1,
            title = "Chapter 1 — Departure Signal",
            currentPage = 24,
            totalPages = 24,
            releaseOrImportDate = "Imported locally • CBZ"
        ),
        ChapterItem(
            id = 2L,
            mangaId = mangaId,
            chapterNumber = 2,
            title = "Chapter 2 — Cloudline Crossing",
            currentPage = 22,
            totalPages = 22,
            releaseOrImportDate = "Imported locally • CBZ"
        ),
        ChapterItem(
            id = 3L,
            mangaId = mangaId,
            chapterNumber = 3,
            title = "Chapter 3 — The Glass Meridian",
            currentPage = 16,
            totalPages = 24,
            releaseOrImportDate = "Imported locally • CBZ"
        ),
        ChapterItem(
            id = 4L,
            mangaId = mangaId,
            chapterNumber = 4,
            title = "Chapter 4 — Windward Archive",
            currentPage = 0,
            totalPages = 26,
            releaseOrImportDate = "Imported locally • CBZ"
        )
    )

    val sampleHistory: List<ReadingHistoryItem> = listOf(
        ReadingHistoryItem(
            id = 101L,
            manga = sampleMangaList[0],
            chapterId = 18L,
            chapterTitle = "Ch. 18 — The Glass Meridian",
            currentPage = 16,
            totalPages = 24,
            lastReadRelativeTime = "Today • 21:15"
        ),
        ReadingHistoryItem(
            id = 102L,
            manga = sampleMangaList[1],
            chapterId = 10L,
            chapterTitle = "Ch. 10 — Rain on Cedar Paper",
            currentPage = 8,
            totalPages = 22,
            lastReadRelativeTime = "Yesterday • 23:04"
        ),
        ReadingHistoryItem(
            id = 103L,
            manga = sampleMangaList[2],
            chapterId = 12L,
            chapterTitle = "Ch. 12 — Perennial Orbit",
            currentPage = 28,
            totalPages = 28,
            lastReadRelativeTime = "3 days ago"
        )
    )

    val sampleStatisticsSummary: com.mangaflow.app.domain.model.ReadingStatisticsSummary =
        com.mangaflow.app.domain.model.ReadingStatisticsSummary(
            totalLibraryManga = sampleMangaList.size,
            totalChaptersInLibrary = sampleMangaList.sumOf { it.totalChapters },
            libraryChaptersCompleted = sampleMangaList.sumOf { it.readChapters },
            overallCompletionPercent = 54,
            favoritesCount = sampleMangaList.count { it.isFavorite },
            statusCounts = ReadingStatus.entries.associateWith { status ->
                sampleMangaList.count { it.status == status }
            },
            sourceBreakdown = listOf(
                com.mangaflow.app.domain.model.SourceLibraryCount(
                    sourceId = "LOCAL",
                    sourceName = "Local Storage",
                    titleCount = sampleMangaList.size,
                    readChaptersCount = sampleMangaList.sumOf { it.readChapters }
                )
            ),
            sourceCountsMap = mapOf("LOCAL" to sampleMangaList.size),
            totalChaptersCompleted = sampleMangaList.sumOf { it.readChapters },
            totalChaptersInProgress = 2,
            totalPagesRead = 840,
            recent7DaysChaptersRead = 5,
            recent7DaysCompletedChapters = 3,
            recent7DaysPagesRead = 118,
            activeReadingDays7d = 4,
            activeReadingDaysAllTime = 12,
            dailyActivity = listOf(
                com.mangaflow.app.domain.model.DailyReadingBucket("Mon", 1, 24),
                com.mangaflow.app.domain.model.DailyReadingBucket("Tue", 0, 0),
                com.mangaflow.app.domain.model.DailyReadingBucket("Wed", 2, 46),
                com.mangaflow.app.domain.model.DailyReadingBucket("Thu", 0, 0),
                com.mangaflow.app.domain.model.DailyReadingBucket("Fri", 1, 20),
                com.mangaflow.app.domain.model.DailyReadingBucket("Sat", 0, 0),
                com.mangaflow.app.domain.model.DailyReadingBucket("Sun", 1, 28)
            ),
            recentHistory = sampleHistory,
            completedDownloadsCount = 2,
            downloadedBytes = 14_200_000L
        )
}
