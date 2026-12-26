package com.mangaflow.app.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangaflow.app.BuildConfig
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReaderPreferences
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Root presentation ViewModel observing global [ThemeMode], default [ReaderPreferences],
 * and debug-only UI preview showcase mode via constructor injection.
 */
class MainViewModel(
    private val themePreferencesRepository: ThemePreferencesRepository,
    private val isShowcaseSupported: Boolean = BuildConfig.DEBUG
) : ViewModel() {

    val themeMode: StateFlow<ThemeMode> = themePreferencesRepository.themeMode

    val readerPreferences: StateFlow<ReaderPreferences> = themePreferencesRepository.readerPreferences

    private val _isPreviewShowcaseEnabled = MutableStateFlow(false)
    val isPreviewShowcaseEnabled: StateFlow<Boolean> = _isPreviewShowcaseEnabled.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePreferencesRepository.setThemeMode(mode)
        }
    }

    fun setDefaultReaderMode(mode: ReaderMode) {
        viewModelScope.launch {
            themePreferencesRepository.setDefaultReaderMode(mode)
        }
    }

    fun setReadingDirection(direction: ReadingDirection) {
        viewModelScope.launch {
            themePreferencesRepository.setReadingDirection(direction)
        }
    }

    fun setReaderBackground(background: ReaderBackground) {
        viewModelScope.launch {
            themePreferencesRepository.setReaderBackground(background)
        }
    }

    fun setReaderPreferences(preferences: ReaderPreferences) {
        viewModelScope.launch {
            themePreferencesRepository.setReaderPreferences(preferences.normalized())
        }
    }

    fun setPreviewShowcaseEnabled(enabled: Boolean) {
        _isPreviewShowcaseEnabled.value = isShowcaseSupported && enabled
    }
}
