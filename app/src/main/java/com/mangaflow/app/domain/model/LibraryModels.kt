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
