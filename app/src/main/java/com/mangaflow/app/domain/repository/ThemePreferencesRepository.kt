package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.LibraryLayoutMode
import com.mangaflow.app.domain.model.LibraryPreferences
import com.mangaflow.app.domain.model.LibrarySortOption
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.model.UpdateCheckPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Repository contract for observing and updating application theme, reader, library, and sync preferences.
 */
interface ThemePreferencesRepository {
    val themeMode: StateFlow<ThemeMode>
    val readerPreferences: StateFlow<ReaderPreferences>
        get() = MutableStateFlow(ReaderPreferences()).asStateFlow()
    val libraryPreferences: StateFlow<LibraryPreferences>
        get() = MutableStateFlow(LibraryPreferences()).asStateFlow()
    val updateCheckPreferences: StateFlow<UpdateCheckPreferences>
        get() = MutableStateFlow(UpdateCheckPreferences()).asStateFlow()

    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setReaderPreferences(preferences: ReaderPreferences) {}
    suspend fun setDefaultReaderMode(mode: ReaderMode) {}
    suspend fun setReadingDirection(direction: ReadingDirection) {}
    suspend fun setReaderBackground(background: ReaderBackground) {}
    suspend fun setLibraryPreferences(preferences: LibraryPreferences) {}
    suspend fun setLibraryLayoutMode(layoutMode: LibraryLayoutMode) {}
    suspend fun setLibrarySortOption(sortOption: LibrarySortOption) {}
    suspend fun setChapterSortAscending(ascending: Boolean) {}
    suspend fun setUpdateCheckPreferences(preferences: UpdateCheckPreferences) {}
    suspend fun setUpdateSchedule(intervalHours: Int, wifiOnly: Boolean) {}
    suspend fun recordUpdateCheckResult(checkedAtMillis: Long, newChaptersCount: Int) {}
}
