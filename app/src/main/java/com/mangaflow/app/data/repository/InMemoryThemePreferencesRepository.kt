package com.mangaflow.app.data.repository

import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Phase 1 reactive repository implementation holding current [ThemeMode] state in memory.
 * Replaced seamlessly by Jetpack DataStore persistence in Phase 7 without changing
 * domain or presentation callers.
 */
class InMemoryThemePreferencesRepository(
    initialMode: ThemeMode = ThemeMode.DARK
) : ThemePreferencesRepository {

    private val _themeMode = MutableStateFlow(initialMode)
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    override suspend fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }
}
