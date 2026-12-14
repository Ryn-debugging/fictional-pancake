package com.mangaflow.app.core.di

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.mangaflow.app.MangaFlowApplication
import com.mangaflow.app.presentation.MainViewModel
import com.mangaflow.app.presentation.detail.MangaDetailViewModel
import com.mangaflow.app.presentation.downloads.DownloadsViewModel
import com.mangaflow.app.presentation.history.HistoryViewModel
import com.mangaflow.app.presentation.home.HomeViewModel
import com.mangaflow.app.presentation.library.LibraryViewModel
import com.mangaflow.app.presentation.reader.ReaderViewModel
import com.mangaflow.app.presentation.search.SearchViewModel
import com.mangaflow.app.presentation.settings.SettingsViewModel
import com.mangaflow.app.presentation.sourcemanager.SourceManagerViewModel
import com.mangaflow.app.presentation.statistics.StatisticsViewModel

/**
 * Centralized AndroidX [ViewModelProvider.Factory] wiring constructor dependencies
 * from [AppContainer] without reflection or codegen overhead.
 */
object AppViewModelProvider {
    val Factory: ViewModelProvider.Factory = viewModelFactory {
        initializer {
            val container = mangaFlowApplication().container
            MainViewModel(
                themePreferencesRepository = container.themePreferencesRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            HomeViewModel(
                mangaRepository = container.mangaRepository,
                readingProgressRepository = container.readingProgressRepository,
                offlineDownloadManager = container.offlineDownloadManager
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            LibraryViewModel(
                mangaRepository = container.mangaRepository,
                categoryRepository = container.categoryRepository,
                localImportRepository = container.localImportRepository,
                offlineDownloadManager = container.offlineDownloadManager,
                sourceEngine = container.sourceEngine,
                themePreferencesRepository = container.themePreferencesRepository,
                watchedFolderRepository = container.watchedFolderRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            SearchViewModel(
                mangaRepository = container.mangaRepository,
                categoryRepository = container.categoryRepository,
                sourceEngine = container.sourceEngine,
                searchHistoryRepository = container.searchHistoryRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            HistoryViewModel(
                readingProgressRepository = container.readingProgressRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            MangaDetailViewModel(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                categoryRepository = container.categoryRepository,
                offlineDownloadManager = container.offlineDownloadManager,
                readingProgressRepository = container.readingProgressRepository,
                sourceEngine = container.sourceEngine,
                themePreferencesRepository = container.themePreferencesRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            ReaderViewModel(
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository,
                readingProgressRepository = container.readingProgressRepository,
                chapterPageLoader = container.chapterPageLoader,
                sourceEngine = container.sourceEngine,
                downloadRepository = container.downloadRepository,
                dispatchers = container.dispatchers
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            SourceManagerViewModel(
                sourceEngine = container.sourceEngine,
                sourceRepository = container.mangaSourceRepository,
                httpTransport = container.sourceHttpTransport,
                webCookieBridge = container.webCookieBridge
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            com.mangaflow.app.presentation.sourcecatalog.SourceCatalogViewModel(
                sourceEngine = container.sourceEngine,
                mangaRepository = container.mangaRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            com.mangaflow.app.presentation.extensions.ExtensionsViewModel(
                extensionManager = container.extensionManager
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            DownloadsViewModel(
                downloadManager = container.offlineDownloadManager,
                mangaRepository = container.mangaRepository,
                chapterRepository = container.chapterRepository
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            StatisticsViewModel(
                mangaRepository = container.mangaRepository,
                readingProgressRepository = container.readingProgressRepository,
                offlineDownloadManager = container.offlineDownloadManager
            )
        }

        initializer {
            val container = mangaFlowApplication().container
            SettingsViewModel(
                offlineDownloadManager = container.offlineDownloadManager,
                backupRestoreRepository = container.backupRestoreRepository,
                dispatchers = container.dispatchers,
                themePreferencesRepository = container.themePreferencesRepository,
                watchedFolderRepository = container.watchedFolderRepository,
                localImportRepository = container.localImportRepository,
                libraryUpdateScheduler = container.libraryUpdateScheduler
            )
        }
    }
}

fun CreationExtras.mangaFlowApplication(): MangaFlowApplication =
    (this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as? MangaFlowApplication)
        ?: error("MangaFlowApplication must be registered in AndroidManifest.xml")
