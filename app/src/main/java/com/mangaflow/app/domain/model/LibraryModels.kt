package com.mangaflow.app.domain.model

/**
 * Library reading status categories defined in PRD §4.2.
 */
enum class ReadingStatus(val displayName: String) {
    READING("Reading"),
    COMPLETED("Completed"),
    ON_HOLD("On hold"),
    PLAN_TO_READ("Plan to read")
}

/**
 * Library browsing layout modes defined in PRD §4.2.
 */
enum class LibraryLayoutMode {
    GRID,
    LIST
}

/**
 * Persistent user preferences governing Library browsing & Detail chapter ordering.
 */
data class LibraryPreferences(
    val layoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID,
    val sortOption: LibrarySortOption = LibrarySortOption.LAST_READ,
    val chapterSortAscending: Boolean = true
)

/**
 * Persistent settings governing periodic background library & watched-folder sync checks.
 */
data class UpdateCheckPreferences(
    val intervalHours: Int = 0,
    val wifiOnly: Boolean = true,
    val lastCheckedAtMillis: Long = 0L,
    val lastNewChaptersCount: Int = 0
) {
    fun normalized(): UpdateCheckPreferences = copy(
        intervalHours = when (intervalHours) {
            12, 24 -> intervalHours
            else -> 0
        },
        lastCheckedAtMillis = lastCheckedAtMillis.coerceAtLeast(0L),
        lastNewChaptersCount = lastNewChaptersCount.coerceAtLeast(0)
    )
}

/**
 * Filter chips available on the Manga Detail chapter list.
 */
enum class ChapterFilterMode(val displayName: String) {
    ALL("All"),
    UNREAD("Unread"),
    DOWNLOADED("Downloaded")
}

/**
 * Library & Search sorting criteria.
 */
enum class LibrarySortOption(val displayName: String) {
    TITLE("Title (A–Z)"),
    LAST_READ("Recently read"),
    DATE_ADDED("Date added"),
    UNREAD_COUNT("Unread chapters"),
    PROGRESS_DESC("Reading progress")
}

/**
 * Deterministic comparators shared across Library and Search sorting.
 */
object MangaSortComparator {
    fun forOption(option: LibrarySortOption): Comparator<MangaItem> = when (option) {
        LibrarySortOption.TITLE -> compareBy<MangaItem> { it.title.lowercase() }
            .thenBy { it.id }

        LibrarySortOption.LAST_READ -> compareByDescending<MangaItem> { it.lastReadAtMillis }
            .thenByDescending { it.lastReadOrder }
            .thenByDescending { it.dateAddedMillis }
            .thenByDescending { it.id }

        LibrarySortOption.DATE_ADDED -> compareByDescending<MangaItem> { it.dateAddedMillis }
            .thenByDescending { it.addedOrder }
            .thenByDescending { it.id }

        LibrarySortOption.UNREAD_COUNT -> compareByDescending<MangaItem> { it.unreadChapters }
            .thenBy { it.title.lowercase() }
            .thenBy { it.id }

        LibrarySortOption.PROGRESS_DESC -> compareByDescending<MangaItem> { it.overallProgressFraction }
            .thenBy { it.title.lowercase() }
            .thenBy { it.id }
    }
}
