package com.mangaflow.app.data.repository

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
 * In-memory reactive repository holding current [ThemeMode] and [ReaderPreferences] state
 * for unit tests and previews.
 */
class InMemoryThemePreferencesRepository(
    initialMode: ThemeMode = ThemeMode.DARK,
    initialReaderPreferences: ReaderPreferences = ReaderPreferences()
) : ThemePreferencesRepository {

    private val _themeMode = MutableStateFlow(initialMode)
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _readerPreferences = MutableStateFlow(initialReaderPreferences)
    override val readerPreferences: StateFlow<ReaderPreferences> = _readerPreferences.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }

    override suspend fun setReaderPreferences(preferences: ReaderPreferences) {
        _readerPreferences.value = preferences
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
}
