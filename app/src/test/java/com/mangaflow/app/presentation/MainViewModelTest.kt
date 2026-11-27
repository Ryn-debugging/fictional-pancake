package com.mangaflow.app.presentation

import com.mangaflow.app.MainDispatcherRule
import com.mangaflow.app.data.repository.InMemoryThemePreferencesRepository
import com.mangaflow.app.domain.model.ThemeMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MainViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `initial themeMode defaults to DARK`() = runTest {
        val repository = InMemoryThemePreferencesRepository()
        val viewModel = MainViewModel(themePreferencesRepository = repository)

        assertEquals(ThemeMode.DARK, viewModel.themeMode.value)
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
}
