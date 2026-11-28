package com.mangaflow.app.core.di

import android.content.Context
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.backup.DefaultBackupRestoreRepository
import com.mangaflow.app.data.backup.PersistentUserPreferencesRepository
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.importer.ThumbnailGenerator
import com.mangaflow.app.data.local.database.MangaFlowDatabase
import com.mangaflow.app.data.reader.LocalChapterPageLoader
import com.mangaflow.app.data.repository.FileSearchHistoryRepository
import com.mangaflow.app.data.repository.RoomCategoryRepository
import com.mangaflow.app.data.repository.RoomChapterRepository
import com.mangaflow.app.data.repository.RoomDownloadRepository
import com.mangaflow.app.data.repository.RoomMangaRepository
import com.mangaflow.app.data.repository.RoomMangaSourceRepository
import com.mangaflow.app.data.repository.RoomReadingProgressRepository
import com.mangaflow.app.data.repository.SafLocalImportRepository
import com.mangaflow.app.data.source.DefaultMangaSourceEngine
import com.mangaflow.app.data.source.connector.LocalMangaSourceConnector
import com.mangaflow.app.data.source.network.SourceHttpTransport
import com.mangaflow.app.data.source.network.UrlConnectionSourceHttpTransport
import com.mangaflow.app.domain.backup.BackupRestoreRepository
import com.mangaflow.app.domain.repository.CategoryRepository
import com.mangaflow.app.domain.repository.ChapterRepository
import com.mangaflow.app.domain.repository.DownloadRepository
import com.mangaflow.app.domain.repository.LocalImportRepository
import com.mangaflow.app.domain.repository.MangaRepository
import com.mangaflow.app.domain.repository.MangaSourceRepository
import com.mangaflow.app.domain.repository.OfflineDownloadManager
import com.mangaflow.app.domain.repository.ReadingProgressRepository
import com.mangaflow.app.domain.repository.SearchHistoryRepository
import com.mangaflow.app.domain.repository.ThemePreferencesRepository
import com.mangaflow.app.domain.source.MangaSourceConnector
import com.mangaflow.app.domain.source.MangaSourceEngine
import java.io.File

/**
 * Root constructor-based dependency injection container for MangaFlow.
 */
interface AppContainer {
    val applicationContext: Context
    val dispatchers: DispatcherProvider
    val database: MangaFlowDatabase
    val themePreferencesRepository: ThemePreferencesRepository
    val mangaSourceRepository: MangaSourceRepository
    val mangaRepository: MangaRepository
    val chapterRepository: ChapterRepository
    val readingProgressRepository: ReadingProgressRepository
    val categoryRepository: CategoryRepository
    val downloadRepository: DownloadRepository
    val offlineDownloadManager: OfflineDownloadManager
    val backupRestoreRepository: BackupRestoreRepository
    val searchHistoryRepository: SearchHistoryRepository
    val localImportRepository: LocalImportRepository
    val chapterPageLoader: LocalChapterPageLoader
    val sourceHttpTransport: SourceHttpTransport
    val sourceEngine: MangaSourceEngine
}

/**
 * Production [AppContainer] wired once in [com.mangaflow.app.MangaFlowApplication].
 */
