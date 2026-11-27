package com.mangaflow.app.presentation

import com.mangaflow.app.MainDispatcherRule
import com.mangaflow.app.data.repository.InMemoryThemePreferencesRepository
import com.mangaflow.app.domain.model.ReaderBackground
import com.mangaflow.app.domain.model.ReaderMode
import com.mangaflow.app.domain.model.ReadingDirection
import com.mangaflow.app.domain.model.ThemeMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `initial themeMode defaults to DARK and showcase mode defaults to false`() = runTest {
        val repository = InMemoryThemePreferencesRepository()
        val viewModel = MainViewModel(themePreferencesRepository = repository)

        assertEquals(ThemeMode.DARK, viewModel.themeMode.value)
        assertFalse(viewModel.isPreviewShowcaseEnabled.value)
        assertEquals(ReaderMode.VERTICAL_SCROLL, viewModel.readerPreferences.value.defaultMode)
    }

    @Test
    fun `setThemeMode updates exposed StateFlow across LIGHT, SYSTEM, and DARK`() = runTest {
        val repository = InMemoryThemePreferencesRepository()
        val viewModel = MainViewModel(themePreferencesRepository = repository)

        viewModel.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, viewModel.themeMode.value)

        viewModel.setThemeMode(ThemeMode.SYSTEM)
        assertEquals(ThemeMode.SYSTEM, viewModel.themeMode.value)

        viewModel.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, viewModel.themeMode.value)
    }

    @Test
    fun `reader preferences and preview showcase state update reactively`() = runTest {
        val repository = InMemoryThemePreferencesRepository()
        val viewModel = MainViewModel(themePreferencesRepository = repository)

        viewModel.setDefaultReaderMode(ReaderMode.DOUBLE_PAGE)
        viewModel.setReadingDirection(ReadingDirection.LEFT_TO_RIGHT)
        viewModel.setReaderBackground(ReaderBackground.PURE_BLACK)
        viewModel.setPreviewShowcaseEnabled(true)

        assertEquals(ReaderMode.DOUBLE_PAGE, viewModel.readerPreferences.value.defaultMode)
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, viewModel.readerPreferences.value.readingDirection)
        assertEquals(ReaderBackground.PURE_BLACK, viewModel.readerPreferences.value.background)
        assertTrue(viewModel.isPreviewShowcaseEnabled.value)
    }
}
