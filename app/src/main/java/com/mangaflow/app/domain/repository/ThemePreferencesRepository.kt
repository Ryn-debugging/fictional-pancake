package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Repository contract for observing and updating application theme and reader preferences.
 */
interface ThemePreferencesRepository {
    val themeMode: StateFlow<ThemeMode>
    val readerPreferences: StateFlow<ReaderPreferences>
        get() = MutableStateFlow(ReaderPreferences()).asStateFlow()

    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setReaderPreferences(preferences: ReaderPreferences) {}
    suspend fun setDefaultReaderMode(mode: ReaderMode) {}
    suspend fun setReadingDirection(direction: ReadingDirection) {}
    suspend fun setReaderBackground(background: ReaderBackground) {}
}
