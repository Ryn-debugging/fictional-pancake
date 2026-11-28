package com.mangaflow.app.data.image

import android.content.Context
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.mangaflow.app.core.common.AppResult
import com.mangaflow.app.core.common.DispatcherProvider
import com.mangaflow.app.data.download.DefaultOfflineDownloadManager
import java.io.File
import kotlinx.coroutines.withContext

/**
 * Manages MangaFlow's explicit 256 MiB Coil [coil.disk.DiskCache] directory (`cacheDir/image_cache`)
 * and provides safe size reporting + full memory/disk cache clearing for Storage Management.
 */
class ImageCacheManager(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    cacheDirOverride: File? = null,
    private val imageLoaderProvider: () -> ImageLoader? = {
        runCatching { context.applicationContext.imageLoader }.getOrNull()
    }
) {

    val cacheDir: File = cacheDirOverride ?: File(context.cacheDir, IMAGE_CACHE_DIR_NAME)

    fun getDiskCacheSizeBytes(): Long =
        DefaultOfflineDownloadManager.calculateDirectorySize(cacheDir)

    @OptIn(ExperimentalCoilApi::class)
    suspend fun clearImageCache(): AppResult<Long> = withContext(dispatchers.io) {
        runCatching {
            val beforeBytes = getDiskCacheSizeBytes()
            val loader = imageLoaderProvider()
            runCatching { loader?.memoryCache?.clear() }
            runCatching { loader?.diskCache?.clear() }
            if (cacheDir.exists()) {
                cacheDir.listFiles()?.forEach { child ->
                    child.deleteRecursively()
                }
            }
            beforeBytes
        }.fold(
            onSuccess = { AppResult.Success(it) },
            onFailure = { AppResult.Error(it.message ?: "Unable to clear image cache", it) }
        )
    }

    companion object {
        const val IMAGE_CACHE_DIR_NAME: String = "image_cache"
        const val MAX_DISK_CACHE_BYTES: Long = 256L * 1024L * 1024L
    }
}
