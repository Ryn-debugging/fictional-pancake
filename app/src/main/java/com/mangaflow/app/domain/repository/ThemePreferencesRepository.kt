package com.mangaflow.app.domain.repository

import com.mangaflow.app.domain.model.ThemeMode
import kotlinx.coroutines.flow.StateFlow

/**
 * Repository contract for observing and updating application theme preferences.
 */
interface ThemePreferencesRepository {
    val themeMode: StateFlow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)
}
