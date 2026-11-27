package com.mangaflow.app.domain.model

/**
 * Manga reader presentation modes defined in PRD §4.4.
 */
enum class ReaderMode(val displayName: String) {
    VERTICAL_SCROLL("Vertical"),
    HORIZONTAL_PAGER("Horizontal"),
    SINGLE_PAGE("Single page"),
    DOUBLE_PAGE("Double page")
}

/**
 * Page progression direction for paged reading modes.
 */
enum class ReadingDirection(val displayName: String, val shortLabel: String) {
    RIGHT_TO_LEFT("Right to Left (Manga)", "RTL"),
    LEFT_TO_RIGHT("Left to Right (Comic)", "LTR")
}

/**
 * Reader canvas background surface tone.
 */
enum class ReaderBackground(val displayName: String) {
    OBSIDIAN("Obsidian"),
    PURE_BLACK("Pure Black"),
    WARM_PAPER("Warm Paper")
}

/**
 * Reader image scaling mode.
 */
enum class ReaderScaleType(val displayName: String) {
    FIT_SCREEN("Fit screen"),
    FIT_WIDTH("Fit width")
}

/**
 * User-configurable default reader settings.
 */
data class ReaderPreferences(
    val defaultMode: ReaderMode = ReaderMode.VERTICAL_SCROLL,
    val readingDirection: ReadingDirection = ReadingDirection.RIGHT_TO_LEFT,
    val background: ReaderBackground = ReaderBackground.OBSIDIAN,
    val scaleType: ReaderScaleType = ReaderScaleType.FIT_SCREEN,
    val fullscreenByDefault: Boolean = true
)
