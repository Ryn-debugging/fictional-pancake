package com.mangaflow.app.core.di

import android.content.Context
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.repository.InMemoryThemePreferencesRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository

/**
 * Root constructor-based dependency injection container for MangaFlow.
 * Exposes domain abstractions to ViewModels and allows clean substitution in tests.
 */
interface AppContainer {
    val applicationContext: Context
    val dispatchers: DispatcherProvider
    val themePreferencesRepository: ThemePreferencesRepository
}

/**
 * Production [AppContainer] wired once in [com.mangaflow.app.MangaFlowApplication].
 */
class DefaultAppContainer(
    context: Context
) : AppContainer {
    override val applicationContext: Context = context.applicationContext
    override val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
    override val themePreferencesRepository: ThemePreferencesRepository =
        InMemoryThemePreferencesRepository()
}