class DefaultAppContainer(
    context: Context,
    dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider(),
    httpTransportOverride: SourceHttpTransport? = null,
    searchHistoryFileOverride: File? = null,
    preferencesFileOverride: File? = null,
    downloadsRootOverride: File? = null,
    thumbnailsRootOverride: File? = null,
    databaseProvider: ((Context) -> MangaFlowDatabase)? = null
) : AppContainer {

    override val applicationContext: Context = context.applicationContext

    override val dispatchers: DispatcherProvider = dispatcherProvider

    override val database: MangaFlowDatabase by lazy {
        databaseProvider?.invoke(applicationContext)
            ?: MangaFlowDatabase.buildPersistent(applicationContext)
    }

    override val themePreferencesRepository: ThemePreferencesRepository by lazy {
        PersistentUserPreferencesRepository(
            storageFile = preferencesFileOverride
                ?: File(applicationContext.filesDir, PersistentUserPreferencesRepository.DEFAULT_FILE_NAME),
            dispatchers = dispatchers
        )
    }

    override val mangaSourceRepository: MangaSourceRepository by lazy {
        RoomMangaSourceRepository(
            sourceDao = database.mangaSourceDao(),
            dispatchers = dispatchers
        )
    }

    override val mangaRepository: MangaRepository by lazy {
        RoomMangaRepository(
            mangaDao = database.mangaDao(),
            sourceDao = database.mangaSourceDao(),
            dispatchers = dispatchers
        )
    }

    override val chapterRepository: ChapterRepository by lazy {
        RoomChapterRepository(
            chapterDao = database.chapterDao(),
            dispatchers = dispatchers
        )
    }

    override val readingProgressRepository: ReadingProgressRepository by lazy {
        RoomReadingProgressRepository(
            progressDao = database.readingProgressDao(),
            dispatchers = dispatchers
        )
    }

    override val categoryRepository: CategoryRepository by lazy {
        RoomCategoryRepository(
            categoryDao = database.categoryDao(),
            dispatchers = dispatchers
        )
    }

    override val downloadRepository: DownloadRepository by lazy {
        RoomDownloadRepository(
            downloadDao = database.downloadDao(),
            dispatchers = dispatchers
        )
    }

    override val searchHistoryRepository: SearchHistoryRepository by lazy {
        FileSearchHistoryRepository(
            storageFile = searchHistoryFileOverride
                ?: File(applicationContext.filesDir, FileSearchHistoryRepository.DEFAULT_FILE_NAME),
            dispatchers = dispatchers
        )
    }

    private val thumbnailGenerator: ThumbnailGenerator by lazy {
        ThumbnailGenerator(
            context = applicationContext,
            thumbnailsDirOverride = thumbnailsRootOverride
        )
    }

    override val localImportRepository: LocalImportRepository by lazy {
        SafLocalImportRepository(
            context = applicationContext,
            sourceRepository = mangaSourceRepository,
            mangaRepository = mangaRepository,
            chapterRepository = chapterRepository,
            categoryRepository = categoryRepository,
            thumbnailGenerator = thumbnailGenerator,
            dispatchers = dispatchers
        )
    }

    override val chapterPageLoader: LocalChapterPageLoader by lazy {
        LocalChapterPageLoader(
            context = applicationContext,
            dispatchers = dispatchers,
            sourceEngineProvider = { sourceEngine },
            downloadRepository = downloadRepository
        )
    }

    override val sourceHttpTransport: SourceHttpTransport by lazy {
        httpTransportOverride ?: UrlConnectionSourceHttpTransport(dispatchers = dispatchers)
    }

    private val localSourceConnector: MangaSourceConnector by lazy {
        LocalMangaSourceConnector(
            mangaRepository = mangaRepository,
            chapterRepository = chapterRepository,
            localChapterPageLoader = chapterPageLoader,
            dispatchers = dispatchers
        )
    }

    override val sourceEngine: MangaSourceEngine by lazy {
        DefaultMangaSourceEngine(
            sourceRepository = mangaSourceRepository,
            mangaRepository = mangaRepository,
            chapterRepository = chapterRepository,
            categoryRepository = categoryRepository,
            dispatchers = dispatchers,
            builtInLocalConnector = localSourceConnector
        )
    }

    override val offlineDownloadManager: OfflineDownloadManager by lazy {
        DefaultOfflineDownloadManager(
            context = applicationContext,
            mangaRepository = mangaRepository,
            chapterRepository = chapterRepository,
            downloadRepository = downloadRepository,
            sourceEngineProvider = { sourceEngine },
            httpTransport = sourceHttpTransport,
            dispatchers = dispatchers,
            downloadsRootOverride = downloadsRootOverride,
            thumbnailsRootOverride = thumbnailsRootOverride
        )
    }

    override val backupRestoreRepository: BackupRestoreRepository by lazy {
        DefaultBackupRestoreRepository(
            context = applicationContext,
            database = database,
            searchHistoryRepository = searchHistoryRepository,
            themePreferencesRepository = themePreferencesRepository,
            dispatchers = dispatchers
        )
    }
}
