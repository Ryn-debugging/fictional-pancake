package com.mangaflow.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.launch

/**
 * Root presentation ViewModel observing global [ThemeMode], default [ReaderPreferences],
 * and optional temporary Phase 2 UI showcase mode via constructor injection.
 */
class MainViewModel(
    private val themePreferencesRepository: ThemePreferencesRepository
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = themePreferencesRepository.themeMode

    private val _readerPreferences = MutableStateFlow(ReaderPreferences())
    val readerPreferences: StateFlow<ReaderPreferences> = _readerPreferences.asStateFlow()

    private val _isPreviewShowcaseEnabled = MutableStateFlow(false)
    val isPreviewShowcaseEnabled: StateFlow<Boolean> = _isPreviewShowcaseEnabled.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePreferencesRepository.setThemeMode(mode)
        }
    }

    fun setDefaultReaderMode(mode: ReaderMode) {
        _readerPreferences.update { it.copy(defaultMode = mode) }
    }

    fun setReadingDirection(direction: ReadingDirection) {
        _readerPreferences.update { it.copy(readingDirection = direction) }
    }

    fun setReaderBackground(background: ReaderBackground) {
        _readerPreferences.update { it.copy(background = background) }
    }

    fun setPreviewShowcaseEnabled(enabled: Boolean) {
        _isPreviewShowcaseEnabled.value = enabled
    }
}
