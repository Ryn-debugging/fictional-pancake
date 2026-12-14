package com.mangaflow.app

import android.app.Application
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.mangaflow.app.core.di.AppContainer
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.download.work.DownloadNotifications
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.image.CbzPageKeyer
import com.mangaflow.app.data.image.DirectPageUriMapper
import com.mangaflow.app.data.image.ImageCacheManager
import com.mangaflow.app.data.image.SafeImageRequestInterceptor
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application entrypoint holding the constructor-based [AppContainer] and configuring
 * a memory-bounded, disk-cached, URI-hardened Coil [ImageLoader] capable of O(1) `.cbz`/`.zip`
 * random-access page loading while guarding against unsafe `file://` or cleartext HTTP access.
 */
class MangaFlowApplication : Application(), ImageLoaderFactory, Configuration.Provider {

    lateinit var container: AppContainer
        internal set

    private var applicationScope: CoroutineScope? = null

    override fun onCreate() {
        super.onCreate()
        runCatching { com.mangaflow.app.data.extension.ExtensionHostInjektBootstrap.register(this) }
        val startupContainer = if (!::container.isInitialized) {
            DefaultAppContainer(this, backgroundDownloads = true).also { container = it }
        } else {
            container
        }
        // Touching sourceEngine ensures the built-in LOCAL connector is registered immediately,
        // and background startup rehydration loads persisted remote connectors & encrypted credentials.
        startupContainer.sourceEngine.getRegisteredConnectors()
        val scope = CoroutineScope(SupervisorJob() + startupContainer.dispatchers.io)
        applicationScope = scope
        scope.launch {
            runCatching { startupContainer.sourceEngine.restorePersistedSources() }
            runCatching {
                com.mangaflow.app.data.source.DefaultSourceBootstrapper.seedIfFirstRun(
                    context = this@MangaFlowApplication,
                    sourceEngine = startupContainer.sourceEngine,
                    sourceRepository = startupContainer.mangaSourceRepository
                )
            }
            runCatching {
                val cutoffMillis = System.currentTimeMillis() - BROWSE_CACHE_RETENTION_MILLIS
                startupContainer.mangaRepository.purgeStaleBrowseCache(cutoffMillis)
            }
            // Interrupted downloads (process killed / device rebooted) resume from their last saved page.
            runCatching { startupContainer.offlineDownloadManager.recoverInterruptedDownloads() }
        }
        runCatching { startupContainer.extensionManager.start() }
        runCatching { DownloadNotifications.ensureChannel(this) }
        runCatching { com.mangaflow.app.data.sync.UpdateNotifications.ensureChannel(this) }
        runCatching {
            val updatePrefs = startupContainer.themePreferencesRepository.updateCheckPreferences.value
            if (updatePrefs.intervalHours > 0) {
                startupContainer.libraryUpdateScheduler.applySchedule(
                    intervalHours = updatePrefs.intervalHours,
                    wifiOnly = updatePrefs.wifiOnly
                )
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(android.util.Log.WARN)
            .build()

    override fun newImageLoader(): ImageLoader {
        val diskCacheDir = if (::container.isInitialized) {
            container.imageCacheManager.cacheDir
        } else {
            File(cacheDir, ImageCacheManager.IMAGE_CACHE_DIR_NAME)
        }
        return ImageLoader.Builder(this)
            .components {
                add(
                    SafeImageRequestInterceptor(
                        context = this@MangaFlowApplication,
                        downloadsRootProvider = { container.downloadsRootDir },
                        thumbnailsRootProvider = { container.thumbnailsRootDir }
                    )
                )
                if (::container.isInitialized) {
                    add(
                        com.mangaflow.app.data.image.RemoteSourceImageFetcher.Factory(
                            context = this@MangaFlowApplication,
                            httpTransport = container.sourceHttpTransport,
                            resolveMatchingConfig = { rawUrl ->
                                resolveSourceConfigForImageUrl(container, rawUrl)
                            },
                            resolveExtensionImageCall = { rawUrl ->
                                container.extensionManager.resolveExtensionImageCall(rawUrl)
                            }
                        )
                    )
                }
                add(DirectPageUriMapper())
                add(CbzPageKeyer())
                add(CbzPageFetcher.Factory(this@MangaFlowApplication))
                add(com.mangaflow.app.data.image.PdfPageKeyer())
                add(com.mangaflow.app.data.image.PdfPageFetcher.Factory(this@MangaFlowApplication))
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(diskCacheDir)
                    .maxSizeBytes(ImageCacheManager.MAX_DISK_CACHE_BYTES)
                    .build()
            }
            .respectCacheHeaders(false)
            .allowHardware(false)
            .crossfade(true)
            .build()
    }

    private suspend fun resolveSourceConfigForImageUrl(
        appContainer: AppContainer,
        rawUrl: String
    ): com.mangaflow.app.domain.source.SourceConfiguration? = resolveSourceConfigForImageUrl(
        connectors = appContainer.sourceEngine.getRegisteredConnectors(),
        getConfiguration = { sourceId ->
            runCatching { appContainer.sourceEngine.getConfiguration(sourceId) }.getOrNull()
        },
        rawUrl = rawUrl
    )

    internal companion object {
        private const val BROWSE_CACHE_RETENTION_MILLIS: Long = 7L * 24L * 60L * 60L * 1_000L

        suspend fun resolveSourceConfigForImageUrl(
            connectors: List<com.mangaflow.app.domain.source.MangaSourceConnector>,
            getConfiguration: suspend (String) -> com.mangaflow.app.domain.source.SourceConfiguration?,
            rawUrl: String
        ): com.mangaflow.app.domain.source.SourceConfiguration? {
            val parsedTarget = runCatching { java.net.URL(rawUrl) }.getOrNull() ?: return null
            val candidates = connectors.mapNotNull { connector ->
                if (connector.metadata.kind == com.mangaflow.app.domain.model.SourceKind.LOCAL) {
                    return@mapNotNull null
                }
                val config = getConfiguration(connector.metadata.sourceId)
                val effectiveBase = (config?.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
                    ?: connector.metadata.baseUrl?.trim()?.takeIf { it.isNotEmpty() }) ?: return@mapNotNull null
                val parsedBase = runCatching { java.net.URL(effectiveBase) }.getOrNull() ?: return@mapNotNull null
                val resolvedConfig = (config ?: com.mangaflow.app.domain.source.SourceConfiguration(
                    sourceId = connector.metadata.sourceId
                )).copy(baseUrlOverride = effectiveBase)
                Triple(resolvedConfig, parsedBase, resolvedConfig.allowLocalCleartextHttp)
            }

            // 1. Prefer exact origin match first (Authorization/Cookies only go here).
            for ((resolvedConfig, parsedBase, allowLocalHttp) in candidates) {
                if (com.mangaflow.app.core.security.UrlSecurityPolicy.shouldAttachAuthorizationHeader(
                        targetUrl = parsedTarget,
                        originalUrl = parsedBase,
                        allowLocalCleartextHttp = allowLocalHttp
                    )
                ) {
                    return resolvedConfig
                }
            }

            // 2. Fallback to same-site / CDN subdomain match (for Referer, allowLocalHttp, timeouts).
            for ((resolvedConfig, parsedBase, allowLocalHttp) in candidates) {
                if (com.mangaflow.app.core.security.UrlSecurityPolicy.isSameSiteOrRelatedHost(
                        targetUrl = parsedTarget,
                        baseUrl = parsedBase,
                        allowLocalCleartextHttp = allowLocalHttp
                    )
                ) {
                    return resolvedConfig
                }
            }

            return null
        }
    }
}
