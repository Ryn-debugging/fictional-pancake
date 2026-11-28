package com.mangaflow.app.data.repository

import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory reactive repository holding current [ThemeMode], [ReaderPreferences], and
 * [LibraryPreferences] state for unit tests and previews.
 */
class InMemoryThemePreferencesRepository(
    initialMode: ThemeMode = ThemeMode.DARK,
    initialReaderPreferences: ReaderPreferences = ReaderPreferences(),
    initialLibraryPreferences: LibraryPreferences = LibraryPreferences()
) : ThemePreferencesRepository {

    private val _themeMode = MutableStateFlow(initialMode)
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _readerPreferences = MutableStateFlow(initialReaderPreferences)
    override val readerPreferences: StateFlow<ReaderPreferences> = _readerPreferences.asStateFlow()

    private val _libraryPreferences = MutableStateFlow(initialLibraryPreferences)
    override val libraryPreferences: StateFlow<LibraryPreferences> = _libraryPreferences.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }

    override suspend fun setReaderPreferences(preferences: ReaderPreferences) {
        _readerPreferences.value = preferences.normalized()
    }

    override suspend fun setDefaultReaderMode(mode: ReaderMode) {
        _readerPreferences.update { it.copy(defaultMode = mode) }
    }

    override suspend fun setReadingDirection(direction: ReadingDirection) {
        _readerPreferences.update { it.copy(readingDirection = direction) }
    }

    override suspend fun setReaderBackground(background: ReaderBackground) {
        _readerPreferences.update { it.copy(background = background) }
    }

    override suspend fun setLibraryPreferences(preferences: LibraryPreferences) {
        _libraryPreferences.value = preferences
    }

    override suspend fun setLibraryLayoutMode(layoutMode: LibraryLayoutMode) {
        _libraryPreferences.update { it.copy(layoutMode = layoutMode) }
    }

    override suspend fun setLibrarySortOption(sortOption: LibrarySortOption) {
        _libraryPreferences.update { it.copy(sortOption = sortOption) }
    }

    override suspend fun setChapterSortAscending(ascending: Boolean) {
        _libraryPreferences.update { it.copy(chapterSortAscending = ascending) }
    }

    private val _updateCheckPreferences = MutableStateFlow(
        com.mangaflow.app.domain.model.UpdateCheckPreferences()
    )
    override val updateCheckPreferences: StateFlow<com.mangaflow.app.domain.model.UpdateCheckPreferences> =
        _updateCheckPreferences.asStateFlow()

    override suspend fun setUpdateCheckPreferences(
        preferences: com.mangaflow.app.domain.model.UpdateCheckPreferences
    ) {
        _updateCheckPreferences.value = preferences.normalized()
    }

    override suspend fun setUpdateSchedule(intervalHours: Int, wifiOnly: Boolean) {
        _updateCheckPreferences.update { current ->
            current.copy(intervalHours = intervalHours, wifiOnly = wifiOnly).normalized()
        }
    }

    override suspend fun recordUpdateCheckResult(checkedAtMillis: Long, newChaptersCount: Int) {
        _updateCheckPreferences.update { current ->
            current.copy(
                lastCheckedAtMillis = checkedAtMillis.coerceAtLeast(0L),
                lastNewChaptersCount = newChaptersCount.coerceAtLeast(0)
            ).normalized()
        }
    }
}
