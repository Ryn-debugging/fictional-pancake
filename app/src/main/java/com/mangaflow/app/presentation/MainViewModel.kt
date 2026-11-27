package com.mangaflow.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Root presentation ViewModel observing global [ThemeMode] via constructor injection.
 */
class MainViewModel(
    private val themePreferencesRepository: ThemePreferencesRepository
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = themePreferencesRepository.themeMode

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePreferencesRepository.setThemeMode(mode)
        }
    }
}
