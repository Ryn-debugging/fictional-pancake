package com.mangaflow.app.core.di

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mangaflow.app.MangaFlowApplication
import com.mangaflow.app.presentation.MainViewModel

/**
 * Centralized AndroidX [ViewModelProvider.Factory] wiring constructor dependencies
 * from [AppContainer] without reflection or codegen overhead.
 */
object AppViewModelProvider {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            MainViewModel(
                themePreferencesRepository = mangaFlowApplication().container.themePreferencesRepository
            )
        }
    }
}

fun CreationExtras.mangaFlowApplication(): MangaFlowApplication =
    (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as? MangaFlowApplication)
        ?: error("MangaFlowApplication must be registered in AndroidManifest.xml")
