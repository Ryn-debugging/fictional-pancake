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
 * Library sorting criteria defined in PRD §4.2.
 */
enum class LibrarySortOption(val displayName: String) {
    LAST_READ("Recently read"),
    RECENTLY_ADDED("Recently added"),
    TITLE_ASC("Title (A–Z)"),
    PROGRESS_DESC("Reading progress")
}
