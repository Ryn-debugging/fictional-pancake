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
            // Interrupted downloads (process killed / device rebooted) resume from their last saved page.
            runCatching { startupContainer.offlineDownloadManager.recoverInterruptedDownloads() }
        }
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
                            }
                        )
                    )
                }
                add(DirectPageUriMapper())
                add(CbzPageKeyer())
                add(CbzPageFetcher.Factory(this@MangaFlowApplication))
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
            .crossfade(true)
            .build()
    }

    private suspend fun resolveSourceConfigForImageUrl(
        appContainer: AppContainer,
        rawUrl: String
    ): com.mangaflow.app.domain.source.SourceConfiguration? {
        val parsedTarget = runCatching { java.net.URL(rawUrl) }.getOrNull() ?: return null
        val connectors = appContainer.sourceEngine.getRegisteredConnectors()
        for (connector in connectors) {
            if (connector.metadata.kind == com.mangaflow.app.domain.model.SourceKind.LOCAL) continue
            val config = runCatching {
                appContainer.sourceEngine.getConfiguration(connector.metadata.sourceId)
            }.getOrNull()
            val effectiveBase = (config?.baseUrlOverride?.trim()?.takeIf { it.isNotEmpty() }
                ?: connector.metadata.baseUrl?.trim()?.takeIf { it.isNotEmpty() }) ?: continue
            val parsedBase = runCatching { java.net.URL(effectiveBase) }.getOrNull() ?: continue
            if (com.mangaflow.app.core.security.UrlSecurityPolicy.shouldAttachAuthorizationHeader(
                    parsedTarget,
                    parsedBase
                )
            ) {
                return (config ?: com.mangaflow.app.domain.source.SourceConfiguration(
                    sourceId = connector.metadata.sourceId
                )).copy(baseUrlOverride = effectiveBase)
            }
        }
        return null
    }
}
