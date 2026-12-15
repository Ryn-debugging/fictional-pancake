package com.mangaflow.app.core.di

import android.content.Context
import com.mangaflow.app.core.common.DefaultDispatcherProvider
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.core.security.AndroidKeyStoreCredentialCipher
import com.mangaflow.app.core.security.CredentialCipher
import com.mangaflow.app.core.security.EncryptedFileSourceCredentialStore
import com.mangaflow.app.core.security.SourceCredentialStore
import com.mangaflow.app.data.backup.DefaultBackupRestoreRepository
import com.mangaflow.app.data.backup.PersistentUserPreferencesRepository
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import com.mangaflow.app.data.download.InMemoryDownloadSettingsStore
import com.mangaflow.app.data.download.SharedPreferencesDownloadSettingsStore
import com.mangaflow.app.data.download.work.WorkManagerDownloadScheduler
import com.mangaflow.app.data.image.ImageCacheManager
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
    val downloadsRootDir: File
    val thumbnailsRootDir: File
    val imageCacheManager: ImageCacheManager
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
    val watchedFolderRepository: com.mangaflow.app.domain.repository.WatchedFolderRepository
    val libraryUpdateScheduler: com.mangaflow.app.data.sync.LibraryUpdateScheduler
    val webCookieBridge: com.mangaflow.app.data.source.network.WebCookieBridge
    val chapterPageLoader: LocalChapterPageLoader
    val sourceHttpTransport: SourceHttpTransport
    val sourceCredentialStore: SourceCredentialStore
    val sourceEngine: MangaSourceEngine
    val extensionTrustStore: com.mangaflow.app.data.extension.ExtensionTrustStore
    val extensionRepoRepository: com.mangaflow.app.data.extension.ExtensionRepoRepository
    val extensionApkInstaller: com.mangaflow.app.data.extension.ExtensionApkInstaller
    val extensionManager: com.mangaflow.app.data.extension.ExtensionManager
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
    credentialsFileOverride: File? = null,
    credentialCipherOverride: CredentialCipher? = null,
    credentialStoreOverride: SourceCredentialStore? = null,
    databaseProvider: ((Context) -> MangaFlowDatabase)? = null,
    backgroundDownloads: Boolean = false,
    imageCacheDirOverride: File? = null
) : AppContainer {

    override val applicationContext: Context = context.applicationContext

    override val dispatchers: DispatcherProvider = dispatcherProvider

    override val downloadsRootDir: File =
        downloadsRootOverride ?: File(applicationContext.filesDir, "downloads")

    override val thumbnailsRootDir: File =
        thumbnailsRootOverride ?: File(applicationContext.filesDir, "thumbnails")

    override val imageCacheManager: ImageCacheManager by lazy {
        ImageCacheManager(
            context = applicationContext,
            dispatchers = dispatchers,
            cacheDirOverride = imageCacheDirOverride
        )
    }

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
            thumbnailsDirOverride = thumbnailsRootDir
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
            downloadRepository = downloadRepository,
            downloadsRootDir = downloadsRootDir
        )
    }

    override val watchedFolderRepository: com.mangaflow.app.domain.repository.WatchedFolderRepository by lazy {
        com.mangaflow.app.data.repository.RoomWatchedFolderRepository(
            watchedFolderDao = database.watchedFolderDao()
        )
    }

    override val libraryUpdateScheduler: com.mangaflow.app.data.sync.LibraryUpdateScheduler by lazy {
        if (backgroundDownloads) {
            com.mangaflow.app.data.sync.WorkManagerLibraryUpdateScheduler(applicationContext)
        } else {
            com.mangaflow.app.data.sync.NoOpLibraryUpdateScheduler()
        }
    }

    override val webCookieBridge: com.mangaflow.app.data.source.network.WebCookieBridge by lazy {
        com.mangaflow.app.data.source.network.AndroidWebCookieBridge(
            cookieJarProvider = { extensionNetworkHelper.cookieJar }
        )
    }

    override val sourceHttpTransport: SourceHttpTransport by lazy {
        httpTransportOverride ?: UrlConnectionSourceHttpTransport(
            dispatchers = dispatchers,
            cookieBridge = webCookieBridge
        )
    }

    override val sourceCredentialStore: SourceCredentialStore by lazy {
        credentialStoreOverride ?: EncryptedFileSourceCredentialStore(
            storageFile = credentialsFileOverride ?: File(
                File(applicationContext.filesDir, EncryptedFileSourceCredentialStore.SECURITY_DIR_NAME),
                EncryptedFileSourceCredentialStore.DEFAULT_FILE_NAME
            ),
            cipher = credentialCipherOverride ?: AndroidKeyStoreCredentialCipher(),
            dispatchers = dispatchers
        )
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
            builtInLocalConnector = localSourceConnector,
            httpTransport = sourceHttpTransport,
            credentialStore = sourceCredentialStore,
            downloadRepository = downloadRepository,
            downloadsRootDir = downloadsRootDir,
            database = database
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
            downloadsRootOverride = downloadsRootDir,
            thumbnailsRootOverride = thumbnailsRootDir,
            scheduler = if (backgroundDownloads) {
                WorkManagerDownloadScheduler(applicationContext)
            } else {
                null
            },
            settingsStore = if (backgroundDownloads) {
                SharedPreferencesDownloadSettingsStore(applicationContext)
            } else {
                InMemoryDownloadSettingsStore()
            },
            imageCacheManager = imageCacheManager
        )
    }

    override val backupRestoreRepository: BackupRestoreRepository by lazy {
        DefaultBackupRestoreRepository(
            context = applicationContext,
            database = database,
            searchHistoryRepository = searchHistoryRepository,
            themePreferencesRepository = themePreferencesRepository,
            dispatchers = dispatchers,
            downloadsRootDir = downloadsRootDir,
            thumbnailsRootDir = thumbnailsRootDir,
            onSourcesRestored = { sourceEngine.restorePersistedSources() },
            watchedFolderDao = database.watchedFolderDao()
        )
    }

    private val extensionNetworkHelper: eu.kanade.tachiyomi.network.NetworkHelper by lazy {
        runCatching {
            uy.kohesive.injekt.Injekt.getInstance<eu.kanade.tachiyomi.network.NetworkHelper>(
                eu.kanade.tachiyomi.network.NetworkHelper::class.java
            )
        }.getOrElse {
            eu.kanade.tachiyomi.network.NetworkHelper(applicationContext)
        }
    }

    override val extensionTrustStore: com.mangaflow.app.data.extension.ExtensionTrustStore by lazy {
        com.mangaflow.app.data.extension.ExtensionTrustStore(applicationContext)
    }

    override val extensionRepoRepository: com.mangaflow.app.data.extension.ExtensionRepoRepository by lazy {
        com.mangaflow.app.data.extension.ExtensionRepoRepository(
            storageFile = File(
                applicationContext.filesDir,
                com.mangaflow.app.data.extension.ExtensionRepoRepository.DEFAULT_FILE_NAME
            ),
            httpClient = extensionNetworkHelper.client,
            dispatchers = dispatchers
        )
    }

    override val extensionApkInstaller: com.mangaflow.app.data.extension.ExtensionApkInstaller by lazy {
        com.mangaflow.app.data.extension.ExtensionApkInstaller(
            context = applicationContext,
            httpClient = extensionNetworkHelper.client,
            dispatchers = dispatchers
        )
    }

    override val extensionManager: com.mangaflow.app.data.extension.ExtensionManager by lazy {
        val loader = com.mangaflow.app.data.extension.ExtensionLoader(
            context = applicationContext,
            trustStore = extensionTrustStore,
            dispatchers = dispatchers
        )
        com.mangaflow.app.data.extension.ExtensionManager(
            context = applicationContext,
            sourceEngine = sourceEngine,
            trustStore = extensionTrustStore,
            loader = loader,
            repoRepository = extensionRepoRepository,
            apkInstaller = extensionApkInstaller,
            dispatchers = dispatchers
        )
    }
}
